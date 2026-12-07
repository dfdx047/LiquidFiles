package com.dfdx047.liquidfiles

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dfdx047.liquidfiles.data.StoragePermission
import com.dfdx047.liquidfiles.data.backend.FileOpener
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.tasks.TaskManager
import com.dfdx047.liquidfiles.data.tasks.TaskQueueManager
import com.dfdx047.liquidfiles.ui.AppsViewModel
import com.dfdx047.liquidfiles.ui.FileManagerViewModel
import com.dfdx047.liquidfiles.ui.components.LiquidAmbientBackground
import com.dfdx047.liquidfiles.ui.components.TaskPanel
import com.dfdx047.liquidfiles.ui.dialogs.ConflictDialog
import com.dfdx047.liquidfiles.ui.screens.AppsScreen
import com.dfdx047.liquidfiles.ui.screens.FilesScreen
import com.dfdx047.liquidfiles.ui.screens.SettingsScreen
import com.dfdx047.liquidfiles.ui.screens.TasksScreen
import com.dfdx047.liquidfiles.ui.screens.TrashScreen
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
            val settings by SettingsRepository.settings.collectAsState()
            LiquidFilesTheme(settings = settings) {
                LiquidRoot()
            }
        }
    }
}

@Composable
private fun LiquidRoot() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(StoragePermission.hasAccess(context)) }
    // Fase 2: gerenciador de apps (overlay) + painel flutuante de tarefas
    var showApps by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    // Etapa 2: Lixeira em overlay de tela cheia
    var showTrash by remember { mutableStateOf(false) }
    // Etapa 3: fila de tarefas em overlay de tela cheia
    var showTasks by remember { mutableStateOf(false) }
    val appsViewModel: AppsViewModel = viewModel()

    // Pede POST_NOTIFICATIONS na primeira tarefa (Android 13+) para a fila em segundo plano
    // (vale para a fila legada da Fase 2 e para a fila da Etapa 3)
    var notifRequested by remember { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* recusa é tolerada: a fila continua no painel in-app */ }
    val tasks by TaskManager.tasks.collectAsState()
    val queueTasks by TaskQueueManager.tasks.collectAsState()
    LaunchedEffect(tasks.isNotEmpty() || queueTasks.isNotEmpty()) {
        if ((tasks.isNotEmpty() || queueTasks.isNotEmpty()) && !notifRequested &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifRequested = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Orbes de luz ambiente por trás de todo o conteúdo
        LiquidAmbientBackground()

        // Rede de segurança da pilha de voltar: com Tarefas, Lixeira,
        // Configurações ou Apps abertos, voltar fecha a camada do topo — nunca
        // sai do aplicativo. (As telas filhas registram handlers mais
        // específicos e têm prioridade.)
        BackHandler(enabled = showTasks || showTrash || showApps || showSettings) {
            when {
                showTasks -> showTasks = false
                showTrash -> showTrash = false
                showApps -> showApps = false
                else -> showSettings = false
            }
        }

        // Transições suaves de tela cheia: fade + slide + escala leve
        val overlayEnter = fadeIn(tween(220)) +
            slideInVertically(tween(300)) { it / 10 } +
            scaleIn(tween(240), initialScale = 0.98f)
        val overlayExit = fadeOut(tween(180)) +
            slideOutVertically(tween(260)) { it / 10 } +
            scaleOut(tween(200), targetScale = 0.98f)

        if (granted) {
            val viewModel: FileManagerViewModel = viewModel()
            // Etapa 5B: conector SAF para pastas de outros apps (Termux / emuladores)
            val safFolderLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                if (uri != null) {
                    val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(uri, rwFlags)
                    }.onFailure {
                        runCatching {
                            context.contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        }
                    }
                    val label = runCatching { DocumentFile.fromTreeUri(context, uri)?.name }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?: runCatching {
                            Uri.decode(uri.lastPathSegment.orEmpty())
                                .substringAfterLast(':')
                                .substringAfterLast('/')
                        }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: "Pasta SAF"
                    SettingsRepository.addSafFolder(uri.toString(), label)
                    viewModel.openSafFolder(uri.toString())
                }
            }
            FilesScreen(
                viewModel = viewModel,
                onPermissionRevoked = { granted = false },
                onOpenApps = { showApps = true },
                onOpenSettings = { showSettings = true },
                onOpenTrash = { showTrash = true },
                onOpenTasks = { showTasks = true },
                onPickSafFolder = { safFolderLauncher.launch(null) },
                onOpenSafFolder = { treeUri -> viewModel.openSafFolder(treeUri) },
            )

            // Lixeira Inteligente em overlay de tela cheia: restaurar um item
            // recarrega todas as abas do navegador (onRestored).
            AnimatedVisibility(
                visible = showTrash,
                enter = overlayEnter,
                exit = overlayExit,
            ) {
                Box(Modifier.fillMaxSize()) {
                    LiquidAmbientBackground()
                    TrashScreen(
                        onClose = { showTrash = false },
                        onRestored = { viewModel.reloadAllTabs() },
                    )
                }
            }

            // Etapa 3: Tela de Tarefas em overlay de tela cheia — espelha a
            // fila do TaskQueueManager (executada pelo FileOperationService).
            AnimatedVisibility(
                visible = showTasks,
                enter = overlayEnter,
                exit = overlayExit,
            ) {
                Box(Modifier.fillMaxSize()) {
                    LiquidAmbientBackground()
                    TasksScreen(onClose = { showTasks = false })
                }
            }
        } else {
            WelcomeScreen(onGranted = { granted = true })
        }

        // Painel flutuante Liquid Glass da fila de tarefas (minimizável em pill)
        TaskPanel(modifier = Modifier.align(Alignment.BottomEnd))

        // Gerenciador de Apps em overlay de tela cheia
        AnimatedVisibility(
            visible = showApps,
            enter = overlayEnter,
            exit = overlayExit,
        ) {
            Box(Modifier.fillMaxSize()) {
                LiquidAmbientBackground()
                AppsScreen(
                    viewModel = appsViewModel,
                    onClose = { showApps = false },
                )
            }
        }

        // Tela de Configurações em overlay de tela cheia (tema ativo por trás)
        AnimatedVisibility(
            visible = showSettings,
            enter = overlayEnter,
            exit = overlayExit,
        ) {
            Box(Modifier.fillMaxSize()) {
                LiquidAmbientBackground()
                SettingsScreen(onClose = { showSettings = false })
            }
        }

        // Etapa 3: conflito de destino detectado na fila de tarefas → diálogo
        // global (qualquer tela visível): resolve a tarefa pausada no worker
        // ou cancela a tarefa.
        val activeConflict by TaskQueueManager.activeConflict.collectAsState()
        activeConflict?.let { conflict ->
            ConflictDialog(
                conflict = conflict,
                onResolve = { resolution, applyToAll ->
                    TaskQueueManager.resolveConflict(conflict.taskId, resolution, applyToAll)
                },
                onCancelTask = { TaskQueueManager.cancelTask(conflict.taskId) },
            )
        }
    }
}