package com.homehub.widget.updates

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.homehub.widget.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class UpdateRepository(private val context: Context) {
    suspend fun latest(): AppRelease? = withContext(Dispatchers.IO) {
        val feedJson = try {
            readJson("https://api.github.com/repos/${BuildConfig.GITHUB_REPOSITORY}/releases/latest", 1024 * 1024)
        } catch (e: HttpStatusException) {
            if (e.status != 404) throw e
            // A public repository with no releases returns 404 too. Check the repo to distinguish misconfiguration.
            readJson("https://api.github.com/repos/${BuildConfig.GITHUB_REPOSITORY}", 1024 * 1024)
            return@withContext null
        }
        val feed = ReleaseFeed.parse(feedJson, BuildConfig.GITHUB_REPOSITORY) ?: return@withContext null
        AppRelease.parse(
            readJson(feed.asset("update.json").url, 64 * 1024),
            feed, context.packageName, installedVersion(), Build.VERSION.SDK_INT,
        )
    }

    @Suppress("DEPRECATION")
    fun installedVersion(): Long = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode

    suspend fun download(release: AppRelease, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "updates")
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create update cache")
        val partial = File(directory, "update.part")
        val apk = File(directory, "update.apk")
        deleteCached(apk)
        try {
            val coroutineContext = currentCoroutineContext()
            GitHubDownload.read(release.apk.url) { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    var lastProgress = -1
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count == -1) break
                        total += count
                        if (total > release.apk.size) throw UpdateException(UpdateFailure.INVALID_RELEASE, "APK exceeds declared size")
                        output.write(buffer, 0, count)
                        val progress = (total * 100 / release.apk.size).toInt()
                        if (progress != lastProgress) {
                            onProgress(progress)
                            lastProgress = progress
                        }
                    }
                }
            }
            verify(partial, release)
            currentCoroutineContext().ensureActive()
            if (!partial.renameTo(apk)) throw IOException("Cannot finalize downloaded APK")
            apk
        } finally {
            deleteCached(partial)
        }
    }

    @Suppress("DEPRECATION")
    suspend fun verify(apk: File, release: AppRelease) = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        if (!apk.isFile || apk.length() != release.apk.size) {
            throw UpdateException(UpdateFailure.INVALID_RELEASE, "APK size mismatch")
        }
        apk.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (sha != release.sha256) throw UpdateException(UpdateFailure.INVALID_RELEASE, "APK checksum mismatch")
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: throw UpdateException(UpdateFailure.INVALID_RELEASE, "Cannot parse APK")
        if (archive.packageName != context.packageName || archive.longVersionCode != release.versionCode ||
            archive.versionName != release.versionName || archive.longVersionCode <= installedVersion() ||
            archive.applicationInfo?.minSdkVersion != release.minSdk
        ) {
            throw UpdateException(UpdateFailure.INVALID_RELEASE, "APK identity/version mismatch")
        }
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val existingSigners = installed.signingInfo?.apkContentsSigners?.toSet()
        val newSigners = archive.signingInfo?.apkContentsSigners?.toSet()
        if (existingSigners.isNullOrEmpty() || newSigners != existingSigners) {
            throw UpdateException(UpdateFailure.SIGNATURE, "APK signing certificate differs from the installed app")
        }
    }

    private fun readJson(url: String, limit: Int): JSONObject = GitHubDownload.read(url) { input ->
        val bytes = input.readBytesLimited(limit)
        JSONObject(bytes.toString(Charsets.UTF_8))
    }

    private fun InputStream.readBytesLimited(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = read(buffer)
            if (count == -1) break
            if (output.size() + count > limit) throw UpdateException(UpdateFailure.INVALID_RELEASE, "Release metadata too large")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun deleteCached(file: File) {
        if (file.exists() && !file.delete()) Log.w("HomeHubUpdates", "Cannot delete cached update: ${file.name}")
    }
}

private class HttpStatusException(val status: Int) : IOException("GitHub HTTP $status")

private object GitHubDownload {
    private val hosts = setOf("api.github.com", "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")

    fun <T> read(address: String, consume: (InputStream) -> T): T {
        var url = URL(address)
        repeat(6) {
            if (url.protocol != "https" || url.host !in hosts || url.userInfo != null || url.port !in listOf(-1, 443)) {
                throw UpdateException(UpdateFailure.INVALID_RELEASE, "Unexpected download host or protocol")
            }
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", "HomeHubWidget/${BuildConfig.VERSION_NAME} (Android)")
            if (url.host == "api.github.com") {
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            }
            try {
                val status = connection.responseCode
                if (status in listOf(301, 302, 303, 307, 308)) {
                    val location = connection.getHeaderField("Location") ?: throw IOException("Missing redirect location")
                    url = URL(url, location)
                } else {
                    if (status != HttpURLConnection.HTTP_OK) throw HttpStatusException(status)
                    return connection.inputStream.use(consume)
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many GitHub redirects")
    }
}
