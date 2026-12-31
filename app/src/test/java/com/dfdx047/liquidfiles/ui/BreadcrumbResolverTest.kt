// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui

import com.dfdx047.liquidfiles.data.backend.BackendMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BreadcrumbResolverTest {

    @Test
    fun localInternalStorageSegmentsResolveFullCopyPaths() {
        val tab = BrowserTabState(
            id = 1,
            mode = BackendMode.LOCAL,
            pathStack = listOf("/storage/emulated/0", "/storage/emulated/0/Download/PastaX"),
        )
        val crumbs = crumbsFor(tab, safRootName = null)
        assertEquals(3, crumbs.size)
        assertEquals("/storage/emulated/0", crumbs[0].copyPath)
        assertEquals("/storage/emulated/0", crumbs[0].navPath)
        assertEquals("Download", crumbs[1].label)
        assertEquals("/storage/emulated/0/Download", crumbs[1].copyPath)
        assertEquals("PastaX", crumbs[2].label)
        assertEquals("/storage/emulated/0/Download/PastaX", crumbs[2].copyPath)
        assertTrue(crumbs.none { it.isArchiveSegment })
    }

    @Test
    fun openArchiveAppendsArchiveNameAndInternalFolderSegments() {
        val tab = BrowserTabState(
            id = 1,
            mode = BackendMode.LOCAL,
            pathStack = listOf("/storage/emulated/0/Download"),
            archiveContextPath = "/storage/emulated/0/Download/plain-ub-main.zip",
            archiveInternalDir = "plain-ub-main/src",
        )
        val crumbs = crumbsFor(tab, safRootName = null)
        assertEquals(5, crumbs.size)
        assertEquals("/storage/emulated/0", crumbs[0].copyPath)
        assertFalse(crumbs[0].isArchiveSegment)
        assertEquals("Download", crumbs[1].label)
        assertEquals("/storage/emulated/0/Download", crumbs[1].copyPath)
        assertFalse(crumbs[1].isArchiveSegment)

        assertEquals("plain-ub-main.zip", crumbs[2].label)
        assertEquals("/storage/emulated/0/Download/plain-ub-main.zip", crumbs[2].copyPath)
        assertTrue(crumbs[2].isArchiveSegment)
        assertEquals("", crumbs[2].archiveInternalDir)

        assertEquals("plain-ub-main", crumbs[3].label)
        assertEquals("/storage/emulated/0/Download/plain-ub-main.zip/plain-ub-main", crumbs[3].copyPath)
        assertTrue(crumbs[3].isArchiveSegment)
        assertEquals("plain-ub-main", crumbs[3].archiveInternalDir)

        assertEquals("src", crumbs[4].label)
        assertEquals("/storage/emulated/0/Download/plain-ub-main.zip/plain-ub-main/src", crumbs[4].copyPath)
        assertTrue(crumbs[4].isArchiveSegment)
        assertEquals("plain-ub-main/src", crumbs[4].archiveInternalDir)
    }

    @Test
    fun safFtpCloudAndRootSegmentsResolveCopyPaths() {
        val safTab = BrowserTabState(
            id = 2,
            mode = BackendMode.SAF,
            pathStack = listOf("termux/scripts"),
        )
        val safCrumbs = crumbsFor(safTab, safRootName = "Termux")
        assertEquals(listOf("Termux", "Termux/termux", "Termux/termux/scripts"), safCrumbs.map { it.copyPath })

        val ftpTab = BrowserTabState(
            id = 3,
            mode = BackendMode.FTP,
            pathStack = listOf("/media/videos"),
        )
        val ftpCrumbs = crumbsFor(ftpTab, safRootName = "NAS")
        assertEquals(listOf("/", "/media", "/media/videos"), ftpCrumbs.map { it.copyPath })

        val rootTab = BrowserTabState(
            id = 4,
            mode = BackendMode.ROOT,
            pathStack = listOf("/data/local/tmp"),
        )
        val rootCrumbs = crumbsFor(rootTab, safRootName = null)
        assertEquals(listOf("/data", "/data/local", "/data/local/tmp"), rootCrumbs.map { it.copyPath })
    }
}
