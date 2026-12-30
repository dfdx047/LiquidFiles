// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.archive

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPOutputStream

/**
 * Testes do motor JVM (sem Android): ida e volta ZIP/7z/TAR.*, fluxo único
 * `.gz`, senha (ZIP AES) e mapeamento de "senha errada" → [SecurityException].
 *
 * Fixtures externos opcionais (`-Dlf.archive.dir=<pasta>`): cada arquivo da
 * pasta é listado e extraído (os `enc*`/`aes*`/`zipcrypto*` com `senha123`).
 * RAR/TAR.ZST dependem da libarchive nativa e são validados no aparelho.
 */
class JvmArchiveEngineTest {

    private val engine = JvmArchiveEngine()
    private lateinit var work: File
    private lateinit var src: File

    @Before
    fun setUp() {
        work = Files.createTempDirectory(File("build").apply { mkdirs() }.toPath(), "archive-test").toFile()
        src = File(work, "src").apply { mkdirs() }
        File(src, "hello.txt").writeText("Olá LiquidFiles")
        File(src, "sub/deep").mkdirs()
        File(src, "sub/deep/numbers.txt").writeText((1..20000).joinToString("\n"))
        File(src, "sub/random.bin").writeBytes(ByteArray(200_000) { (it * 31 + 7).toByte() })
    }

    @After
    fun tearDown() {
        work.deleteRecursively()
    }

    private fun assertSameTree(expected: File, actual: File) {
        val exp = expected.walkTopDown().filter { it.isFile }.associate { it.relativeTo(expected).path to it.readBytes() }
        val act = actual.walkTopDown().filter { it.isFile }.associate { it.relativeTo(actual).path to it.readBytes() }
        assertEquals(exp.keys, act.keys)
        exp.forEach { (k, v) -> assertTrue("conteúdo diferente: $k", v.contentEquals(act.getValue(k))) }
    }

    private fun roundTrip(format: ArchiveFormat, password: String? = null) = runBlocking {
        val out = File(work, "out.${format.extensions.first()}")
        engine.compress(
            src.listFiles()!!.map { it.absolutePath },
            out.absolutePath,
            CompressOptions(format = format, password = password),
        )
        val listed = engine.listEntries(out.absolutePath, password)
        assertTrue("${format.label}: hello.txt listado", listed.any { it.path.trimStart('/') == "hello.txt" })
        val dest = File(work, "x-${format.name}")
        engine.extract(out.absolutePath, ExtractOptions(destDir = dest.absolutePath, password = password))
        assertSameTree(src, dest)
    }

    @Test fun zipRoundTrip() = roundTrip(ArchiveFormat.ZIP)
    @Test fun zipAesRoundTrip() = roundTrip(ArchiveFormat.ZIP, "senha123")
    @Test fun sevenZRoundTrip() = roundTrip(ArchiveFormat.SEVEN_Z)
    @Test fun tarRoundTrip() = roundTrip(ArchiveFormat.TAR)
    @Test fun tarGzRoundTrip() = roundTrip(ArchiveFormat.TAR_GZ)
    @Test fun tarBz2RoundTrip() = roundTrip(ArchiveFormat.TAR_BZ2)
    @Test fun tarXzRoundTrip() = roundTrip(ArchiveFormat.TAR_XZ)
    @Test fun tarLz4RoundTrip() = roundTrip(ArchiveFormat.TAR_LZ4)

    @Test
    fun zipWrongPasswordIsSecurityException() = runBlocking {
        val out = File(work, "enc.zip")
        engine.compress(listOf(File(src, "hello.txt").absolutePath), out.absolutePath, CompressOptions(ArchiveFormat.ZIP, password = "certa"))
        try {
            engine.extract(out.absolutePath, ExtractOptions(destDir = File(work, "bad").absolutePath, password = "errada"))
            fail("esperava SecurityException")
        } catch (_: SecurityException) {
        }
    }

    @Test
    fun singleGzipExtractsOriginalName() = runBlocking {
        val gz = File(work, "numbers.txt.gz")
        val original = File(src, "sub/deep/numbers.txt")
        GZIPOutputStream(gz.outputStream()).use { it.write(original.readBytes()) }
        assertEquals(ArchiveFormat.GZ, ArchiveFormat.fromPath(gz.path))
        assertEquals(ArchiveFormat.TAR_GZ, ArchiveFormat.fromPath("a.tar.gz"))
        val listed = engine.listEntries(gz.absolutePath)
        assertEquals(listOf("numbers.txt"), listed.map { it.path })
        assertEquals(original.length(), listed.single().sizeBytes)
        val dest = File(work, "gzout")
        engine.extract(gz.absolutePath, ExtractOptions(destDir = dest.absolutePath))
        assertTrue(original.readBytes().contentEquals(File(dest, "numbers.txt").readBytes()))
    }

    @Test
    fun labFixturesListAndExtract() = runBlocking {
        val dirPath = System.getProperty("lf.archive.dir")
        assumeTrue("lf.archive.dir não definido — fixtures ignorados", !dirPath.isNullOrBlank())
        val files = File(dirPath!!).listFiles { f -> f.isFile }.orEmpty().sortedBy { it.name }
        val jvmFiles = files.filter {
            val f = ArchiveFormat.fromPath(it.path)
            f != null && f != ArchiveFormat.RAR && f != ArchiveFormat.TAR_ZST
        }
        assumeTrue(jvmFiles.isNotEmpty())
        for (file in jvmFiles) {
            val pwd = if (file.name.startsWith("enc") || file.name.startsWith("aes") || file.name.startsWith("zipcrypto")) "senha123" else null
            val entries = engine.listEntries(file.absolutePath, pwd)
            assertTrue("${file.name}: sem entradas", entries.isNotEmpty())
            val dest = File(work, "lab-${file.name}")
            engine.extract(file.absolutePath, ExtractOptions(destDir = dest.absolutePath, password = pwd))
            val count = dest.walkTopDown().count { it.isFile }
            assertTrue("${file.name}: nada extraído", count > 0)
            println("OK ${file.name}: ${entries.size} entradas, $count arquivos")
            if (pwd != null && ArchiveFormat.fromPath(file.path) == ArchiveFormat.SEVEN_Z) {
                try {
                    engine.listEntries(file.absolutePath, "errada")
                    fail("${file.name}: senha errada deveria falhar")
                } catch (_: SecurityException) {
                }
            }
        }
    }
}

class XzPresetMemoryTest {
    @Test
    fun presetIsCappedByHeap() {
        val mb = 1024L * 1024L
        // 256 MB de heap: preset 9 (~674 MB) não cabe; cai para um preset que caiba em ~85 MB.
        val p = xzPresetWithinMemory(9, 256 * mb)
        assertTrue("preset $p", p in 1..6)
        assertTrue(org.tukaani.xz.LZMA2Options(p).encoderMemoryUsage <= 256 * 1024 / 3)
        // Heap grande: mantém o pedido.
        assertEquals(9, xzPresetWithinMemory(9, 4096 * mb))
        assertEquals(0, xzPresetWithinMemory(0, 16 * mb))
    }
}
