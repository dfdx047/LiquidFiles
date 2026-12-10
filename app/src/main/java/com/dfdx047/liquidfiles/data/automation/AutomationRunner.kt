package com.dfdx047.liquidfiles.data.automation

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.LocalFileBackend
import com.dfdx047.liquidfiles.data.trash.TrashManager
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Ponte Android do motor de automação: executa regras em `Dispatchers.IO`
 * (uma execução por vez — [mutex]), envia à Lixeira pelo [TrashManager],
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

    /** Intervalo mínimo entre duas execuções disparadas por "abrir o app". */
    private const val APP_OPEN_MIN_INTERVAL_MS = 15 * 60 * 1000L

    private val mutex = Mutex()

    private fun hasFileAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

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
            if (!hasFileAccess()) {
                val msg = tr(
                    "Sem permissão de acesso a todos os arquivos",
                    "Missing all-files access permission",
                    "Falta el permiso de acceso a todos los archivos",
                )
                return@withLock rules.map { RuleRunResult(it.id, it.name, now, dryRun, trigger, emptyList(), msg) }
            }
            val e = engine()
            val results = rules.map { rule -> e.run(rule, dryRun, trigger) }
            if (!dryRun) {
                scanMedia(context, rules, results)
                AutomationStore(context).appendHistory(results.map { it.toRecord() })
            }
            results
        }
    }

    /**
     * "Ao abrir o app": regras habilitadas com esse gatilho, com debounce.
     * Devolve `true` se algum arquivo foi alterado (para recarregar a lista).
     */
    suspend fun runOnAppOpen(context: Context): Boolean {
        val store = AutomationStore(context)
        val rules = store.currentRules().filter { it.enabled && RuleTrigger.ON_APP_OPEN in it.triggers }
        if (rules.isEmpty()) return false
        // Deixa a primeira tela desenhar e a listagem inicial terminar antes.
        delay(4_000)
        if (!store.claimAppOpenRun(System.currentTimeMillis(), APP_OPEN_MIN_INTERVAL_MS)) return false
        return run(context, rules, dryRun = false, trigger = Trigger.APP_OPEN).any { it.done > 0 }
    }

    /** Periódico: regras habilitadas cujo intervalo é [periodHours]. */
    suspend fun runPeriodic(context: Context, periodHours: Int): List<RuleRunResult> {
        val rules = AutomationStore(context).currentRules().filter {
            it.enabled && RuleTrigger.PERIODIC in it.triggers && it.periodHours == periodHours
        }
        return run(context, rules, dryRun = false, trigger = Trigger.PERIODIC)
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
                .filter { it.isNotBlank() }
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
            if (rule.extensions.isNotEmpty()) add(rule.extensions.joinToString(",") { ".$it" })
            if (rule.namePrefix.isNotBlank()) add(tr("começa com", "starts with", "empieza con") + " \"${rule.namePrefix}\"")
            if (rule.nameContains.isNotBlank()) add(tr("contém", "contains", "contiene") + " \"${rule.nameContains}\"")
            if (rule.minAgeHours > 0) add("≥ ${rule.minAgeHours} h")
        }
        return (listOf("$src · $action") + filters).joinToString(" · ")
    }
}
