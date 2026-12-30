// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.settings

import com.dfdx047.liquidfiles.data.backend.BackendMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

class TabPersistenceTest {

    @Test
    fun closingTabPersistsImmediatelyAndNeverReturnsOnNextLaunch() {
        val tab1 = PersistedTab(BackendMode.LOCAL.name, null, "/storage/emulated/0")
        val closedTab = PersistedTab(BackendMode.LOCAL.name, null, "/storage/emulated/0/Download/driver ternip apenas adreno 6XX")

        // Usuário tinha 2 abas abertas e fechou a segunda aba
        val afterClose = TabsSessionSnapshot(tabs = listOf(tab1), activeIndex = 0)
        val serialized = TabSessionPlanner.encode(afterClose)
        val decoded = TabSessionPlanner.decode(serialized)
        assertNotNull(decoded)

        // Na próxima inicialização (mesmo com multiTabEnabled = true), a aba fechada NÃO pode voltar!
        val restored = TabSessionPlanner.resolveStartupTabs(
            behavior = StartupBehavior.RESTORE_LAST_SESSION,
            savedSnapshot = decoded,
            homePath = "/storage/emulated/0",
            secondaryHomePath = "/storage/emulated/0/Download",
            multiTabEnabled = true,
            dualPanelEnabled = false,
            localDirExists = { true },
        )
        assertEquals(1, restored.tabs.size)
        assertEquals("/storage/emulated/0", restored.tabs.single().path)
        assertFalse(restored.tabs.any { it.path == closedTab.path })
        assertEquals(0, restored.activeIndex)
    }

    @Test
    fun openHomeFolderBehaviorIgnoresSavedTabsAndStartsClean() {
        val saved = TabsSessionSnapshot(
            tabs = listOf(
                PersistedTab(BackendMode.LOCAL.name, null, "/storage/emulated/0/Download/SubpastaA"),
                PersistedTab(BackendMode.LOCAL.name, null, "/storage/emulated/0/Movies/Clips"),
            ),
            activeIndex = 1,
        )

        val restored = TabSessionPlanner.resolveStartupTabs(
            behavior = StartupBehavior.OPEN_HOME_FOLDER,
            savedSnapshot = saved,
            homePath = "/storage/emulated/0",
            secondaryHomePath = "/storage/emulated/0/Download",
            multiTabEnabled = true,
            dualPanelEnabled = false,
            localDirExists = { true },
        )
        assertEquals(1, restored.tabs.size)
        assertEquals("/storage/emulated/0", restored.tabs.single().path)
        assertEquals(0, restored.activeIndex)
    }

    @Test
    fun restoreSessionPreservesActiveTabIndexAndFallsBackIfFolderWasDeleted() {
        val saved = TabsSessionSnapshot(
            tabs = listOf(
                PersistedTab(BackendMode.LOCAL.name, null, "/storage/emulated/0/Download"),
                PersistedTab(BackendMode.LOCAL.name, null, "/storage/emulated/0/Download/DeletedFolder/Deep"),
            ),
            activeIndex = 1,
        )
        val existingDirs = setOf("/storage/emulated/0", "/storage/emulated/0/Download")

        val restored = TabSessionPlanner.resolveStartupTabs(
            behavior = StartupBehavior.RESTORE_LAST_SESSION,
            savedSnapshot = saved,
            homePath = "/storage/emulated/0",
            secondaryHomePath = "/storage/emulated/0/Download",
            multiTabEnabled = true,
            dualPanelEnabled = false,
            localDirExists = { it in existingDirs },
        )
        assertEquals(2, restored.tabs.size)
        assertEquals(1, restored.activeIndex)
        assertEquals("/storage/emulated/0/Download", restored.tabs[0].path)
        // Pasta deletada sobe até o pai existente
        assertEquals("/storage/emulated/0/Download", restored.tabs[1].path)
    }
}
