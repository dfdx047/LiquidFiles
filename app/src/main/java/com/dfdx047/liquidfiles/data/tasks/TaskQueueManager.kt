// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.tasks

import com.dfdx047.liquidfiles.data.archive.CompressOptions
import com.dfdx047.liquidfiles.data.archive.ExtractOptions
import com.dfdx047.liquidfiles.data.backend.BackendMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/** Tipos de operação suportados pela fila de tarefas em segundo plano. */
enum class TaskType { COPY, MOVE, DELETE, EXTRACT, COMPRESS, BACKUP_APPS, UNINSTALL_APPS, CLEAR_CACHE_APPS }

/** Estados possíveis de uma tarefa na fila. */
enum class TaskStatus {
    QUEUED,
    RUNNING,
    PAUSED,
    WAITING_CONFLICT,
    COMPLETED,
    FAILED,
    CANCELLED,
    ;

    /** True quando a tarefa não pode mais mudar de estado sozinha. */
    val isTerminal: Boolean get() = this == COMPLETED || this == FAILED || this == CANCELLED

    /** True enquanto a tarefa ainda ocupa a fila (queued/ativa/pausada/conflito). */
    val isActive: Boolean get() = !isTerminal
}

/** Decisões possíveis quando o destino já contém um item com o mesmo nome. */
enum class ConflictResolution {
    /** Sobrescreve o item existente no destino. */
    REPLACE,

    /** Pula o item (mantém o existente intacto). */
    SKIP,

    /** Renomeia o incoming com sufixo " (1)", " (2)"… e mantém os dois. */
    KEEP_BOTH,

    /** Mescla recursivamente quando origem e destino são pastas. */
    MERGE,
}

/**
 * Metadados de um conflito detectado no destino de uma tarefa: o item de
 * origem × o item já existente no mesmo caminho de destino.
 */
data class ConflictInfo(
    val taskId: String,
    val sourceName: String,
    val sourcePath: String,
    val sourceSize: Long,
    val sourceModified: Long,
    val destPath: String,
    val destSize: Long,
    val destModified: Long,
    val isDirectory: Boolean,
)

/**
 * Tarefa da fila (cópia/movimento/exclusão/extração/compactação) com
 * progresso, velocidade e estado de conflito — consumida pelo
 * `FileOperationService` (foreground, dataSync).
 */
data class FileTask(
    val id: String,
    val type: TaskType,
    val title: String,
    val sourcePaths: List<String>,
    val destPath: String,
    val progress: Float = 0f,
    val bytesProcessed: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val currentItemName: String = "",
    val status: TaskStatus = TaskStatus.QUEUED,
    val error: String? = null,
    val conflict: ConflictInfo? = null,
    /** Opções de compactação (preenchidas apenas em [TaskType.COMPRESS]). */
    val compressOptions: CompressOptions? = null,
    /** Opções de extração (preenchidas apenas em [TaskType.EXTRACT]). */
    val extractOptions: ExtractOptions? = null,
    /** Backend explícito de origem (ex.: SAF onde o caminho não traz o treeUri). */
    val sourceMode: BackendMode? = null,
    val sourceSafRootId: String? = null,
    /** Backend explícito de destino (ex.: SAF). */
    val destMode: BackendMode? = null,
    val destSafRootId: String? = null,
    /** `true` quando [bytesProcessed]/[totalBytes] contam ITENS (tamanho desconhecido), não bytes. */
    val countsItems: Boolean = false,
) {
    /** True enquanto a tarefa está rodando mas ainda calculando o total inicial. */
    val isIndeterminate: Boolean
        get() = status == TaskStatus.RUNNING && totalBytes <= 0L && progress <= 0f
}

/**
 * Fila de tarefas em segundo plano (singleton): estado reativo via [tasks] e
 * destravamento de conflitos via [CompletableDeferred] — o worker do serviço
 * pausa em [waitForConflictResolution] até a UI chamar [resolveConflict].
 *
 * Com `applyToAll = true`, a decisão é reutilizada para os demais conflitos
 * da MESMA tarefa (sem novo prompt).
 */
object TaskQueueManager {

    private val _tasks = MutableStateFlow<List<FileTask>>(emptyList())
    val tasks: StateFlow<List<FileTask>> = _tasks.asStateFlow()

    private val _activeConflict = MutableStateFlow<ConflictInfo?>(null)
    val activeConflict: StateFlow<ConflictInfo?> = _activeConflict.asStateFlow()

    private val conflictLock = Any()

    /** Portões de conflito pendentes (taskId → deferred da decisão). */
    private val gates = mutableMapOf<String, CompletableDeferred<Pair<ConflictResolution, Boolean>>>()

    /** Decisões "aplicar a todos" por tarefa (taskId → resolução). */
    private val bulkDecisions = mutableMapOf<String, ConflictResolution>()

    // ---------------------------------------------------------------- fila

