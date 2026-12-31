// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.archive

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ArchiveBrowserTest {

    private lateinit var work: File

    @Before
    fun setUp() {
        work = Files.createTempDirectory(File("build").apply { mkdirs() }.toPath(), "archive-browser").toFile()
    }

    @After
    fun tearDown() {
        work.deleteRecursively()
    }

    @Test
    fun normalizesSlashesDotsAndWindowsPaths() {
        assertEquals("", ArchiveBrowser.normalizeInternalPath(""))
        assertEquals("", ArchiveBrowser.normalizeInternalPath("/"))
        assertEquals("", ArchiveBrowser.normalizeInternalPath("./"))
        assertEquals("plain-ub-main", ArchiveBrowser.normalizeInternalPath("/plain-ub-main/"))
        assertEquals("plain-ub-main/src/Main.kt", ArchiveBrowser.normalizeInternalPath("./plain-ub-main\\src//Main.kt"))
        assertEquals("a/c", ArchiveBrowser.normalizeInternalPath("a/b/../c/"))
        assertEquals("", ArchiveBrowser.parentInternalDir("plain-ub-main"))
        assertEquals("plain-ub-main", ArchiveBrowser.parentInternalDir("plain-ub-main/src"))
        assertEquals("plain-ub-main/src", ArchiveBrowser.parentInternalDir("plain-ub-main/src/deep/"))
    }

    @Test
    fun singleRootFolderNavigatesMultiLevelWithoutDuplicationOrEmpty() {
        val entries = listOf(
            entry("plain-ub-main/", isDir = true),
            entry("plain-ub-main/README.md", isDir = false, size = 120),
            entry("plain-ub-main/src/", isDir = true),
            entry("plain-ub-main/src/core/", isDir = true),
            entry("plain-ub-main/src/core/App.kt", isDir = false, size = 500),
            entry("plain-ub-main/docs/guide.txt", isDir = false, size = 80), // pasta implícita
        )

        // Raiz: apenas a pasta raiz única plain-ub-main
        val rootChildren = ArchiveBrowser.virtualChildren(entries, "")
        assertEquals(listOf("plain-ub-main"), rootChildren.map { it.name })
        assertTrue(rootChildren.single().isDirectory)
        assertEquals("plain-ub-main", rootChildren.single().path)

        // 1º nível: entra em plain-ub-main -> vê docs, src e README.md (NUNCA plain-ub-main de novo!)
        val level1 = ArchiveBrowser.virtualChildren(entries, rootChildren.single().path)
        assertEquals(listOf("docs", "src", "README.md"), level1.map { it.name })
        assertFalse("não pode duplicar a pasta raiz", level1.any { it.name == "plain-ub-main" })

        // 2º nível: entra em src -> vê core
        val srcDir = level1.first { it.name == "src" }
        assertEquals("plain-ub-main/src", srcDir.path)
        val level2 = ArchiveBrowser.virtualChildren(entries, srcDir.path)
        assertEquals(listOf("core"), level2.map { it.name })

        // 3º nível: entra em core -> vê App.kt
        val coreDir = level2.single()
        assertEquals("plain-ub-main/src/core", coreDir.path)
        val level3 = ArchiveBrowser.virtualChildren(entries, coreDir.path)
        assertEquals(listOf("App.kt"), level3.map { it.name })
        assertFalse(level3.single().isDirectory)

        // Voltar nível por nível até a raiz
        val back2 = ArchiveBrowser.parentInternalDir(coreDir.path)
        assertEquals("plain-ub-main/src", back2)
        val back1 = ArchiveBrowser.parentInternalDir(back2)
        assertEquals("plain-ub-main", back1)
        val backRoot = ArchiveBrowser.parentInternalDir(back1)
        assertEquals("", backRoot)
    }

    @Test
    fun realZipWithSingleRootAndMultiLevelSubfoldersBrowsesAndExtractsSingleEntry() = runBlocking {
        val srcRoot = File(work, "plain-ub-main").apply { mkdirs() }
        File(srcRoot, "README.md").writeText("LiquidFiles ZIP test")
        File(srcRoot, "level1/level2").mkdirs()
        File(srcRoot, "level1/a.txt").writeText("alpha")
        File(srcRoot, "level1/level2/deep.txt").writeText("deep-content")

        val zipFile = File(work, "plain-ub-main.zip")
        val engine = JvmArchiveEngine()
        engine.compress(
            listOf(srcRoot.absolutePath),
            zipFile.absolutePath,
            CompressOptions(format = ArchiveFormat.ZIP),
        )

        val listed = engine.listEntries(zipFile.absolutePath)
        val rootItems = ArchiveBrowser.virtualChildren(listed, "")
        assertEquals(listOf("plain-ub-main"), rootItems.map { it.name })

        val l1 = ArchiveBrowser.virtualChildren(listed, rootItems.single().path)
        assertEquals(listOf("level1", "README.md"), l1.map { it.name })

        val l2 = ArchiveBrowser.virtualChildren(listed, l1.first { it.name == "level1" }.path)
        assertEquals(listOf("level2", "a.txt"), l2.map { it.name })

        val l3 = ArchiveBrowser.virtualChildren(listed, l2.first { it.name == "level2" }.path)
        assertEquals(listOf("deep.txt"), l3.map { it.name })

        val extracted = File(work, "single/deep.txt")
        assertTrue(engine.extractSingleEntry(zipFile.absolutePath, l3.single().path, extracted))
        assertEquals("deep-content", extracted.readText())
    }

    private fun entry(path: String, isDir: Boolean, size: Long = 0L) = ArchiveEntryInfo(
        path = path,
        name = path.trimEnd('/').substringAfterLast('/'),
        sizeBytes = size,
        compressedSizeBytes = size,
        isDirectory = isDir,
        lastModified = 1_700_000_000_000L,
        isEncrypted = false,
    )
}
