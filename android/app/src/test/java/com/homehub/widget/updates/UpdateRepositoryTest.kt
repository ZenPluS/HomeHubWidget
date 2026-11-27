package com.homehub.widget.updates

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import androidx.core.content.FileProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 36], application = Application::class)
class UpdateRepositoryTest {
    private lateinit var app: Application
    private lateinit var repository: UpdateRepository
    private lateinit var apk: File
    private lateinit var release: AppRelease
    private lateinit var archive: PackageInfo

    @Before
    @Suppress("DEPRECATION")
    fun prepare() {
        app = RuntimeEnvironment.getApplication()
        repository = UpdateRepository(app)
        apk = File(app.cacheDir, "updates/update.apk").apply {
            parentFile!!.mkdirs()
            writeText("verified test APK bytes")
        }
        val sha = MessageDigest.getInstance("SHA-256").digest(apk.readBytes()).joinToString("") { "%02x".format(it) }
        release = AppRelease(2, "1.1.0", 31, ReleaseAsset("HomeHubWidget.apk", "", apk.length()), sha, "", "")
        val installed = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PROVIDERS or PackageManager.GET_META_DATA)
        installed.setLongVersionCode(1)
        installed.signingInfo = packageInfo(1).signingInfo
        shadowOf(app.packageManager).installPackage(installed)
        archive = packageInfo(2)
        shadowOf(app.packageManager).setPackageArchiveInfo(apk.path, archive)
    }

    private fun packageInfo(code: Long) = PackageInfo().apply {
        packageName = app.packageName
        setLongVersionCode(code)
        versionName = "1.1.0"
        applicationInfo = ApplicationInfo(app.applicationInfo).apply { minSdkVersion = 31 }
        signingInfo = SigningInfo().also { shadowOf(it).setSignatures(arrayOf(Signature("01234567"))) }
    }

    @Test
    fun acceptsVerifiedUpgradeWithSameSigningCertificate() = runBlocking {
        repository.verify(apk, release)
    }

    @Test
    fun rejectsTruncationAndSameSizeTampering() {
        val original = apk.readBytes()
        apk.writeBytes(original.copyOf(original.size - 1))
        assertFailure(UpdateFailure.INVALID_RELEASE)
        apk.writeBytes(original.apply { this[0] = (this[0].toInt() xor 1).toByte() })
        assertFailure(UpdateFailure.INVALID_RELEASE)
    }

    @Test
    fun rejectsAnotherPackageDowngradeAndMismatchedSdk() {
        archive.packageName = "other.app"
        assertFailure(UpdateFailure.INVALID_RELEASE)
        archive.packageName = app.packageName
        archive.setLongVersionCode(1)
        assertFailure(UpdateFailure.INVALID_RELEASE)
        archive.setLongVersionCode(2)
        archive.applicationInfo!!.minSdkVersion = 37
        assertFailure(UpdateFailure.INVALID_RELEASE)
    }

    @Test
    fun rejectsDifferentOrMissingSigningCertificate() {
        shadowOf(archive.signingInfo!!).setSignatures(arrayOf(Signature("89abcdef")))
        assertFailure(UpdateFailure.SIGNATURE)
        archive.signingInfo = null
        assertFailure(UpdateFailure.SIGNATURE)
    }

    @Test
    fun providerSharesOnlyUpdateCache() {
        assumeTrue("AndroidX FileProvider requires Android/Linux path separators", File.separatorChar == '/')
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", apk)
        assertEquals("content", uri.scheme)
        app.contentResolver.openInputStream(uri)!!.use {
            assertEquals(apk.readText(), it.bufferedReader().readText())
        }
        assertThrows(IllegalArgumentException::class.java) {
            FileProvider.getUriForFile(app, "${app.packageName}.updates", File(app.filesDir, "private-settings"))
        }
    }

    private fun assertFailure(expected: UpdateFailure) {
        assertEquals(expected, assertThrows(UpdateException::class.java) { runBlocking { repository.verify(apk, release) } }.failure)
    }
}
