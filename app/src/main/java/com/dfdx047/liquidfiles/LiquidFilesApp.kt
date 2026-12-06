package com.dfdx047.liquidfiles

import android.app.Application
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import com.dfdx047.liquidfiles.data.tasks.TaskManager

/**
 * Application global: inicializa o TaskManager (fila de tarefas em segundo
 * plano) e o listener do Shizuku assim que o processo sobe.
 */
class LiquidFilesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        TaskManager.init(this)
        ShizukuManager.init(this)
    }

    companion object {
        @Volatile
        var instance: LiquidFilesApp? = null
            private set
    }
}