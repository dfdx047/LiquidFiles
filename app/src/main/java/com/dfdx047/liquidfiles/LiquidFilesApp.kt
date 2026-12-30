// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles

import android.app.Application
import com.dfdx047.liquidfiles.data.backend.DefaultAppStore
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbTcpProvider
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import com.dfdx047.liquidfiles.data.cloud.CloudAccountStore
import com.dfdx047.liquidfiles.data.network.NetworkStore
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.settings.TabsSessionStore

/**
 * Application global: inicializa preferências (SettingsRepository), sessão de
 * abas (TabsSessionStore), conexões de rede (NetworkStore) e provedores ADB/Shizuku.
 */
class LiquidFilesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(this)
        TabsSessionStore.init(this)
        DefaultAppStore.init(this)
        NetworkStore.init(this)
        CloudAccountStore.init(this)
        ShizukuManager.init(this)
        DirectAdbTcpProvider.init(this)
    }
}
