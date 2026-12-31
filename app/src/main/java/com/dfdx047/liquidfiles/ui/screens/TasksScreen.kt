// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Task
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.data.tasks.FileTask
import com.dfdx047.liquidfiles.data.tasks.TaskQueueManager
import com.dfdx047.liquidfiles.data.tasks.TaskStatus
import com.dfdx047.liquidfiles.data.tasks.TaskType
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.isCompactHeight
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.i18n.LocalAppLang
import com.dfdx047.liquidfiles.ui.i18n.localizedLabel
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import java.util.Locale

/**
 * Etapa 3B — Tela de Tarefas (PT-BR): overlay em tela cheia no padrão Liquid
 * Glass (mesma estrutura da [SettingsScreen]/[TrashScreen]) que espelha a fila
 * do [TaskQueueManager]: seções "Em andamento / Na fila" e "Histórico
 * (Concluídas / Falhas / Canceladas)", card por tarefa com barra de progresso,
 * percentual, velocidade, status e ações Pausar/Retomar + Cancelar.
 *
 * A execução em si acontece no `FileOperationService` (foreground dataSync);
 * aqui apenas se consome o estado reativo [TaskQueueManager.tasks].
 */
@Composable
fun TasksScreen(onClose: () -> Unit) {
    val tasks by TaskQueueManager.tasks.collectAsState()
    val palette = LocalLiquidPalette.current
    val compact = isCompactHeight()

    BackHandler(onBack = onClose)

    val active = tasks.filter { it.status.isActive }
    val history = tasks.filter { it.status.isTerminal }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        // ------------------------------------------------------------ top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (compact) 10.dp else 14.dp,
                    vertical = if (compact) 3.dp else 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = s("Voltar", "Back", "Volver"),
                onClick = onClose,
                size = if (compact) 36.dp else 42.dp,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .liquidGlass(RoundedCornerShape(50)),
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = if (compact) 14.dp else 18.dp,
                        end = if (compact) 6.dp else 8.dp,
                        top = if (compact) 8.dp else 12.dp,
                        bottom = if (compact) 8.dp else 12.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Task,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = s("Tarefas", "Tasks", "Tareas"),
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    GlassButton(
                        text = s("Limpar", "Clear", "Limpiar"),
                        icon = Icons.Rounded.DoneAll,
                        onClick = { TaskQueueManager.clearFinished() },
                        enabled = history.isNotEmpty(),
                    )
                }
            }
        }

        // ------------------------------------------------------------ conteúdo
        Box(Modifier.fillMaxSize()) {
            if (tasks.isEmpty()) {
                EmptyTasksState()
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = if (compact) 12.dp else 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Spacer(Modifier.height(4.dp))
                    if (active.isNotEmpty()) {
                        SectionLabel(
                            s(
                                "EM ANDAMENTO / NA FILA",
                                "IN PROGRESS / QUEUED",
                                "EN CURSO / EN COLA",
                            ),
                        )
                        active.forEach { task ->
                            TaskCard(task)
                        }
                    }
                    if (history.isNotEmpty()) {
                        SectionLabel(
                            s(
                                "HISTÓRICO — CONCLUÍDAS / FALHAS / CANCELADAS",
                                "HISTORY — COMPLETED / FAILED / CANCELLED",
                                "HISTORIAL — COMPLETADAS / FALLIDAS / CANCELADAS",
                            ),
                        )
                        history.forEach { task ->
                            TaskCard(task)
                        }
                    }
                    Spacer(Modifier.height(48.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------- helpers

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** Card de uma tarefa: título, item atual, progresso, velocidade e ações. */
@Composable
private fun TaskCard(task: FileTask) {
    val palette = LocalLiquidPalette.current
    val statusColor = statusColor(task.status)

    LiquidGlassCard(shape = RoundedCornerShape(20.dp)) {
        Column {
            // ---- cabeçalho: ícone do tipo + título + badge de status
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accent.copy(alpha = 0.14f))
                        .border(
                            1.dp,
                            palette.accent.copy(alpha = 0.35f),
                            RoundedCornerShape(14.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = typeIcon(task.type),
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        color = TextPrimary,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = task.currentItemName.ifBlank { task.destPath },
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = statusLabel(task.status),
                    color = statusColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    textAlign = TextAlign.End,
                )
            }

            // ---- progresso + percentual
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (task.isIndeterminate) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = palette.accent,
                        trackColor = Color.White.copy(alpha = 0.12f),
                        strokeCap = StrokeCap.Round,
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { task.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = statusColor,
                        trackColor = Color.White.copy(alpha = 0.12f),
                        strokeCap = StrokeCap.Round,
                        drawStopIndicator = {},
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (task.isIndeterminate) "…" else "${(task.progress.coerceIn(0f, 1f) * 100).toInt()}%",
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(40.dp),
                    textAlign = TextAlign.End,
                )
            }

            // ---- bytes processados + velocidade
            if (task.totalBytes > 0 || task.bytesProcessed > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = buildString {
                        if (task.countsItems) {
                            append("${task.bytesProcessed} / ${task.totalBytes} ")
                            append(s("itens", "items", "elementos"))
                        } else if (task.totalBytes > 0) {
                            append("${formatSize(task.bytesProcessed)} / ${formatSize(task.totalBytes)}")
                        } else {
                            append(formatSize(task.bytesProcessed))
                        }
                        val speed = if (task.status == TaskStatus.RUNNING) formatSpeed(task.speedBytesPerSec) else ""
                        if (speed.isNotEmpty()) {
                            append(" · $speed")
                        }
                    },
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // ---- aviso de conflito pendente
            if (task.status == TaskStatus.WAITING_CONFLICT) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = s(
                        "Aguardando decisão de conflito no destino — resolva pelo diálogo ou cancele a tarefa.",
                        "Waiting for destination conflict decision — resolve via the dialog or cancel the task.",
                        "Esperando decisión de conflicto en el destino — resuélvelo en el diálogo o cancela la tarea.",
                    ),
                    color = Color(0xFFFBBF24),
                    style = MaterialTheme.typography.labelSmall,
                )
            }

            // ---- erro (falhas)
            task.error?.let { error ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = error,
                    color = Color(0xFFFF8A96),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // ---- ações (somente tarefas ativas)
            if (task.status.isActive) {
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (task.status) {
                        TaskStatus.PAUSED -> GlassButton(
                            text = s("Retomar", "Resume", "Reanudar"),
                            icon = Icons.Rounded.PlayArrow,
                            onClick = { TaskQueueManager.resumeTask(task.id) },
                        )

                        TaskStatus.QUEUED, TaskStatus.RUNNING -> GlassButton(
                            text = s("Pausar", "Pause", "Pausar"),
                            icon = Icons.Rounded.Pause,
                            onClick = { TaskQueueManager.pauseTask(task.id) },
                        )

                        else -> Unit
                    }
                    GlassButton(
                        text = s("Cancelar", "Cancel", "Cancelar"),
                        icon = Icons.Rounded.Close,
                        contentColor = Color(0xFFFF8A96),
                        onClick = { TaskQueueManager.cancelTask(task.id) },
                    )
                }
            }
        }
    }
}

/** Estado vazio amigável: nenhuma tarefa enfileirada ainda. */
@Composable
private fun EmptyTasksState() {
    val palette = LocalLiquidPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(palette.accent.copy(alpha = 0.12f))
                .border(1.dp, palette.accent.copy(alpha = 0.30f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Task,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(34.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = s("Nenhuma tarefa", "No tasks", "Sin tareas"),
            color = TextPrimary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = s(
                "Cópias, movimentos e exclusões em segundo plano aparecerão aqui com progresso e velocidade em tempo real.",
                "Background copies, moves, and deletions will appear here with real-time progress and speed.",
                "Las copias, movimientos y eliminaciones en segundo plano aparecerán aquí con progreso y velocidad en tiempo real.",
            ),
            color = TextSecondary,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
        )
    }
}

private fun typeIcon(type: TaskType): ImageVector = when (type) {
    TaskType.COPY -> Icons.Rounded.ContentCopy
    TaskType.MOVE -> Icons.Rounded.DriveFileMove
    TaskType.DELETE -> Icons.Rounded.Delete
    TaskType.EXTRACT, TaskType.COMPRESS -> Icons.Rounded.FolderZip
    TaskType.BACKUP_APPS, TaskType.UNINSTALL_APPS, TaskType.CLEAR_CACHE_APPS -> Icons.Rounded.Android
}

@Composable
private fun statusLabel(status: TaskStatus): String = status.localizedLabel(LocalAppLang.current)

@Composable
private fun statusColor(status: TaskStatus): Color = when (status) {
    TaskStatus.QUEUED -> TextSecondary
    TaskStatus.RUNNING -> LocalLiquidPalette.current.accent
    TaskStatus.PAUSED -> Color(0xFFFBBF24)
    TaskStatus.WAITING_CONFLICT -> Color(0xFFFBBF24)
    TaskStatus.COMPLETED -> Color(0xFF4ADE80)
    TaskStatus.FAILED -> Color(0xFFFF8A96)
    TaskStatus.CANCELLED -> TextSecondary
}

private fun formatSpeed(bytesPerSec: Long): String {
    val locale = Locale.getDefault()
    val kb = 1024.0
    val mb = kb * 1024
    return when {
        bytesPerSec <= 0L -> ""
        bytesPerSec < 1024L -> "$bytesPerSec B/s"
        bytesPerSec < (1024L * 1024L) -> String.format(locale, "%.1f KB/s", bytesPerSec / kb)
        else -> String.format(locale, "%.2f MB/s", bytesPerSec / mb)
    }
}