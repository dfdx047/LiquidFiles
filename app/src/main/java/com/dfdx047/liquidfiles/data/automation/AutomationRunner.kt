// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.automation

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.dfdx047.liquidfiles.data.FileNames
import com.dfdx047.liquidfiles.data.StoragePermission
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.LocalFileBackend
import com.dfdx047.liquidfiles.data.backend.root.RootFileBackend
import com.dfdx047.liquidfiles.data.backend.root.RootShell
import com.dfdx047.liquidfiles.data.trash.TrashManager
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Proteção em memória para o gatilho "Ao abrir o app":
 *  - impede disparos duplicados por recomposição/rotação dentro da MESMA sessão ativa;
 *  - SEM bloqueio de 15 minutos em disco: ao sair do app (`onBackgrounded`) e
 *    abri-lo novamente, o gatilho SEMPRE dispara na nova abertura.
 */
class AppOpenTriggerGuard(
    private val debounceMs: Long = 4_000L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private var triggeredInCurrentSession: Boolean = false
    private var lastTriggerAtMs: Long = 0L

    /** Tenta reivindicar execução nesta abertura de sessão. */
    fun tryAcquire(nowMs: Long = clock()): Boolean = synchronized(lock) {
        if (triggeredInCurrentSession) return false
        if (lastTriggerAtMs > 0L && nowMs - lastTriggerAtMs < debounceMs) return false
        triggeredInCurrentSession = true
        lastTriggerAtMs = nowMs
        true
    }

    /** Chamado quando o app vai para segundo plano (`ON_STOP` real, sem mudança de configuração). */
    fun onBackgrounded() = synchronized(lock) {
        triggeredInCurrentSession = false
        lastTriggerAtMs = 0L
    }

    /** Libera a marcação da sessão caso não houvesse regras ativas para rodar. */
    fun releaseIfUnused() = synchronized(lock) {
        triggeredInCurrentSession = false
    }
}

/**
 * Ponte Android do motor de automação: executa regras em `Dispatchers.IO`
 * (uma execução por vez — [mutex]), suporta Local `File`, SAF (`DocumentFile`)
 * e fallback Root para pastas restritas, envia à Lixeira pelo [TrashManager],
 * avisa o MediaScanner (Galeria) e grava o histórico.
 */
object AutomationRunner {

    /** Origem do disparo (gravada no histórico). */
    object Trigger {
        const val MANUAL = "manual"
        const val DRY_RUN = "dry_run"
        const val APP_OPEN = "app_open"
        const val PERIODIC = "periodic"
    }

    private val appOpenGuard = AppOpenTriggerGuard(debounceMs = 4_000L)
    private val mutex = Mutex()

