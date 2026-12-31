// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.R
import com.dfdx047.liquidfiles.data.automation.AutomationEngine
import com.dfdx047.liquidfiles.data.automation.AutomationPresets
import com.dfdx047.liquidfiles.data.automation.AutomationRule
import com.dfdx047.liquidfiles.data.automation.AutomationRunner
import com.dfdx047.liquidfiles.data.automation.AutomationStore
import com.dfdx047.liquidfiles.data.automation.AutomationWorker
import com.dfdx047.liquidfiles.data.automation.ConflictPolicy
import com.dfdx047.liquidfiles.data.automation.OpOutcome
import com.dfdx047.liquidfiles.data.automation.RuleAction
import com.dfdx047.liquidfiles.data.automation.RuleRunRecord
import com.dfdx047.liquidfiles.data.automation.RuleRunResult
import com.dfdx047.liquidfiles.data.automation.RuleTrigger
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.isCompactHeight
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.dialogs.FolderPickerDialog
import com.dfdx047.liquidfiles.ui.dialogs.GlassDialog
import com.dfdx047.liquidfiles.ui.dialogs.GlassTextField
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.i18n.xmlString
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.UUID

/** Simulação aberta na tela: regra(s) + resultado do dry-run. */
private data class DryRunView(val rules: List<AutomationRule>, val results: List<RuleRunResult>)

