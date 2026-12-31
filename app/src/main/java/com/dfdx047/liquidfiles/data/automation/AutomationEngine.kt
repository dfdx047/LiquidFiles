// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.automation

import com.dfdx047.liquidfiles.data.FileNames
import com.dfdx047.liquidfiles.data.trash.TrashManager
import com.dfdx047.liquidfiles.ui.i18n.tr
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Motor das regras de automação — puro JVM (`java.io.File`), sem Android, para
 * ser testável em unidade. Fluxo: [candidates] → filtros ([matches]) → plano
 * com a política de conflito ([plan]) → execução opcional ([run]).
 *
 * A simulação (dry-run) usa exatamente o mesmo plano da execução real, então o
 * que aparece na prévia é o que acontece (inclusive os "(1)" do auto-renomear).
 */
class AutomationEngine(
    private val clock: () -> Long = System::currentTimeMillis,
    /** Envia um arquivo para a Lixeira do app (injeção: o runner usa o TrashManager). */
    private val trasher: ((File) -> Boolean)? = null,
) {

    companion object {
        /** Teto de arquivos por execução (protege contra origem gigante/errada). */
        const val MAX_FILES_PER_RUN = 5_000
        /** Profundidade máxima de recursão (protege contra árvores patológicas). */
        const val MAX_DEPTH = 64
        private const val HOUR_MS = 3_600_000L
        private const val CHANNEL_CHUNK = 8L * 1024 * 1024

        internal fun canonicalOrNormalized(file: File): String =
            runCatching { file.canonicalPath }
                .getOrElse { file.absoluteFile.normalize().path }
                .trimEnd('/')
                .ifEmpty { "/" }

        internal fun isSafUri(path: String): Boolean = path.startsWith("content://")
    }

    // ------------------------------------------------------------ validação

    /** Mensagem de erro quando a regra não pode rodar; `null` se está ok. */
    fun validate(rule: AutomationRule): String? {
        if (rule.sourceDir.isBlank()) {
            return tr(
                "Escolha a pasta de origem",
                "Choose the source folder",
                "Elige la carpeta de origen",
            )
        }
        val isSafSource = isSafUri(rule.sourceDir)
        val src = File(rule.sourceDir)
        if (!isSafSource && !src.isDirectory) {
            return tr(
                "Pasta de origem não encontrada: ${rule.sourceDir}",
                "Source folder not found: ${rule.sourceDir}",
                "Carpeta de origen no encontrada: ${rule.sourceDir}",
            )
        }
        when (rule.action) {
            RuleAction.MOVE, RuleAction.COPY -> {
                if (rule.destDir.isBlank()) {
                    return tr("Escolha a pasta de destino", "Choose the destination folder", "Elige la carpeta de destino")
                }
                if (!isSafSource && !isSafUri(rule.destDir)) {
                    val sameDir = canonicalOrNormalized(File(rule.destDir)) == canonicalOrNormalized(src)
                    // Origem == destino só é bloqueado sem subpastas e sem padrão de renomeio:
                    // com subpastas ativas permite achatar arquivos das subpastas na pasta raiz.
                    if (sameDir && !rule.includeSubfolders && rule.renamePattern == AutomationRule.DEFAULT_PATTERN) {
                        return tr(
                            "Origem e destino são a mesma pasta",
                            "Source and destination are the same folder",
                            "Origen y destino son la misma carpeta",
                        )
                    }
                }
            }
            RuleAction.RENAME -> if (rule.renamePattern.isBlank() || rule.renamePattern.trim() == AutomationRule.DEFAULT_PATTERN) {
                return tr(
                    "Defina um padrão de nome (ex.: {date}_{name})",
                    "Set a name pattern (e.g. {date}_{name})",
                    "Define un patrón de nombre (p. ej. {date}_{name})",
                )
            }
            RuleAction.TRASH -> Unit
        }
        return null
    }

    // ------------------------------------------------------------ filtros

    /** `true` quando [file] passa em todos os filtros de [rule]. */
    fun matches(rule: AutomationRule, file: File, now: Long = clock()): Boolean {
        if (!file.isFile) return false
        return matchesMeta(rule, file.name, file.lastModified(), now)
    }

    /** Filtro puro por nome e data de modificação (reutilizado por Local, SAF e Root). */
    fun matchesMeta(rule: AutomationRule, name: String, lastModified: Long, now: Long = clock()): Boolean {
        if (rule.extensions.isNotEmpty()) {
            val lower = name.lowercase(Locale.ROOT)
            val ok = rule.extensions.any { ext ->
                val e = ext.trim().trimStart('.').lowercase(Locale.ROOT)
                e.isNotEmpty() && lower.endsWith(".$e")
            }
            if (!ok) return false
        }
        if (rule.nameContains.isNotBlank() && !name.contains(rule.nameContains.trim(), ignoreCase = true)) return false
        if (rule.namePrefix.isNotBlank() && !name.startsWith(rule.namePrefix.trim(), ignoreCase = true)) return false
        if (rule.minAgeHours > 0) {
            val age = now - lastModified
            if (age < rule.minAgeHours * HOUR_MS) return false
        }
        return true
    }

    /**
     * Arquivos da origem que passam nos filtros (ordem estável por caminho).
     *
     * Com `includeSubfolders = true`:
     *  - faz travessia recursiva real até [MAX_DEPTH];
     *  - protege contra loops de symlink (ignora symlinks de diretório e rastreia caminhos canônicos visitados);
     *  - ignora a própria pasta de destino APENAS quando o destino está estritamente
     *    dentro da origem (e somente em ações MOVE/COPY) — nunca pula subpastas
     *    quando o destino é pasta pai/externa ou igual à origem.
     */
    fun candidates(rule: AutomationRule, now: Long = clock()): List<File> {
        val root = File(rule.sourceDir).absoluteFile
        if (!root.isDirectory) return emptyList()
        val rootCanonical = canonicalOrNormalized(root)
        val usesDest = rule.action == RuleAction.MOVE || rule.action == RuleAction.COPY
        val destCanonical = if (usesDest && rule.destDir.isNotBlank() && !isSafUri(rule.destDir)) {
            canonicalOrNormalized(File(rule.destDir))
        } else {
            null
        }
        // Só pula uma subpasta por ser o destino quando o destino está ESTRITAMENTE dentro da origem.
        val destInsideRoot = destCanonical != null && (
            if (rootCanonical == "/") destCanonical != "/" else destCanonical.startsWith("$rootCanonical/")
            )
        val visitedDirs = HashSet<String>().apply { add(rootCanonical) }
        val out = ArrayList<File>()

        fun visit(dir: File, depth: Int) {
            if (depth > MAX_DEPTH || out.size >= MAX_FILES_PER_RUN) return
            val children = dir.listFiles() ?: return
            for (child in children.sortedBy { it.name.lowercase(Locale.ROOT) }) {
                if (out.size >= MAX_FILES_PER_RUN) return
                if (child.name.startsWith(".")) continue
                val isSymlink = runCatching { Files.isSymbolicLink(child.toPath()) }.getOrDefault(false)
                if (child.isDirectory) {
                    if (!rule.includeSubfolders) continue
                    if (isSymlink) continue // proteção contra loops de symlink
                    if (child.name == TrashManager.TRASH_DIR_NAME) continue
                    val childCanonical = canonicalOrNormalized(child)
                    if (destInsideRoot &&
                        (childCanonical == destCanonical || childCanonical.startsWith("$destCanonical/"))
                    ) {
                        continue
                    }
                    if (!visitedDirs.add(childCanonical)) continue
                    visit(child, depth + 1)
                } else if (!isSymlink && matches(rule, child, now)) {
                    out += child
                }
            }
        }
        visit(root, 0)
        return out
    }

    // ------------------------------------------------------------ nomes

    /** Aplica o padrão de nome a [file] (mantém a extensão quando o padrão não usa `{ext}`). */
    fun applyPattern(pattern: String, file: File): String =
        applyPatternToMeta(pattern, file.name, file.lastModified())

    /** Aplica o padrão de nome a metadados (reutilizado por Local, SAF e Root). */
    fun applyPatternToMeta(pattern: String, fileName: String, lastModified: Long): String {
        val (base, ext) = FileNames.splitExtension(fileName)
        if (pattern.isBlank() || pattern.trim() == AutomationRule.DEFAULT_PATTERN) return fileName
        val modified = Date(lastModified.takeIf { it > 0L } ?: clock())
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(modified)
        val time = SimpleDateFormat("HHmmss", Locale.US).format(modified)
        var out = pattern.trim()
            .replace("{name}", base)
            .replace("{date}", date)
            .replace("{time}", time)
        out = if (out.contains("{ext}")) out.replace("{ext}", ext.removePrefix(".")) else out + ext
        return out.replace('/', '_').trim()
    }

    // ------------------------------------------------------------ plano

    /**
     * Plano completo (o mesmo usado pela simulação e pela execução). Reserva
     * os nomes já planejados nesta execução para que dois arquivos não
     * disputem o mesmo destino.
     */
    fun plan(rule: AutomationRule, now: Long = clock()): List<PlannedOp> {
        val reserved = HashSet<String>()
        val released = HashSet<String>()
        return candidates(rule, now).map { file -> planOne(rule, file, reserved, released) }
    }

    private fun planOne(
        rule: AutomationRule,
        file: File,
        reserved: MutableSet<String>,
        released: MutableSet<String>,
    ): PlannedOp {
        if (rule.action == RuleAction.TRASH) return PlannedOp(file.path, "", OpOutcome.OK)
        val targetDir = when (rule.action) {
            RuleAction.RENAME -> file.parentFile ?: return failed(file, "sem pasta")
            else -> File(rule.destDir).absoluteFile
        }
        val newName = applyPattern(rule.renamePattern, file)
        FileNames.validate(newName)?.let { return failed(file, FileNames.message(it)) }
        val target = File(targetDir, newName)
        val srcCanonical = canonicalOrNormalized(file)
        val targetCanonical = canonicalOrNormalized(target)
        if (targetCanonical == srcCanonical) {
            return PlannedOp(file.path, target.path, OpOutcome.SKIPPED, tr("Nada a fazer", "Nothing to do", "Nada que hacer"))
        }
        fun taken(name: String): Boolean {
            val candidateFile = File(targetDir, name)
            val p = canonicalOrNormalized(candidateFile)
            return p in reserved || (candidateFile.exists() && p !in released)
        }
        val op = if (taken(newName)) {
            when (rule.conflict) {
                ConflictPolicy.SKIP -> PlannedOp(
                    file.path, target.path, OpOutcome.SKIPPED,
                    tr("Já existe no destino", "Already exists at destination", "Ya existe en el destino"),
                )
                ConflictPolicy.AUTO_RENAME -> {
                    val free = FileNames.uniqueName(newName, false) { taken(it) }
                    PlannedOp(file.path, File(targetDir, free).path, OpOutcome.RENAMED)
                }
                ConflictPolicy.OVERWRITE -> if (File(targetDir, newName).isDirectory) {
                    failed(file, tr("Destino é uma pasta", "Destination is a folder", "El destino es una carpeta"))
                } else {
                    PlannedOp(file.path, target.path, OpOutcome.OVERWRITTEN)
                }
            }
        } else {
            PlannedOp(file.path, target.path, OpOutcome.OK)
        }
        if (op.outcome != OpOutcome.SKIPPED && op.outcome != OpOutcome.FAILED) {
            reserved += canonicalOrNormalized(File(op.targetPath))
            // MOVE/RENAME liberam o nome de origem para os próximos da fila.
            if (rule.action != RuleAction.COPY) released += srcCanonical
        }
        return op
    }

    private fun failed(file: File, why: String) = PlannedOp(file.path, "", OpOutcome.FAILED, why)

    // ------------------------------------------------------------ execução

    /** Simula ([dryRun]) ou executa [rule]. Nunca lança: erros viram `FAILED`/[RuleRunResult.error]. */
    fun run(rule: AutomationRule, dryRun: Boolean, trigger: String): RuleRunResult {
        val now = clock()
        validate(rule)?.let { msg ->
            return RuleRunResult(rule.id, rule.name, now, dryRun, trigger, emptyList(), error = msg)
        }
        val planned = runCatching { plan(rule, now) }.getOrElse { e ->
            return RuleRunResult(rule.id, rule.name, now, dryRun, trigger, emptyList(), error = e.message ?: e.toString())
        }
        if (dryRun) return RuleRunResult(rule.id, rule.name, now, true, trigger, planned)
        val executed = planned.map { op ->
            if (op.outcome == OpOutcome.SKIPPED || op.outcome == OpOutcome.FAILED) op
            else runCatching { execute(rule, op) }.getOrElse { e -> op.copy(outcome = OpOutcome.FAILED, detail = e.message ?: e.toString()) }
        }
        return RuleRunResult(rule.id, rule.name, now, false, trigger, executed)
    }

    private fun execute(rule: AutomationRule, op: PlannedOp): PlannedOp {
        val src = File(op.sourcePath)
        if (!src.isFile) return op.copy(outcome = OpOutcome.FAILED, detail = tr("Origem sumiu", "Source vanished", "El origen desapareció"))
        if (rule.action == RuleAction.TRASH) {
            val ok = trasher?.invoke(src) ?: false
            return if (ok) op else op.copy(outcome = OpOutcome.FAILED, detail = tr("Falha ao enviar à Lixeira", "Failed to move to Trash", "Error al enviar a la Papelera"))
        }
        val target = File(op.targetPath)
        target.parentFile?.let { if (!it.isDirectory && !it.mkdirs()) error(tr("Não foi possível criar ${it.path}", "Could not create ${it.path}", "No se pudo crear ${it.path}")) }
        if (op.outcome == OpOutcome.OVERWRITTEN && target.isFile && !target.delete()) {
            error(tr("Não foi possível sobrescrever ${target.name}", "Could not overwrite ${target.name}", "No se pudo sobrescribir ${target.name}"))
        }
        when (rule.action) {
            RuleAction.MOVE, RuleAction.RENAME -> {
                // rename(2): atômico no mesmo volume; entre volumes cai na cópia.
                if (!src.renameTo(target)) {
                    copyFile(src, target)
                    if (!src.delete()) {
                        target.delete()
                        error(tr("Origem não pôde ser removida", "Source could not be removed", "No se pudo eliminar el origen"))
                    }
                }
            }
            RuleAction.COPY -> copyFile(src, target)
            RuleAction.TRASH -> Unit
        }
        return op
    }

    private fun copyFile(src: File, dst: File) {
        val tmp = File(dst.parentFile, ".${dst.name}.lfpart")
        try {
            FileInputStream(src).channel.use { input ->
                FileOutputStream(tmp).channel.use { output ->
                    val size = input.size()
                    var pos = 0L
                    while (pos < size) {
                        val n = input.transferTo(pos, minOf(CHANNEL_CHUNK, size - pos), output)
                        if (n <= 0L) break
                        pos += n
                    }
                    if (pos < size) error("cópia incompleta (${pos}/${size})")
                }
            }
            if (!tmp.renameTo(dst)) error(tr("Falha ao finalizar ${dst.name}", "Failed to finalize ${dst.name}", "Error al finalizar ${dst.name}"))
            src.lastModified().takeIf { it > 0L }?.let { dst.setLastModified(it) }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }
}