    /** Adiciona uma tarefa nova ([TaskStatus.QUEUED]) e devolve seu id. */
    fun enqueue(
        type: TaskType,
        title: String,
        sourcePaths: List<String>,
        destPath: String,
        compressOptions: CompressOptions? = null,
        extractOptions: ExtractOptions? = null,
        sourceMode: BackendMode? = null,
        sourceSafRootId: String? = null,
        destMode: BackendMode? = null,
        destSafRootId: String? = null,
    ): String {
        val id = UUID.randomUUID().toString()
        _tasks.update { list ->
            list + FileTask(
                id = id,
                type = type,
                title = title,
                sourcePaths = sourcePaths,
                destPath = destPath,
                compressOptions = compressOptions,
                extractOptions = extractOptions,
                sourceMode = sourceMode,
                sourceSafRootId = sourceSafRootId,
                destMode = destMode,
                destSafRootId = destSafRootId,
            )
        }
        return id
    }

    fun taskById(id: String): FileTask? = _tasks.value.firstOrNull { it.id == id }

    /** Primeira tarefa aguardando execução (FIFO). */
    fun nextQueuedTask(): FileTask? = _tasks.value.firstOrNull { it.status == TaskStatus.QUEUED }

    /** True enquanto houver alguma tarefa não terminal na fila. */
    fun hasActiveTasks(): Boolean = _tasks.value.any { it.status.isActive }

    /** Aplica [transform] à tarefa [id]; estados terminais limpam conflito pendente. */
    fun updateTask(id: String, transform: (FileTask) -> FileTask) {
        _tasks.update { list -> list.map { if (it.id == id) transform(it) else it } }
        val updated = taskById(id) ?: return
        if (updated.status.isTerminal) {
            synchronized(conflictLock) {
                gates.remove(id)?.cancel()
                bulkDecisions.remove(id)
            }
            if (_activeConflict.value?.taskId == id) _activeConflict.value = null
        }
    }

    fun pauseTask(id: String) {
        updateTask(id) { task ->
            if (task.status == TaskStatus.RUNNING || task.status == TaskStatus.QUEUED) {
                task.copy(status = TaskStatus.PAUSED, speedBytesPerSec = 0L)
            } else {
                task
            }
        }
    }

    /** Tarefas pausadas voltam para [TaskStatus.QUEUED] (o worker as retoma). */
    fun resumeTask(id: String) {
        updateTask(id) { task ->
            if (task.status == TaskStatus.PAUSED) task.copy(status = TaskStatus.QUEUED)
            else task
        }
    }

    /**
     * Cancela a tarefa: o worker aborta no próximo check do loop de cópia
     * (removendo o arquivo parcial) e, se houver conflito pendente, o
     * deferred é cancelado para destravar a coroutine imediatamente.
     */
    fun cancelTask(id: String) {
        updateTask(id) { task ->
            if (task.status.isTerminal) task else task.copy(status = TaskStatus.CANCELLED)
        }
        synchronized(conflictLock) {
            gates.remove(id)?.cancel()
            bulkDecisions.remove(id)
        }
        if (_activeConflict.value?.taskId == id) _activeConflict.value = null
    }

    /** Remove do estado tarefas COMPLETED/FAILED/CANCELLED. */
    fun clearFinished() {
        _tasks.update { list -> list.filterNot { it.status.isTerminal } }
    }

    // ---------------------------------------------------------------- conflitos

    /**
     * Bloqueia até a UI resolver o conflito da tarefa [taskId]. Se já existir
     * decisão "aplicar a todos" para a tarefa, retorna na hora. Devolve a
     * resolução escolhida (ou lança [kotlinx.coroutines.CancellationException]
     * se a tarefa for cancelada enquanto espera).
     */
    suspend fun waitForConflictResolution(taskId: String, info: ConflictInfo): ConflictResolution {
        val gate = CompletableDeferred<Pair<ConflictResolution, Boolean>>()
        synchronized(conflictLock) {
            if (taskById(taskId)?.status == TaskStatus.CANCELLED) {
                throw CancellationException("Tarefa cancelada")
            }
            bulkDecisions[taskId]?.let { return it }
            gates[taskId] = gate
        }
        _activeConflict.value = info
        val (resolution, applyToAll) = try {
            gate.await()
        } finally {
            synchronized(conflictLock) { gates.remove(taskId) }
        }
        if (applyToAll) {
            synchronized(conflictLock) { bulkDecisions[taskId] = resolution }
        }
        if (_activeConflict.value == info) _activeConflict.value = null
        return resolution
    }

    /**
     * Resolve o conflito pendente da tarefa [taskId]. Com [applyToAll] = true,
     * a mesma decisão vale para os próximos conflitos da tarefa (sem prompt).
     */
    fun resolveConflict(taskId: String, resolution: ConflictResolution, applyToAll: Boolean) {
        val gate = synchronized(conflictLock) {
            if (applyToAll) bulkDecisions[taskId] = resolution
            gates[taskId]
        }
        gate?.complete(resolution to applyToAll)
        val conflict = _activeConflict.value
        if (conflict != null && conflict.taskId == taskId) _activeConflict.value = null
    }
}