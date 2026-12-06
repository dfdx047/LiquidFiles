package com.dfdx047.liquidfiles.data.tasks

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.dfdx047.liquidfiles.MainActivity
import com.dfdx047.liquidfiles.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Serviço em primeiro plano que mantém a fila de tarefas visível no Android:
 * notificação agregada (X/Y tarefas, progresso da ativa) atualizada a cada
 * mudança de estado no [TaskManager].
 */
class TaskService : Service() {

    private var collector: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        collector = CoroutineScope(Dispatchers.Main.immediate).launch {
            TaskManager.tasks.collect { render(it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Notificação imediata (exigência do Android ao virar foreground)
        startForegroundCompat(buildNotification(emptyList()))
        return START_STICKY
    }

    override fun onDestroy() {
        collector?.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Tarefas em segundo plano",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Progresso de extração, compactação, cópias e instalações"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun render(tasks: List<TaskState>) {
        val active = tasks.filter { it.status == LegacyTaskStatus.RUNNING || it.status == LegacyTaskStatus.QUEUED }
        val done = tasks.count { it.status == LegacyTaskStatus.DONE }
        if (active.isEmpty() && done == 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        startForegroundCompat(buildNotification(tasks))
    }

    private fun buildNotification(tasks: List<TaskState>): Notification {
        val active = tasks.filter { it.status == LegacyTaskStatus.RUNNING || it.status == LegacyTaskStatus.QUEUED }
        val finished = tasks.count { it.status == LegacyTaskStatus.DONE }
        val failed = tasks.count { it.status == LegacyTaskStatus.ERROR || it.status == LegacyTaskStatus.CANCELLED }

        val contentIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val accent = ContextCompat.getColor(this, R.color.ic_launcher_bg)
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setColor(accent)

        when {
            active.isNotEmpty() -> {
                val cur = active.firstOrNull { it.status == LegacyTaskStatus.RUNNING } ?: active.first()
                builder
                    .setContentTitle("LiquidFiles — ${active.size} tarefa(s) em andamento")
                    .setContentText(
                        buildString {
                            append(cur.title)
                            if (cur.currentFile.isNotBlank()) append(" · ").append(cur.currentFile)
                        }
                    )
                    .setProgress(
                        if (cur.totalBytes > 0) 10000 else 0,
                        (cur.fraction * 10000).toInt(),
                        cur.totalBytes <= 0,
                    )
                if (cur.speedText.isNotEmpty()) builder.setSubText(cur.speedText)
            }
            finished + failed > 0 -> {
                val parts = mutableListOf<String>()
                if (finished > 0) parts.add("$finished concluída(s)")
                if (failed > 0) parts.add("$failed falha(s)/cancelada(s)")
                builder
                    .setContentTitle("LiquidFiles — tarefas concluídas")
                    .setContentText(parts.joinToString(" · "))
                    .setProgress(0, 0, false)
            }
            else -> {
                builder
                    .setContentTitle("LiquidFiles")
                    .setContentText("Aguardando tarefas…")
                    .setProgress(0, 0, false)
            }
        }
        return builder.build()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "liquidfiles_tasks"
        const val NOTIFICATION_ID = 4201
    }
}