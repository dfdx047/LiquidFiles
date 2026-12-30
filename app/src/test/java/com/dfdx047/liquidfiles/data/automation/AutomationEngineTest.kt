// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.automation

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AutomationEngineTest {

    private lateinit var root: File
    private lateinit var src: File
    private lateinit var dst: File
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val engine = AutomationEngine(clock = { now })

    @Before
    fun setUp() {
        root = Files.createTempDirectory(File("build").apply { mkdirs() }.toPath(), "automation").toFile().absoluteFile
        src = File(root, "src").apply { mkdirs() }
        dst = File(root, "dst")
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun file(dir: File, name: String, text: String = name, ageHours: Long = 48): File =
        File(dir, name).apply {
            parentFile?.mkdirs()
            writeText(text)
            setLastModified(now - ageHours * hour)
        }

    private fun rule(
        action: RuleAction = RuleAction.MOVE,
        conflict: ConflictPolicy = ConflictPolicy.AUTO_RENAME,
        extensions: List<String> = emptyList(),
        pattern: String = AutomationRule.DEFAULT_PATTERN,
        minAge: Int = 0,
        contains: String = "",
        prefix: String = "",
        sub: Boolean = false,
        dest: File = dst,
    ) = AutomationRule(
        id = "r",
        name = "Regra",
        sourceDir = src.path,
        destDir = dest.path,
        action = action,
        conflict = conflict,
        extensions = extensions,
        renamePattern = pattern,
        minAgeHours = minAge,
        nameContains = contains,
        namePrefix = prefix,
        includeSubfolders = sub,
    )

    // ------------------------------------------------------------ filtros

    @Test
    fun filtersByExtensionNameAndAge() {
        file(src, "foto.JPG")
        file(src, "video.mp4")
        file(src, "IMG_001.png", ageHours = 1)
        file(src, "IMG_002.png", ageHours = 30)
        file(src, ".oculto.jpg")
        val byExt = engine.candidates(rule(extensions = listOf("jpg", ".png"))).map { it.name }
        assertEquals(listOf("foto.JPG", "IMG_001.png", "IMG_002.png"), byExt)

        val aged = engine.candidates(rule(extensions = listOf("png"), minAge = 24)).map { it.name }
        assertEquals(listOf("IMG_002.png"), aged)

        assertEquals(listOf("IMG_001.png", "IMG_002.png"), engine.candidates(rule(prefix = "img_")).map { it.name })
        assertEquals(listOf("video.mp4"), engine.candidates(rule(contains = "DEO")).map { it.name })
    }

    @Test
    fun subfoldersSkipDestinationInsideSource() {
        file(src, "a.txt")
        file(File(src, "sub"), "b.txt")
        val inner = File(src, "organizado")
        file(inner, "ja.txt")
        val flat = engine.candidates(rule(dest = inner)).map { it.name }
        assertEquals(listOf("a.txt"), flat)
        val deep = engine.candidates(rule(sub = true, dest = inner)).map { it.name }
        assertEquals(listOf("a.txt", "b.txt"), deep)
    }

    // ------------------------------------------------------------ nomes

    @Test
    fun patternTokens() {
        val f = file(src, "relatorio.final.pdf")
        f.setLastModified(java.util.Calendar.getInstance().apply { set(2024, 2, 5, 13, 4, 9) }.timeInMillis)
        assertEquals("2024-03-05_relatorio.final.pdf", engine.applyPattern("{date}_{name}", f))
        assertEquals("pre_relatorio.final_suf.pdf", engine.applyPattern("pre_{name}_suf", f))
        assertEquals("relatorio.final-130409.pdf", engine.applyPattern("{name}-{time}", f))
        assertEquals("x.pdf", engine.applyPattern("x.{ext}", f))
        assertEquals(f.name, engine.applyPattern(AutomationRule.DEFAULT_PATTERN, f))
    }

    // ------------------------------------------------------------ conflitos + dry-run

    @Test
    fun dryRunPlansConflictsWithoutTouchingDisk() {
        file(src, "a.txt", "novo")
        file(src, "b.txt")
        file(dst, "a.txt", "antigo")

        val skip = engine.run(rule(conflict = ConflictPolicy.SKIP), dryRun = true, trigger = "test")
        assertEquals(listOf(OpOutcome.SKIPPED, OpOutcome.OK), skip.ops.map { it.outcome })

        val auto = engine.run(rule(conflict = ConflictPolicy.AUTO_RENAME), dryRun = true, trigger = "test")
        assertEquals(File(dst, "a (1).txt").path, auto.ops[0].targetPath)
        assertEquals(OpOutcome.RENAMED, auto.ops[0].outcome)

        val over = engine.run(rule(conflict = ConflictPolicy.OVERWRITE), dryRun = true, trigger = "test")
        assertEquals(OpOutcome.OVERWRITTEN, over.ops[0].outcome)

        // Nada mudou no disco.
        assertTrue(File(src, "a.txt").exists())
        assertTrue(File(src, "b.txt").exists())
        assertEquals("antigo", File(dst, "a.txt").readText())
        assertFalse(File(dst, "b.txt").exists())
    }

    @Test
    fun autoRenameReservesNamesWithinSameRun() {
        // Dois arquivos que viram o MESMO nome pelo padrão não podem colidir.
        file(src, "x.txt")
        file(src, "y.txt")
        val r = engine.run(rule(pattern = "mesmo"), dryRun = true, trigger = "test")
        assertEquals(listOf("mesmo.txt", "mesmo (1).txt"), r.ops.map { File(it.targetPath).name })
    }

    // ------------------------------------------------------------ execução

    @Test
    fun moveExecutesAndAppliesPolicies() {
        file(src, "a.txt", "novo")
        file(src, "b.txt", "b")
        file(dst, "a.txt", "antigo")
        val r = engine.run(rule(conflict = ConflictPolicy.OVERWRITE), dryRun = false, trigger = "test")
        assertEquals(2, r.done)
        assertEquals("novo", File(dst, "a.txt").readText())
        assertEquals("b", File(dst, "b.txt").readText())
        assertFalse(File(src, "a.txt").exists())
    }

    @Test
    fun copySkipIsIdempotent() {
        file(src, "a.jpg", "1")
        val r1 = engine.run(rule(action = RuleAction.COPY, conflict = ConflictPolicy.SKIP), dryRun = false, trigger = "t")
        assertEquals(1, r1.done)
        val r2 = engine.run(rule(action = RuleAction.COPY, conflict = ConflictPolicy.SKIP), dryRun = false, trigger = "t")
        assertEquals(0, r2.done)
        assertEquals(1, r2.skipped)
        assertTrue(File(src, "a.jpg").exists())
        assertEquals(File(src, "a.jpg").lastModified(), File(dst, "a.jpg").lastModified())
        assertFalse("sem temporários", dst.listFiles()!!.any { it.name.endsWith(".lfpart") })
    }

    @Test
    fun renameInPlace() {
        val f = file(src, "doc.txt")
        f.setLastModified(java.util.Calendar.getInstance().apply { set(2023, 0, 2) }.timeInMillis)
        val r = engine.run(rule(action = RuleAction.RENAME, pattern = "{date}_{name}"), dryRun = false, trigger = "t")
        assertEquals(1, r.done)
        assertTrue(File(src, "2023-01-02_doc.txt").exists())
        assertFalse(f.exists())
    }

    @Test
    fun trashUsesInjectedTrasher() {
        file(src, "app.apk")
        file(src, "keep.txt")
        val trashed = mutableListOf<String>()
        val e = AutomationEngine(clock = { now }, trasher = { f -> trashed += f.name; f.delete() })
        val r = e.run(rule(action = RuleAction.TRASH, extensions = listOf("apk")), dryRun = false, trigger = "t")
        assertEquals(listOf("app.apk"), trashed)
        assertEquals(1, r.done)
        assertTrue(File(src, "keep.txt").exists())
    }

    @Test
    fun validationRejectsBadRules() {
        assertNotNull(engine.validate(rule().copy(sourceDir = File(root, "nao-existe").path)))
        assertNotNull(engine.validate(rule().copy(destDir = "")))
        assertNotNull(engine.validate(rule(dest = src)))
        assertNull("mesma pasta permitida com subpastas para achatar", engine.validate(rule(dest = src, sub = true)))
        assertNotNull(engine.validate(rule(action = RuleAction.RENAME)))
        assertNull(engine.validate(rule(action = RuleAction.RENAME, pattern = "{date}_{name}")))
        val bad = engine.run(rule().copy(destDir = ""), dryRun = false, trigger = "t")
        assertNotNull(bad.error)
        assertTrue(bad.ops.isEmpty())
    }

    @Test
    fun subfoldersTraverseDeepTreeWhenDestIsParentOrSameDir() {
        file(src, "root.txt")
        file(File(src, "sub1"), "one.txt")
        file(File(src, "sub1/sub2/sub3"), "deep.txt")

        // Destino é pasta PAI da origem (bug anterior pulava TODAS as subpastas!)
        val parentDest = root
        val parentRule = rule(sub = true, dest = parentDest, action = RuleAction.COPY)
        val found = engine.candidates(parentRule).map { it.name }
        assertEquals(listOf("root.txt", "one.txt", "deep.txt"), found)

        // Dry-run e execução devem gerar exatamente o mesmo plano
        val sim = engine.run(parentRule, dryRun = true, trigger = "dry_run")
        val exec = engine.run(parentRule, dryRun = false, trigger = "manual")
        assertEquals(sim.ops.map { it.targetPath to it.outcome }, exec.ops.map { it.targetPath to it.outcome })
        assertEquals(3, exec.done)
        assertTrue(File(parentDest, "deep.txt").isFile)
    }

    @Test
    fun subfoldersFlattenIntoSourceDirAndSkipRootFiles() {
        file(src, "ja_na_raiz.txt")
        file(File(src, "sub/deeper"), "filho.txt")

        val flatten = rule(sub = true, dest = src, action = RuleAction.MOVE)
        val sim = engine.run(flatten, dryRun = true, trigger = "dry_run")
        assertEquals(listOf(OpOutcome.SKIPPED, OpOutcome.OK), sim.ops.map { it.outcome })

        val exec = engine.run(flatten, dryRun = false, trigger = "manual")
        assertEquals(1, exec.done)
        assertEquals(1, exec.skipped)
        assertTrue(File(src, "filho.txt").isFile)
        assertFalse(File(src, "sub/deeper/filho.txt").exists())
    }

    @Test
    fun subfoldersProtectAgainstSymlinkLoops() {
        val sub = File(src, "sub").apply { mkdirs() }
        file(sub, "ok.txt")
        val loopLink = File(sub, "loop_to_root").toPath()
        runCatching { Files.createSymbolicLink(loopLink, src.toPath()) }

        val found = engine.candidates(rule(sub = true)).map { it.name }
        assertEquals(listOf("ok.txt"), found)
    }

    @Test
    fun subfoldersTrashAndRenameIgnoreStaleDestDir() {
        val sub = File(src, "sub").apply { mkdirs() }
        file(sub, "old.apk")
        // Simula destDir residual apontando para a pasta pai ou origem
        val trashRule = rule(action = RuleAction.TRASH, sub = true, dest = root, extensions = listOf("apk"))
        assertEquals(listOf("old.apk"), engine.candidates(trashRule).map { it.name })
    }

    @Test
    fun appOpenTriggerFiresOnEveryReopenWithout15MinBlock() {
        var fakeNow = 1_000_000L
        val guard = AppOpenTriggerGuard(debounceMs = 4_000L, clock = { fakeNow })

        // Primeira abertura dispara
        assertTrue(guard.tryAcquire())
        // Recomposição/rotação na mesma sessão ativa NÃO dispara novamente
        assertFalse(guard.tryAcquire())
        fakeNow += 10_000L
        assertFalse("mesma sessão ativa não deve re-disparar", guard.tryAcquire())

        // Usuário sai do app (ON_STOP real) e reabre imediatamente (apenas 500 ms depois!)
        guard.onBackgrounded()
        fakeNow += 500L
        assertTrue("reabrir o app deve disparar imediatamente sem bloqueio de 15 min", guard.tryAcquire())
    }
}
