// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui

import com.dfdx047.liquidfiles.data.backend.BackendEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Seleção após excluir/mover: sem itens "fantasma" selecionados. */
class SelectionHelpersTest {

    private fun entry(path: String) = BackendEntry(name = path.substringAfterLast('/'), path = path, isDirectory = false)

    @Test
    fun pruneKeepsOnlyPresentPaths() {
        val selected = setOf("/a/1", "/a/2", "/a/3")
        val pruned = pruneSelectionTo(selected, listOf(entry("/a/1"), entry("/a/3"), entry("/a/4")))
        assertEquals(setOf("/a/1", "/a/3"), pruned)
    }

    @Test
    fun pruneReturnsSameInstanceWhenUnchanged() {
        val selected = setOf("/a/1")
        assertSame(selected, pruneSelectionTo(selected, listOf(entry("/a/1"))))
        val empty = emptySet<String>()
        assertSame(empty, pruneSelectionTo(empty, emptyList()))
    }

    @Test
    fun affectedPathMatchesSelfAndDescendantsOnly() {
        val removed = listOf("/sd/Fotos", "/sd/x.txt/")
        assertTrue(isAffectedPath("/sd/Fotos", removed))
        assertTrue(isAffectedPath("/sd/Fotos/2024/a.jpg", removed))
        assertTrue(isAffectedPath("/sd/x.txt", removed) || isAffectedPath("/sd/x.txt/", removed))
        // Prefixo de nome não é descendente.
        assertFalse(isAffectedPath("/sd/Fotos2/a.jpg", removed))
        assertFalse(isAffectedPath("/sd/Outro", removed))
    }

    @Test
    fun removeAffectedDropsRemovedAndChildren() {
        val selected = setOf("/sd/Fotos", "/sd/Fotos/a.jpg", "/sd/Fotos2", "/sd/doc.pdf")
        assertEquals(setOf("/sd/Fotos2", "/sd/doc.pdf"), removeAffectedPaths(selected, listOf("/sd/Fotos")))
        assertSame(selected, removeAffectedPaths(selected, emptyList()))
    }
}
