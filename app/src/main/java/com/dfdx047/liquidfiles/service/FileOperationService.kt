// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.service

import com.dfdx047.liquidfiles.data.io.ProgressThrottle
import com.dfdx047.liquidfiles.data.io.SpeedMeter
import com.dfdx047.liquidfiles.data.io.TransferIo
import java.io.FileInputStream
import java.io.FileOutputStream
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.dfdx047.liquidfiles.R
import com.dfdx047.liquidfiles.data.apps.InstalledAppsRepository
import com.dfdx047.liquidfiles.data.archive.ArchiveProgress
import com.dfdx047.liquidfiles.data.archive.ArchiveProgressListener
import com.dfdx047.liquidfiles.data.archive.JvmArchiveEngine
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.BackendRouter
import com.dfdx047.liquidfiles.data.backend.FileBackend
import com.dfdx047.liquidfiles.data.backend.saf.SafFileBackend
import com.dfdx047.liquidfiles.data.cloud.CloudFileBackend
import com.dfdx047.liquidfiles.data.network.FtpFileBackend
import com.dfdx047.liquidfiles.data.network.SmbFileBackend
import com.dfdx047.liquidfiles.data.tasks.ConflictInfo
import com.dfdx047.liquidfiles.data.tasks.ConflictResolution
import com.dfdx047.liquidfiles.data.tasks.FileTask
import com.dfdx047.liquidfiles.data.tasks.NotificationDecision
import com.dfdx047.liquidfiles.data.tasks.TaskNotificationDecider
import com.dfdx047.liquidfiles.data.tasks.TaskQueueManager
import com.dfdx047.liquidfiles.data.tasks.TaskStatus
import com.dfdx047.liquidfiles.data.tasks.TaskType
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.i18n.xmlString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Etapa 3A — Serviço foreground (dataSync) que consome a fila do
 * [TaskQueueManager] em [Dispatchers.IO]:
 *
 *  - COPY/MOVE/DELETE com progresso contínuo (bytes, velocidade B/s e item
 *    atual) espelhado numa notificação persistente com barra de progresso e
 *    ação "Cancelar";
 *  - EXTRACT/COMPRESS delegados ao [JvmArchiveEngine] (Etapa 4C): o
 *    [ArchiveProgressListener] do motor espelha progresso na fila (e, via
 *    collector, na notificação) e aborta a operação quando a tarefa é
 *    cancelada;
 *  - pausa/retomada e cancelamento limpo verificados no loop de cópia
 *    (cancelamento remove o arquivo parcial inacabado);
 *  - conflitos no destino pausam a tarefa em [TaskStatus.WAITING_CONFLICT]
 *    até [TaskQueueManager.resolveConflict] (REPLACE/SKIP/KEEP_BOTH/MERGE,
 *    com opção "aplicar a todos" da mesma tarefa);
 *  - [stopSelf] automático quando não sobram tarefas ativas/na fila.
 */
