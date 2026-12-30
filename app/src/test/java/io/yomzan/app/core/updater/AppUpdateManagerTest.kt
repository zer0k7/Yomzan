package io.yomzan.app.core.updater

import io.yomzan.app.core.updater.AppUpdateInfo.Companion.compareVersions
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun resumesRespectTheCooldownButRecoverFromClockChanges() {
        val last = 1000L
        assertTrue(UpdatePolicy.due(last, null))
        assertFalse(UpdatePolicy.due(last, last))
        assertFalse(UpdatePolicy.due(last + 899_999L, last))
        assertTrue(UpdatePolicy.due(last + 900_000L, last))
        assertTrue(UpdatePolicy.due(last - 1L, last))
    }

    @Test
    fun foregroundAndWorkerShareOneAnnouncementPerRelease() {
        assertTrue(UpdatePolicy.shouldAnnounce("2.2.0", null))
        assertFalse(UpdatePolicy.shouldAnnounce("2.2.0", "2.2.0"))
        assertFalse(UpdatePolicy.shouldAnnounce("2.1.0", "2.2.0"))
        assertTrue(UpdatePolicy.shouldAnnounce("2.10.0", "2.9.0"))
        assertTrue(UpdatePolicy.shouldAnnounce("2.1.0", "legacy"))
        assertNull(AppUpdateInfo.version("v99999999999.0.0"))
    }

    @Test
    fun onlyHighlightsSurviveGithubFormatting() {
        val body = """
            # Yomzan
            > [!IMPORTANT]
            | Snapshot | Current |
            ## What's New
            * **Cycle** — Choose `28 days`.
            * Read [reports](https://example.org).
            <details>
            - Hidden technical notes
            </details>
            ## Improvements & Fixes
            - Export stays filtered
            ```diff
            - Removed code
            ```
            ## Verification & Integrity
            - SHA-256
            ## Installation
            - Download the APK
        """.trimIndent()
        val notes = ReleaseNotes.parse(body)
        assertEquals(listOf("Cycle — Choose 28 days.", "Read reports."), notes.features)
        assertEquals(listOf("Export stays filtered"), notes.fixes)
    }

    @Test
    fun boundedNotesAndLegacyFallback() {
        assertEquals(listOf("Minor fixes"), ReleaseNotes.parse("Minor fixes").features)
        assertTrue(ReleaseNotes.parse("## Installation\n- Download").features.isEmpty())
        val notes = ReleaseNotes.parse("## What’s New\r\n" + "- Change\r\n".repeat(12))
        assertEquals(3, notes.features.size)
        assertTrue(ReleaseNotes.parse("- " + "a".repeat(300)).features.single().length <= 161)
    }

    @Test
    fun onlyTheYomzanReleaseAssetIsRequested() {
        val info = AppUpdateInfo("2.1.0", ReleaseNotes.parse(""), 3L, "a".repeat(64))
        assertEquals("yomzan-v2.1.0.apk", info.fileName)
        assertEquals("https://github.com/zer0k7/Yomzan/releases/download/v2.1.0/yomzan-v2.1.0.apk", info.apkDownloadUrl)
        assertEquals("https://github.com/zer0k7/Yomzan/releases/tag/v2.1.0", info.releaseUrl)
    }

    @Test
    fun exactVersionTagOnly() {
        assertEquals("1.8.0", AppUpdateInfo.version("v1.8.0"))
        assertNull(AppUpdateInfo.version("v1.8.0-rc.1"))
        assertNull(AppUpdateInfo.version("v../preview"))
    }

    @Test
    fun checksumsMustAgreeWhenBothPresent() {
        val sha = "a".repeat(64)
        val table = "| SHA-256 | `$sha` |\r\n"
        assertEquals(sha, AppUpdateInfo.checksum(null, table))
        assertEquals(sha, AppUpdateInfo.checksum("sha256:$sha", ""))
        assertEquals(sha, AppUpdateInfo.checksum("sha256:$sha", table))
        assertNull(AppUpdateInfo.checksum("sha256:" + "b".repeat(64), table))
        assertNull(AppUpdateInfo.checksum("sha256:123", table))
        assertNull(AppUpdateInfo.checksum(null, ""))
    }

    @Test
    fun exactLengthAndContentsRequiredForCachedOrDownloadedFiles() {
        val file = File.createTempFile("yomzan-", ".bin")
        val info = AppUpdateInfo("1.2.3", ReleaseNotes.parse(""), 3,
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        try {
            file.writeText("abc")
            assertTrue(info.matches(file))
            file.writeText("abd")
            assertFalse(info.matches(file))
            file.writeText("a")
            assertFalse(info.matches(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun testVersionComparison_NewerVersionAvailable() {
        assertTrue(compareVersions("1.0.2", "1.0.1") > 0)
        assertTrue(compareVersions("1.1.0", "1.0.9") > 0)
        assertTrue(compareVersions("2.0.0", "1.9.9") > 0)
        assertTrue(compareVersions("1.0.10", "1.0.9") > 0)
    }

    @Test
    fun testVersionComparison_SameVersion() {
        assertEquals(0, compareVersions("1.0.1", "1.0.1"))
        assertEquals(0, compareVersions("1.0.0", "1.0"))
    }

    @Test
    fun testVersionComparison_OlderVersion() {
        assertTrue(compareVersions("1.0.0", "1.0.1") < 0)
        assertTrue(compareVersions("0.9.9", "1.0.0") < 0)
    }
}