/**
 * Automação / Regras: regras persistentes (DataStore) com filtros, ações
 * Mover/Copiar/Renomear/Lixeira, política de conflito, simulação (dry-run),
 * "Executar agora", gatilhos (abrir o app / periódico via WorkManager),
 * presets de 1 toque e histórico curto.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutomationScreen(onClose: () -> Unit, onFinished: () -> Unit = {}) {
    val context = LocalContext.current
    val store = remember { AutomationStore(context) }
    val rules by store.rules.collectAsState(initial = emptyList())
    val history by store.history.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val palette = LocalLiquidPalette.current
    val compact = isCompactHeight()
    val storageRoot = remember { Environment.getExternalStorageDirectory().path }

    var editing by remember { mutableStateOf<AutomationRule?>(null) }
    var confirmDelete by remember { mutableStateOf<AutomationRule?>(null) }
    var dryRun by remember { mutableStateOf<DryRunView?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onClose)

    // Mantém o WorkManager alinhado às regras periódicas ativas.
    LaunchedEffect(rules) { AutomationWorker.sync(context, rules) }
    LaunchedEffect(message) {
        if (message != null) {
            delay(4_000)
            message = null
        }
    }

    fun summarize(results: List<RuleRunResult>): String {
        val errors = results.mapNotNull { it.error }
        val done = results.sumOf { it.done }
        val skipped = results.sumOf { it.skipped }
        val failed = results.sumOf { it.failed }
        val base = tr(
            "$done concluído(s) · $skipped pulado(s) · $failed falha(s)",
            "$done done · $skipped skipped · $failed failed",
            "$done completado(s) · $skipped omitido(s) · $failed fallo(s)",
        )
        return if (errors.isEmpty()) base else base + " — " + errors.first()
    }

    fun execute(target: List<AutomationRule>) {
        if (busy || target.isEmpty()) return
        busy = true
        scope.launch {
            val results = AutomationRunner.run(context, target, dryRun = false, trigger = AutomationRunner.Trigger.MANUAL)
            busy = false
            message = summarize(results)
            onFinished()
        }
    }

    fun simulate(target: List<AutomationRule>) {
        if (busy || target.isEmpty()) return
        busy = true
        scope.launch {
            val results = AutomationRunner.run(context, target, dryRun = true, trigger = AutomationRunner.Trigger.DRY_RUN)
            busy = false
            dryRun = DryRunView(target, results)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .imePadding(),
    ) {
        // ------------------------------------------------------------ top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 3.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = s("Voltar", "Back", "Volver"),
                onClick = onClose,
                size = if (compact) 36.dp else 42.dp,
            )
            Box(Modifier.weight(1f).liquidGlass(RoundedCornerShape(50))) {
                Row(
                    modifier = Modifier.padding(
                        start = if (compact) 14.dp else 18.dp,
                        end = if (compact) 6.dp else 8.dp,
                        top = if (compact) 6.dp else 10.dp,
                        bottom = if (compact) 6.dp else 10.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Bolt, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = s("Automação / Regras", "Automation / Rules", "Automatización / Reglas"),
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    GlassButton(
                        text = s("Executar todas", "Run all", "Ejecutar todas"),
                        icon = Icons.Rounded.PlayArrow,
                        onClick = { execute(rules.filter { it.enabled }) },
                        enabled = !busy && rules.any { it.enabled },
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (compact) 12.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            message?.let { msg ->
                LiquidGlassCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(12.dp)) {
                    Text(msg, color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (busy) {
                Text(s("Processando…", "Working…", "Procesando…"), color = palette.accent, style = MaterialTheme.typography.labelMedium)
            }

            SectionTitle(s("REGRAS PRONTAS (1 TOQUE)", "READY-MADE RULES (1 TAP)", "REGLAS LISTAS (1 TOQUE)"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AutomationPresets.Preset.entries.forEach { preset ->
                    GlassChip(
                        text = AutomationPresets.label(preset),
                        icon = Icons.Rounded.Add,
                        onClick = {
                            val rule = AutomationPresets.build(preset, storageRoot)
                            scope.launch {
                                store.upsert(rule)
                                message = tr(
                                    "Regra \"${rule.name}\" criada (manual). Use Simular para conferir antes de automatizar.",
                                    "Rule \"${rule.name}\" created (manual). Use Simulate to check before automating.",
                                    "Regla \"${rule.name}\" creada (manual). Usa Simular para revisar antes de automatizar.",
                                )
                            }
                        },
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(s("MINHAS REGRAS", "MY RULES", "MIS REGLAS"), Modifier.weight(1f))
                GlassButton(
                    text = s("Nova regra", "New rule", "Nueva regla"),
                    icon = Icons.Rounded.Add,
                    onClick = {
                        editing = AutomationRule(
                            id = UUID.randomUUID().toString(),
                            name = "",
                            sourceDir = File(storageRoot, "Download").path,
                            destDir = "",
                        )
                    },
                )
            }
            if (rules.isEmpty()) {
                Text(
                    s(
                        "Nenhuma regra ainda. Crie uma ou toque numa regra pronta acima.",
                        "No rules yet. Create one or tap a ready-made rule above.",
                        "Aún no hay reglas. Crea una o toca una regla lista arriba.",
                    ),
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            rules.forEach { rule ->
                RuleCard(
                    rule = rule,
                    lastRun = history.firstOrNull { it.ruleId == rule.id },
                    busy = busy,
                    onToggle = { enabled -> scope.launch { store.setEnabled(rule.id, enabled) } },
                    onSimulate = { simulate(listOf(rule)) },
                    onRun = { execute(listOf(rule)) },
                    onEdit = { editing = rule },
                    onDelete = { confirmDelete = rule },
                )
            }

            if (history.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle(s("HISTÓRICO", "HISTORY", "HISTORIAL"), Modifier.weight(1f))
                    GlassButton(
                        text = s("Limpar", "Clear", "Limpiar"),
                        onClick = { scope.launch { store.clearHistory() } },
                    )
                }
                history.take(12).forEach { HistoryRow(it) }
            }
            Spacer(Modifier.height(48.dp))
        }
    }

    editing?.let { draft ->
        RuleEditorDialog(
            initial = draft,
            onDismiss = { editing = null },
            onSave = { rule ->
                editing = null
                scope.launch { store.upsert(rule) }
            },
        )
    }

    confirmDelete?.let { rule ->
        GlassDialog(
            onDismiss = { confirmDelete = null },
            title = s("Excluir regra?", "Delete rule?", "¿Eliminar regla?"),
            confirmText = s("Excluir", "Delete", "Eliminar"),
            danger = true,
            onConfirm = {
                confirmDelete = null
                scope.launch { store.delete(rule.id) }
            },
        ) {
            Text(
                s(
                    "\"${rule.name}\" será removida. Nenhum arquivo é apagado.",
                    "\"${rule.name}\" will be removed. No files are deleted.",
                    "\"${rule.name}\" se eliminará. No se borra ningún archivo.",
                ),
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    dryRun?.let { view ->
        DryRunDialog(
            view = view,
            onDismiss = { dryRun = null },
            onRunNow = {
                dryRun = null
                execute(view.rules)
            },
        )
    }
}

// ---------------------------------------------------------------------- partes

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(top = 6.dp),
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
        fontWeight = FontWeight.SemiBold,
    )
}

private fun triggerText(rule: AutomationRule): String {
    val parts = buildList {
        if (RuleTrigger.ON_APP_OPEN in rule.triggers) add(tr("ao abrir o app", "on app open", "al abrir la app"))
        if (RuleTrigger.PERIODIC in rule.triggers) add(tr("a cada ${rule.periodHours} h", "every ${rule.periodHours} h", "cada ${rule.periodHours} h"))
    }
    return if (parts.isEmpty()) tr("só manual", "manual only", "solo manual") else parts.joinToString(" · ")
}

private fun recordText(r: RuleRunRecord): String {
    val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(r.at))
    val counts = tr(
        "${r.done} ok · ${r.skipped} pulados · ${r.failed} falhas",
        "${r.done} ok · ${r.skipped} skipped · ${r.failed} failed",
        "${r.done} ok · ${r.skipped} omitidos · ${r.failed} fallos",
    )
    return "$time · $counts" + (r.error?.let { " — $it" } ?: "")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleCard(
    rule: AutomationRule,
    lastRun: RuleRunRecord?,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
    onSimulate: () -> Unit,
    onRun: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    LiquidGlassCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), contentPadding = PaddingValues(14.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(rule.name, color = TextPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(AutomationRunner.summary(rule), color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val triggerLine = if (rule.includeSubfolders) {
                        "${triggerText(rule)} · ${xmlString(R.string.automation_subfolders_badge)}"
                    } else {
                        triggerText(rule)
                    }
                    Text(triggerLine, color = palette.accent, style = MaterialTheme.typography.labelSmall)
                }
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF34D399),
                        checkedTrackColor = Color(0xFF34D399).copy(alpha = 0.35f),
                        checkedBorderColor = Color(0xFF34D399),
                    ),
                )
            }
            lastRun?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    s("Última execução: ", "Last run: ", "Última ejecución: ") + recordText(it),
                    color = if (it.failed > 0 || it.error != null) Color(0xFFFF8A96) else TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(text = s("Simular", "Simulate", "Simular"), icon = Icons.Rounded.Science, onClick = onSimulate, enabled = !busy)
                GlassButton(text = s("Executar agora", "Run now", "Ejecutar ahora"), icon = Icons.Rounded.PlayArrow, onClick = onRun, enabled = !busy)
                GlassButton(text = s("Editar", "Edit", "Editar"), icon = Icons.Rounded.Edit, onClick = onEdit)
                GlassButton(text = s("Excluir", "Delete", "Eliminar"), icon = Icons.Rounded.Delete, onClick = onDelete, danger = true)
            }
        }
    }
}

@Composable
private fun HistoryRow(r: RuleRunRecord) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (r.failed > 0 || r.error != null) Icons.Rounded.Delete else Icons.Rounded.Check,
            contentDescription = null,
            tint = if (r.failed > 0 || r.error != null) Color(0xFFFF8A96) else Color(0xFF34D399),
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "${r.ruleName} · ${recordText(r)}",
            color = TextSecondary,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DryRunDialog(view: DryRunView, onDismiss: () -> Unit, onRunNow: () -> Unit) {
    val ops = view.results.flatMap { it.ops }
    val errors = view.results.mapNotNull { it.error }
    val actionable = ops.count { it.outcome != OpOutcome.SKIPPED && it.outcome != OpOutcome.FAILED }
    GlassDialog(
        onDismiss = onDismiss,
        title = s("Simulação (nada foi alterado)", "Simulation (nothing changed)", "Simulación (nada cambió)"),
        confirmText = s("Executar agora", "Run now", "Ejecutar ahora"),
        confirmEnabled = actionable > 0 && errors.isEmpty(),
        dismissText = s("Fechar", "Close", "Cerrar"),
        onConfirm = onRunNow,
    ) {
        errors.forEach { Text(it, color = Color(0xFFFF8A96), style = MaterialTheme.typography.bodySmall) }
        Text(
            s(
                "${ops.size} arquivo(s) encontrados · $actionable seriam processados · ${ops.count { it.outcome == OpOutcome.SKIPPED }} pulados · ${ops.count { it.outcome == OpOutcome.FAILED }} com erro",
                "${ops.size} file(s) found · $actionable would be processed · ${ops.count { it.outcome == OpOutcome.SKIPPED }} skipped · ${ops.count { it.outcome == OpOutcome.FAILED }} with errors",
                "${ops.size} archivo(s) encontrados · $actionable se procesarían · ${ops.count { it.outcome == OpOutcome.SKIPPED }} omitidos · ${ops.count { it.outcome == OpOutcome.FAILED }} con error",
            ),
            color = TextPrimary,
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        if (ops.isNotEmpty()) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ops.take(500)) { op ->
                    val label = when (op.outcome) {
                        OpOutcome.OK -> s("ok", "ok", "ok")
                        OpOutcome.RENAMED -> s("renomeado", "renamed", "renombrado")
                        OpOutcome.OVERWRITTEN -> s("sobrescreve", "overwrites", "sobrescribe")
                        OpOutcome.SKIPPED -> s("pulado", "skipped", "omitido")
                        OpOutcome.FAILED -> s("erro", "error", "error")
                    }
                    val color = when (op.outcome) {
                        OpOutcome.SKIPPED -> TextSecondary
                        OpOutcome.FAILED -> Color(0xFFFF8A96)
                        OpOutcome.OVERWRITTEN -> Color(0xFFFBBF24)
                        else -> Color(0xFF34D399)
                    }
                    Column {
                        Text(File(op.sourcePath).name, color = TextPrimary, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            buildString {
                                append("[$label] ")
                                if (op.targetPath.isNotBlank()) append("→ ${op.targetPath}") else append(s("→ Lixeira", "→ Trash", "→ Papelera"))
                                if (op.detail.isNotBlank()) append(" · ${op.detail}")
                            },
                            color = color,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------- editor

@Composable
private fun CheckRow(checked: Boolean, label: String, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.07f))
                .border(1.dp, Color.White.copy(alpha = if (checked) 0f else 0.25f), RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(label, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = TextSecondary, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
}

@Composable
private fun FolderField(path: String, placeholder: String, onChange: (String) -> Unit, onBrowse: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Uri: teclado sem autocorreção (evita "/sdcard" → "/SD card").
        GlassTextField(value = path, onValueChange = onChange, placeholder = placeholder, modifier = Modifier.weight(1f), keyboardType = KeyboardType.Uri)
        GlassIconButton(icon = Icons.Rounded.Folder, contentDescription = s("Procurar", "Browse", "Examinar"), onClick = onBrowse, size = 44.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleEditorDialog(initial: AutomationRule, onDismiss: () -> Unit, onSave: (AutomationRule) -> Unit) {
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var sourceDir by remember(initial.id) { mutableStateOf(initial.sourceDir) }
    var includeSub by remember(initial.id) { mutableStateOf(initial.includeSubfolders) }
    var extensions by remember(initial.id) { mutableStateOf(initial.extensions.joinToString(", ")) }
    var prefix by remember(initial.id) { mutableStateOf(initial.namePrefix) }
    var contains by remember(initial.id) { mutableStateOf(initial.nameContains) }
    var minAge by remember(initial.id) { mutableStateOf(initial.minAgeHours) }
    var action by remember(initial.id) { mutableStateOf(initial.action) }
    var destDir by remember(initial.id) { mutableStateOf(initial.destDir) }
    var pattern by remember(initial.id) { mutableStateOf(initial.renamePattern) }
    var conflict by remember(initial.id) { mutableStateOf(initial.conflict) }
    var onOpen by remember(initial.id) { mutableStateOf(RuleTrigger.ON_APP_OPEN in initial.triggers) }
    var periodic by remember(initial.id) { mutableStateOf(RuleTrigger.PERIODIC in initial.triggers) }
    var period by remember(initial.id) { mutableStateOf(initial.periodHours) }
    var picking by remember(initial.id) { mutableStateOf<String?>(null) } // "src" | "dst"

    val effectiveDestDir = if (action == RuleAction.MOVE || action == RuleAction.COPY) destDir.trim() else ""
    val draft = initial.copy(
        name = name.trim(),
        sourceDir = sourceDir.trim(),
        includeSubfolders = includeSub,
        extensions = extensions.split(',', ';', ' ').map { it.trim().trimStart('.').lowercase() }.filter { it.isNotEmpty() }.distinct(),
        namePrefix = prefix,
        nameContains = contains,
        minAgeHours = minAge,
        action = action,
        destDir = effectiveDestDir,
        renamePattern = pattern.ifBlank { AutomationRule.DEFAULT_PATTERN },
        conflict = conflict,
        triggers = buildSet {
            if (onOpen) add(RuleTrigger.ON_APP_OPEN)
            if (periodic) add(RuleTrigger.PERIODIC)
        },
        periodHours = period,
    )
    val problem = remember(draft) { AutomationEngine().validate(draft) }

    GlassDialog(
        onDismiss = onDismiss,
        title = if (initial.name.isBlank()) s("Nova regra", "New rule", "Nueva regla") else s("Editar regra", "Edit rule", "Editar regla"),
        confirmText = s("Salvar", "Save", "Guardar"),
        confirmEnabled = draft.name.isNotBlank() && problem == null,
        onConfirm = { onSave(draft) },
    ) {
        GlassTextField(value = name, onValueChange = { name = it }, placeholder = s("Nome da regra", "Rule name", "Nombre de la regla"))

        FieldLabel(s("Pasta de origem", "Source folder", "Carpeta de origen"))
        FolderField(sourceDir, "/storage/emulated/0/Download", { sourceDir = it }, { picking = "src" })
        CheckRow(includeSub, s("Incluir subpastas", "Include subfolders", "Incluir subcarpetas")) { includeSub = !includeSub }

        FieldLabel(s("Filtros", "Filters", "Filtros"))
        GlassTextField(value = extensions, onValueChange = { extensions = it }, placeholder = s("Extensões (ex.: jpg, png, mp4)", "Extensions (e.g. jpg, png, mp4)", "Extensiones (p. ej. jpg, png, mp4)"), keyboardType = KeyboardType.Uri)
        Spacer(Modifier.height(6.dp))
        GlassTextField(value = prefix, onValueChange = { prefix = it }, placeholder = s("Nome começa com…", "Name starts with…", "El nombre empieza con…"))
        Spacer(Modifier.height(6.dp))
        GlassTextField(value = contains, onValueChange = { contains = it }, placeholder = s("Nome contém…", "Name contains…", "El nombre contiene…"))
        FieldLabel(s("Idade mínima", "Minimum age", "Antigüedad mínima"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to s("Qualquer", "Any", "Cualquiera"), 1 to "1 h", 24 to "1 d", 168 to "7 d", 720 to "30 d").forEach { (h, label) ->
                GlassChip(text = label, onClick = { minAge = h }, selected = minAge == h)
            }
        }

        FieldLabel(s("Ação", "Action", "Acción"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                RuleAction.MOVE to s("Mover", "Move", "Mover"),
                RuleAction.COPY to s("Copiar", "Copy", "Copiar"),
                RuleAction.RENAME to s("Renomear", "Rename", "Renombrar"),
                RuleAction.TRASH to s("Lixeira", "Trash", "Papelera"),
            ).forEach { (a, label) -> GlassChip(text = label, onClick = { action = a }, selected = action == a) }
        }
        if (action == RuleAction.MOVE || action == RuleAction.COPY) {
            FieldLabel(s("Pasta de destino", "Destination folder", "Carpeta de destino"))
            FolderField(destDir, "/storage/emulated/0/Pictures", { destDir = it }, { picking = "dst" })
        }
        if (action != RuleAction.TRASH) {
            FieldLabel(
                if (action == RuleAction.RENAME) s("Novo nome", "New name", "Nuevo nombre")
                else s("Renomear ao mover/copiar (opcional)", "Rename while moving/copying (optional)", "Renombrar al mover/copiar (opcional)"),
            )
            GlassTextField(value = pattern, onValueChange = { pattern = it }, placeholder = "{date}_{name}", keyboardType = KeyboardType.Uri)
            Text(
                s(
                    "Tokens: {name} nome · {date} aaaa-mm-dd · {time} hhmmss · {ext} extensão. Prefixo/sufixo: pre_{name}_suf",
                    "Tokens: {name} name · {date} yyyy-mm-dd · {time} hhmmss · {ext} extension. Prefix/suffix: pre_{name}_suf",
                    "Tokens: {name} nombre · {date} aaaa-mm-dd · {time} hhmmss · {ext} extensión. Prefijo/sufijo: pre_{name}_suf",
                ),
                color = TextSecondary.copy(alpha = 0.8f),
                style = MaterialTheme.typography.labelSmall,
            )
            FieldLabel(s("Se já existir no destino", "If it already exists", "Si ya existe en el destino"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    ConflictPolicy.SKIP to s("Pular", "Skip", "Omitir"),
                    ConflictPolicy.AUTO_RENAME to s("Auto-renomear", "Auto-rename", "Auto-renombrar"),
                    ConflictPolicy.OVERWRITE to s("Sobrescrever", "Overwrite", "Sobrescribir"),
                ).forEach { (c, label) -> GlassChip(text = label, onClick = { conflict = c }, selected = conflict == c) }
            }
        }

        FieldLabel(s("Gatilhos (além do manual)", "Triggers (besides manual)", "Disparadores (además del manual)"))
        CheckRow(onOpen, s("Ao abrir o app", "When the app opens", "Al abrir la app")) { onOpen = !onOpen }
        CheckRow(periodic, s("Periódico (em segundo plano)", "Periodic (background)", "Periódico (en segundo plano)")) { periodic = !periodic }
        if (periodic) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AutomationRule.PERIOD_OPTIONS.forEach { h ->
                    GlassChip(text = s("a cada $h h", "every $h h", "cada $h h"), onClick = { period = h }, selected = period == h)
                }
            }
        }
        problem?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = Color(0xFFFF8A96), style = MaterialTheme.typography.labelSmall)
        }
    }

    picking?.let { which ->
        FolderPickerDialog(
            initialDir = (if (which == "src") sourceDir else destDir).ifBlank { "/storage/emulated/0" },
            onDismiss = { picking = null },
            title = if (which == "src") s("Escolher pasta de origem", "Choose source folder", "Elegir carpeta de origen")
            else s("Escolher pasta de destino", "Choose destination folder", "Elegir carpeta de destino"),
            onSelect = { chosen ->
                if (which == "src") sourceDir = chosen else destDir = chosen
                picking = null
            },
        )
    }
}
