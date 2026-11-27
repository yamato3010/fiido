package com.yamato3010.fiido

import java.io.ByteArrayOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AppUpdatesTest {
    private val repository = "yamato3010/fiido"
    private val digest = "a".repeat(64)

    private fun release(code: Long = 2): JSONObject = JSONObject().apply {
        put("tag_name", "v1.0.1")
        put("draft", false)
        put("prerelease", false)
        put("assets", JSONArray().put(JSONObject().apply {
            put("name", "fiido-$code.apk")
            put("state", "uploaded")
            put("size", 1024)
            put("digest", "sha256:$digest")
            put("browser_download_url", "https://github.com/$repository/releases/download/v1.0.1/fiido-$code.apk")
        }))
    }

    private fun asset(release: JSONObject) = release.getJSONArray("assets").getJSONObject(0)
    private fun parse(release: JSONObject, installed: Long = 1) =
        AppUpdates.parseRelease(release, installed, repository)

    @Test fun detectsUpdateByVersionCode() {
        // Display versions do not decide upgrade order.
        val update = parse(release())!!
        assertEquals(2L, update.versionCode)
        assertEquals("1.0.1", update.versionName)
        assertEquals(digest, update.sha256)
        assertNull(parse(release(), installed = 2))
        assertNull(parse(release(), installed = 3))
    }

    @Test fun rejectsUntrustedDownloadLocations() {
        listOf(
            "http://github.com/$repository/releases/download/v1.0.1/fiido-2.apk",
            "https://example.com/$repository/releases/download/v1.0.1/fiido-2.apk",
            "https://github.com/other/fiido/releases/download/v1.0.1/fiido-2.apk",
            "https://github.com/$repository/releases/download/v1.0.0/fiido-2.apk",
            "https://github.com/$repository/releases/download/v1.0.1/fiido-2.apk?download=1"
        ).forEach { url ->
            val release = release()
            asset(release).put("browser_download_url", url)
            assertThrows(AppUpdateException::class.java) { parse(release) }
        }
    }

    @Test fun rejectsMissingDigestInvalidSizeAndIncompleteUpload() {
        listOf("digest" to "", "digest" to "sha256:bad", "size" to 0, "state" to "new").forEach { (key, value) ->
            val release = release()
            asset(release).put(key, value)
            assertThrows(AppUpdateException::class.java) { parse(release) }
        }
    }

    @Test fun rejectsAmbiguousOrIncompatibleRelease() {
        val duplicate = release()
        duplicate.getJSONArray("assets").put(asset(duplicate))
        assertThrows(AppUpdateException::class.java) { parse(duplicate) }
        val legacy = release()
        asset(legacy).put("name", "fiido-1.0.1.apk")
        assertThrows(AppUpdateException::class.java) { parse(legacy) }
        assertThrows(AppUpdateException::class.java) { parse(release(2100000001)) }
        listOf("draft", "prerelease").forEach { key ->
            assertThrows(AppUpdateException::class.java) { parse(release().put(key, true)) }
        }
        assertThrows(AppUpdateException::class.java) { parse(release().put("tag_name", "v1.1-beta")) }
    }

    private val content = "hello".toByteArray()
    private val contentDigest = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"

    @Test fun verifiesDownloadedBytes() {
        val output = ByteArrayOutputStream()
        copyVerifiedApk(content.inputStream(), output, 5, contentDigest)
        assertArrayEquals(content, output.toByteArray())
    }

    @Test fun rejectsCorruptTruncatedAndOversizedDownloads() {
        listOf(4L to contentDigest, 6L to contentDigest, 5L to digest).forEach { (size, hash) ->
            assertThrows(AppUpdateException::class.java) {
                copyVerifiedApk(content.inputStream(), ByteArrayOutputStream(), size, hash)
            }
        }
    }
}
