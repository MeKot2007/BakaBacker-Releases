package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun normalizeAndCompareVersionsAccurately() {
        assertEquals("2.2", AppUpdateVersionUtils.normalizeVersion("v2.2"))
        assertEquals("2.1.3", AppUpdateVersionUtils.normalizeVersion("V2.1.3"))
        assertEquals("2.10", AppUpdateVersionUtils.normalizeVersion("Release 2.10"))

        assertTrue(AppUpdateVersionUtils.isNewerVersion("v2.2", "2.1"))
        assertTrue(AppUpdateVersionUtils.isNewerVersion("2.10", "2.2"))
        assertTrue(AppUpdateVersionUtils.isNewerVersion("2.1.1", "2.1"))
        assertFalse(AppUpdateVersionUtils.isNewerVersion("v2.1.0", "2.1"))
        assertFalse(AppUpdateVersionUtils.isNewerVersion("2.1", "2.1"))
        assertFalse(AppUpdateVersionUtils.isNewerVersion("2.0", "2.1"))
    }

    @Test
    fun parseGithubLatestReleaseExtractsApkAndChangelog() {
        val sampleJson = """
            {
              "tag_name": "v2.2",
              "name": "BakaBacker v2.2",
              "html_url": "https://github.com/MeKot2007/BakaBacker-Releases/releases/tag/v2.2",
              "body": "• Улучшен \"Тетрис\"\\n• Добавлено автообновление",
              "author": {
                "login": "MeKot2007",
                "id": 12345
              },
              "assets": [
                {
                  "name": "notes.txt",
                  "size": 120,
                  "browser_download_url": "https://example.com/notes.txt"
                },
                {
                  "name": "BakaBacker-2.2-release.apk",
                  "size": 5767168,
                  "uploader": { "login": "MeKot2007" },
                  "browser_download_url": "https://github.com/MeKot2007/BakaBacker-Releases/releases/download/v2.2/BakaBacker-2.2-release.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = AppUpdateVersionUtils.parseGithubLatestRelease(sampleJson)
        assertNotNull(parsed)
        assertEquals("2.2", parsed!!.versionName)
        assertEquals("BakaBacker v2.2", parsed.releaseTitle)
        assertEquals("BakaBacker-2.2-release.apk", parsed.apkFileName)
        assertEquals(5767168L, parsed.apkSizeBytes)
        assertTrue(parsed.apkDownloadUrl.endsWith(".apk"))
        assertTrue(parsed.changelog.contains("Тетрис"))
        assertEquals("5.5 МБ", AppUpdateVersionUtils.formatFileSizeMb(parsed.apkSizeBytes))
    }

    @Test
    fun parseGithubLatestReleaseHandlesMissingApkAndInvalidJson() {
        val noApkJson = """
            {
              "tag_name": "v2.2",
              "name": "v2.2",
              "body": "",
              "assets": []
            }
        """.trimIndent()
        val parsedNoApk = AppUpdateVersionUtils.parseGithubLatestRelease(noApkJson)
        assertNotNull(parsedNoApk)
        assertEquals("2.2", parsedNoApk!!.versionName)
        assertEquals("", parsedNoApk.apkDownloadUrl)

        assertNull(AppUpdateVersionUtils.parseGithubLatestRelease(""))
        assertNull(AppUpdateVersionUtils.parseGithubLatestRelease("{\"message\":\"Not Found\"}"))
    }
}
