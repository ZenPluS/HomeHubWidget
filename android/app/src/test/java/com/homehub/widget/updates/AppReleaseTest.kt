package com.homehub.widget.updates

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class AppReleaseTest {
    private val repository = "example/HomeHub"
    private val applicationId = "com.homehub.widget"

    private fun feedJson() = JSONObject()
        .put("draft", false)
        .put("prerelease", false)
        .put("tag_name", "v1.1.0")
        .put("html_url", "https://github.com/$repository/releases/tag/v1.1.0")
        .put("body", "New widget features")
        .put(
            "assets",
            JSONArray().put(asset("update.json", 300)).put(asset("HomeHubWidget.apk", 1024)),
        )

    private fun asset(name: String, size: Long) = JSONObject()
        .put("name", name)
        .put("size", size)
        .put("browser_download_url", "https://github.com/$repository/releases/download/v1.1.0/$name")

    private fun manifest() = JSONObject()
        .put("applicationId", applicationId)
        .put("versionCode", 2)
        .put("versionName", "1.1.0")
        .put("minSdk", 31)
        .put("apk", "HomeHubWidget.apk")
        .put("size", 1024)
        .put("sha256", "a".repeat(64))

    private fun parse(json: JSONObject = manifest(), installedCode: Long = 1, sdk: Int = 36): AppRelease? =
        AppRelease.parse(json, requireNotNull(ReleaseFeed.parse(feedJson(), repository)), applicationId, installedCode, sdk)

    @Test
    fun detectsNewVersionUsingAndroidVersionCode() {
        val release = requireNotNull(parse())
        assertEquals(2L, release.versionCode)
        assertEquals("1.1.0", release.versionName)
        assertEquals("New widget features", release.notes)
        assertNull(parse(installedCode = 2))
        assertNull(parse(installedCode = 10))
        assertEquals(11L, requireNotNull(parse(manifest().put("versionCode", 11), installedCode = 10)).versionCode)
    }

    @Test
    fun ignoresDraftsAndPrereleases() {
        assertNull(ReleaseFeed.parse(feedJson().put("draft", true), repository))
        assertNull(ReleaseFeed.parse(feedJson().put("prerelease", true), repository))
    }

    @Test
    fun requiresBothAssetsAndRejectsDuplicates() {
        val missing = feedJson().put("assets", JSONArray().put(asset("HomeHubWidget.apk", 1024)))
        assertThrows(IllegalArgumentException::class.java) { ReleaseFeed.parse(missing, repository) }
        val duplicate = feedJson()
        duplicate.getJSONArray("assets").put(asset("update.json", 300))
        assertThrows(IllegalArgumentException::class.java) { ReleaseFeed.parse(duplicate, repository) }
    }

    @Test
    fun rejectsForeignOrInsecureAssetUrls() {
        listOf(
            "http://github.com/$repository/releases/download/v1.1.0/HomeHubWidget.apk",
            "https://github.com/attacker/HomeHub/releases/download/v1.1.0/HomeHubWidget.apk",
            "https://github.com.evil.example/$repository/releases/download/v1.1.0/HomeHubWidget.apk",
            "https://github.com/$repository/releases/download/v1.0.0/HomeHubWidget.apk",
        ).forEach { url ->
            val json = feedJson()
            json.getJSONArray("assets").getJSONObject(1).put("browser_download_url", url)
            assertThrows(url, IllegalArgumentException::class.java) { ReleaseFeed.parse(json, repository) }
        }
    }

    @Test
    fun rejectsUnexpectedReleaseIdentity() {
        assertThrows(IllegalArgumentException::class.java) {
            ReleaseFeed.parse(feedJson().put("html_url", "https://github.com/other/repo/releases/tag/v1.1.0"), repository)
        }
        assertThrows(IllegalArgumentException::class.java) { parse(manifest().put("versionName", "1.2.0")) }
        assertThrows(IllegalArgumentException::class.java) { parse(manifest().put("applicationId", "other.app")) }
        assertThrows(IllegalArgumentException::class.java) {
            ReleaseFeed.parse(feedJson().put("tag_name", "v1.1.0-beta"), repository)
        }
    }

    @Test
    fun rejectsMalformedManifestAndSizes() {
        listOf(
            manifest().put("versionCode", 0),
            manifest().put("versionCode", 2_100_000_001L),
            manifest().put("minSdk", 0),
            manifest().put("sha256", "invalid"),
            manifest().put("size", 1023),
            manifest().put("apk", "../other.apk"),
        ).forEach { json ->
            assertThrows(IllegalArgumentException::class.java) { parse(json) }
        }
        listOf(0L, MAX_APK_BYTES + 1).forEach { size ->
            val json = feedJson()
            json.getJSONArray("assets").getJSONObject(1).put("size", size)
            assertThrows(IllegalArgumentException::class.java) { ReleaseFeed.parse(json, repository) }
        }
        val oversizedMetadata = feedJson()
        oversizedMetadata.getJSONArray("assets").getJSONObject(0).put("size", 64 * 1024 + 1)
        assertThrows(IllegalArgumentException::class.java) { ReleaseFeed.parse(oversizedMetadata, repository) }
    }

    @Test
    fun reportsIncompatibleAndroidInsteadOfOfferingInstall() {
        assertEquals(
            UpdateFailure.INCOMPATIBLE,
            assertThrows(UpdateException::class.java) { parse(sdk = 30) }.failure,
        )
        assertEquals(31, requireNotNull(parse(sdk = 31)).minSdk)
    }
}
