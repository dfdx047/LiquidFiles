// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dfdx047.liquidfiles.data.StoragePermission
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.BackendRouter
import com.dfdx047.liquidfiles.data.backend.FileOpener
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbTcpProvider
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import com.dfdx047.liquidfiles.data.cloud.CloudOAuthManager
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.tasks.TaskQueueManager
import com.dfdx047.liquidfiles.data.update.AppUpdater
import com.dfdx047.liquidfiles.data.update.UpdateCheckResult
import com.dfdx047.liquidfiles.data.update.UpdateInfo
import com.dfdx047.liquidfiles.data.update.UpdateNotifier
import com.dfdx047.liquidfiles.ui.AppsViewModel
import com.dfdx047.liquidfiles.ui.FileManagerViewModel
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.components.LiquidAmbientBackground
import com.dfdx047.liquidfiles.ui.dialogs.ConflictDialog
import com.dfdx047.liquidfiles.ui.dialogs.UpdateDialog
import com.dfdx047.liquidfiles.ui.screens.AppsScreen
import com.dfdx047.liquidfiles.ui.screens.FilesScreen
import com.dfdx047.liquidfiles.ui.screens.ImageViewerScreen
import com.dfdx047.liquidfiles.ui.screens.NetworkScreen
import com.dfdx047.liquidfiles.ui.screens.SettingsScreen
import com.dfdx047.liquidfiles.ui.screens.TasksScreen
import com.dfdx047.liquidfiles.ui.screens.AutomationScreen
import com.dfdx047.liquidfiles.data.automation.AutomationRunner
import com.dfdx047.liquidfiles.ui.screens.TextEditorScreen
import com.dfdx047.liquidfiles.ui.screens.TrashScreen
import com.dfdx047.liquidfiles.ui.screens.WelcomeScreen
import com.dfdx047.liquidfiles.ui.theme.LiquidFilesTheme
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    /** Disparo reativo quando o usuário toca na notificação de atualização disponível. */
    private val updateNotificationRequest = MutableStateFlow(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        // Motor unificado: Shizuku/ADB + limpeza de cache fora da Main Thread
        ShizukuManager.init(this)
        DirectAdbTcpProvider.init(this)
        lifecycleScope.launch(Dispatchers.IO) {
            FileOpener.cleanOldCache(applicationContext)
        }
        CloudOAuthManager.handleRedirectUri(this, intent?.data)
        handleUpdateNotificationIntent(intent)
        setContent {
            val settings by SettingsRepository.settings.collectAsState()
            LiquidFilesTheme(settings = settings) {
                LiquidRoot(updateNotificationRequest = updateNotificationRequest)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        CloudOAuthManager.handleRedirectUri(this, intent.data)
        handleUpdateNotificationIntent(intent)
    }

    private fun handleUpdateNotificationIntent(intent: Intent?) {
        if (intent?.action == UpdateNotifier.ACTION_OPEN_UPDATE) {
            UpdateNotifier.cancel(this)
            updateNotificationRequest.value = System.currentTimeMillis()
        }
    }
}

private data class ImageViewerState(
    val images: List<BackendEntry>,
    val initialIndex: Int,
    val backendMode: BackendMode,
    val safRootId: String?,
)

private data class TextEditorRequest(
    val entry: BackendEntry,
    val backendMode: BackendMode,
    val safRootId: String?,
    val startInEditMode: Boolean,
)

@Composable
private fun LiquidRoot(
    updateNotificationRequest: MutableStateFlow<Long>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by SettingsRepository.settings.collectAsState()
    var granted by remember { mutableStateOf(StoragePermission.hasAccess(context)) }
    var showOnboardingReplay by remember { mutableStateOf(false) }
    // Fase 2: gerenciador de apps (overlay) + painel flutuante de tarefas
    var showApps by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    // Etapa 2: Lixeira em overlay de tela cheia
    var showTrash by remember { mutableStateOf(false) }
    // Etapa 3: fila de tarefas em overlay de tela cheia
    var showTasks by remember { mutableStateOf(false) }
    // Fase 5: Automação / Regras em overlay de tela cheia
    var showAutomation by remember { mutableStateOf(false) }
    // Rede Local (SMB / FTP / FTPS + Servidor FTP embutido + Scanner LAN)
    var showNetwork by remember { mutableStateOf(false) }
    // Etapa 6: visualizador de imagens em tela cheia + editor de texto/código
    var imageViewerState by remember { mutableStateOf<ImageViewerState?>(null) }
    var textEditorEntry by remember { mutableStateOf<TextEditorRequest?>(null) }
    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    var lastImageViewer by remember { mutableStateOf<ImageViewerState?>(null) }
    var lastTextEditor by remember { mutableStateOf<TextEditorRequest?>(null) }
    SideEffect {
        if (imageViewerState != null) lastImageViewer = imageViewerState
        if (textEditorEntry != null) lastTextEditor = textEditorEntry
    }
    val activeViewer = imageViewerState ?: lastImageViewer
    val activeEditor = textEditorEntry ?: lastTextEditor
    val appsViewModel: AppsViewModel = viewModel()

    // Pede POST_NOTIFICATIONS apenas na primeira tarefa (sem coletar no LiquidRoot a cada tick)
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* recusa é tolerada: a fila continua no painel in-app */ }
    val updateNotifTick by updateNotificationRequest.collectAsState()
    LaunchedEffect(updateNotifTick) {
        if (updateNotifTick <= 0L) return@LaunchedEffect
        val cached = AppUpdater.lastAvailableUpdate.value
        if (cached != null) {
            availableUpdate = cached
        } else {
            val res = AppUpdater.checkForUpdates(context.applicationContext, respectIgnored = false)
            if (res is UpdateCheckResult.Available) {
                availableUpdate = res.info
            }
        }
    }

    LaunchedEffect(Unit) {
        val currentSettings = SettingsRepository.settings.value
        val now = System.currentTimeMillis()
        if (currentSettings.autoCheckUpdates &&
            now - currentSettings.lastUpdateCheckAt >= AppUpdater.AUTO_CHECK_COOLDOWN_MS
        ) {
            SettingsRepository.setLastUpdateCheckAt(now)
            val res = AppUpdater.checkForUpdates(context.applicationContext, respectIgnored = true)
            if (res is UpdateCheckResult.Available) {
                UpdateNotifier.notifyUpdateAvailable(context.applicationContext, res.info)
                availableUpdate = res.info
            }
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            TaskQueueManager.tasks.first { it.isNotEmpty() }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val overlayScrimColor = LocalLiquidPalette.current.background.copy(alpha = 0.96f)

    Box(Modifier.fillMaxSize()) {
        // Orbes de luz ambiente únicos por trás de todo o conteúdo
        LiquidAmbientBackground()

        // Pilha de voltar alinhada com o z-order real dos overlays (topo primeiro)
        BackHandler(
            enabled = showOnboardingReplay ||
                showSettings ||
                imageViewerState != null ||
                textEditorEntry != null ||
                showNetwork ||
                showApps ||
                showTasks ||
                showAutomation ||
                showTrash
        ) {
            when {
                showOnboardingReplay -> showOnboardingReplay = false
                showSettings -> showSettings = false
                imageViewerState != null -> imageViewerState = null
                textEditorEntry != null -> textEditorEntry = null
                showNetwork -> showNetwork = false
                showApps -> showApps = false
                showTasks -> showTasks = false
                showAutomation -> showAutomation = false
                else -> showTrash = false
            }
        }

        // Transições suaves de tela cheia: fade + slide + escala leve
        val overlayEnter = fadeIn(tween(220)) +
            slideInVertically(tween(300)) { it / 10 } +
            scaleIn(tween(240), initialScale = 0.98f)
        val overlayExit = fadeOut(tween(180)) +
            slideOutVertically(tween(260)) { it / 10 } +
            scaleOut(tween(200), targetScale = 0.98f)

        if (granted && settings.onboardingCompleted) {
            val viewModel: FileManagerViewModel = viewModel()
            // Fase 5: regras com gatilho "ao abrir o app" observam o ciclo de vida
            // real (ON_START / ON_STOP): sair e reabrir o app SEMPRE dispara a
            // automação, sem bloqueio de 15 min e sem re-disparo em rotação.
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner, viewModel) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> {
                            scope.launch {
                                val changed = runCatching {
                                    AutomationRunner.runOnAppOpen(context.applicationContext)
                                }.getOrDefault(false)
                                if (changed) viewModel.reloadAllTabs()
                            }
                        }
                        Lifecycle.Event.ON_STOP -> {
                            val changingConfig = (context as? Activity)?.isChangingConfigurations == true
                            if (!changingConfig) {
                                AutomationRunner.onAppBackgrounded()
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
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
                    scope.launch {
                        val label = withContext(Dispatchers.IO) {
                            runCatching { DocumentFile.fromTreeUri(context, uri)?.name }
                                .getOrNull()
                                ?.takeIf { it.isNotBlank() }
                        } ?: runCatching {
                            Uri.decode(uri.lastPathSegment.orEmpty())
                                .substringAfterLast(':')
                                .substringAfterLast('/')
                        }.getOrNull()?.takeIf { it.isNotBlank() }
                            ?: tr("Pasta SAF", "SAF Folder", "Carpeta SAF")
                        SettingsRepository.addSafFolder(uri.toString(), label)
                        viewModel.refreshSafRoots()
                        viewModel.openSafFolder(uri.toString())
                    }
                }
            }
            FilesScreen(
                viewModel = viewModel,
                onPermissionRevoked = { granted = false },
                onOpenApps = { showApps = true },
                onOpenSettings = { showSettings = true },
                onOpenTrash = { showTrash = true },
                onOpenTasks = { showTasks = true },
                onOpenAutomation = { showAutomation = true },
                onOpenNetwork = { showNetwork = true },
                onPickSafFolder = { safFolderLauncher.launch(null) },
                onOpenSafFolder = { treeUri -> viewModel.openSafFolder(treeUri) },
                onOpenImageViewer = { images, index ->
                    val tab = viewModel.activeTab
                    imageViewerState = ImageViewerState(
                        images = images,
                        initialIndex = index,
                        backendMode = tab?.mode ?: BackendMode.LOCAL,
                        safRootId = tab?.safRootId,
                    )
                },
                onOpenTextEditor = { entry ->
                    val tab = viewModel.activeTab
                    textEditorEntry = TextEditorRequest(
                        entry = entry,
                        backendMode = tab?.mode ?: BackendMode.LOCAL,
                        safRootId = tab?.safRootId,
                        startInEditMode = entry.size == 0L,
                    )
                },
            )

            // Lixeira Inteligente em overlay de tela cheia: restaurar um item
            // recarrega todas as abas do navegador (onRestored).
            AnimatedVisibility(
                visible = showTrash,
                enter = overlayEnter,
                exit = overlayExit,
            ) {
                Box(Modifier.fillMaxSize().background(overlayScrimColor).blockTouchesBelow()) {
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
                Box(Modifier.fillMaxSize().background(overlayScrimColor).blockTouchesBelow()) {
                    TasksScreen(onClose = { showTasks = false })
                }
            }

            // Fase 5: Automação / Regras — ao terminar uma execução manual,
            // recarrega as abas para refletir o que foi movido/copiado.
            AnimatedVisibility(
                visible = showAutomation,
                enter = overlayEnter,
                exit = overlayExit,
            ) {
                Box(Modifier.fillMaxSize().background(overlayScrimColor).blockTouchesBelow()) {
                    AutomationScreen(
                        onClose = { showAutomation = false },
                        onFinished = { viewModel.reloadAllTabs() },
                    )
                }
            }

            // Central de Biblioteca & Apps em overlay (antes dos visualizadores para que imagens/documentos abram por cima)
            AnimatedVisibility(
                visible = showApps,
                enter = overlayEnter,
                exit = overlayExit,
            ) {
                Box(Modifier.fillMaxSize().background(overlayScrimColor).blockTouchesBelow()) {
                    AppsScreen(
                        viewModel = appsViewModel,
                        onClose = { showApps = false },
                        onOpenImageViewer = { images, index ->
                            imageViewerState = ImageViewerState(
                                images = images,
                                initialIndex = index,
                                backendMode = BackendMode.LOCAL,
                                safRootId = null,
                            )
                        },
                        onOpenTextEditor = { entry ->
                            textEditorEntry = TextEditorRequest(
                                entry = entry,
                                backendMode = BackendMode.LOCAL,
                                safRootId = null,
                                startInEditMode = false,
                            )
                        },
                        onOpenFolder = { path ->
                            showApps = false
                            viewModel.openAbsolute(path)
                        },
                    )
                }
            }

            // Rede Local em overlay (antes dos visualizadores para abrir arquivos remotos direto)
            AnimatedVisibility(
                visible = showNetwork,
                enter = overlayEnter,
                exit = overlayExit,
            ) {
                Box(Modifier.fillMaxSize().background(overlayScrimColor).blockTouchesBelow()) {
                    NetworkScreen(
                        onClose = { showNetwork = false },
                        onConnectServer = { server ->
                            showNetwork = false
                            viewModel.openNetworkServer(server)
                        },
                        onDeleteServer = { serverId ->
                            viewModel.onNetworkServerDeleted(serverId)
                        },
                    )
                }
            }

            // Etapa 6B: editor embutido de Texto/XML/Markdown/código
            AnimatedVisibility(
                visible = textEditorEntry != null,
                enter = overlayEnter,
                exit = overlayExit,
            ) {
                activeEditor?.let { req ->
                    Box(Modifier.fillMaxSize().background(overlayScrimColor).blockTouchesBelow()) {
                        TextEditorScreen(
                            entry = req.entry,
                            backendMode = req.backendMode,
                            safRootId = req.safRootId,
                            startInEditMode = req.startInEditMode,
                            onSaved = { viewModel.reloadAllTabs() },
                            onClose = { textEditorEntry = null },
                        )
                    }
                }
            }

            // Etapa 6A: visualizador de imagens em tela cheia com Coil 3
            AnimatedVisibility(
                visible = imageViewerState != null,
                enter = overlayEnter,
                exit = overlayExit,
            ) {
                activeViewer?.let { viewer ->
                    ImageViewerScreen(
                        images = viewer.images,
                        initialIndex = viewer.initialIndex,
                        backendMode = viewer.backendMode,
                        safRootId = viewer.safRootId,
                        onClose = { imageViewerState = null },
                        onShare = { entry ->
                            scope.launch {
                                val backend = BackendRouter(context.applicationContext)
                                    .backendFor(viewer.backendMode, viewer.safRootId)
                                if (backend != null) {
                                    val shareIntent = try {
                                        FileOpener.shareIntentFor(context, backend, entry)
                                    } finally {
                                        backend.close()
                                    }
                                    if (shareIntent != null) {
                                        runCatching { context.startActivity(shareIntent) }
                                    } else {
                                        viewModel.showMessage(
                                            tr(
                                                "Não foi possível compartilhar ${entry.name}",
                                                "Could not share ${entry.name}",
                                                "No se pudo compartir ${entry.name}",
                                            ),
                                        )
                                    }
                                } else {
                                    viewModel.showMessage(
                                        tr(
                                            "Backend indisponível para compartilhar",
                                            "Backend unavailable for sharing",
                                            "Backend no disponible para compartir",
                                        ),
                                    )
                                }
                            }
                        },
                    )
                }
            }
        } else {
            WelcomeScreen(
                isReplay = false,
                initialStep = 0,
                onComplete = { granted = StoragePermission.hasAccess(context) },
            )
        }

        // Tela de Configurações em overlay de tela cheia (tema ativo por trás)
        AnimatedVisibility(
            visible = showSettings,
            enter = overlayEnter,
            exit = overlayExit,
        ) {
            Box(Modifier.fillMaxSize().background(overlayScrimColor).blockTouchesBelow()) {
                SettingsScreen(
                    onClose = { showSettings = false },
                    onOpenOnboarding = {
                        showSettings = false
                        showOnboardingReplay = true
                    },
                )
            }
        }

        // Replay do assistente de boas-vindas disparado pelas Configurações
        AnimatedVisibility(
            visible = showOnboardingReplay,
            enter = overlayEnter,
            exit = overlayExit,
        ) {
            Box(Modifier.fillMaxSize().background(overlayScrimColor).blockTouchesBelow()) {
                WelcomeScreen(
                    isReplay = true,
                    initialStep = 0,
                    onComplete = { showOnboardingReplay = false },
                )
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

        availableUpdate?.let { info ->
            UpdateDialog(
                info = info,
                onDismiss = { availableUpdate = null },
            )
        }
    }
}
/**
 * Faz uma sobreposição de tela cheia (editor, lixeira, tarefas…) "capturar" o
 * hit-test: sem um nó de entrada de ponteiro, toques em áreas vazias do
 * overlay atravessavam para a lista de arquivos por baixo.
 */
private fun Modifier.blockTouchesBelow(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent()
    }
}
