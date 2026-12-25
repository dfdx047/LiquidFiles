package com.dfdx047.liquidfiles

import android.app.Application
import com.dfdx047.liquidfiles.data.backend.DefaultAppStore
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbTcpProvider
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import com.dfdx047.liquidfiles.data.cloud.CloudAccountStore
import com.dfdx047.liquidfiles.data.network.NetworkStore
import com.dfdx047.liquidfiles.data.settings.SettingsRepository

/**
 * Application global: inicializa preferências (SettingsRepository), conexões
 * de rede (NetworkStore) e os provedores ADB/Shizuku assim que o processo sobe.
 */
class LiquidFilesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(this)
        DefaultAppStore.init(this)
        NetworkStore.init(this)
        CloudAccountStore.init(this)
        ShizukuManager.init(this)
        DirectAdbTcpProvider.init(this)
    }
}
