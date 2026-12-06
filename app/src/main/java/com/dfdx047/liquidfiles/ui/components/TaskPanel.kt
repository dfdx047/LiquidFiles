package com.dfdx047.liquidfiles.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Pending
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.tasks.TaskManager
import com.dfdx047.liquidfiles.data.tasks.TaskState
import com.dfdx047.liquidfiles.data.tasks.LegacyTaskStatus
import com.dfdx047.liquidfiles.ui.dialogs.GlassProgressBar
import com.dfdx047.liquidfiles.ui.theme.LocalGlassOpacity
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

/**
 * Painel flutuante Liquid Glass da fila de tarefas: mostra tarefas ativas e
 * na fila com barra de progresso real, porcentagem, arquivo atual, velocidade
 * e botão Cancelar. Minimizável em um pill no canto.
 */
@Composable
fun TaskPanel(modifier: Modifier = Modifier) {
    val tasks by TaskManager.tasks.collectAsStateWithLifecycle()
    // Opacidade do painel controlada em Configurações ("Opacidade da barra de tarefas")
    val settings by SettingsRepository.settings.collectAsStateWithLifecycle()
    val visible = tasks.isNotEmpty()
    val active = tasks.count { it.status == LegacyTaskStatus.RUNNING || it.status == LegacyTaskStatus.QUEUED }
    var minimized by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.9f),
        exit = fadeOut() + scaleOut(targetScale = 0.9f),
        modifier = modifier,
    ) {
        CompositionLocalProvider(LocalGlassOpacity provides settings.bottomBarOpacity) {
            Column(
            modifier = Modifier
                .padding(horizontal = 14.dp)
                .navigationBarsPadding()
                .padding(bottom = 10.dp),
            horizontalAlignment = Alignment.End,
        ) {
            if (minimized) {
                // ------------------------------------------------------------ pill minimizado
                GlassPill(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                    modifier = Modifier.clickable { minimized = false },
                ) {
                    if (active > 0) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = if (active > 0) "$active tarefa(s)" else "${tasks.size} tarefa(s)",
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            } else {
                // ------------------------------------------------------------ painel expandido
                LiquidGlassCard(
                    modifier = Modifier.widthIn(max = 420.dp),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (active > 0) "Tarefas em andamento" else "Tarefas concluídas",
                                color = TextPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.weight(1f))
                            GlassIconButton(
                                icon = Icons.Rounded.DeleteSweep,
                                contentDescription = "Limpar concluídas",
                                onClick = { TaskManager.clearFinished() },
                                size = 32.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                            GlassIconButton(
                                icon = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Minimizar",
                                onClick = { minimized = true },
                                size = 32.dp,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Column(
                            modifier = Modifier
                                .heightIn(max = 300.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            tasks.forEach { task ->
                                TaskRow(task)
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun TaskRow(task: TaskState) {
    val (tint, statusIcon) = when (task.status) {
        LegacyTaskStatus.RUNNING, LegacyTaskStatus.QUEUED -> MaterialTheme.colorScheme.primary to null
        LegacyTaskStatus.DONE -> Color(0xFF4ADE80) to Icons.Rounded.CheckCircle
        LegacyTaskStatus.ERROR -> Color(0xFFFF6B7A) to Icons.Rounded.ErrorOutline
        LegacyTaskStatus.CANCELLED -> TextSecondary to Icons.Rounded.Cancel
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .background(tint.copy(alpha = 0.14f), CircleShape)
                    .border(1.dp, tint.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (statusIcon != null) {
                    Icon(statusIcon, null, tint = tint, modifier = Modifier.size(14.dp))
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(12.dp), color = tint, strokeWidth = 2.dp)
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
            ) {
                Text(
                    text = task.title,
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildString {
                    if (task.currentFile.isNotBlank()) append(task.currentFile)
                    if (task.speedText.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append(task.speedText)
                    }
                    if (task.errorMessage != null) {
                        if (isNotEmpty()) append(" · ")
                        append(task.errorMessage!!.take(60))
                    }
                }
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (task.status == LegacyTaskStatus.RUNNING || task.status == LegacyTaskStatus.QUEUED) {
                Text(
                    text = task.percentText.ifBlank { "…" },
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(6.dp))
                GlassIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Cancelar tarefa",
                    onClick = { TaskManager.cancel(task.id) },
                    size = 28.dp,
                    tint = Color(0xFFFF8A96),
                )
            } else if (task.status == LegacyTaskStatus.DONE) {
                Text(
                    text = "100%",
                    color = Color(0xFF4ADE80),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        if (task.status == LegacyTaskStatus.RUNNING || task.status == LegacyTaskStatus.QUEUED) {
            Spacer(Modifier.height(7.dp))
            GlassProgressBar(fraction = task.fraction)
        }
    }
}