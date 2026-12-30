// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FileNamesTest {

    @Test
    fun splitExtensionHandlesDoubleAndHidden() {
        assertEquals("foto" to ".tar.gz", FileNames.splitExtension("foto.tar.gz"))
        assertEquals("a.b" to ".txt", FileNames.splitExtension("a.b.txt"))
        assertEquals(".bashrc" to "", FileNames.splitExtension(".bashrc"))
        assertEquals("pasta.d" to "", FileNames.splitExtension("pasta.d", isDirectory = true))
    }

    @Test
    fun uniqueNameSkipsTakenAndStripsCounter() {
        val taken = setOf("a.txt", "a (1).txt", "a (2).txt")
        assertEquals("b.txt", FileNames.uniqueName("b.txt") { it in taken })
        assertEquals("a (3).txt", FileNames.uniqueName("a.txt") { it in taken })
        // Já com contador: não vira "a (1) (1).txt".
        assertEquals("a (3).txt", FileNames.uniqueName("a (1).txt") { it in taken })
        assertEquals("arq (1).tar.gz", FileNames.uniqueName("arq.tar.gz") { it == "arq.tar.gz" })
        assertEquals("Nova Pasta (1)", FileNames.uniqueName("Nova Pasta", isDirectory = true) { it == "Nova Pasta" })
    }

    @Test
    fun validateRejectsBadNames() {
        assertNull(FileNames.validate("ok.txt"))
        assertNotNull(FileNames.validate(""))
        assertNotNull(FileNames.validate(".."))
        assertNotNull(FileNames.validate("a/b"))
        assertNotNull(FileNames.validate("x".repeat(300)))
    }
}
