// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.tasks

/**
 * Decisão pura JVM de atualização da notificação do `FileOperationService`.
 *
 * Garante invariantes críticas contra notificação presa em 100%:
 * 1. Quando [stopping] é `true`, NUNCA republica notificação (sempre [NotificationDecision.Dismiss]);
 * 2. Tarefas terminais (`COMPLETED`, `FAILED`, `CANCELLED`) NUNCA são exibidas,
 *    mesmo que um callback atrasado de progresso (100%) chegue após o fim/cancelamento;
 * 3. Quando não há nenhuma tarefa ativa nem na fila, encerra/remove a notificação.
 */
sealed class NotificationDecision {
    /** Exibe ou atualiza a notificação de progresso. */
    data class Show(val activeTask: FileTask?, val queuedCount: Int) : NotificationDecision()

    /** Pula esta atualização por throttle (mantém a notificação atual). */
    data object ThrottleSkip : NotificationDecision()

    /** Remove a notificação imediatamente (nenhuma tarefa ativa ou serviço parando). */
    data object Dismiss : NotificationDecision()
}

object TaskNotificationDecider {

    const val MIN_UPDATE_INTERVAL_MS = 250L

    fun decide(
        tasks: List<FileTask>,
        stopping: Boolean,
        nowMs: Long,
        lastNotifAt: Long,
        lastTaskId: String?,
        lastStatus: TaskStatus?,
    ): NotificationDecision {
        if (stopping) return NotificationDecision.Dismiss

        val active = tasks.firstOrNull {
            it.status == TaskStatus.RUNNING ||
                it.status == TaskStatus.PAUSED ||
                it.status == TaskStatus.WAITING_CONFLICT
        }
        val queuedCount = tasks.count { it.status == TaskStatus.QUEUED }

        if (active == null && queuedCount == 0) {
            return NotificationDecision.Dismiss
        }

        val stateChanged = active?.id != lastTaskId || active?.status != lastStatus
        if (!stateChanged && nowMs - lastNotifAt < MIN_UPDATE_INTERVAL_MS) {
            return NotificationDecision.ThrottleSkip
        }

        return NotificationDecision.Show(activeTask = active, queuedCount = queuedCount)
    }
}
