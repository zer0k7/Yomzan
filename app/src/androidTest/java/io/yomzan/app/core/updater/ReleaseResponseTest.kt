package io.yomzan.app.core.updater

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseResponseTest {
    private val checksum = "a".repeat(64)

    private fun release() = JSONObject().put("tag_name", "v2.2.0")
        .put("draft", false).put("prerelease", false)
        .put("body", "## What's New\n- **Weekly Review.** Compare weeks.")
        .put("assets", JSONArray()
            .put(JSONObject().put("name", "yomzan-v2.2.0.apk.sha256"))
            .put(JSONObject().put("name", "yomzan-v2.2.0.apk").put("state", "uploaded")
                .put("size", 4096L).put("digest", "sha256:$checksum")))

    @Test fun stableReleasePicksTheApkAndOnlyPromptsOlderVersions() {
        val result = parseGitHubRelease(release(), "2.1.0") as UpdateState.UpdateAvailable
        assertEquals("2.2.0", result.info.latestVersion)
        assertEquals(4096L, result.info.apkSize)
        assertEquals(checksum, result.info.sha256)
        assertEquals(listOf("Weekly Review. Compare weeks."), result.info.releaseNotes.features)
        assertEquals(UpdateState.UpToDate, parseGitHubRelease(release(), "2.2.0"))
        assertEquals(UpdateState.UpToDate, parseGitHubRelease(release(), "2.3.0"))
    }

    @Test fun incompleteOrAmbiguousUploadsDoNotGenerateAnAlert() {
        val invalid = UpdateState.Error(Failure.ASSET)
        for (key in listOf("draft", "prerelease")) {
            assertEquals(invalid, parseGitHubRelease(release().put(key, true), "2.1.0"))
        }
        for ((key, value) in listOf("state" to "starter", "name" to "other.apk",
            "digest" to "sha256:bad", "size" to "0")) {
            val json = release()
            json.getJSONArray("assets").getJSONObject(1).put(key, value)
            assertEquals(invalid, parseGitHubRelease(json, "2.1.0"))
        }
        val duplicate = release()
        duplicate.getJSONArray("assets").apply { put(getJSONObject(1)) }
        assertEquals(invalid, parseGitHubRelease(duplicate, "2.1.0"))
    }
}
