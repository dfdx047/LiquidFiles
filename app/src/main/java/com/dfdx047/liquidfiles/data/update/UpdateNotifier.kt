// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.dfdx047.liquidfiles.MainActivity
import com.dfdx047.liquidfiles.R
import com.dfdx047.liquidfiles.ui.i18n.xmlString

/**
 * Notificação dedicada do sistema para avisar sobre novas atualizações do
 * LiquidFiles. Ao tocar na notificação, abre o app exibindo diretamente o
 * pop-up de atualização com o changelog.
 */
object UpdateNotifier {

    const val CHANNEL_ID = "liquidfiles_updates"
    const val NOTIFICATION_ID = 4343
    const val ACTION_OPEN_UPDATE = "com.dfdx047.liquidfiles.ACTION_OPEN_UPDATE"
    const val EXTRA_VERSION_NAME = "extra_update_version"

    private const val REQUEST_OPEN_UPDATE = 4343

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.xmlString(R.string.update_notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.xmlString(R.string.update_notif_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }

    /** Exibe a notificação se a permissão `POST_NOTIFICATIONS` (Android 13+) estiver concedida. */
    fun notifyUpdateAvailable(context: Context, info: UpdateInfo): Boolean {
        val appCtx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        ensureChannel(appCtx)
        val openIntent = Intent(appCtx, MainActivity::class.java).apply {
            action = ACTION_OPEN_UPDATE
            putExtra(EXTRA_VERSION_NAME, info.versionName)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appCtx,
            REQUEST_OPEN_UPDATE,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(appCtx, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(appCtx.xmlString(R.string.update_notif_title, info.versionName))
            .setContentText(appCtx.xmlString(R.string.update_notif_text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)
            .build()

        val manager = appCtx.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching {
            manager.notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun cancel(context: Context) {
        val manager = context.applicationContext.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(NOTIFICATION_ID) }
    }
}