class FileOperationService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var workerJob: Job? = null
    private var collectorJob: Job? = null

    /** Id da tarefa em execução neste worker (evita re-picke após resume). */
    @Volatile
    private var runningTaskId: String? = null

    private val notifLock = Any()

    @Volatile
    private var stopping: Boolean = false

    private var lastNotifAt: Long = 0L
    private var lastNotifTaskId: String? = null
    private var lastNotifStatus: TaskStatus? = null

    private val router by lazy { BackendRouter(applicationContext) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            // Ação "Cancelar" da notificação: aborta todas as tarefas ativas.
            TaskQueueManager.tasks.value
                .filter { it.status.isActive }
                .forEach { TaskQueueManager.cancelTask(it.id) }
            // Se não há worker ativo (ex.: notificação residual), remove imediatamente.
            if (workerJob?.isActive != true || !TaskQueueManager.hasActiveTasks()) {
                stopSelfSafely()
            } else {
                // Exibe feedback "Cancelando…" enquanto o loop aborta e limpa parciais.
                synchronized(notifLock) {
                    if (!stopping) {
                        val manager = getSystemService(NotificationManager::class.java)
                        runCatching {
                            manager?.notify(
                                NOTIFICATION_ID,
                                buildCancellingNotification(),
                            )
                        }
                    }
                }
            }
            return START_NOT_STICKY
        }

        // Entra em foreground imediatamente (exigência do startForegroundService)
        synchronized(notifLock) {
            stopping = false
            lastNotifAt = 0L
            lastNotifTaskId = null
            lastNotifStatus = null
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(null, 0),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        }

        if (collectorJob?.isActive != true) {
            collectorJob = scope.launch {
                TaskQueueManager.tasks.collect { renderNotification(it) }
            }
        }
        if (workerJob?.isActive != true) {
            workerJob = scope.launch { workerLoop() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        synchronized(notifLock) {
            stopping = true
            collectorJob?.cancel()
            collectorJob = null
            dismissNotificationLocked()
        }
        scope.cancel()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- worker

    private suspend fun workerLoop() {
        try {
            while (currentCoroutineContext().isActive) {
                val task = TaskQueueManager.nextQueuedTask()
                    ?.takeIf { it.id != runningTaskId }
                if (task == null) {
                    if (!TaskQueueManager.hasActiveTasks()) {
                        return
                    }
                    delay(400)
                    continue
                }
                runTask(task)
                if (!TaskQueueManager.hasActiveTasks()) {
                    return
                }
            }
        } finally {
            // Garantia absoluta: ao finalizar, falhar ou cancelar a fila,
            // sempre remove o estado foreground e cancela a notificação.
            stopSelfSafely()
        }
    }

    private suspend fun runTask(task: FileTask) {
        runningTaskId = task.id
        val ctx = TaskContext()
        try {
            TaskQueueManager.updateTask(task.id) {
                it.copy(status = TaskStatus.RUNNING, error = null)
            }
            val error = runCatching { executeTask(task, ctx) }.exceptionOrNull()
            val current = TaskQueueManager.taskById(task.id)
            val finalStatus = when {
                current == null || current.status == TaskStatus.CANCELLED || error is TaskCancelledException || error is CancellationException ->
                    TaskStatus.CANCELLED
                error != null -> TaskStatus.FAILED
                else -> TaskStatus.COMPLETED
            }
            // Limpa runningTaskId ANTES de publicar o estado terminal para que
            // nenhum callback/collector republica a notificação em 100%.
            runningTaskId = null
            TaskQueueManager.updateTask(task.id) { t ->
                t.copy(
                    status = finalStatus,
                    error = if (finalStatus == TaskStatus.FAILED) error?.let { it.message ?: it.toString() } else null,
                    progress = if (finalStatus == TaskStatus.COMPLETED) 1f else t.progress,
                    speedBytesPerSec = 0L,
                    currentItemName = if (finalStatus == TaskStatus.COMPLETED || t.bytesProcessed == 0L) "" else t.currentItemName,
                    conflict = null,
                )
            }
        } finally {
            runningTaskId = null
        }
    }

    private suspend fun executeTask(task: FileTask, ctx: TaskContext) {
        when (task.type) {
            TaskType.COPY -> transferSources(task, ctx, move = false)
            TaskType.MOVE -> transferSources(task, ctx, move = true)
            TaskType.DELETE -> deleteSources(task, ctx)
            TaskType.EXTRACT -> extractArchive(task, ctx)
            TaskType.COMPRESS -> compressArchive(task, ctx)
            TaskType.BACKUP_APPS -> executeAppBatch(task, ctx, AppBatchOp.BACKUP)
            TaskType.UNINSTALL_APPS -> executeAppBatch(task, ctx, AppBatchOp.UNINSTALL)
            TaskType.CLEAR_CACHE_APPS -> executeAppBatch(task, ctx, AppBatchOp.CLEAR_CACHE)
        }
    }

    private enum class AppBatchOp { BACKUP, UNINSTALL, CLEAR_CACHE }

    private suspend fun executeAppBatch(task: FileTask, ctx: TaskContext, op: AppBatchOp) {
        val pkgs = task.sourcePaths
        val total = pkgs.size.toLong().coerceAtLeast(1L)
        TaskQueueManager.updateTask(task.id) { it.copy(totalBytes = total, bytesProcessed = 0L, progress = 0f, countsItems = true) }
        pkgs.forEachIndexed { index, pkg ->
            ensureRunning(task.id, ctx)
            TaskQueueManager.updateTask(task.id) { it.copy(currentItemName = pkg) }
            when (op) {
                AppBatchOp.BACKUP -> {
                    val path = InstalledAppsRepository.backupApk(applicationContext, pkg) { detail ->
                        TaskQueueManager.updateTask(task.id) { it.copy(currentItemName = "$pkg · $detail") }
                    }
                    if (path == null) error(
                        tr(
                            "Falha no backup de $pkg",
                            "Failed to back up $pkg",
                            "Error al respaldar $pkg",
                        ),
                    )
                }
                AppBatchOp.UNINSTALL -> {
                    InstalledAppsRepository.uninstall(applicationContext, pkg)
                }
                AppBatchOp.CLEAR_CACHE -> {
                    InstalledAppsRepository.clearCache(pkg)
                }
            }
            val done = (index + 1).toLong()
            TaskQueueManager.updateTask(task.id) { t ->
                t.copy(
                    bytesProcessed = done,
                    totalBytes = total,
                    progress = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                    currentItemName = pkg,
                )
            }
        }
    }

    // ------------------------------------------------------------ COPY / MOVE

    private suspend fun transferSources(task: FileTask, ctx: TaskContext, move: Boolean) {
        val created = mutableListOf<FileBackend>()
        fun ownedBackendFor(path: String): FileBackend? {
            val backend = backendFor(path) ?: return null
            created += backend
            return backend
        }
        fun ownedBackendFor(mode: BackendMode, safRootId: String?): FileBackend? {
            val backend = runCatching { router.backendFor(mode, safRootId) }.getOrNull() ?: return null
            created += backend
            return backend
        }
        try {
            val destBackend = (if (task.destMode != null) {
                ownedBackendFor(task.destMode, task.destSafRootId)
            } else {
                ownedBackendFor(task.destPath)
            }) ?: error(
                tr(
                    "Backend de destino indisponível (${task.destPath})",
                    "Destination backend unavailable (${task.destPath})",
                    "Backend de destino no disponible (${task.destPath})",
                ),
            )
            val destStat = destBackend.stat(task.destPath)
            if (destStat != null && !destStat.isDirectory) {
                error(
                    tr(
                        "O destino ${task.destPath} existe e não é uma pasta",
                        "Destination ${task.destPath} exists and is not a folder",
                        "El destino ${task.destPath} existe y no es una carpeta",
                    ),
                )
            }
            if (destStat == null && !destBackend.mkdir(task.destPath)) {
                error(
                    tr(
                        "Falha ao criar a pasta de destino ${task.destPath}",
                        "Failed to create destination folder ${task.destPath}",
                        "Error al crear la carpeta de destino ${task.destPath}",
                    ),
                )
            }

            val sources = task.sourcePaths.mapNotNull { path ->
                val backend = if (task.sourceMode != null) {
                    ownedBackendFor(task.sourceMode, task.sourceSafRootId)
                } else {
                    ownedBackendFor(path)
                } ?: return@mapNotNull null
                backend.stat(path)?.let { backend to it }
            }
            if (sources.isEmpty()) error(
                tr(
                    "Nenhuma fonte existente (${task.sourcePaths.joinToString()})",
                    "No existing source found (${task.sourcePaths.joinToString()})",
                    "No se encontró ningún origen existente (${task.sourcePaths.joinToString()})",
                ),
            )

            // MOVER no mesmo volume local: rename(2) atômico, sem percorrer a
            // árvore para somar tamanhos nem copiar bytes. Só cai no fluxo
            // completo (conflito, outro volume, outro backend) o que sobrar.
            val pending = if (move) {
                sources.filter { (backend, entry) -> !tryFastLocalRename(backend, entry, destBackend, task.destPath) }
            } else {
                sources
            }
            if (pending.isEmpty()) {
                TaskQueueManager.updateTask(task.id) {
                    it.copy(
                        totalBytes = sources.size.toLong(),
                        bytesProcessed = sources.size.toLong(),
                        progress = 1f,
                        countsItems = true,
                    )
                }
                return
            }

            TaskQueueManager.updateTask(task.id) {
                it.copy(
                    totalBytes = 0L,
                    bytesProcessed = 0L,
                    progress = 0f,
                    currentItemName = tr("Calculando tamanho…", "Calculating size…", "Calculando tamaño…"),
                )
            }
            val sourceSizes = pending.map { (backend, entry) -> totalSizeOf(backend, entry) }
            val byteTotal = sourceSizes.sum()
            val countMode = byteTotal <= 0L
            val effectiveTotal = if (countMode) pending.size.toLong().coerceAtLeast(1L) else byteTotal
            TaskQueueManager.updateTask(task.id) {
                it.copy(totalBytes = effectiveTotal, bytesProcessed = 0L, progress = 0f, countsItems = countMode)
            }

            pending.forEachIndexed { index, (backend, entry) ->
                processItem(
                    task = task,
                    ctx = ctx,
                    srcBackend = backend,
                    src = entry,
                    dstBackend = destBackend,
                    dstDir = task.destPath,
                    move = move,
                    precomputedSize = sourceSizes[index],
                    countMode = countMode,
                )
            }
        } finally {
            created.forEach { backend -> runCatching { backend.close() } }
        }
    }

    /**
     * Mover rápido: só para LOCAL→LOCAL sem conflito no destino. `File.renameTo`
     * é atômico no mesmo sistema de arquivos e falha (EXDEV) entre volumes —
     * nesse caso devolve `false` e o item segue para cópia+remoção com progresso.
     */
    private suspend fun tryFastLocalRename(
        srcBackend: FileBackend,
        src: BackendEntry,
        dstBackend: FileBackend,
        dstDir: String,
    ): Boolean {
        if (srcBackend.mode != BackendMode.LOCAL || !sameNamespace(srcBackend, dstBackend)) return false
        val target = joinPathFor(dstBackend, dstDir, src.name)
        if (isSamePath(srcBackend, src.path, dstBackend, target)) return true
        if (src.isDirectory && isDescendantPath(srcBackend, src.path, dstBackend, target)) return false
        if (dstBackend.stat(target) != null) return false
        return runCatching { dstBackend.rename(src.path, target) }.getOrDefault(false)
    }

    /**
     * Copia/move [src] para dentro de [dstDir] lidando com conflito de nome,
     * recursão de pastas, pausa/cancelamento e progresso. MOVE cross-backend
     * copia por streams e depois apaga a origem.
     */
    private suspend fun processItem(
        task: FileTask,
        ctx: TaskContext,
        srcBackend: FileBackend,
        src: BackendEntry,
        dstBackend: FileBackend,
        dstDir: String,
        move: Boolean,
        precomputedSize: Long? = null,
        countMode: Boolean = false,
    ): Boolean {
        ensureRunning(task.id, ctx)
        var targetPath = joinPathFor(dstBackend, dstDir, src.name)

        if (src.isDirectory && !src.isSymlink && isDescendantPath(srcBackend, src.path, dstBackend, targetPath)) {
            error(
                tr(
                    "Não é possível copiar ou mover uma pasta para dentro de si mesma (${src.name})",
                    "Cannot copy or move a folder into itself (${src.name})",
                    "No se puede copiar o mover una carpeta dentro de sí misma (${src.name})",
                ),
            )
        }

        if (isSamePath(srcBackend, src.path, dstBackend, targetPath)) {
            if (move) return true
            targetPath = uniqueDestinationPath(dstBackend, dstDir, src.name)
        }

        // ---- conflito: já existe algo no caminho de destino?
        var resolution: ConflictResolution? = null
        val existing = dstBackend.stat(targetPath)
        if (existing != null) {
            val info = ConflictInfo(
                taskId = task.id,
                sourceName = src.name,
                sourcePath = src.path,
                sourceSize = src.size,
                sourceModified = src.lastModified,
                destPath = existing.path,
                destSize = existing.size,
                destModified = existing.lastModified,
                isDirectory = src.isDirectory,
            )
            TaskQueueManager.updateTask(task.id) {
                it.copy(status = TaskStatus.WAITING_CONFLICT, conflict = info, currentItemName = src.name)
            }
            resolution = TaskQueueManager.waitForConflictResolution(task.id, info)
            TaskQueueManager.updateTask(task.id) { it.copy(status = TaskStatus.RUNNING, conflict = null) }
            when (resolution) {
                ConflictResolution.SKIP -> return false
                ConflictResolution.REPLACE -> runCatching { dstBackend.delete(targetPath) }
                ConflictResolution.KEEP_BOTH ->
                    targetPath = uniqueDestinationPath(dstBackend, dstDir, src.name)
                ConflictResolution.MERGE ->
                    // Só faz sentido para duas pastas; caso contrário, sobrescreve.
                    if (!(src.isDirectory && existing.isDirectory)) {
                        runCatching { dstBackend.delete(targetPath) }
                    }
            }
        }

        val size = (precomputedSize ?: src.size).coerceAtLeast(0L)

        // ---- MOVE LOCAL: rename atômico; se falhar (outro volume), segue para
        // cópia em streaming com progresso/cancelamento + remoção da origem.
        if (move && srcBackend.mode == BackendMode.LOCAL && sameNamespace(srcBackend, dstBackend) &&
            resolution != ConflictResolution.MERGE &&
            runCatching { dstBackend.rename(src.path, targetPath) }.getOrDefault(false)
        ) {
            ctx.bytesProcessed += if (countMode) 1L else size
            publishProgress(task.id, ctx, src.name, force = true)
            return true
        }

        // ---- MOVE no mesmo espaço de nomes (root/shizuku/adb/smb…): mv nativo
        // (exceto MERGE em pastas existentes)
        if (move && srcBackend.mode != BackendMode.LOCAL && sameNamespace(srcBackend, dstBackend) &&
            dstBackend.mode != BackendMode.SAF && resolution != ConflictResolution.MERGE
        ) {
            if (!dstBackend.move(src.path, targetPath)) error(
                tr("Falha ao mover ${src.path}", "Failed to move ${src.path}", "Error al mover ${src.path}"),
            )
            ctx.bytesProcessed += if (countMode) 1L else size
            publishProgress(task.id, ctx, src.name, force = true)
            return true
        }

        if (src.isDirectory) {
            val createdHere = dstBackend.stat(targetPath) == null
            if (createdHere && !dstBackend.mkdir(targetPath)) {
                error(
                    tr(
                        "Falha ao criar a pasta $targetPath",
                        "Failed to create folder $targetPath",
                        "Error al crear la carpeta $targetPath",
                    ),
                )
            }
            var allChildrenProcessed = true
            try {
                for (child in srcBackend.list(src.path)) {
                    if (!processItem(task, ctx, srcBackend, child, dstBackend, targetPath, move, countMode = countMode)) {
                        allChildrenProcessed = false
                    }
                }
            } catch (t: Throwable) {
                // Cancelado/falhou: não deixa para trás a pasta vazia criada aqui.
                if (createdHere) {
                    runCatching {
                        if (dstBackend.list(targetPath).isEmpty()) dstBackend.delete(targetPath)
                    }
                }
                throw t
            }
            if (move && allChildrenProcessed) srcBackend.delete(src.path)
            return allChildrenProcessed
        } else {
            copyFileWithProgress(task, ctx, srcBackend, src.path, dstBackend, targetPath, src.name, countMode)
            if (countMode) {
                ctx.bytesProcessed += 1L
                publishProgress(task.id, ctx, src.name, force = true)
            }
            if (move) srcBackend.delete(src.path)
            return true
        }
    }

    private fun sameNamespace(a: FileBackend, b: FileBackend): Boolean {
        if (a.mode != b.mode) return false
        return when (a.mode) {
            BackendMode.SAF -> {
                val safA = a as? SafFileBackend
                val safB = b as? SafFileBackend
                safA != null && safB != null && safA.treeUri == safB.treeUri
            }
            BackendMode.SMB -> {
                val smbA = a as? SmbFileBackend
                val smbB = b as? SmbFileBackend
                smbA != null && smbB != null && smbA.server.id == smbB.server.id
            }
            BackendMode.FTP -> {
                val ftpA = a as? FtpFileBackend
                val ftpB = b as? FtpFileBackend
                ftpA != null && ftpB != null && ftpA.server.id == ftpB.server.id
            }
            BackendMode.CLOUD -> {
                val cloudA = a as? CloudFileBackend
                val cloudB = b as? CloudFileBackend
                cloudA != null && cloudB != null && cloudA.account.id == cloudB.account.id
            }
            else -> true
        }
    }

    private fun normalizePathForCompare(backend: FileBackend, path: String): String = when (backend.mode) {
        BackendMode.SAF, BackendMode.SMB -> path.trim('/')
        else -> path.trimEnd('/').ifEmpty { "/" }
    }

    private fun isSamePath(
        srcBackend: FileBackend,
        srcPath: String,
        dstBackend: FileBackend,
        dstPath: String,
    ): Boolean {
        if (!sameNamespace(srcBackend, dstBackend)) return false
        return normalizePathForCompare(srcBackend, srcPath) == normalizePathForCompare(dstBackend, dstPath)
    }

    private fun isDescendantPath(
        srcBackend: FileBackend,
        srcPath: String,
        dstBackend: FileBackend,
        dstPath: String,
    ): Boolean {
        if (!sameNamespace(srcBackend, dstBackend)) return false
        val normSrc = normalizePathForCompare(srcBackend, srcPath)
        val normDst = normalizePathForCompare(dstBackend, dstPath)
        if (normSrc.isEmpty()) return (srcBackend.mode == BackendMode.SAF || srcBackend.mode == BackendMode.SMB) && normDst.isNotEmpty()
        if (normSrc == "/") return normDst != "/"
        return normDst.startsWith("$normSrc/")
    }

    /** Copia um arquivo (canal ou buffer de 1 MB) com progresso/velocidade e cancelamento limpo. */
    private suspend fun copyFileWithProgress(
        task: FileTask,
        ctx: TaskContext,
        srcBackend: FileBackend,
        srcPath: String,
        dstBackend: FileBackend,
        dstPath: String,
        displayName: String,
        countMode: Boolean = false,
    ) {
        val input = srcBackend.openInputStream(srcPath) ?: error(
            tr("Falha ao abrir $srcPath", "Failed to open $srcPath", "Error al abrir $srcPath"),
        )
        val output = dstBackend.openOutputStream(dstPath) ?: run {
            input.close()
            error(
                tr("Falha ao criar $dstPath", "Failed to create $dstPath", "Error al crear $dstPath"),
            )
        }
        publishProgress(task.id, ctx, displayName, force = true)
        fun account(n: Long) {
            // Em modo contagem o progresso é por item (somado em processItem).
            if (!countMode) ctx.bytesProcessed += n
            ctx.speedMeter.add(n)
            ctx.speed = ctx.speedMeter.bytesPerSecond
            publishProgress(task.id, ctx, displayName)
        }
        try {
            input.use { i ->
                output.use { o ->
                    // Arquivo→arquivo: FileChannel.transferTo (sendfile no
                    // kernel, sem passar pelo heap) em blocos de 8 MB, com
                    // progresso e Cancelar checados entre os blocos.
                    val inCh = (i as? FileInputStream)?.channel
                    val outCh = (o as? FileOutputStream)?.channel
                    var copiedByChannel = 0L
                    if (inCh != null && outCh != null) {
                        val size = runCatching { inCh.size() }.getOrDefault(-1L)
                        while (size > 0L && copiedByChannel < size) {
                            ensureRunning(task.id, ctx)
                            val n = inCh.transferTo(
                                copiedByChannel,
                                minOf(TransferIo.CHANNEL_CHUNK, size - copiedByChannel),
                                outCh,
                            )
                            if (n <= 0L) break
                            copiedByChannel += n
                            account(n)
                        }
                        // Se o canal parou antes (raro), o stream continua dali.
                        if (copiedByChannel > 0L) inCh.position(copiedByChannel)
                    }
                    val buffer = ByteArray(TransferIo.BUFFER_SIZE)
                    while (true) {
                        ensureRunning(task.id, ctx)
                        val read = i.read(buffer)
                        if (read < 0) break
                        o.write(buffer, 0, read)
                        account(read.toLong())
                    }
                    o.flush()
                }
            }
        } catch (t: Throwable) {
            // Falha ou cancelamento no meio do stream: remove o parcial inacabado.
            runCatching { dstBackend.delete(dstPath) }
            throw t
        } finally {
            publishProgress(task.id, ctx, displayName, force = true)
        }
    }

    // ------------------------------------------------- EXTRACT / COMPRESS

    /**
     * Extrai o arquivo de [task.sourcePaths] com o [JvmArchiveEngine], usando
     * as [FileTask.extractOptions] (destino, senha, in-place, verificação
     * prévia e retomada por journal). O progresso do motor é espelhado na
     * fila pela [ArchiveProgressBridge]; o cancelamento aborta a operação.
     */
    private suspend fun extractArchive(task: FileTask, ctx: TaskContext) {
        val options = task.extractOptions
            ?: error(
                tr(
                    "Tarefa de extração sem ExtractOptions (${task.id})",
                    "Extract task missing ExtractOptions (${task.id})",
                    "Tarea de extracción sin ExtractOptions (${task.id})",
                ),
            )
        val archivePath = task.sourcePaths.firstOrNull()
            ?: error(
                tr(
                    "Tarefa de extração sem arquivo de origem (${task.id})",
                    "Extract task missing source archive (${task.id})",
                    "Tarea de extracción sin archivo de origen (${task.id})",
                ),
            )
        ensureRunning(task.id, ctx)
        TaskQueueManager.updateTask(task.id) {
            it.copy(
                totalBytes = 0L,
                bytesProcessed = 0L,
                progress = 0f,
                currentItemName = tr("Preparando…", "Preparing…", "Preparando…"),
            )
        }
        JvmArchiveEngine().extract(archivePath, options, ArchiveProgressBridge(task.id))
        ensureRunning(task.id, ctx)
    }

    /**
     * Compacta [task.sourcePaths] em [task.destPath] com o [JvmArchiveEngine],
     * usando as [FileTask.compressOptions] (formato, nível, senha e flags).
     */
    private suspend fun compressArchive(task: FileTask, ctx: TaskContext) {
        val options = task.compressOptions
            ?: error(
                tr(
                    "Tarefa de compactação sem CompressOptions (${task.id})",
                    "Compress task missing CompressOptions (${task.id})",
                    "Tarea de compresión sin CompressOptions (${task.id})",
                ),
            )
        ensureRunning(task.id, ctx)
        TaskQueueManager.updateTask(task.id) {
            it.copy(
                totalBytes = 0L,
                bytesProcessed = 0L,
                progress = 0f,
                currentItemName = tr("Preparando…", "Preparing…", "Preparando…"),
            )
        }
        JvmArchiveEngine().compress(
            task.sourcePaths,
            task.destPath,
            options,
            ArchiveProgressBridge(task.id),
        )
        ensureRunning(task.id, ctx)
    }

    // ---------------------------------------------------------------- DELETE

    private suspend fun deleteSources(task: FileTask, ctx: TaskContext) {
        val created = mutableListOf<FileBackend>()
        fun ownedBackendFor(path: String): FileBackend? {
            val backend = backendFor(path) ?: return null
            created += backend
            return backend
        }
        fun ownedBackendFor(mode: BackendMode, safRootId: String?): FileBackend? {
            val backend = runCatching { router.backendFor(mode, safRootId) }.getOrNull() ?: return null
            created += backend
            return backend
        }
        try {
            val explicitBackend = task.sourceMode?.let { ownedBackendFor(it, task.sourceSafRootId) }
            val sources = task.sourcePaths.mapNotNull { path ->
                val backend = explicitBackend ?: ownedBackendFor(path) ?: return@mapNotNull null
                backend.stat(path)?.let { backend to it }
            }
            if (sources.isEmpty()) error(
                tr(
                    "Nenhuma fonte existente (${task.sourcePaths.joinToString()})",
                    "No existing source found (${task.sourcePaths.joinToString()})",
                    "No se encontró ningún origen existente (${task.sourcePaths.joinToString()})",
                ),
            )
            val total = sources.sumOf { (backend, entry) -> totalSizeOf(backend, entry) }
            TaskQueueManager.updateTask(task.id) { it.copy(totalBytes = total, progress = 0f) }
            for ((backend, entry) in sources) {
                deleteRecursive(task, ctx, backend, entry)
            }
        } finally {
            created.forEach { backend -> runCatching { backend.close() } }
        }
    }

    private suspend fun deleteRecursive(
        task: FileTask,
        ctx: TaskContext,
        backend: FileBackend,
        entry: BackendEntry,
    ) {
        ensureRunning(task.id, ctx)
        if (entry.isDirectory) {
            for (child in backend.list(entry.path)) {
                deleteRecursive(task, ctx, backend, child)
            }
            backend.delete(entry.path)
        } else {
            backend.delete(entry.path)
            ctx.bytesProcessed += entry.size.coerceAtLeast(0L)
            publishProgress(task.id, ctx, entry.name, force = true)
        }
    }

    // ------------------------------------------------- pausa/cancelamento/conflito

    /**
     * Verificação de estado no loop de cópia: espera enquanto PAUSED (sem
     * travar o serviço) e aborta com [TaskCancelledException] quando a tarefa
     * foi cancelada (o chamador remove o arquivo parcial).
     */
    private suspend fun ensureRunning(taskId: String, ctx: TaskContext) {
        while (true) {
            val status = TaskQueueManager.taskById(taskId)?.status
            when (status) {
                null, TaskStatus.CANCELLED -> throw TaskCancelledException()
                TaskStatus.PAUSED -> {
                    ctx.speed = 0L
                    ctx.speedMeter.reset()
                    delay(250)
                }
                TaskStatus.QUEUED -> {
                    TaskQueueManager.updateTask(taskId) { t ->
                        if (t.status == TaskStatus.QUEUED) t.copy(status = TaskStatus.RUNNING) else t
                    }
                    return
                }
                else -> return
            }
        }
    }

    private fun publishProgress(
        taskId: String,
        ctx: TaskContext,
        currentItem: String?,
        force: Boolean = false,
    ) {
        val total = TaskQueueManager.taskById(taskId)?.totalBytes ?: 0L
        if (!ctx.throttle.shouldEmit(ctx.bytesProcessed, total, force)) return
        TaskQueueManager.updateTask(taskId) { t ->
            if (t.status.isTerminal) return@updateTask t
            val progress = if (t.totalBytes > 0) {
                (ctx.bytesProcessed.toFloat() / t.totalBytes).coerceIn(0f, 1f)
            } else {
                0f
            }
            t.copy(
                bytesProcessed = ctx.bytesProcessed,
                progress = progress,
                speedBytesPerSec = ctx.speed,
                currentItemName = currentItem ?: t.currentItemName,
            )
        }
    }

    // ---------------------------------------------------------------- helpers

    /** Backend adequado ao caminho via heurística do [BackendRouter]. */
    private fun backendFor(path: String): FileBackend? = runCatching {
        router.backendFor(router.routeFor(path))
    }.getOrNull()

    private suspend fun totalSizeOf(backend: FileBackend, entry: BackendEntry): Long =
        if (entry.isDirectory) {
            runCatching { backend.list(entry.path).sumOf { totalSizeOf(backend, it) } }
                .getOrDefault(0L)
        } else {
            entry.size.coerceAtLeast(0L)
        }

    /** Nome livre no diretório de destino: "arq.txt" → "arq (1).txt", "arq (2).txt"… */
    private suspend fun uniqueDestinationPath(
        backend: FileBackend,
        dir: String,
        name: String,
    ): String {
        val existing = runCatching { backend.list(dir).map { it.name } }
            .getOrDefault(emptyList())
            .toMutableSet()
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var candidate = name
        var i = 1
        while (candidate in existing) {
            candidate = "$base ($i)$ext"
            i++
        }
        return joinPathFor(backend, dir, candidate)
    }

    private fun joinPathFor(backend: FileBackend, dir: String, name: String): String =
        if (backend.mode == BackendMode.SAF || backend.mode == BackendMode.SMB) {
            if (dir.isEmpty()) name else "${dir.trimEnd('/')}/$name"
        } else {
            if (dir.isEmpty() || dir == "/") "/$name" else "${dir.trimEnd('/')}/$name"
        }

    private fun dismissNotificationLocked() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        runCatching {
            getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
    }

    private fun stopSelfSafely() {
        synchronized(notifLock) {
            stopping = true
            collectorJob?.cancel()
            collectorJob = null
            dismissNotificationLocked()
        }
        stopSelf()
    }

    // ------------------------------------------------------------ notificação

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            tr("Tarefas em segundo plano", "Background tasks", "Tareas en segundo plano"),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = tr(
                "Progresso de cópias, movimentos e exclusões em segundo plano",
                "Progress of background copies, moves, and deletions",
                "Progreso de copias, movimientos y eliminaciones en segundo plano",
            )
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    /** Collector do estado da fila → notificação persistente sincronizada via [notifLock]. */
    private fun renderNotification(tasks: List<FileTask>) {
        synchronized(notifLock) {
            val now = System.currentTimeMillis()
            when (
                val decision = TaskNotificationDecider.decide(
                    tasks = tasks,
                    stopping = stopping,
                    nowMs = now,
                    lastNotifAt = lastNotifAt,
                    lastTaskId = lastNotifTaskId,
                    lastStatus = lastNotifStatus,
                )
            ) {
                NotificationDecision.Dismiss -> {
                    dismissNotificationLocked()
                }
                NotificationDecision.ThrottleSkip -> Unit
                is NotificationDecision.Show -> {
                    lastNotifAt = now
                    lastNotifTaskId = decision.activeTask?.id
                    lastNotifStatus = decision.activeTask?.status
                    val manager = getSystemService(NotificationManager::class.java) ?: return
                    runCatching {
                        manager.notify(
                            NOTIFICATION_ID,
                            buildNotification(decision.activeTask, decision.queuedCount),
                        )
                    }
                }
            }
        }
    }

    private fun buildCancellingNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("LiquidFiles")
            .setContentText(applicationContext.xmlString(R.string.notif_cancelling))
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    private fun buildNotification(running: FileTask?, queuedCount: Int): Notification {
        val isIndeterminate = running == null || running.isIndeterminate
        val pct = if (running != null && !isIndeterminate) {
            "${(running.progress.coerceIn(0f, 1f) * 100).toInt()}%"
        } else {
            ""
        }
        val text = when {
            running == null ->
                if (queuedCount > 0) {
                    tr(
                        "$queuedCount tarefa(s) na fila",
                        "$queuedCount task(s) queued",
                        "$queuedCount tarea(s) en cola",
                    )
                } else {
                    tr("Preparando…", "Preparing…", "Preparando…")
                }
            running.status == TaskStatus.WAITING_CONFLICT ->
                tr(
                    "Aguardando decisão de conflito: ${running.currentItemName}",
                    "Waiting for conflict decision: ${running.currentItemName}",
                    "Esperando decisión de conflicto: ${running.currentItemName}",
                )
            running.status == TaskStatus.PAUSED ->
                tr(
                    "Pausada — ${running.currentItemName}",
                    "Paused — ${running.currentItemName}",
                    "Pausada — ${running.currentItemName}",
                ).trim()
            else -> listOf(
                running.currentItemName.ifBlank { tr("Preparando…", "Preparing…", "Preparando…") },
                pct,
                formatSpeed(running.speedBytesPerSec),
            ).filter { it.isNotBlank() }.joinToString(" · ")
        }
        val cancelIntent = Intent(this, FileOperationService::class.java).setAction(ACTION_CANCEL)
        val cancelPending = PendingIntent.getService(
            this,
            REQUEST_CANCEL,
            cancelIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(running?.title ?: "LiquidFiles")
            .setContentText(text)
            .setProgress(10_000, ((running?.progress ?: 0f).coerceIn(0f, 1f) * 10_000).toInt(), isIndeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                tr("Cancelar", "Cancel", "Cancelar"),
                cancelPending,
            )
            .build()
    }

    private fun formatSpeed(bytesPerSec: Long): String {
        val locale = Locale.getDefault()
        val kb = 1024.0
        val mb = kb * 1024
        return when {
            bytesPerSec <= 0L -> ""
            bytesPerSec < 1024L -> "$bytesPerSec B/s"
            bytesPerSec < (1024L * 1024L) -> String.format(locale, "%.1f KB/s", bytesPerSec / kb)
            else -> String.format(locale, "%.1f MB/s", bytesPerSec / mb)
        }
    }

    // ---------------------------------------------------------------- companion

    private class TaskCancelledException : CancellationException(
        tr("Tarefa cancelada", "Task cancelled", "Tarea cancelada"),
    )

    /**
     * Callback de progresso do motor de archives → fila de tarefas (Etapa 4C):
     * espelha `progress`, `bytesProcessed`, `totalBytes`, `speedBytesPerSec` e
     * `currentItemName` no [TaskQueueManager] — o collector do serviço reflete
     * tudo na notificação persistente — e aborta a operação do motor lançando
     * [TaskCancelledException] quando a tarefa é cancelada (o callback é
     * chamado de dentro dos loops de E/S do motor, então lançar aqui é a forma
     * de respeitar o cancelamento no meio da operação).
     */
    private class ArchiveProgressBridge(private val taskId: String) : ArchiveProgressListener {

        private var lastBytes = 0L
        private var lastSampleAt = 0L
        private var lastUpdateAt = 0L
        private var lastFile: String? = null
        private var speed = 0L

        override fun onProgress(progress: ArchiveProgress) {
            while (true) {
                val status = TaskQueueManager.taskById(taskId)?.status
                when (status) {
                    null, TaskStatus.CANCELLED -> throw TaskCancelledException()
                    TaskStatus.PAUSED -> {
                        if (speed != 0L) {
                            speed = 0L
                            TaskQueueManager.updateTask(taskId) { it.copy(speedBytesPerSec = 0L) }
                        }
                        Thread.sleep(200L)
                    }
                    else -> break
                }
            }
            val now = System.currentTimeMillis()
            if (lastSampleAt == 0L) {
                lastSampleAt = now
                lastBytes = progress.bytesProcessed
            }
            val elapsed = now - lastSampleAt
            if (elapsed >= 250L) {
                speed = ((progress.bytesProcessed - lastBytes) * 1000L / elapsed)
                    .coerceAtLeast(0L)
                lastBytes = progress.bytesProcessed
                lastSampleAt = now
            }
            val done = progress.totalBytes > 0L && progress.bytesProcessed >= progress.totalBytes
            val fileChanged = progress.currentFile != null && progress.currentFile != lastFile
            if (!done && !fileChanged && now - lastUpdateAt < 100L) return
            lastUpdateAt = now
            lastFile = progress.currentFile
            TaskQueueManager.updateTask(taskId) { t ->
                // Nunca sobrescreve uma tarefa já terminal/cancelada com progresso atrasado (100%).
                if (t.status.isTerminal) return@updateTask t
                val computedProgress = if (progress.totalBytes > 0L) {
                    progress.fraction
                } else {
                    t.progress
                }
                t.copy(
                    bytesProcessed = progress.bytesProcessed.coerceAtLeast(0L),
                    totalBytes = progress.totalBytes.coerceAtLeast(0L),
                    speedBytesPerSec = speed,
                    currentItemName = progress.currentFile ?: t.currentItemName,
                    progress = computedProgress,
                )
            }
        }
    }

    /** Estado mutável de progresso de UMA execução de tarefa. */
    private class TaskContext {
        val throttle = ProgressThrottle(intervalMs = 80L, minStepFraction = 0.01)
        var bytesProcessed: Long = 0L
        var speed: Long = 0L
        val speedMeter = SpeedMeter(windowMs = 500L)
    }

    companion object {
        private const val CHANNEL_ID = "liquidfiles_tasks"
        private const val NOTIFICATION_ID = 4242
        private const val REQUEST_CANCEL = 1001

        const val ACTION_CANCEL = "com.dfdx047.liquidfiles.service.FileOperationService.CANCEL"

        /** Inicia o serviço foreground (chame ao enfileirar a primeira tarefa). */
        fun start(context: Context) {
            val intent = Intent(context, FileOperationService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}