    private fun hasLocalFileAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            StoragePermission.hasAccess(context)
        }

    private fun engine(): AutomationEngine = AutomationEngine(
        trasher = { file ->
            runBlocking {
                val entry = BackendEntry(
                    name = file.name,
                    path = file.path,
                    isDirectory = false,
                    size = file.length(),
                    lastModified = file.lastModified(),
                )
                TrashManager.moveToTrash(LocalFileBackend(), listOf(entry)) == 1
            }
        },
    )

    /**
     * Executa (ou simula) [rules]. Devolve os resultados completos (para a
     * prévia do dry-run); o histórico guarda só o resumo.
     */
    suspend fun run(
        context: Context,
        rules: List<AutomationRule>,
        dryRun: Boolean,
        trigger: String,
    ): List<RuleRunResult> = withContext(Dispatchers.IO) {
        if (rules.isEmpty()) return@withContext emptyList()
        mutex.withLock {
            val now = System.currentTimeMillis()
            val e = engine()
            val results = rules.map { rule ->
                when {
                    AutomationEngine.isSafUri(rule.sourceDir) ->
                        runSafRule(context, e, rule, dryRun, trigger, now)
                    !hasLocalFileAccess(context) -> {
                        val msg = tr(
                            "Sem permissão de acesso a todos os arquivos",
                            "Missing all-files access permission",
                            "Falta el permiso de acceso a todos los archivos",
                        )
                        RuleRunResult(rule.id, rule.name, now, dryRun, trigger, emptyList(), msg)
                    }
                    needsRootFallback(rule) ->
                        runRootRule(e, rule, dryRun, trigger, now)
                    else -> e.run(rule, dryRun, trigger)
                }
            }
            if (!dryRun) {
                scanMedia(context, rules, results)
                AutomationStore(context).appendHistory(results.map { it.toRecord() })
            }
            results
        }
    }

    /** Sinaliza que o app foi para segundo plano (permite disparo imediato na próxima abertura). */
    fun onAppBackgrounded() {
        appOpenGuard.onBackgrounded()
    }

    /**
     * "Ao abrir o app": regras habilitadas com esse gatilho, sem bloqueio de 15 min.
     * Protegido apenas contra recomposições/rotações na mesma sessão ativa.
     * Devolve `true` se algum arquivo foi alterado (para recarregar a lista).
     */
    suspend fun runOnAppOpen(context: Context): Boolean {
        if (!appOpenGuard.tryAcquire()) return false
        val store = AutomationStore(context)
        val rules = store.currentRules().filter { it.enabled && RuleTrigger.ON_APP_OPEN in it.triggers }
        if (rules.isEmpty()) {
            appOpenGuard.releaseIfUnused()
            return false
        }
        // Pequeno respiro para a primeira tela desenhar sem atrasar a resposta.
        delay(1_000L)
        return run(context, rules, dryRun = false, trigger = Trigger.APP_OPEN).any { it.done > 0 }
    }

    /** Periódico: regras habilitadas cujo intervalo é [periodHours]. */
    suspend fun runPeriodic(context: Context, periodHours: Int): List<RuleRunResult> {
        val rules = AutomationStore(context).currentRules().filter {
            it.enabled && RuleTrigger.PERIODIC in it.triggers && it.periodHours == periodHours
        }
        return run(context, rules, dryRun = false, trigger = Trigger.PERIODIC)
    }

    // ------------------------------------------------------------ SAF (DocumentFile)

    /**
     * Varredura recursiva e execução para pastas de origem em SAF (`content://...`),
     * usando exatamente o mesmo plano em Dry-Run e execução real.
     */
    private fun runSafRule(
        context: Context,
        engine: AutomationEngine,
        rule: AutomationRule,
        dryRun: Boolean,
        trigger: String,
        now: Long,
    ): RuleRunResult {
        val rootUri = runCatching { rule.sourceDir.toUri() }.getOrNull()
        val rootDoc = rootUri?.let { DocumentFile.fromTreeUri(context, it) }
        if (rootDoc == null || !rootDoc.isDirectory) {
            return RuleRunResult(
                rule.id, rule.name, now, dryRun, trigger, emptyList(),
                error = tr(
                    "Pasta SAF inacessível: ${rule.sourceDir}",
                    "Inaccessible SAF folder: ${rule.sourceDir}",
                    "Carpeta SAF inaccesible: ${rule.sourceDir}",
                ),
            )
        }
        val usesDest = rule.action == RuleAction.MOVE || rule.action == RuleAction.COPY
        if (usesDest && rule.destDir.isBlank()) {
            return RuleRunResult(
                rule.id, rule.name, now, dryRun, trigger, emptyList(),
                error = tr("Escolha a pasta de destino", "Choose the destination folder", "Elige la carpeta de destino"),
            )
        }

        val destUriStr = if (usesDest && AutomationEngine.isSafUri(rule.destDir)) rule.destDir else null
        val visitedUris = HashSet<String>().apply { add(rootDoc.uri.toString()) }
        val candidates = ArrayList<DocumentFile>()

        fun visitDoc(dir: DocumentFile, depth: Int) {
            if (depth > AutomationEngine.MAX_DEPTH || candidates.size >= AutomationEngine.MAX_FILES_PER_RUN) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (child in children.sortedBy { (it.name ?: "").lowercase(Locale.ROOT) }) {
                if (candidates.size >= AutomationEngine.MAX_FILES_PER_RUN) return
                val childName = child.name ?: continue
                if (childName.startsWith(".")) continue
                if (child.isDirectory) {
                    if (!rule.includeSubfolders) continue
                    if (childName == TrashManager.TRASH_DIR_NAME) continue
                    val uriKey = child.uri.toString()
                    if (destUriStr != null && uriKey == destUriStr) continue
                    if (!visitedUris.add(uriKey)) continue
                    visitDoc(child, depth + 1)
                } else if (child.isFile && engine.matchesMeta(rule, childName, child.lastModified(), now)) {
                    candidates += child
                }
            }
        }
        visitDoc(rootDoc, 0)

        val reserved = HashSet<String>()
        val targetDir = if (usesDest && !AutomationEngine.isSafUri(rule.destDir)) {
            File(rule.destDir).absoluteFile
        } else {
            null
        }
        val plannedPairs = candidates.map { doc ->
            val name = doc.name ?: "file"
            val srcLabel = doc.uri.toString()
            if (rule.action == RuleAction.TRASH) {
                doc to PlannedOp(srcLabel, "", OpOutcome.OK)
            } else if (rule.action == RuleAction.RENAME) {
                val newName = engine.applyPatternToMeta(rule.renamePattern, name, doc.lastModified())
                val invalid = FileNames.validate(newName)
                val op = when {
                    invalid != null -> PlannedOp(srcLabel, "", OpOutcome.FAILED, FileNames.message(invalid))
                    newName == name -> PlannedOp(srcLabel, newName, OpOutcome.SKIPPED, tr("Nada a fazer", "Nothing to do", "Nada que hacer"))
                    else -> PlannedOp(srcLabel, newName, OpOutcome.OK)
                }
                doc to op
            } else if (targetDir != null) {
                val newName = engine.applyPatternToMeta(rule.renamePattern, name, doc.lastModified())
                val invalid = FileNames.validate(newName)
                if (invalid != null) {
                    doc to PlannedOp(srcLabel, "", OpOutcome.FAILED, FileNames.message(invalid))
                } else {
                    fun taken(n: String): Boolean {
                        val f = File(targetDir, n)
                        val k = AutomationEngine.canonicalOrNormalized(f)
                        return k in reserved || f.exists()
                    }
                    val target = File(targetDir, newName)
                    val op = if (taken(newName)) {
                        when (rule.conflict) {
                            ConflictPolicy.SKIP -> PlannedOp(
                                srcLabel, target.path, OpOutcome.SKIPPED,
                                tr("Já existe no destino", "Already exists at destination", "Ya existe en el destino"),
                            )
                            ConflictPolicy.AUTO_RENAME -> {
                                val free = FileNames.uniqueName(newName, false) { taken(it) }
                                PlannedOp(srcLabel, File(targetDir, free).path, OpOutcome.RENAMED)
                            }
                            ConflictPolicy.OVERWRITE -> PlannedOp(srcLabel, target.path, OpOutcome.OVERWRITTEN)
                        }
                    } else {
                        PlannedOp(srcLabel, target.path, OpOutcome.OK)
                    }
                    if (op.outcome != OpOutcome.SKIPPED && op.outcome != OpOutcome.FAILED) {
                        reserved += AutomationEngine.canonicalOrNormalized(File(op.targetPath))
                    }
                    doc to op
                }
            } else {
                doc to PlannedOp(srcLabel, "", OpOutcome.FAILED, tr("Destino SAF não suportado", "SAF destination not supported", "Destino SAF no compatible"))
            }
        }

        if (dryRun) {
            return RuleRunResult(rule.id, rule.name, now, true, trigger, plannedPairs.map { it.second })
        }

        val resolver = context.contentResolver
        val executed = plannedPairs.map { (doc, op) ->
            if (op.outcome == OpOutcome.SKIPPED || op.outcome == OpOutcome.FAILED) return@map op
            runCatching {
                when (rule.action) {
                    RuleAction.TRASH -> {
                        if (doc.delete()) op
                        else op.copy(outcome = OpOutcome.FAILED, detail = tr("Falha ao remover", "Failed to remove", "Error al eliminar"))
                    }
                    RuleAction.RENAME -> {
                        if (doc.renameTo(op.targetPath)) op
                        else op.copy(outcome = OpOutcome.FAILED, detail = tr("Falha ao renomear", "Failed to rename", "Error al renombrar"))
                    }
                    RuleAction.COPY, RuleAction.MOVE -> {
                        val dst = File(op.targetPath)
                        dst.parentFile?.mkdirs()
                        if (op.outcome == OpOutcome.OVERWRITTEN && dst.isFile) dst.delete()
                        val input = resolver.openInputStream(doc.uri) ?: error("Failed to open SAF stream")
                        input.use { i -> dst.outputStream().use { o -> i.copyTo(o, 256 * 1024) } }
                        if (rule.action == RuleAction.MOVE) doc.delete()
                        op
                    }
                }
            }.getOrElse { err ->
                op.copy(outcome = OpOutcome.FAILED, detail = err.message ?: err.toString())
            }
        }
        return RuleRunResult(rule.id, rule.name, now, false, trigger, executed)
    }

    // ------------------------------------------------------------ Root fallback

    private fun needsRootFallback(rule: AutomationRule): Boolean {
        val dir = File(rule.sourceDir)
        if (dir.isDirectory && dir.listFiles() != null) return false
        return RootShell.isRootActive() || RootShell.ensureShell()
    }

    /**
     * Travessia recursiva via [RootFileBackend] para pastas restritas (ex.:
     * `Android/data` no Android 11–16 quando o aparelho tem root), com o mesmo
     * plano para Dry-Run e execução.
     */
    private suspend fun runRootRule(
        engine: AutomationEngine,
        rule: AutomationRule,
        dryRun: Boolean,
        trigger: String,
        now: Long,
    ): RuleRunResult {
        val rootBackend = RootFileBackend()
        try {
            val rootPath = rule.sourceDir.trimEnd('/').ifEmpty { "/" }
            val rootStat = rootBackend.stat(rootPath)
            if (rootStat == null || !rootStat.isDirectory) {
                return RuleRunResult(
                    rule.id, rule.name, now, dryRun, trigger, emptyList(),
                    error = tr(
                        "Pasta de origem não encontrada: ${rule.sourceDir}",
                        "Source folder not found: ${rule.sourceDir}",
                        "Carpeta de origen no encontrada: ${rule.sourceDir}",
                    ),
                )
            }
            val usesDest = rule.action == RuleAction.MOVE || rule.action == RuleAction.COPY
            val destNorm = if (usesDest && rule.destDir.isNotBlank()) rule.destDir.trimEnd('/').ifEmpty { "/" } else null
            val destInsideRoot = destNorm != null && destNorm.startsWith("$rootPath/")
            val visited = HashSet<String>().apply { add(rootPath) }
            val candidates = ArrayList<BackendEntry>()

            suspend fun visitRoot(dirPath: String, depth: Int) {
                if (depth > AutomationEngine.MAX_DEPTH || candidates.size >= AutomationEngine.MAX_FILES_PER_RUN) return
                val children = rootBackend.list(dirPath).sortedBy { it.name.lowercase(Locale.ROOT) }
                for (child in children) {
                    if (candidates.size >= AutomationEngine.MAX_FILES_PER_RUN) return
                    if (child.name.startsWith(".")) continue
                    if (child.isSymlink) continue
                    val normChild = child.path.trimEnd('/')
                    if (child.isDirectory) {
                        if (!rule.includeSubfolders) continue
                        if (child.name == TrashManager.TRASH_DIR_NAME) continue
                        if (destInsideRoot && (normChild == destNorm || normChild.startsWith("$destNorm/"))) continue
                        if (!visited.add(normChild)) continue
                        visitRoot(normChild, depth + 1)
                    } else if (engine.matchesMeta(rule, child.name, child.lastModified, now)) {
                        candidates += child
                    }
                }
            }
            visitRoot(rootPath, 0)

            val reserved = HashSet<String>()
            val released = HashSet<String>()
            val planned = candidates.map { entry ->
                if (rule.action == RuleAction.TRASH) {
                    PlannedOp(entry.path, "", OpOutcome.OK)
                } else {
                    val targetDir = when (rule.action) {
                        RuleAction.RENAME -> entry.path.substringBeforeLast('/', "/")
                        else -> destNorm ?: ""
                    }
                    val newName = engine.applyPatternToMeta(rule.renamePattern, entry.name, entry.lastModified)
                    val invalid = FileNames.validate(newName)
                    if (invalid != null || targetDir.isBlank()) {
                        PlannedOp(entry.path, "", OpOutcome.FAILED, invalid?.let { FileNames.message(it) } ?: "invalid dest")
                    } else {
                        fun join(n: String) = if (targetDir == "/") "/$n" else "$targetDir/$n"
                        val candidatePath = join(newName)
                        if (candidatePath == entry.path) {
                            PlannedOp(entry.path, candidatePath, OpOutcome.SKIPPED, tr("Nada a fazer", "Nothing to do", "Nada que hacer"))
                        } else {
                            suspend fun taken(n: String): Boolean {
                                val p = join(n)
                                return p in reserved || (rootBackend.exists(p) && p !in released)
                            }
                            val op = if (taken(newName)) {
                                when (rule.conflict) {
                                    ConflictPolicy.SKIP -> PlannedOp(
                                        entry.path, candidatePath, OpOutcome.SKIPPED,
                                        tr("Já existe no destino", "Already exists at destination", "Ya existe en el destino"),
                                    )
                                    ConflictPolicy.AUTO_RENAME -> {
                                        var idx = 1
                                        val (base, ext) = FileNames.splitExtension(newName)
                                        var free = "$base ($idx)$ext"
                                        while (taken(free)) {
                                            idx++
                                            free = "$base ($idx)$ext"
                                        }
                                        PlannedOp(entry.path, join(free), OpOutcome.RENAMED)
                                    }
                                    ConflictPolicy.OVERWRITE -> PlannedOp(entry.path, candidatePath, OpOutcome.OVERWRITTEN)
                                }
                            } else {
                                PlannedOp(entry.path, candidatePath, OpOutcome.OK)
                            }
                            if (op.outcome != OpOutcome.SKIPPED && op.outcome != OpOutcome.FAILED) {
                                reserved += op.targetPath
                                if (rule.action != RuleAction.COPY) released += entry.path
                            }
                            op
                        }
                    }
                }
            }

            if (dryRun) {
                return RuleRunResult(rule.id, rule.name, now, true, trigger, planned)
            }

            val executed = planned.map { op ->
                if (op.outcome == OpOutcome.SKIPPED || op.outcome == OpOutcome.FAILED) return@map op
                runCatching {
                    val ok = when (rule.action) {
                        RuleAction.TRASH -> {
                            val st = rootBackend.stat(op.sourcePath)
                            st != null && TrashManager.moveToTrash(rootBackend, listOf(st)) == 1
                        }
                        RuleAction.MOVE, RuleAction.RENAME -> {
                            val parent = op.targetPath.substringBeforeLast('/', "")
                            if (parent.isNotEmpty()) rootBackend.mkdir(parent)
                            if (op.outcome == OpOutcome.OVERWRITTEN) rootBackend.delete(op.targetPath)
                            rootBackend.move(op.sourcePath, op.targetPath)
                        }
                        RuleAction.COPY -> {
                            val parent = op.targetPath.substringBeforeLast('/', "")
                            if (parent.isNotEmpty()) rootBackend.mkdir(parent)
                            if (op.outcome == OpOutcome.OVERWRITTEN) rootBackend.delete(op.targetPath)
                            rootBackend.copy(op.sourcePath, op.targetPath)
                        }
                    }
                    if (ok) op else op.copy(outcome = OpOutcome.FAILED, detail = tr("Falha na operação Root", "Root operation failed", "Error en la operación Root"))
                }.getOrElse { err ->
                    op.copy(outcome = OpOutcome.FAILED, detail = err.message ?: err.toString())
                }
            }
            return RuleRunResult(rule.id, rule.name, now, false, trigger, executed)
        } finally {
            rootBackend.close()
        }
    }

    /**
     * Novos arquivos entram na Galeria; caminhos que deixaram de existir
     * (movidos/renomeados/lixeira) saem do índice do MediaStore.
     */
    private fun scanMedia(context: Context, rules: List<AutomationRule>, results: List<RuleRunResult>) {
        val byId = rules.associateBy { it.id }
        val paths = results.flatMap { r ->
            if (byId[r.ruleId]?.scanMedia == false) return@flatMap emptyList()
            r.ops.filter { it.outcome != OpOutcome.SKIPPED && it.outcome != OpOutcome.FAILED }
                .flatMap { op -> listOf(op.targetPath, op.sourcePath) }
                .filter { it.isNotBlank() && !AutomationEngine.isSafUri(it) }
        }.distinct()
        if (paths.isEmpty()) return
        runCatching {
            MediaScannerConnection.scanFile(context.applicationContext, paths.toTypedArray(), null, null)
        }
    }

    /** Descrição curta da regra para a lista (origem → destino · filtros). */
    fun summary(rule: AutomationRule): String {
        val src = File(rule.sourceDir).name.ifBlank { rule.sourceDir }
        val action = when (rule.action) {
            RuleAction.MOVE -> tr("Mover", "Move", "Mover") + " → " + File(rule.destDir).name
            RuleAction.COPY -> tr("Copiar", "Copy", "Copiar") + " → " + File(rule.destDir).name
            RuleAction.RENAME -> tr("Renomear", "Rename", "Renombrar") + " → " + rule.renamePattern
            RuleAction.TRASH -> tr("Lixeira", "Trash", "Papelera")
        }
        val filters = buildList {
            if (rule.includeSubfolders) add(tr("+ subpastas", "+ subfolders", "+ subcarpetas"))
            if (rule.extensions.isNotEmpty()) add(rule.extensions.joinToString(",") { ".$it" })
            if (rule.namePrefix.isNotBlank()) add(tr("começa com", "starts with", "empieza con") + " \"${rule.namePrefix}\"")
            if (rule.nameContains.isNotBlank()) add(tr("contém", "contains", "contiene") + " \"${rule.nameContains}\"")
            if (rule.minAgeHours > 0) add("≥ ${rule.minAgeHours} h")
        }
        return (listOf("$src · $action") + filters).joinToString(" · ")
    }
}
