package com.dfdx047.liquidfiles

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dfdx047.liquidfiles.data.StoragePermission
import com.dfdx047.liquidfiles.data.backend.FileOpener
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import com.dfdx047.liquidfiles.ui.FileManagerViewModel
import com.dfdx047.liquidfiles.ui.components.LiquidAmbientBackground
import com.dfdx047.liquidfiles.ui.screens.FilesScreen
import com.dfdx047.liquidfiles.ui.screens.WelcomeScreen
import com.dfdx047.liquidfiles.ui.theme.LiquidFilesTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Motor unificado: listener do Shizuku + limpeza de cópias de cache > 24h
        ShizukuManager.init(this)
        FileOpener.cleanOldCache(this)
        setContent {
            LiquidFilesTheme {
                LiquidRoot()
            }
        }
    }
}

@Composable
private fun LiquidRoot() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(StoragePermission.hasAccess(context)) }

    Box(Modifier.fillMaxSize()) {
        // Orbes de luz ambiente por trás de todo o conteúdo
        LiquidAmbientBackground()

        if (granted) {
            val viewModel: FileManagerViewModel = viewModel()
            FilesScreen(
                viewModel = viewModel,
                onPermissionRevoked = { granted = false },
            )
        } else {
            WelcomeScreen(onGranted = { granted = true })
        }
    }
}