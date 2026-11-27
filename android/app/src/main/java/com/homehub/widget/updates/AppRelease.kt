package com.homehub.widget.updates

import org.json.JSONObject
import java.io.IOException

internal const val MAX_APK_BYTES = 128L * 1024 * 1024

enum class UpdateFailure { NETWORK, INVALID_RELEASE, INCOMPATIBLE, SIGNATURE, INSTALLER, INSTALL_PERMISSION }

class UpdateException(val failure: UpdateFailure, message: String) : IOException(message)

data class ReleaseAsset(val name: String, val url: String, val size: Long)

data class ReleaseFeed(
    val tag: String,
    val notes: String,
    val pageUrl: String,
    val assets: List<ReleaseAsset>,
) {
    fun asset(name: String): ReleaseAsset =
        requireNotNull(assets.singleOrNull { it.name == name }) { "Missing or duplicate release asset: $name" }

    companion object {
        fun parse(json: JSONObject, repository: String): ReleaseFeed? {
            if (json.getBoolean("draft") || json.getBoolean("prerelease")) return null
            val tag = json.getString("tag_name")
            require(tag.matches(Regex("""v\d+\.\d+\.\d+"""))) { "Invalid stable release tag" }
            val pageUrl = "https://github.com/$repository/releases/tag/$tag"
            require(json.getString("html_url") == pageUrl) { "Release is not from the configured repository" }
            val array = json.getJSONArray("assets")
            val assets = (0 until array.length()).map { index ->
                val asset = array.getJSONObject(index)
                ReleaseAsset(asset.getString("name"), asset.getString("browser_download_url"), asset.getLong("size"))
            }
            // Only these two assets are consumed; other release attachments are allowed.
            listOf("update.json", "HomeHubWidget.apk").forEach { name ->
                val asset = requireNotNull(assets.singleOrNull { it.name == name }) { "Missing or duplicate asset: $name" }
                require(asset.url == "https://github.com/$repository/releases/download/$tag/$name") { "Unexpected asset URL" }
                require(asset.size in 1..if (name == "update.json") 64 * 1024L else MAX_APK_BYTES) { "Invalid asset size" }
            }
            return ReleaseFeed(tag, json.optString("body", "").take(8_000), pageUrl, assets)
        }
    }
}

data class AppRelease(
    val versionCode: Long,
    val versionName: String,
    val minSdk: Int,
    val apk: ReleaseAsset,
    val sha256: String,
    val notes: String,
    val pageUrl: String,
) {
    companion object {
        fun parse(
            json: JSONObject,
            feed: ReleaseFeed,
            applicationId: String,
            installedCode: Long,
            deviceSdk: Int,
        ): AppRelease? {
            require(json.getString("applicationId") == applicationId) { "Wrong application ID" }
            val code = json.getLong("versionCode")
            val name = json.getString("versionName")
            val minSdk = json.getInt("minSdk")
            val sha = json.getString("sha256")
            require(code in 1..2_100_000_000L && minSdk > 0) { "Invalid Android version" }
            require(feed.tag == "v$name") { "Tag and manifest version differ" }
            require(sha.matches(Regex("[a-f0-9]{64}"))) { "Invalid SHA-256" }
            require(json.getString("apk") == "HomeHubWidget.apk") { "Unexpected APK name" }
            val apk = feed.asset("HomeHubWidget.apk")
            require(json.getLong("size") == apk.size) { "APK size and manifest differ" }
            if (code <= installedCode) return null
            if (deviceSdk < minSdk) throw UpdateException(UpdateFailure.INCOMPATIBLE, "Release needs Android API $minSdk")
            return AppRelease(code, name, minSdk, apk, sha, feed.notes, feed.pageUrl)
        }
    }
}
