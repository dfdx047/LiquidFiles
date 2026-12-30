// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdaterTest {

    @Test
    fun usesReleasesEndpointInsteadOfLatestToAvoid404OnPrereleases() {
        assertTrue(AppUpdater.RELEASES_LIST_API.endsWith("/releases?per_page=10"))
        assertFalse(AppUpdater.RELEASES_LIST_API.contains("/releases/latest"))
    }

    @Test
    fun parsesReleasesArrayWithPrereleasesSkipsDraftsAndSelectsHighestSemVer() {
        val releasesJson = """
            [
              {
                "tag_name": "v0.7.0-draft",
                "draft": true,
                "prerelease": true,
                "html_url": "https://github.com/dfdx047/LiquidFiles/releases/tag/v0.7.0-draft",
                "body": "Draft only",
                "assets": [
                  {"name": "LiquidFiles-v0.7.0-draft.apk", "size": 22000000, "browser_download_url": "https://example.com/draft.apk"}
                ]
              },
              {
                "tag_name": "v0.6.1-beta",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/dfdx047/LiquidFiles/releases/tag/v0.6.1-beta",
                "body": "### English\n- Old beta",
                "assets": [
                  {"name": "LiquidFiles-v0.6.1-beta.apk", "size": 22253295, "browser_download_url": "https://example.com/061.apk"}
                ]
              },
              {
                "tag_name": "v0.6.2-beta",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/dfdx047/LiquidFiles/releases/tag/v0.6.2-beta",
                "body": "## LiquidFiles v0.6.2-beta\n\n### English\n- Fixed 404 updater\n\n### Português (Brasil)\n- Corrigido erro 404 no atualizador\n\n### Español\n- Corregido error 404 en el actualizador\n\n---\nSHA-256: abc123",
                "assets": [
                  {"name": "notes.txt", "size": 100, "browser_download_url": "https://example.com/notes.txt"},
                  {"name": "LiquidFiles-v0.6.2-beta.apk", "size": 22300000, "browser_download_url": "https://example.com/062.apk"}
                ]
              }
            ]
        """.trimIndent()

        val best = AppUpdater.parseBestRelease(releasesJson)
        assertNotNull(best)
        best!!
        assertEquals("0.6.2-beta", best.versionName)
        assertEquals("https://example.com/062.apk", best.downloadUrl)
        assertEquals(22300000L, best.apkSizeBytes)
        assertTrue(best.isPrerelease)

        // Changelog extraído por idioma sem vazar o rodapé SHA-256
        val (pt, ptLang) = best.changelogFor("pt")
        assertEquals("pt", ptLang)
        assertTrue(pt.contains("Corrigido erro 404"))
        assertFalse(pt.contains("SHA-256"))

        val (es, esLang) = best.changelogFor("es")
        assertEquals("es", esLang)
        assertTrue(es.contains("Corregido error 404"))
        assertFalse(es.contains("SHA-256"))

        val (en, enLang) = best.changelogFor("en")
        assertEquals("en", enLang)
        assertTrue(en.contains("Fixed 404 updater"))
    }

    @Test
    fun semVerComparisonHandlesPrereleasesAndStableCorrectly() {
        assertTrue(AppUpdater.isRemoteVersionNewer("0.6.2-beta", 0, "0.6.1-beta", 9))
        assertTrue(AppUpdater.isRemoteVersionNewer("0.7.0", 0, "0.6.2-beta", 10))
        assertTrue(AppUpdater.isRemoteVersionNewer("0.6.2", 0, "0.6.2-beta", 10))
        assertTrue(AppUpdater.isRemoteVersionNewer("0.6.2-rc1", 0, "0.6.2-beta", 10))
        assertTrue(AppUpdater.isRemoteVersionNewer("0.6.2-beta", 0, "0.6.2-alpha", 10))
        assertTrue(AppUpdater.isRemoteVersionNewer("0.6.2-beta.2", 0, "0.6.2-beta.1", 10))

        assertFalse(AppUpdater.isRemoteVersionNewer("0.6.1-beta", 0, "0.6.1-beta", 9))
        assertFalse(AppUpdater.isRemoteVersionNewer("0.6.0-beta", 0, "0.6.1-beta", 9))
        assertFalse(AppUpdater.isRemoteVersionNewer("0.6.2-beta", 0, "0.6.2", 10))
    }

    @Test
    fun changelogFallsBackToFullBodyWhenNoLanguageMarkersExist() {
        val rawBody = "- First change\n- Second change"
        val map = AppUpdater.parseTrilingualChangelog(rawBody)
        val info = UpdateInfo("0.6.2-beta", 10, "https://example.com/a.apk", 1000L, "https://example.com", map)
        val (text, lang) = info.changelogFor("pt")
        assertEquals("en", lang)
        assertEquals(rawBody, text)
    }
}
