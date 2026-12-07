package com.dfdx047.liquidfiles.data.tasks

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Tipos de tarefa exibidos na fila/painel. */
enum class TaskKind(val label: String) {
    EXTRACT("Extraindo"),
    EXTRACT_IN_PLACE("Extraindo in-place"),
    COMPRESS("Compactando"),
    TEST("Testando integridade"),
    COPY("Copiando"),
    MOVE("Movendo"),
    INSTALL("Instalando"),
    BACKUP("Backup de APK"),
    UNINSTALL("Desinstalando"),
    CLEAR_CACHE("Limpando cache"),
}

enum class LegacyTaskStatus { QUEUED, RUNNING, DONE, ERROR, CANCELLED }

/** Snapshot imutável de uma tarefa para a UI. */
data class TaskState(
    val id: Long,
    val kind: TaskKind,
    val title: String,
    val detail: String = "",
    val status: LegacyTaskStatus = LegacyTaskStatus.QUEUED,
    val doneBytes: Long = 0,
    val totalBytes: Long = -1,
    val currentFile: String = "",
    val speedBps: Double = 0.0,
    val errorMessage: String? = null,
) {
    val fraction: Float
        get() = if (totalBytes > 0) (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f

    val percentText: String
        get() = if (totalBytes > 0) "${(fraction * 100).toInt()}%" else ""

    val speedText: String
        get() = if (speedBps > 0) {
            val mb = speedBps / (1024.0 * 1024.0)
            if (mb >= 1) String.format(java.util.Locale.getDefault(), "%.1f MB/s", mb)
            else String.format(java.util.Locale.getDefault(), "%.0f KB/s", speedBps / 1024.0)
        } else ""
}

class TaskCancelledException : Exception("Tarefa cancelada")

/** Callback de progresso passado ao bloco de trabalho de uma tarefa. */
class TaskProgress internal constructor(private val manager: TaskManager, val id: Long) {

    @Volatile
    internal var cancelled: Boolean = false

    fun ensureNotCancelled() {
        if (cancelled) throw TaskCancelledException()
    }

    fun report(doneBytes: Long, totalBytes: Long = -1, currentFile: String = "") {
        manager.updateProgress(id, doneBytes, totalBytes, currentFile)
    }

    fun detail(text: String) = manager.updateDetail(id, text)
}

/**
 * Fila global de tarefas pesadas (extração, compactação, cópias grandes,
 * instalações em lote). Roda em segundo plano com [TaskService] em primeiro
 * plano; a UI observa [tasks] para o painel flutuante.
 */
object TaskManager {

    private var appContext: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** No máximo 2 operações pesadas simultâneas (restrição de memória do build). */
    private val slots = Semaphore(2)

    private val nextId = AtomicLong(1)
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val progresses = ConcurrentHashMap<Long, TaskProgress>()
    private val states = ConcurrentHashMap<Long, TaskState>()
    private val lastProgressAt = ConcurrentHashMap<Long, Long>()

    private val _tasks = MutableStateFlow<List<TaskState>>(emptyList())
    val tasks: StateFlow<List<TaskState>> = _tasks.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /**
     * Enfileira uma tarefa. [work] recebe um [TaskProgress] para reportar
     * bytes/arquivo atual e checar cancelamento via [TaskProgress.ensureNotCancelled].
     * Retorna o id da tarefa.
     */
    fun submit(
        kind: TaskKind,
        title: String,
        detail: String = "",
        totalBytes: Long = -1,
        work: suspend TaskProgress.() -> Unit,
    ): Long {
        val id = nextId.getAndIncrement()
        val state = TaskState(id = id, kind = kind, title = title, detail = detail, totalBytes = totalBytes)
        states[id] = state
        publish()
        ensureService()

        val job = scope.launch {
            slots.withPermit {
                if (states[id]?.status == LegacyTaskStatus.CANCELLED) return@withPermit
                states[id] = states.getValue(id).copy(status = LegacyTaskStatus.RUNNING)
                publish()
                val progress = TaskProgress(this@TaskManager, id)
                progresses[id] = progress
                lastProgressAt[id] = System.currentTimeMillis()
                try {
                    progress.work()
                    finish(id, LegacyTaskStatus.DONE)
                } catch (_: TaskCancelledException) {
                    finish(id, LegacyTaskStatus.CANCELLED)
                } catch (t: Throwable) {
                    states[id] = states.getValue(id).copy(
                        status = LegacyTaskStatus.ERROR,
                        errorMessage = t.message ?: t.javaClass.simpleName,
                    )
                    publish()
                } finally {
                    jobs.remove(id)
                    progresses.remove(id)
                    maybeStopService()
                }
            }
        }
        jobs[id] = job
        return id
    }

    internal fun updateProgress(id: Long, doneBytes: Long, totalBytes: Long, currentFile: String) {
        val prev = states[id] ?: return
        val now = System.currentTimeMillis()
        val elapsed = (now - (lastProgressAt[id] ?: now)).coerceAtLeast(1L)
        lastProgressAt[id] = now
        val delta = (doneBytes - prev.doneBytes).coerceAtLeast(0L)
        val speed = if (delta > 0) delta * 1000.0 / elapsed else prev.speedBps * 0.7
        states[id] = prev.copy(
            doneBytes = doneBytes,
            totalBytes = if (totalBytes > 0) totalBytes else prev.totalBytes,
            currentFile = currentFile.ifBlank { prev.currentFile },
            speedBps = speed,
        )
        publish()
    }

    internal fun updateDetail(id: Long, text: String) {
        val prev = states[id] ?: return
        states[id] = prev.copy(currentFile = text)
        publish()
    }

    fun cancel(id: Long) {
        progresses[id]?.cancelled = true
        jobs[id]?.cancel()
        val prev = states[id] ?: return
        if (prev.status == LegacyTaskStatus.QUEUED || prev.status == LegacyTaskStatus.RUNNING) {
            states[id] = prev.copy(status = LegacyTaskStatus.CANCELLED, speedBps = 0.0)
            publish()
        }
    }

    fun cancelAll() {
        jobs.keys.toList().forEach { cancel(it) }
    }

    /** Remove tarefas concluídas do painel. */
    fun clearFinished() {
        val removable = _tasks.value.filter {
            it.status == LegacyTaskStatus.DONE || it.status == LegacyTaskStatus.ERROR || it.status == LegacyTaskStatus.CANCELLED
        }
        if (removable.isEmpty()) return
        removable.forEach {
            states.remove(it.id)
            lastProgressAt.remove(it.id)
        }
        publish()
    }

    private fun finish(id: Long, status: LegacyTaskStatus) {
        val prev = states[id] ?: return
        if (prev.status == LegacyTaskStatus.CANCELLED) return
        states[id] = prev.copy(
            status = status,
            speedBps = 0.0,
            doneBytes = if (status == LegacyTaskStatus.DONE && prev.totalBytes > 0) prev.totalBytes else prev.doneBytes,
        )
        publish()
    }

    private fun publish() {
        _tasks.value = states.values.sortedWith(
            compareBy<TaskState> { it.status != LegacyTaskStatus.RUNNING && it.status != LegacyTaskStatus.QUEUED }
                .thenBy { it.id }
        )
    }

    private fun ensureService() {
        val ctx = appContext ?: return
        runCatching { ctx.startForegroundService(Intent(ctx, TaskService::class.java)) }
    }

    private fun maybeStopService() {
        val active = _tasks.value.any { it.status == LegacyTaskStatus.RUNNING || it.status == LegacyTaskStatus.QUEUED }
        if (!active) {
            val ctx = appContext ?: return
            runCatching { ctx.stopService(Intent(ctx, TaskService::class.java)) }
        }
    }
}