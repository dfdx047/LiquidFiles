package com.dfdx047.liquidfiles

import android.app.Application
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbTcpProvider
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.tasks.TaskManager

/**
 * Application global: inicializa as preferências (SettingsRepository), o
 * TaskManager (fila de tarefas em segundo plano) e os provedores ADB/Shizuku
 * assim que o processo sobe.
 */
class LiquidFilesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(this)
        instance = this
        TaskManager.init(this)
        ShizukuManager.init(this)
        DirectAdbTcpProvider.init(this)
    }

    companion object {
        @Volatile
        var instance: LiquidFilesApp? = null
            private set
    }
}