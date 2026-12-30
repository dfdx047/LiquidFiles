// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.North
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Task
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.dfdx047.liquidfiles.R
import com.dfdx047.liquidfiles.data.StoragePermission
import com.dfdx047.liquidfiles.data.archive.ArchiveFormat
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.ExternalVolume
import com.dfdx047.liquidfiles.data.cloud.CloudAccount
import com.dfdx047.liquidfiles.data.cloud.CloudAccountStore
import com.dfdx047.liquidfiles.data.cloud.CloudOAuthManager
import com.dfdx047.liquidfiles.data.cloud.OAuthOutcome
import com.dfdx047.liquidfiles.data.formatDate
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.data.isEditableTextName
import com.dfdx047.liquidfiles.data.network.NetworkServer
import com.dfdx047.liquidfiles.data.network.NetworkStore
import com.dfdx047.liquidfiles.data.settings.AppSettings
import com.dfdx047.liquidfiles.data.settings.DetailLevel
import com.dfdx047.liquidfiles.data.settings.FabStyle
import com.dfdx047.liquidfiles.data.settings.SavedSafFolder
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.settings.ViewModeContext
import com.dfdx047.liquidfiles.data.tasks.FileTask
import com.dfdx047.liquidfiles.data.tasks.TaskQueueManager
import com.dfdx047.liquidfiles.data.tasks.TaskStatus
import com.dfdx047.liquidfiles.ui.FileManagerViewModel
import com.dfdx047.liquidfiles.ui.GlobalClipboardState
import com.dfdx047.liquidfiles.ui.RootUiState
import com.dfdx047.liquidfiles.ui.StorageInfo
import com.dfdx047.liquidfiles.ui.SortBy
import com.dfdx047.liquidfiles.ui.BreadcrumbSegment
import com.dfdx047.liquidfiles.ui.BrowserTabState
import com.dfdx047.liquidfiles.ui.crumbsFor
import com.dfdx047.liquidfiles.ui.components.AutoHideTracker
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.GlassPill
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.MediaThumbnail
import com.dfdx047.liquidfiles.ui.components.frostedItemEdge
import com.dfdx047.liquidfiles.ui.components.frostedScrollEdge
import com.dfdx047.liquidfiles.ui.components.isCompactHeight
import com.dfdx047.liquidfiles.ui.components.isViewableImageName
import com.dfdx047.liquidfiles.ui.components.isWideLayout
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.components.rememberAutoHideTracker
import com.dfdx047.liquidfiles.ui.dialogs.AddCloudDialog
import com.dfdx047.liquidfiles.ui.dialogs.AddStorageDialog
import com.dfdx047.liquidfiles.ui.dialogs.ApkToolMode
import com.dfdx047.liquidfiles.ui.dialogs.ApkToolsDialog
import com.dfdx047.liquidfiles.ui.dialogs.CompressDialog
import com.dfdx047.liquidfiles.ui.dialogs.CreateFileDialog
import com.dfdx047.liquidfiles.ui.dialogs.CreateFolderDialog
import com.dfdx047.liquidfiles.ui.dialogs.CustomizeShortcutsDialog
import com.dfdx047.liquidfiles.ui.dialogs.DeleteDialog
import com.dfdx047.liquidfiles.ui.dialogs.DetailsDialog
import com.dfdx047.liquidfiles.ui.dialogs.ExtractDialog
import com.dfdx047.liquidfiles.ui.dialogs.FileAction
import com.dfdx047.liquidfiles.ui.dialogs.FileActionsSheet
import com.dfdx047.liquidfiles.ui.dialogs.GlassDialog
import com.dfdx047.liquidfiles.ui.dialogs.GlassProgressBar
import com.dfdx047.liquidfiles.ui.dialogs.GlassTextField
import com.dfdx047.liquidfiles.ui.dialogs.OpenWithDialog
import com.dfdx047.liquidfiles.ui.dialogs.PackageInspectorSheet
import com.dfdx047.liquidfiles.ui.dialogs.RenameDialog
import com.dfdx047.liquidfiles.ui.dialogs.SendToCloudDialog
import com.dfdx047.liquidfiles.ui.i18n.AppLang
import com.dfdx047.liquidfiles.ui.i18n.LocalAppLang
import com.dfdx047.liquidfiles.ui.i18n.localizedLabel
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.i18n.xmlString
import com.dfdx047.liquidfiles.ui.theme.LiquidViolet
import com.dfdx047.liquidfiles.ui.theme.LocalGlassOpacity
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

private sealed interface FilesDialog {
    data class CreateFolder(val enterAfter: Boolean = false) : FilesDialog
    data object CreateFile : FilesDialog
    data class Rename(val entry: BackendEntry) : FilesDialog
    data class Delete(val entries: List<BackendEntry>) : FilesDialog
    data class Details(val entry: BackendEntry, val supportsMetadata: Boolean) : FilesDialog
}

@Composable
fun FilesScreen(
    viewModel: FileManagerViewModel,
    onPermissionRevoked: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenAutomation: () -> Unit = {},
    onOpenNetwork: () -> Unit = {},
    onPickSafFolder: () -> Unit = {},
    onOpenSafFolder: (String) -> Unit = {},
    onOpenImageViewer: (images: List<BackendEntry>, index: Int) -> Unit = { _, _ -> },
    onOpenTextEditor: (entry: BackendEntry) -> Unit = {},
) {
    val context = LocalContext.current
    val ui = viewModel.uiState
    var dialog by remember { mutableStateOf<FilesDialog?>(null) }

    // Etapa 4: diálogos de compactação/extração + menu de contexto
    var compressDialogOpen by remember { mutableStateOf(false) }
    var extractDialogEntry by remember { mutableStateOf<BackendEntry?>(null) }

    // v0.1-beta: menu de contexto + compactação de item único
    var contextMenuEntry by remember { mutableStateOf<BackendEntry?>(null) }
    var compressSingleEntry by remember { mutableStateOf<BackendEntry?>(null) }
    var archivePasswordTarget by remember { mutableStateOf<String?>(null) }
    var archivePasswordDraft by remember { mutableStateOf("") }
    var isDragSelecting by remember { mutableStateOf(false) }
    var addCloudDialogOpen by remember { mutableStateOf(false) }
    var oauthErrorDialogMsg by remember { mutableStateOf<String?>(null) }
    var addStorageDialogOpen by remember { mutableStateOf(false) }
    var customizeShortcutsOpen by remember { mutableStateOf(false) }
    var apkToolTarget by remember { mutableStateOf<Triple<java.io.File, String, ApkToolMode>?>(null) }
    var apkToolDisplayName by remember { mutableStateOf("") }
    var sendToCloudEntries by remember { mutableStateOf<List<BackendEntry>?>(null) }

    // Revogação de permissão detectada ao voltar do sistema
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!StoragePermission.hasAccess(context)) onPermissionRevoked()
    }

    // Launcher SAF: montar pasta + persistir permissão
    val safLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.addSafRoot(uri)
        }
    }

    // Fase 4: personalizações de UI/UX (opacidade, barra superior, painel duplo, FAB)
    val settings by SettingsRepository.settings.collectAsState()
    val networkServers by NetworkStore.servers.collectAsState()
    val cloudAccounts by CloudAccountStore.accounts.collectAsState()

    LaunchedEffect(Unit) {
        CloudOAuthManager.oauthEvents.collect { outcome ->
            when (outcome) {
                is OAuthOutcome.Success -> {
                    oauthErrorDialogMsg = null
                    addCloudDialogOpen = false
                    viewModel.openCloudAccount(outcome.account.id)
                }
                is OAuthOutcome.Error -> {
                    if (!addCloudDialogOpen) {
                        oauthErrorDialogMsg = outcome.message
                    }
                }
            }
        }
    }

    // Etapa 3: fila de tarefas em segundo plano — pílula discreta na top bar
    val queueTasks by TaskQueueManager.tasks.collectAsState()
    val activeTaskCount = queueTasks.count { it.status.isActive }
    val hasAnyTasks = queueTasks.isNotEmpty()
    val hasTaskErrors = queueTasks.any { it.status == TaskStatus.FAILED }
    val activeRunningTask = queueTasks.firstOrNull {
        it.status == TaskStatus.RUNNING ||
            it.status == TaskStatus.PAUSED ||
            it.status == TaskStatus.WAITING_CONFLICT
    }
    val compact = isCompactHeight()
    val tracker = rememberAutoHideTracker()
    val searchFocus = remember { FocusRequester() }
    var searchExpanded by remember { mutableStateOf(false) }
    val downloadsPath = remember {
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
    }

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            delay(60)
            runCatching { searchFocus.requestFocus() }
        }
    }

    // Painel duplo: slots esquerdo/direito fixos para evitar teleporte ao tocar no secundário
    val dualPanelRequested = settings.dualPanelEnabled
    LaunchedEffect(dualPanelRequested, ui.tabs.size) {
        if (dualPanelRequested && ui.tabs.size < 2) {
            viewModel.addTab(BackendMode.LOCAL, null, downloadsPath)
        }
    }
    var leftTabId by remember { mutableStateOf<Int?>(null) }
    var rightTabId by remember { mutableStateOf<Int?>(null) }
    val slotLeftTab = ui.tabs.firstOrNull { it.id == leftTabId } ?: ui.tabs.firstOrNull()
    val slotRightTab = ui.tabs.firstOrNull { it.id == rightTabId && it.id != slotLeftTab?.id }
        ?: ui.tabs.firstOrNull { it.id != slotLeftTab?.id }
    SideEffect {
        if (slotLeftTab != null && leftTabId != slotLeftTab.id) leftTabId = slotLeftTab.id
        if (slotRightTab != null && rightTabId != slotRightTab.id) rightTabId = slotRightTab.id
    }
    val dualPanel = dualPanelRequested && slotLeftTab != null && slotRightTab != null
    val panelsSideBySide = isWideLayout()

    // Abre já com a pasta inicial (Interno/Downloads/Última pasta) carregada,
    // sem exigir nenhum toque do usuário
    LaunchedEffect(Unit) {
        viewModel.ensureStartupLoaded()
    }

    val tab = ui.tabs.firstOrNull { it.id == ui.activeTabId }
    LaunchedEffect(tab?.id, tab?.currentPath, tab?.archiveInternalDir) {
        tracker.reset()
    }
    // Entrou em outra pasta (ex.: tocou num resultado da busca): fecha a busca.
    LaunchedEffect(tab?.id, tab?.currentPath, tab?.archiveContextPath, tab?.archiveInternalDir) {
        if (tab?.query.isNullOrEmpty()) searchExpanded = false
    }
    val safRootName = tab?.safRootId?.let { id ->
        ui.safRoots.firstOrNull { it.id == id }?.displayName
            ?: settings.safFolders.firstOrNull { it.uri == id }?.label
            ?: networkServers.firstOrNull { it.id == id }?.name
            ?: cloudAccounts.firstOrNull { it.id == id }?.displayName
    }

    // ------------------------------------------------------------ Etapa 2: abas laterais com swipe
    // HorizontalPager em tela cheia (1 página além do viewport), com scroll
    // independente por aba. Sincronização bidirecional com a aba ativa do VM:
    //  - swipe → snapshotFlow(currentPage) → switchTab
    //  - toque na TabStrip / abertura de aba → animateScrollToPage
    val pagerState = rememberPagerState(pageCount = { ui.tabs.size })
    val currentUi by rememberUpdatedState(ui)
    // Rolagem programática em curso (toque na TabStrip, abrir SD/volume, nova aba):
    // durante a animação o pager atravessa páginas intermediárias e NÃO pode
    // ativar essas abas — senão a ação seguinte (ex.: abrir o cartão SD) edita a
    // aba errada e o pager fica parado no meio de duas páginas.
    var programmaticPagerScroll by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState) {
        // settledPage só muda quando o swipe do usuário assenta numa página.
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (programmaticPagerScroll) return@collect
            val snapshot = currentUi
            val pageTab = snapshot.tabs.getOrNull(page)
            if (pageTab != null && pageTab.id != snapshot.activeTabId) {
                viewModel.switchTab(pageTab.id)
            }
        }
    }
    LaunchedEffect(ui.activeTabId, ui.tabs.size) {
        val idx = ui.tabs.indexOfFirst { it.id == ui.activeTabId }
        if (idx < 0) return@LaunchedEffect
        val misaligned = idx != pagerState.currentPage ||
            kotlin.math.abs(pagerState.currentPageOffsetFraction) > 0.001f
        if (misaligned) {
            programmaticPagerScroll = true
            try {
                runCatching { pagerState.animateScrollToPage(idx) }
                // Garante alinhamento exato mesmo se a animação for interrompida.
                if (pagerState.currentPage != idx || pagerState.currentPageOffsetFraction != 0f) {
                    runCatching { pagerState.scrollToPage(idx) }
                }
            } finally {
                programmaticPagerScroll = false
            }
        }
    }

    fun cycleSort() {
        viewModel.setSortBy(
            when (tab?.sortBy) {
                SortBy.NAME -> SortBy.DATE
                SortBy.DATE -> SortBy.SIZE
                else -> SortBy.NAME
            }
        )
    }

    fun handleItemClick(targetTab: BrowserTabState, entry: BackendEntry) {
        val liveTab = viewModel.uiState.tabs.firstOrNull { it.id == targetTab.id } ?: targetTab
        if (liveTab.id != ui.activeTabId) viewModel.switchTab(liveTab.id)
        if (liveTab.selectionActive) {
            viewModel.toggleSelection(entry.path, liveTab.id)
            return
        }
        when {
            liveTab.archiveContextPath == null && !entry.isDirectory && isPackageName(entry.name) ->
                viewModel.inspectPackage(entry)
            liveTab.archiveContextPath == null && !entry.isDirectory && isViewableImageName(entry.name) -> {
                val images = liveTab.items.filter { !it.isDirectory && isViewableImageName(it.name) }
                val idx = images.indexOfFirst { it.path == entry.path }.coerceAtLeast(0)
                onOpenImageViewer(images, idx)
            }
            liveTab.archiveContextPath == null && !entry.isDirectory && ArchiveFormat.fromFileName(entry.name) != null ->
                viewModel.openArchive(entry.path)
            liveTab.archiveContextPath == null && !entry.isDirectory && isEditableTextName(entry.name) ->
                onOpenTextEditor(entry)
            else -> viewModel.openEntry(entry, context)
        }
    }

    // Botão físico/gesto de voltar:
    // durante Mover/Copiar (clipboard ativo), navega normalmente pelas pastas sem cancelar a operação.
    BackHandler(
        enabled = searchExpanded || (tab?.selectionActive == true) || (tab?.canGoBack == true)
    ) {
        when {
            searchExpanded -> {
                searchExpanded = false
                viewModel.setQuery("")
            }
            tab?.selectionActive == true -> viewModel.clearSelection()
            tab?.canGoBack == true -> viewModel.goBack()
        }
    }

    val selectedEntries = remember(tab?.items, tab?.selectedPaths) {
        val sel = tab?.selectedPaths ?: emptySet()
        (tab?.items ?: emptyList()).filter { it.path in sel }
    }
    val supportsMetadata = tab?.mode == BackendMode.ROOT || tab?.mode == BackendMode.SHIZUKU

    fun copyPathToClipboard(path: String) {
        val clean = path.trim()
        if (clean.isEmpty()) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("path", clean))
        viewModel.showMessage(context.xmlString(R.string.breadcrumb_path_copied, clean))
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .displayCutoutPadding()
                // Container pai acompanha o conteúdo sem "pulo seco" quando a
                // barra superior recolhe/estende ao rolar
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    )
                ),
        ) {
            // Barra superior: recolhe/estende com mola + fade (desliza suave,
            // sem salto seco da barra de armazenamento/lista abaixo)
            AnimatedVisibility(
                visible = tracker.visible,
                enter = expandVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ) + fadeIn(tween(220)),
                exit = shrinkVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ) + fadeOut(tween(180)),
            ) {
                val isStorageGrid = settings.isGridFor(ViewModeContext.STORAGE)
                TopBar(
                    tab = tab,
                    safRootName = safRootName,
                    externalVolumes = ui.externalVolumes,
                    compact = compact || settings.topBarCompact,
                    searchExpanded = searchExpanded || (tab?.query?.isNotEmpty() == true),
                    isGridView = isStorageGrid,
                    detailLevel = settings.detailLevel,
                    onBack = { viewModel.goBack() },
                    onJumpSegment = { seg ->
                        if (seg.isArchiveSegment) {
                            viewModel.navigateArchiveTo(seg.archiveInternalDir)
                        } else {
                            viewModel.jumpTo(seg.navPath)
                        }
                    },
                    onCopyPath = { copyPathToClipboard(it) },
                    onToggleSearch = {
                        if (searchExpanded) {
                            searchExpanded = false
                            viewModel.setQuery("")
                        } else {
                            searchExpanded = true
                        }
                    },
                    onToggleGrid = { SettingsRepository.toggleViewMode(ViewModeContext.STORAGE) },
                    onSetDetailLevel = { SettingsRepository.setDetailLevel(it) },
                    onSetSortBy = { viewModel.setSortBy(it) },
                    onToggleDirection = { viewModel.toggleAscending() },
                    onToggleHidden = { viewModel.toggleHidden() },
                    onSelectAll = { viewModel.selectAllFiles() },
                    onOpenSheet = { viewModel.showSheet() },
                    onOpenSettings = onOpenSettings,
                    selectionCount = tab?.selectedPaths?.size ?: 0,
                    onClearSelection = { viewModel.clearSelection() },
                    onInvertSelection = { viewModel.invertSelection() },
                    activeTaskCount = activeTaskCount,
                    hasAnyTasks = hasAnyTasks,
                    hasTaskErrors = hasTaskErrors,
                    activeTask = activeRunningTask,
                    onOpenTasks = onOpenTasks,
                    onOpenAutomation = onOpenAutomation,
                )
            }

            AnimatedVisibility(
                visible = searchExpanded || (tab?.query?.isNotEmpty() == true),
                enter = expandVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ) + fadeIn(tween(180)),
                exit = shrinkVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ) + fadeOut(tween(150)),
            ) {
                ExpandableSearchBar(
                    query = tab?.query ?: "",
                    compact = compact,
                    focusRequester = searchFocus,
                    onQueryChange = { viewModel.setQuery(it) },
                    onClose = {
                        searchExpanded = false
                        viewModel.setQuery("")
                    },
                )
            }

            AnimatedVisibility(
                visible = settings.multiTabEnabled || ui.tabs.size >= 2,
                enter = expandVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ) + fadeIn(tween(180)),
                exit = shrinkVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ) + fadeOut(tween(150)),
            ) {
                TabStrip(
                    tabs = ui.tabs,
                    activeId = ui.activeTabId,
                    safRoots = ui.safRoots,
                    safFolders = settings.safFolders,
                    networkServers = networkServers,
                    cloudAccounts = cloudAccounts,
                    volumes = ui.externalVolumes,
                    compact = compact,
                    onSelect = { viewModel.switchTab(it) },
                    onClose = { viewModel.closeTab(it) },
                    onAdd = { viewModel.addTabSameModeAsActive() },
                )
            }

            if (settings.showStorageCardTop) {
                StorageCard(ui, compact = compact, onClick = { viewModel.showSheet() })
            }

            if (settings.showCategoryShortcutsTop &&
                tab != null &&
                tab.mode != BackendMode.SAF &&
                tab.mode != BackendMode.SMB &&
                tab.mode != BackendMode.FTP &&
                tab.mode != BackendMode.CLOUD
            ) {
                ShortcutRow(
                    currentPath = tab.currentPath,
                    settings = settings,
                    onClick = { viewModel.openAbsolute(it) },
                    onCustomize = { customizeShortcutsOpen = true },
                )
            }

            if (dualPanel && slotLeftTab != null && slotRightTab != null) {
                // Painel duplo com slots fixos: tocar em um painel apenas o ativa sem trocar lados
                @Composable
                fun renderPanel(panelTab: BrowserTabState, panelModifier: Modifier) {
                    val panelItems = remember(panelTab.items, panelTab.query) {
                        val q = panelTab.query.trim()
                        if (q.isEmpty()) panelTab.items
                        else panelTab.items.filter { it.name.contains(q, ignoreCase = true) }
                    }
                    val panelSafName = panelTab.safRootId?.let { id ->
                        ui.safRoots.firstOrNull { it.id == id }?.displayName
                            ?: settings.safFolders.firstOrNull { it.uri == id }?.label
                            ?: networkServers.firstOrNull { it.id == id }?.name
                            ?: cloudAccounts.firstOrNull { it.id == id }?.displayName
                    }
                    val panelId = panelTab.id
                    val panelCopyPath = remember(panelTab, panelSafName, ui.externalVolumes) {
                        crumbsFor(panelTab, panelSafName, ui.externalVolumes).lastOrNull()?.copyPath
                            ?: panelTab.currentPath
                    }
                    DualPanelSurface(
                        active = panelId == ui.activeTabId,
                        label = tabLabel(panelTab, panelSafName, ui.externalVolumes),
                        onActivate = { viewModel.switchTab(panelId) },
                        onCopyPath = { copyPathToClipboard(panelCopyPath) },
                        modifier = panelModifier,
                    ) {
                        FileList(
                            items = panelItems,
                            selection = panelTab.selectedPaths,
                            lastSelectedPath = panelTab.lastSelectedPath,
                            folderCounts = panelTab.folderCounts,
                            query = panelTab.query,
                            // A busca entra na chave: ao mudar/limpar o filtro a lista volta ao topo
                            // (a âncora por chave deixava a lista rolada até o item filtrado).
                            currentPath = "${panelTab.currentPath}|${panelTab.archiveContextPath.orEmpty()}|${panelTab.archiveInternalDir}|${panelTab.query}",
                            loading = panelTab.isLoading,
                            isGridView = settings.isGridFor(ViewModeContext.STORAGE),
                            compactMode = settings.topBarCompact,
                            detailLevel = settings.detailLevel,
                            dragToSelectEnabled = settings.dragToSelectEnabled,
                            tabError = panelTab.error,
                            onRequestArchivePassword = panelTab.archiveContextPath?.let { path ->
                                {
                                    archivePasswordDraft = ""
                                    archivePasswordTarget = path
                                }
                            },
                            scrollTracker = tracker,
                            iconLoader = { viewModel.apkIconFor(it) },
                            onItemMoreClick = {
                                viewModel.switchTab(panelId)
                                contextMenuEntry = it
                            },
                            onItemBodyClick = { entry -> handleItemClick(panelTab, entry) },
                            onItemCornerSelect = { entry ->
                                viewModel.switchTab(panelId)
                                viewModel.toggleSelection(entry.path, panelId)
                            },
                            onSetSelection = { next, anchor ->
                                viewModel.switchTab(panelId)
                                viewModel.setSelection(panelId, next, anchor)
                            },
                            onDragSelectingChanged = { isDragSelecting = it },
                        )
                    }
                }

                if (panelsSideBySide) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        renderPanel(slotLeftTab, Modifier.weight(1f))
                        renderPanel(slotRightTab, Modifier.weight(1f))
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        renderPanel(slotLeftTab, Modifier.weight(1f))
                        renderPanel(slotRightTab, Modifier.weight(1f))
                    }
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    userScrollEnabled = !isDragSelecting,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    val pageTab = ui.tabs.getOrNull(page)
                    if (pageTab != null) {
                        val pageItems = remember(pageTab.items, pageTab.query) {
                            val q = pageTab.query.trim()
                            if (q.isEmpty()) {
                                pageTab.items
                            } else {
                                pageTab.items.filter { it.name.contains(q, ignoreCase = true) }
                            }
                        }
                        val pageId = pageTab.id
                        FileList(
                            items = pageItems,
                            selection = pageTab.selectedPaths,
                            lastSelectedPath = pageTab.lastSelectedPath,
                            folderCounts = pageTab.folderCounts,
                            query = pageTab.query,
                            // A busca entra na chave: ao mudar/limpar o filtro a lista volta ao topo
                            // (a âncora por chave deixava a lista rolada até o item filtrado).
                            currentPath = "${pageTab.currentPath}|${pageTab.archiveContextPath.orEmpty()}|${pageTab.archiveInternalDir}|${pageTab.query}",
                            loading = pageTab.isLoading,
                            isGridView = settings.isGridFor(ViewModeContext.STORAGE),
                            compactMode = settings.topBarCompact,
                            detailLevel = settings.detailLevel,
                            dragToSelectEnabled = settings.dragToSelectEnabled,
                            tabError = pageTab.error,
                            onRequestArchivePassword = pageTab.archiveContextPath?.let { path ->
                                {
                                    archivePasswordDraft = ""
                                    archivePasswordTarget = path
                                }
                            },
                            scrollTracker = tracker,
                            // Etapa 2: scroll preservado por aba
                            restoreIndex = pageTab.scrollIndex,
                            restoreOffset = pageTab.scrollOffset,
                            onScrollPosition = { index, offset ->
                                viewModel.saveTabScroll(pageId, index, offset)
                            },
                            iconLoader = { viewModel.apkIconFor(it) },
                            onItemMoreClick = {
                                // Ações no painel vizinho ativam a aba correspondente
                                viewModel.switchTab(pageId)
                                contextMenuEntry = it
                            },
                            onItemBodyClick = { entry -> handleItemClick(pageTab, entry) },
                            onItemCornerSelect = { entry ->
                                viewModel.switchTab(pageId)
                                viewModel.toggleSelection(entry.path, pageId)
                            },
                            onSetSelection = { next, anchor ->
                                viewModel.switchTab(pageId)
                                viewModel.setSelection(pageId, next, anchor)
                            },
                            onDragSelectingChanged = { isDragSelecting = it },
                        )
                    }
                }
            }
        }

        // ------------------------------------------------------------ barras flutuantes
        // Opacidade controlada em Configurações ("Opacidade da barra de tarefas")
        val floatingMenuVisible = (tab?.selectionActive != true) &&
            ui.clipboard == null &&
            (!settings.fabHideOnScroll || tracker.visible)
        val targetBottomClearance = when {
            !floatingMenuVisible -> 14.dp
            settings.fabStyle == FabStyle.BARRA_BASE -> 80.dp
            settings.fabStyle == FabStyle.CAPSULA -> 76.dp
            settings.fabStyle == FabStyle.FAB_CIRCULAR -> 78.dp
            else -> 76.dp
        }
        val bottomClearance by animateDpAsState(
            targetValue = targetBottomClearance,
            animationSpec = tween(180),
            label = "bottomClearance",
        )
        CompositionLocalProvider(LocalGlassOpacity provides settings.bottomBarOpacity) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(
                        start = 14.dp,
                        end = 14.dp,
                        top = 10.dp,
                        bottom = bottomClearance,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
            AnimatedVisibility(
                visible = ui.message != null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                ui.message?.let { msg ->
                    GlassPill(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp),
                    ) {
                        Text(
                            text = msg,
                            color = TextPrimary,
                            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = activeRunningTask != null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                activeRunningTask?.let { running ->
                    ActiveTaskProgressPill(
                        task = running,
                        onClick = onOpenTasks,
                    )
                }
            }

            // Etapa 2: Clipboard global — fica FORA do HorizontalPager (overlay
            // inferior), então permanece visível ao deslizar entre as abas com
            // itens copiados/movidos pendentes.
            ClipboardActionBar(
                clipboard = ui.clipboard,
                destinationLabel = tab?.let { t ->
                    tabLabel(t, safRootName, ui.externalVolumes)
                }.orEmpty(),
                onPaste = { viewModel.pasteHere() },
                onCreateFolder = { dialog = FilesDialog.CreateFolder(enterAfter = true) },
                onCancel = { viewModel.cancelPending() },
            )

            AnimatedVisibility(
                visible = tab?.selectionActive == true,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassChip(
                            text = s("Selecionar tudo", "Select all", "Seleccionar todo"),
                            onClick = { viewModel.selectAllFiles() },
                        )
                        GlassChip(
                            text = s("Inverter", "Invert", "Invertir"),
                            onClick = { viewModel.invertSelection() },
                        )
                        GlassChip(
                            text = s("Intervalo", "Range", "Rango"),
                            onClick = { viewModel.selectRange() },
                            enabled = ((tab?.selectedPaths?.size ?: 0) >= 2),
                        )
                    }
                    GlassPill(
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = s(
                                "${tab?.selectedPaths?.size ?: 0} selecionado(s)",
                                "${tab?.selectedPaths?.size ?: 0} selected",
                                "${tab?.selectedPaths?.size ?: 0} seleccionado(s)",
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassIconButton(
                                icon = Icons.Rounded.ContentCopy,
                                contentDescription = s("Copiar", "Copy", "Copiar"),
                                onClick = { viewModel.beginTransfer(move = false) },
                                size = 40.dp,
                            )
                            GlassIconButton(
                                icon = Icons.Rounded.DriveFileMove,
                                contentDescription = s("Mover", "Move", "Mover"),
                                onClick = { viewModel.beginTransfer(move = true) },
                                size = 40.dp,
                            )
                            GlassIconButton(
                                icon = Icons.Rounded.FolderZip,
                                contentDescription = s("Compactar", "Compress", "Comprimir"),
                                onClick = { compressDialogOpen = true },
                                size = 40.dp,
                            )
                            if (cloudAccounts.isNotEmpty()) {
                                GlassIconButton(
                                    icon = Icons.Rounded.CloudUpload,
                                    contentDescription = s("Enviar para a Nuvem", "Send to Cloud", "Enviar a la Nube"),
                                    onClick = { sendToCloudEntries = selectedEntries },
                                    size = 40.dp,
                                    tint = Color(0xFF818CF8),
                                )
                            }
                            if (selectedEntries.any { isApkOrObb(it) }) {
                                GlassChip(
                                    text = s("Empacotar como XAPK", "Pack as XAPK", "Empaquetar como XAPK"),
                                    icon = Icons.Rounded.Archive,
                                    onClick = {
                                        viewModel.packAsXapk(selectedEntries)
                                        viewModel.clearSelection()
                                    },
                                )
                            }
                            if (selectedEntries.any { isPackageName(it.name) }) {
                                GlassIconButton(
                                    icon = Icons.Rounded.Android,
                                    contentDescription = s("Instalar selecionados", "Install selected", "Instalar seleccionados"),
                                    onClick = {
                                        val firstPkg = selectedEntries.firstOrNull { isPackageName(it.name) }
                                        viewModel.clearSelection()
                                        if (firstPkg != null) viewModel.inspectPackage(firstPkg)
                                    },
                                    size = 40.dp,
                                    tint = Color(0xFF4ADE80),
                                )
                            }
                            if (selectedEntries.size == 1) {
                                GlassIconButton(
                                    icon = Icons.Rounded.Edit,
                                    contentDescription = s("Renomear", "Rename", "Renombrar"),
                                    onClick = { dialog = FilesDialog.Rename(selectedEntries.first()) },
                                    size = 40.dp,
                                )
                                GlassIconButton(
                                    icon = Icons.Rounded.Info,
                                    contentDescription = s("Detalhes", "Details", "Detalles"),
                                    onClick = {
                                        dialog = FilesDialog.Details(selectedEntries.first(), supportsMetadata)
                                    },
                                    size = 40.dp,
                                )
                            }
                            GlassIconButton(
                                icon = Icons.Rounded.Delete,
                                contentDescription = s("Excluir", "Delete", "Eliminar"),
                                onClick = { dialog = FilesDialog.Delete(selectedEntries) },
                                size = 40.dp,
                                tint = Color(0xFFFF8A96),
                            )
                            GlassIconButton(
                                icon = Icons.Rounded.Close,
                                contentDescription = s("Fechar seleção", "Close selection", "Cerrar selección"),
                                onClick = { viewModel.clearSelection() },
                                size = 40.dp,
                            )
                        }
                    }
                }
            }
            }
            // Menu flutuante (FAB / barra de ações) dentro do mesmo provider de opacidade
            FloatingMenu(
                settings = settings,
                hidden = !tracker.visible,
                selectionActive = (tab?.selectionActive == true) || ui.clipboard != null,
                onNewFolder = { dialog = FilesDialog.CreateFolder() },
                onNewFile = { dialog = FilesDialog.CreateFile },
                onOpenSheet = { viewModel.showSheet() },
                onOpenApps = onOpenApps,
                onOpenSettings = onOpenSettings,
            )
        }

        if (ui.busyMessage != null) {
            BusyOverlay(ui.busyMessage!!)
        }
    }

    // ------------------------------------------------------------ gaveta de modos
    if (ui.sheetOpen) {
        StorageModeSheet(
            ui = ui,
            viewModel = viewModel,
            onMountSaf = { safLauncher.launch(null) },
            onOpenApps = onOpenApps,
            onOpenSettings = onOpenSettings,
            onOpenTrash = onOpenTrash,
            onOpenTasks = onOpenTasks,
            onOpenNetwork = onOpenNetwork,
            onOpenSafFolder = onOpenSafFolder,
            onPickSafFolder = onPickSafFolder,
            onOpenCloudAccount = { accountId -> viewModel.openCloudAccount(accountId) },
            onAddCloud = {
                viewModel.hideSheet()
                addCloudDialogOpen = true
            },
            onDeleteCloudAccount = { accountId ->
                CloudAccountStore.delete(context, accountId)
                viewModel.onCloudAccountDeleted(accountId)
            },
            onAddStorage = {
                viewModel.hideSheet()
                addStorageDialogOpen = true
            },
            onCustomizeShortcuts = {
                viewModel.hideSheet()
                customizeShortcutsOpen = true
            },
        )
    }

    if (addStorageDialogOpen) {
        AddStorageDialog(
            onDismiss = { addStorageDialogOpen = false },
            onPickDocumentsProvider = { onPickSafFolder() },
            onAddCloud = { addCloudDialogOpen = true },
            onOpenNetwork = { onOpenNetwork() },
            onCustomizeShortcuts = { customizeShortcutsOpen = true },
        )
    }

    if (customizeShortcutsOpen) {
        CustomizeShortcutsDialog(
            initialDir = tab?.currentPath?.takeIf { it.startsWith("/") } ?: "/storage/emulated/0",
            onDismiss = { customizeShortcutsOpen = false },
        )
    }

    apkToolTarget?.let { (srcFile, outDir, toolMode) ->
        ApkToolsDialog(
            sourceApkFile = srcFile,
            displayName = apkToolDisplayName,
            mode = toolMode,
            outputDir = outDir,
            onDismiss = { apkToolTarget = null },
            onCompleted = { viewModel.reloadAllTabs() },
            onInstallOutput = { outApk ->
                apkToolTarget = null
                viewModel.inspectPackage(
                    BackendEntry(
                        name = outApk.name,
                        path = outApk.absolutePath,
                        isDirectory = false,
                        size = outApk.length(),
                        lastModified = outApk.lastModified(),
                    ),
                )
            },
        )
    }

    if (addCloudDialogOpen) {
        AddCloudDialog(
            onDismiss = { addCloudDialogOpen = false },
            onConnected = { acc ->
                addCloudDialogOpen = false
                viewModel.openCloudAccount(acc.id)
            },
        )
    }

    oauthErrorDialogMsg?.let { errMsg ->
        GlassDialog(
            onDismiss = { oauthErrorDialogMsg = null },
            title = s("Erro ao conectar nuvem", "Cloud connection error", "Error al conectar la nube"),
            confirmText = s("Tentar novamente", "Try again", "Reintentar"),
            dismissText = s("Fechar", "Close", "Cerrar"),
            onConfirm = {
                oauthErrorDialogMsg = null
                addCloudDialogOpen = true
            },
        ) {
            Text(
                text = errMsg,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }

    sendToCloudEntries?.let { uploadItems ->
        SendToCloudDialog(
            entries = uploadItems,
            accounts = cloudAccounts,
            onDismiss = { sendToCloudEntries = null },
            onConfirm = { accountId, targetDir ->
                sendToCloudEntries = null
                viewModel.sendToCloud(uploadItems, accountId, targetDir)
                viewModel.clearSelection()
            },
        )
    }

    // Prompt de senha para arquivo compactado protegido
    archivePasswordTarget?.let { path ->
        GlassDialog(
            onDismiss = { archivePasswordTarget = null },
            title = s(
                "Arquivo protegido por senha",
                "Password-protected archive",
                "Archivo protegido con contraseña",
            ),
            confirmText = s("Abrir", "Open", "Abrir"),
            confirmEnabled = archivePasswordDraft.isNotBlank(),
            onConfirm = {
                val pwd = archivePasswordDraft
                archivePasswordTarget = null
                viewModel.openArchive(path, pwd)
            },
        ) {
            var showArchivePassword by remember { mutableStateOf(false) }
            Text(
                text = path.substringAfterLast('/'),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            com.dfdx047.liquidfiles.ui.dialogs.PasswordGlassField(
                value = archivePasswordDraft,
                visible = showArchivePassword,
                onValueChange = { archivePasswordDraft = it },
                onToggleVisible = { showArchivePassword = !showArchivePassword },
                onImeDone = {
                    if (archivePasswordDraft.isNotBlank()) {
                        val pwd = archivePasswordDraft
                        archivePasswordTarget = null
                        viewModel.openArchive(path, pwd)
                    }
                },
            )
        }
    }

    // ------------------------------------------------------------ diálogos Etapa 4

    // Extrair (menu de contexto ⋮ → "Extrair"): destino, senha, in-place,
    // verificação e journal — enfileira no TaskQueueManager + FileOperationService.
    extractDialogEntry?.let { entry ->
        ExtractDialog(
            archivePath = entry.path,
            defaultDestDir = tab?.currentPath ?: "/storage/emulated/0",
            onDismiss = { extractDialogEntry = null },
            onConfirm = { options ->
                extractDialogEntry = null
                viewModel.enqueueExtract(entry.path, options)
            },
        )
    }

    // Compactar (barra de seleção múltipla): nova assinatura
    // (sourcePaths, defaultDir, defaultName, onDismiss, onConfirm).
    if (compressDialogOpen) {
        CompressDialog(
            sourcePaths = selectedEntries.map { it.path },
            defaultDir = tab?.currentPath ?: "",
            defaultName = defaultArchiveName(selectedEntries, tab?.currentPath ?: ""),
            onDismiss = { compressDialogOpen = false },
            onConfirm = { outputPath, options ->
                compressDialogOpen = false
                viewModel.enqueueCompress(selectedEntries, outputPath, options)
                viewModel.clearSelection()
            },
        )
    }

    // Compactar um único arquivo/pasta (menu de contexto ⋮)
    compressSingleEntry?.let { entry ->
        CompressDialog(
            sourcePaths = listOf(entry.path),
            defaultDir = tab?.currentPath ?: "",
            defaultName = defaultArchiveName(listOf(entry), tab?.currentPath ?: ""),
            onDismiss = { compressSingleEntry = null },
            onConfirm = { outputPath, options ->
                compressSingleEntry = null
                viewModel.enqueueCompress(listOf(entry), outputPath, options)
            },
        )
    }

    // v0.1-beta: menu de contexto de um arquivo/pasta (botão ⋮ da linha)
    contextMenuEntry?.let { entry ->
        FileActionsSheet(
            entry = entry,
            isPackage = isPackageName(entry.name),
            hasOtherTab = ui.tabs.size >= 2,
            hasCloudAccounts = cloudAccounts.isNotEmpty(),
            onAction = { action ->
                when (action) {
                    FileAction.OPEN -> viewModel.openEntry(entry, context)
                    FileAction.OPEN_WITH -> viewModel.openEntryWithDialog(entry, context)
                    FileAction.COPY -> viewModel.beginTransferForEntries(listOf(entry), move = false)
                    FileAction.MOVE -> viewModel.beginTransferForEntries(listOf(entry), move = true)
                    FileAction.OPEN_AS_TEXT -> onOpenTextEditor(entry)
                    FileAction.COMPRESS -> compressSingleEntry = entry
                    FileAction.EXTRACT -> extractDialogEntry = entry
                    FileAction.RENAME -> dialog = FilesDialog.Rename(entry)
                    FileAction.DETAILS -> dialog = FilesDialog.Details(entry, supportsMetadata)
                    FileAction.DELETE -> dialog = FilesDialog.Delete(listOf(entry))
                    FileAction.INSTALL ->
                        viewModel.inspectPackage(entry)
                    FileAction.PACK_AS_XAPK ->
                        viewModel.packAsXapk(listOf(entry))
                    // Etapa 2: um toque envia direto para a pasta da outra aba
                    FileAction.COPY_TO_OTHER_TAB ->
                        viewModel.transferEntriesToOtherTab(listOf(entry), move = false)
                    FileAction.MOVE_TO_OTHER_TAB ->
                        viewModel.transferEntriesToOtherTab(listOf(entry), move = true)
                    FileAction.SEND_TO_CLOUD ->
                        sendToCloudEntries = listOf(entry)
                    FileAction.PIN_SHORTCUT -> {
                        SettingsRepository.addCustomShortcut(
                            label = entry.name,
                            path = entry.path,
                            showInTopBar = true,
                            showInStorageSheet = true,
                        )
                        viewModel.showMessage(
                            tr(
                                "Atalho \"${entry.name}\" fixado",
                                "Shortcut \"${entry.name}\" pinned",
                                "Atajo \"${entry.name}\" fijado",
                            ),
                        )
                    }
                    FileAction.CLONE_APK -> viewModel.prepareLocalFileForTool(entry) { file, outDir ->
                        apkToolDisplayName = entry.name
                        apkToolTarget = Triple(file, outDir, ApkToolMode.CLONE)
                    }
                    FileAction.SIGN_APK -> viewModel.prepareLocalFileForTool(entry) { file, outDir ->
                        apkToolDisplayName = entry.name
                        apkToolTarget = Triple(file, outDir, ApkToolMode.SIGN)
                    }
                    FileAction.INJECT_DOC_PROVIDER -> viewModel.prepareLocalFileForTool(entry) { file, outDir ->
                        apkToolDisplayName = entry.name
                        apkToolTarget = Triple(file, outDir, ApkToolMode.INJECT_DOC_PROVIDER)
                    }
                }
            },
            onDismiss = { contextMenuEntry = null },
        )
    }

    // Etapa 5: inspetor/instalador de pacotes (.apk, .xapk, .apks, .apkm)
    ui.inspectedPackage?.let { inspected ->
        PackageInspectorSheet(
            pkg = inspected,
            onDismiss = { viewModel.dismissPackageInspector() },
            onInstallSuccess = { viewModel.reloadAllTabs() },
        )
    }

    // Diálogo "Abrir com" (escolha "Apenas uma vez" / "Sempre" + limpar padrão)
    ui.pendingOpenWith?.let { target ->
        OpenWithDialog(
            target = target,
            onDismiss = { viewModel.dismissOpenWith() },
            onOpen = { candidate, always -> viewModel.openWithCandidate(candidate, always, context) },
            onClearDefault = { viewModel.clearDefaultForOpenWith() },
        )
    }

    // ------------------------------------------------------------ diálogos
    when (val d = dialog) {
        is FilesDialog.CreateFolder -> CreateFolderDialog(
            onDismiss = { dialog = null },
            onCreate = { name ->
                dialog = null
                viewModel.createFolder(name, enterAfter = d.enterAfter)
            },
        )
        FilesDialog.CreateFile -> CreateFileDialog(
            onDismiss = { dialog = null },
            onCreate = { name, openInEditor ->
                dialog = null
                viewModel.createFile(name, openInEditor) { created ->
                    onOpenTextEditor(created)
                }
            },
        )
        is FilesDialog.Rename -> RenameDialog(
            entry = d.entry,
            onDismiss = { dialog = null },
            onRename = { entry, newName -> dialog = null; viewModel.renameItem(entry, newName) },
        )
        is FilesDialog.Delete -> DeleteDialog(
            entries = d.entries,
            onDismiss = { dialog = null },
            onDelete = { entries, toTrash -> dialog = null; viewModel.deleteEntries(entries, toTrash) },
        )
        is FilesDialog.Details -> DetailsDialog(
            entry = d.entry,
            supportsMetadata = d.supportsMetadata,
            backendMode = tab?.mode,
            safRootId = tab?.safRootId,
            onDismiss = { dialog = null },
            onChmod = { octal -> viewModel.chmodEntry(d.entry, octal) },
            onChown = { owner, group -> viewModel.chownEntry(d.entry, owner, group) },
        )
        null -> Unit
    }
}

// ---------------------------------------------------------------------- top bar

/**
 * Barra superior limpa: botão voltar, breadcrumb clicável com espaço de sobra,
 * selo de privilégio (Root/Shizuku/SAF) e ícones discretos de Busca e
 * Configurações — sem cápsula expansível (que cortava o nome da pasta).
 * Em modo compacto/horizontal os paddings encolhem para liberar área útil.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopBar(
    tab: BrowserTabState?,
    safRootName: String?,
    externalVolumes: List<ExternalVolume>,
    compact: Boolean,
    searchExpanded: Boolean,
    isGridView: Boolean,
    detailLevel: DetailLevel,
    onBack: () -> Unit,
    onJumpSegment: (BreadcrumbSegment) -> Unit,
    onCopyPath: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onToggleGrid: () -> Unit,
    onSetDetailLevel: (DetailLevel) -> Unit,
    onSetSortBy: (SortBy) -> Unit,
    onToggleDirection: () -> Unit,
    onToggleHidden: () -> Unit,
    onSelectAll: () -> Unit,
    onOpenSheet: () -> Unit,
    onOpenSettings: () -> Unit,
    selectionCount: Int = 0,
    onClearSelection: () -> Unit = {},
    onInvertSelection: () -> Unit = {},
    activeTaskCount: Int = 0,
    hasAnyTasks: Boolean = false,
    hasTaskErrors: Boolean = false,
    activeTask: FileTask? = null,
    onOpenTasks: () -> Unit = {},
    onOpenAutomation: () -> Unit = {},
) {
    val palette = LocalLiquidPalette.current
    val density = LocalDensity.current
    val hPad = if (compact) 10.dp else 14.dp
    val barHeight = if (compact) 48.dp else 56.dp
    val btnSize = if (compact) 36.dp else 40.dp
    val gap = if (compact) 5.dp else 7.dp
    val crumbScroll = rememberScrollState()
    var overflowOpen by remember { mutableStateOf(false) }
    var overflowAnchorBottomPx by remember { mutableStateOf(0f) }
    // Altura da janela da Activity (lida FORA do Popup: dentro dele LocalView é a janela do popup).
    val rootHeightPx = LocalView.current.rootView.height

    LaunchedEffect(tab?.id, tab?.currentPath, tab?.archiveContextPath, tab?.archiveInternalDir) {
        delay(50)
        crumbScroll.animateScrollTo(crumbScroll.maxValue)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            .padding(horizontal = hPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        if (selectionCount > 0) {
            GlassIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = s("Fechar seleção", "Close selection", "Cerrar selección"),
                onClick = onClearSelection,
                size = btnSize,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .liquidGlass(RoundedCornerShape(50)),
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (compact) 12.dp else 14.dp,
                        vertical = if (compact) 7.dp else 10.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = s(
                            "$selectionCount selecionado(s)",
                            "$selectionCount selected",
                            "$selectionCount seleccionado(s)",
                        ),
                        color = palette.accent,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            GlassIconButton(
                icon = Icons.Rounded.SelectAll,
                contentDescription = s("Selecionar tudo", "Select all", "Seleccionar todo"),
                onClick = onSelectAll,
                size = btnSize,
            )
            GlassIconButton(
                icon = Icons.Rounded.SwapHoriz,
                contentDescription = s("Inverter seleção", "Invert selection", "Invertir selección"),
                onClick = onInvertSelection,
                size = btnSize,
            )
        } else {
            GlassIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = s("Voltar", "Back", "Volver"),
                onClick = onBack,
                enabled = tab?.canGoBack == true,
                size = btnSize,
            )

            // Breadcrumb respirável em pílula única com auto-scroll para o fim
            // Toque simples navega; pressionar e segurar (long-press) abre menu "Copiar caminho"
            val haptic = LocalHapticFeedback.current
            var menuSegmentIndex by remember(tab?.id, tab?.currentPath, tab?.archiveContextPath, tab?.archiveInternalDir) {
                mutableStateOf<Int?>(null)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .liquidGlass(RoundedCornerShape(50)),
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(crumbScroll)
                        .padding(horizontal = if (compact) 10.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (tab != null) {
                        val crumbs = crumbsFor(tab, safRootName, externalVolumes)
                        crumbs.forEachIndexed { index, segment ->
                            if (index > 0) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = TextSecondary.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .padding(horizontal = 1.dp)
                                        .size(15.dp),
                                )
                            }
                            val isLast = index == crumbs.lastIndex
                            Box(contentAlignment = Alignment.Center) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(50))
                                        .combinedClickable(
                                            onClick = { onJumpSegment(segment) },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuSegmentIndex = index
                                            },
                                        )
                                        .padding(horizontal = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = segment.label,
                                        color = if (isLast) TextPrimary else TextSecondary,
                                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuSegmentIndex == index,
                                    onDismissRequest = { menuSegmentIndex = null },
                                    containerColor = palette.surface.copy(alpha = 0.96f),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    text = xmlString(R.string.breadcrumb_copy_path),
                                                    color = TextPrimary,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                                Text(
                                                    text = segment.copyPath,
                                                    color = TextSecondary,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = null,
                                                tint = palette.accent,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        },
                                        onClick = {
                                            menuSegmentIndex = null
                                            onCopyPath(segment.copyPath)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (tab?.isLoading == true) {
                        Spacer(Modifier.width(8.dp))
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }

            PrivilegeBadge(tab?.mode)

            if (hasAnyTasks) {
                Row(
                    modifier = Modifier
                        .liquidGlass(RoundedCornerShape(50))
                        .clickable(onClick = onOpenTasks)
                        .padding(
                            horizontal = if (compact) 8.dp else 10.dp,
                            vertical = if (compact) 7.dp else 8.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Task,
                        contentDescription = s("Tarefas em segundo plano", "Background tasks", "Tareas en segundo plano"),
                        tint = if (hasTaskErrors) Color(0xFFFF8A96) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    if (activeTaskCount > 0) {
                        val badgeText = if (activeTask != null && !activeTask.isIndeterminate) {
                            "${(activeTask.progress.coerceIn(0f, 1f) * 100).toInt()}%"
                        } else {
                            "$activeTaskCount"
                        }
                        Text(
                            text = badgeText,
                            color = TextPrimary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            GlassIconButton(
                icon = Icons.Rounded.Search,
                contentDescription = s("Buscar nesta pasta", "Search this folder", "Buscar en esta carpeta"),
                onClick = onToggleSearch,
                size = btnSize,
                tint = if (searchExpanded) palette.accent else TextPrimary,
            )

            Box(
                modifier = Modifier.onGloballyPositioned { coords ->
                    overflowAnchorBottomPx = coords.positionInWindow().y + coords.size.height
                },
            ) {
                GlassIconButton(
                    icon = Icons.Rounded.MoreVert,
                    contentDescription = s("Mais opções", "More options", "Más opciones"),
                    onClick = { overflowOpen = true },
                    size = btnSize,
                    tint = if (overflowOpen) palette.accent else TextPrimary,
                )
            if (overflowOpen) {
                val popupOffsetY = with(density) { (btnSize + 8.dp).roundToPx() }
                Popup(
                    alignment = Alignment.TopEnd,
                    offset = IntOffset(0, popupOffsetY),
                    onDismissRequest = { overflowOpen = false },
                    properties = PopupProperties(focusable = true),
                ) {
                    // Paisagem (Odin 2 Mini, 1080 px de altura): limita a altura ao
                    // espaço visível abaixo do botão e permite rolar todas as opções.
                    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
                    val maxMenuHeight = with(density) {
                        val free = rootHeightPx - overflowAnchorBottomPx - navBottomPx - 16.dp.toPx()
                        free.coerceAtLeast(160.dp.toPx()).toDp()
                    }
                    Column(
                        modifier = Modifier
                            .width(256.dp)
                            .heightIn(max = maxMenuHeight)
                            .clip(RoundedCornerShape(22.dp))
                            .background(palette.surface.copy(alpha = if (palette.pureBlack) 0.96f else 0.92f))
                            .liquidGlass(RoundedCornerShape(22.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 10.dp),
                    ) {
                        // ---- Ordenar por + direção
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Sort,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = s("ORDENAR POR", "SORT BY", "ORDENAR POR"),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                SortBy.NAME to s("Nome", "Name", "Nombre"),
                                SortBy.DATE to s("Data", "Date", "Fecha"),
                                SortBy.SIZE to s("Tam.", "Size", "Tam."),
                            ).forEach { (sort, label) ->
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    GlassChip(
                                        text = label,
                                        selected = tab?.sortBy == sort,
                                        onClick = { onSetSortBy(sort) },
                                    )
                                }
                            }
                        }
                        val asc = tab?.ascending != false
                        LiquidPopupMenuItem(
                            icon = if (asc) Icons.Rounded.North else Icons.Rounded.South,
                            tint = palette.accent,
                            label = if (asc) {
                                s("Ordem: Crescente", "Order: Ascending", "Orden: Ascendente")
                            } else {
                                s("Ordem: Decrescente", "Order: Descending", "Orden: Descendente")
                            },
                            onClick = { onToggleDirection() },
                        )

                        LiquidPopupDivider()

                        val showHidden = tab?.showHidden == true
                        LiquidPopupMenuItem(
                            icon = if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            tint = if (showHidden) palette.accent else TextSecondary,
                            label = s("Mostrar arquivos ocultos", "Show hidden files", "Mostrar archivos ocultos"),
                            checked = showHidden,
                            onClick = { onToggleHidden() },
                        )

                        LiquidPopupMenuItem(
                            icon = if (isGridView) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                            tint = palette.accent,
                            label = if (isGridView) {
                                s("Visualização: Lista", "View: List", "Vista: Lista")
                            } else {
                                s("Visualização: Grade", "View: Grid", "Vista: Cuadrícula")
                            },
                            onClick = {
                                overflowOpen = false
                                onToggleGrid()
                            },
                        )

                        Text(
                            text = s("NÍVEL DE DETALHES", "DETAIL LEVEL", "NIVEL DE DETALLES"),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 4.dp),
                        )
                        val lang = LocalAppLang.current
                        DetailLevel.entries.forEach { level ->
                            val isSelected = detailLevel == level
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSetDetailLevel(level) }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = level.localizedLabel(lang),
                                    color = if (isSelected) palette.accent else TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .background(
                                            if (isSelected) palette.accent else Color.White.copy(alpha = 0.08f),
                                            CircleShape,
                                        )
                                        .border(
                                            1.dp,
                                            if (isSelected) palette.accent else Color.White.copy(alpha = 0.22f),
                                            CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                }
                            }
                        }

                        LiquidPopupMenuItem(
                            icon = Icons.Rounded.SelectAll,
                            tint = palette.accent,
                            label = s("Selecionar tudo", "Select all", "Seleccionar todo"),
                            onClick = {
                                overflowOpen = false
                                onSelectAll()
                            },
                        )

                        LiquidPopupDivider()

                        LiquidPopupMenuItem(
                            icon = Icons.Rounded.Layers,
                            tint = palette.accent,
                            label = s("Armazenamentos & Modos", "Storage & Modes", "Almacenamiento y Modos"),
                            onClick = {
                                overflowOpen = false
                                onOpenSheet()
                            },
                        )
                        LiquidPopupMenuItem(
                            icon = Icons.Rounded.Task,
                            tint = palette.accent,
                            label = s("Tarefas", "Tasks", "Tareas"),
                            onClick = {
                                overflowOpen = false
                                onOpenTasks()
                            },
                        )
                        LiquidPopupMenuItem(
                            icon = Icons.Rounded.Bolt,
                            tint = palette.accent,
                            label = s("Automação / Regras", "Automation / Rules", "Automatización / Reglas"),
                            onClick = {
                                overflowOpen = false
                                onOpenAutomation()
                            },
                        )
                        LiquidPopupMenuItem(
                            icon = Icons.Rounded.Settings,
                            tint = palette.accent,
                            label = s("Configurações", "Settings", "Ajustes"),
                            onClick = {
                                overflowOpen = false
                                onOpenSettings()
                            },
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun LiquidPopupDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .height(1.dp)
            .background(Color.White.copy(alpha = 0.09f)),
    )
}

@Composable
private fun LiquidPopupMenuItem(
    icon: ImageVector,
    tint: Color,
    label: String,
    checked: Boolean? = null,
    onClick: () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
        Text(
            text = label,
            color = TextPrimary,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (checked != null) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .background(
                        if (checked) palette.accent else Color.White.copy(alpha = 0.08f),
                        CircleShape,
                    )
                    .border(
                        1.dp,
                        if (checked) palette.accent else Color.White.copy(alpha = 0.22f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}

/**
 * Superfície de um dos dois painéis do "Painel Duplo": etiqueta com o nome da
 * pasta, borda de destaque no painel ativo e toque para ativá-lo.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DualPanelSurface(
    active: Boolean,
    label: String,
    onActivate: () -> Unit,
    onCopyPath: () -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    val haptic = LocalHapticFeedback.current
    var headerMenuOpen by remember { mutableStateOf(false) }
    Column(modifier) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .combinedClickable(
                        onClick = onActivate,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            headerMenuOpen = true
                        },
                    )
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .background(
                            if (active) palette.accent else TextSecondary.copy(alpha = 0.45f),
                            CircleShape,
                        ),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    color = if (active) TextPrimary else TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (active) {
                    Text(
                        text = s("ATIVO", "ACTIVE", "ACTIVO"),
                        color = palette.accent,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            DropdownMenu(
                expanded = headerMenuOpen,
                onDismissRequest = { headerMenuOpen = false },
                containerColor = palette.surface.copy(alpha = 0.96f),
                shape = RoundedCornerShape(16.dp),
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = xmlString(R.string.breadcrumb_copy_path),
                            color = TextPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        headerMenuOpen = false
                        onCopyPath()
                    },
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .border(
                    width = if (active) 2.dp else 1.dp,
                    color = if (active) {
                        palette.accent.copy(alpha = 0.75f)
                    } else {
                        Color.White.copy(alpha = 0.10f)
                    },
                    shape = RoundedCornerShape(20.dp),
                )
                .clickable(onClick = onActivate),
        ) {
            content()
        }
    }
}

// ---------------------------------------------------------------------- clipboard global

/**
 * Etapa 2: barra de ações do clipboard global — "X itens — [Colar aqui]
 * [Cancelar]". Renderizada fora do HorizontalPager (overlay inferior) para
 * continuar visível ao deslizar entre as abas com itens copiados/movidos.
 */
@Composable
private fun ActiveTaskProgressPill(
    task: FileTask,
    onClick: () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    val pct = (task.progress.coerceIn(0f, 1f) * 100).toInt()
    val speedLabel = when {
        task.speedBytesPerSec <= 0L -> ""
        task.speedBytesPerSec < 1024L -> "${task.speedBytesPerSec} B/s"
        task.speedBytesPerSec < 1024L * 1024L -> String.format(java.util.Locale.getDefault(), "%.1f KB/s", task.speedBytesPerSec / 1024.0)
        else -> String.format(java.util.Locale.getDefault(), "%.1f MB/s", task.speedBytesPerSec / (1024.0 * 1024.0))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
            .liquidGlass(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Task,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(16.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (task.currentItemName.isNotBlank()) {
                    Text(
                        text = listOf(task.currentItemName, speedLabel)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = if (task.isIndeterminate) "…" else "$pct%",
                color = palette.accent,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (task.isIndeterminate) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50)),
                color = palette.accent,
                trackColor = Color.White.copy(alpha = 0.12f),
                strokeCap = StrokeCap.Round,
            )
        } else {
            LinearProgressIndicator(
                progress = { task.progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50)),
                color = palette.accent,
                trackColor = Color.White.copy(alpha = 0.12f),
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
private fun ClipboardActionBar(
    clipboard: GlobalClipboardState?,
    destinationLabel: String,
    onPaste: () -> Unit,
    onCreateFolder: () -> Unit,
    onCancel: () -> Unit,
) {
    AnimatedVisibility(
        visible = clipboard != null,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
    ) {
        if (clipboard != null) {
            val count = clipboard.sources.size
            Column(
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .liquidGlass(RoundedCornerShape(24.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = s(
                        "$count ${if (count == 1) "item" else "itens"} — " +
                            if (clipboard.isMove) "mover" else "copiar",
                        "$count ${if (count == 1) "item" else "items"} — " +
                            if (clipboard.isMove) "move" else "copy",
                        "$count ${if (count == 1) "elemento" else "elementos"} — " +
                            if (clipboard.isMove) "mover" else "copiar",
                    ) + if (destinationLabel.isNotBlank()) " → $destinationLabel" else "",
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 420.dp),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassButton(
                        text = s("Nova pasta", "New folder", "Nueva carpeta"),
                        onClick = onCreateFolder,
                        icon = Icons.Rounded.CreateNewFolder,
                    )
                    GlassButton(
                        text = s("Colar aqui", "Paste here", "Pegar aquí"),
                        onClick = onPaste,
                        icon = Icons.Rounded.ContentPaste,
                        fill = true,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    )
                    GlassButton(
                        text = s("Cancelar", "Cancel", "Cancelar"),
                        onClick = onCancel,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------- menu flutuante

/**
 * Menu flutuante (FAB / barra de ações) com 3 aparências configuráveis:
 *  - Cápsula Flutuante: pill translúcida que abre "Armazenamentos & Modos".
 *  - Barra Acoplada na Base: barra de ações fixa na base da tela.
 *  - Botão Circular Expansível: FAB que expande os atalhos sob demanda.
 * Com "Esconder ao rolar" ativo, some ao rolar para baixo junto com a top bar.
 */
@Composable
private fun BoxScope.FloatingMenu(
    settings: AppSettings,
    hidden: Boolean,
    selectionActive: Boolean = false,
    onNewFolder: () -> Unit,
    onNewFile: () -> Unit,
    onOpenSheet: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    // v0.1.1: com a seleção aberta, o FloatingMenu (nos 3 estilos) some por
    // completo para não sobrepor a barra de ferramentas de seleção
    val show = !selectionActive && (!settings.fabHideOnScroll || !hidden)
    // A barra acoplada ocupa a base inteira; os demais estilos ficam no canto
    val alignMod = when (settings.fabStyle) {
        FabStyle.BARRA_BASE -> Modifier.align(Alignment.BottomCenter)
        else -> Modifier.align(Alignment.BottomStart)
    }
    AnimatedVisibility(
        visible = show,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = alignMod,
    ) {
        when (settings.fabStyle) {
            // ------------------------------------------------------------ Cápsula Flutuante
            FabStyle.CAPSULA -> Row(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(start = 14.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassPill(
                    modifier = Modifier.clickable(onClick = onOpenSheet),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = s("Ações", "Actions", "Acciones"),
                        color = TextPrimary,
                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    )
                }
                // v0.1-beta: Novo Arquivo direto na cápsula (ao lado de "Ações")
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .liquidGlass(CircleShape)
                        .clickable(onClick = onNewFile),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NoteAdd,
                        contentDescription = s("Novo arquivo", "New file", "Nuevo archivo"),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // ------------------------------------------------------------ Barra Acoplada na Base
            FabStyle.BARRA_BASE -> Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = Icons.Rounded.CreateNewFolder,
                    contentDescription = s("Nova pasta", "New folder", "Nueva carpeta"),
                    onClick = onNewFolder,
                    size = 40.dp,
                )
                GlassIconButton(
                    icon = Icons.Rounded.NoteAdd,
                    contentDescription = s("Novo arquivo", "New file", "Nuevo archivo"),
                    onClick = onNewFile,
                    size = 40.dp,
                )
                GlassIconButton(
                    icon = Icons.Rounded.Layers,
                    contentDescription = s("Armazenamentos & Modos", "Storage & Modes", "Almacenamiento y Modos"),
                    onClick = onOpenSheet,
                    size = 40.dp,
                )
                GlassIconButton(
                    icon = Icons.Rounded.Android,
                    contentDescription = s("Apps Instalados", "Installed Apps", "Apps instaladas"),
                    onClick = onOpenApps,
                    size = 40.dp,
                )
                GlassIconButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = s("Configurações", "Settings", "Ajustes"),
                    onClick = onOpenSettings,
                    size = 40.dp,
                )
            }

            // ------------------------------------------------------------ Botão Circular Expansível
            FabStyle.FAB_CIRCULAR -> FabCircular(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(start = 14.dp, bottom = 14.dp),
                onNewFolder = onNewFolder,
                onNewFile = onNewFile,
                onOpenSheet = onOpenSheet,
                onOpenApps = onOpenApps,
                onOpenSettings = onOpenSettings,
            )
        }
    }
}

/** FAB circular que expande os mini-botões de atalho acima dele. */
@Composable
private fun FabCircular(
    modifier: Modifier = Modifier,
    onNewFolder: () -> Unit,
    onNewFile: () -> Unit,
    onOpenSheet: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier, horizontalAlignment = Alignment.Start) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FabMiniButton(Icons.Rounded.CreateNewFolder, s("Nova pasta", "New folder", "Nueva carpeta")) {
                    expanded = false
                    onNewFolder()
                }
                FabMiniButton(Icons.Rounded.NoteAdd, s("Novo arquivo", "New file", "Nuevo archivo")) {
                    expanded = false
                    onNewFile()
                }
                FabMiniButton(Icons.Rounded.Layers, s("Armazenamentos & Modos", "Storage & Modes", "Almacenamiento y Modos")) {
                    expanded = false
                    onOpenSheet()
                }
                FabMiniButton(Icons.Rounded.Android, s("Apps Instalados", "Installed Apps", "Apps instaladas")) {
                    expanded = false
                    onOpenApps()
                }
                FabMiniButton(Icons.Rounded.Settings, s("Configurações", "Settings", "Ajustes")) {
                    expanded = false
                    onOpenSettings()
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(palette.accent, palette.accent2)))
                .clickable { expanded = !expanded },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (expanded) Icons.Rounded.Close else Icons.Rounded.Bolt,
                contentDescription = if (expanded) {
                    s("Fechar menu", "Close menu", "Cerrar menú")
                } else {
                    s("Abrir menu de ações", "Open actions menu", "Abrir menú de acciones")
                },
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/** Mini-botão circular do FAB expandido. */
@Composable
private fun FabMiniButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    GlassIconButton(
        icon = icon,
        contentDescription = contentDescription,
        onClick = onClick,
        size = 42.dp,
    )
}

/** Selo sutil de privilégio ativo. */
@Composable
private fun PrivilegeBadge(mode: BackendMode?) {
    val (label, color) = when (mode) {
        BackendMode.ROOT -> "ROOT" to Color(0xFFFBBF24)
        BackendMode.SHIZUKU -> "ADB · SHIZUKU" to Color(0xFFA78BFA)
        BackendMode.SAF -> "SAF" to Color(0xFF60A5FA)
        BackendMode.SMB -> "SMB" to Color(0xFF38BDF8)
        BackendMode.FTP -> "FTP" to Color(0xFF34D399)
        BackendMode.CLOUD -> s("NUVEM", "CLOUD", "NUBE") to Color(0xFF818CF8)
        else -> return
    }
    Row(
        modifier = Modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(50))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .background(color, CircleShape)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = color,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

// ---------------------------------------------------------------------- abas

private fun modeColor(mode: BackendMode, accent: Color): Color = when (mode) {
    BackendMode.LOCAL -> accent
    BackendMode.ROOT -> Color(0xFFFBBF24)
    BackendMode.SHIZUKU -> LiquidViolet
    BackendMode.SAF -> Color(0xFF60A5FA)
    BackendMode.SMB -> Color(0xFF38BDF8)
    BackendMode.FTP -> Color(0xFF34D399)
    BackendMode.CLOUD -> Color(0xFF818CF8)
}

private fun tabLabel(
    tab: BrowserTabState,
    safRootName: String?,
    volumes: List<ExternalVolume> = emptyList(),
): String {
    if (tab.mode == BackendMode.SAF) return safRootName ?: "SAF"
    if (tab.mode == BackendMode.SMB || tab.mode == BackendMode.FTP || tab.mode == BackendMode.CLOUD) {
        val last = tab.currentPath.trim('/').substringAfterLast('/')
        return last.ifBlank { safRootName ?: tab.mode.name }
    }
    val path = tab.currentPath
    if (path == "/") return "Root /"
    return volumeRootLabel(path, volumes)
        ?: path.trimEnd('/').substringAfterLast('/').ifBlank { tr("Início", "Home", "Inicio") }
}

/** "Interno" / rótulo do cartão quando [path] é a RAIZ de um volume (em vez de "0" ou "A228-9EAF"). */
private fun volumeRootLabel(path: String, volumes: List<ExternalVolume>): String? {
    val clean = path.trimEnd('/')
    val internal = android.os.Environment.getExternalStorageDirectory().path.trimEnd('/')
    if (clean == internal) return tr("Interno", "Internal", "Interno")
    return volumes.firstOrNull { v -> v.path?.trimEnd('/') == clean }?.label
}

@Composable
private fun TabStrip(
    tabs: List<BrowserTabState>,
    activeId: Int,
    safRoots: List<com.dfdx047.liquidfiles.data.backend.saf.SafRoot>,
    safFolders: List<SavedSafFolder>,
    networkServers: List<NetworkServer>,
    cloudAccounts: List<CloudAccount>,
    volumes: List<ExternalVolume>,
    compact: Boolean,
    onSelect: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 10.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(tabs, key = { it.id }) { tab ->
                val active = tab.id == activeId
                val color = modeColor(tab.mode, MaterialTheme.colorScheme.primary)
                val safName = tab.safRootId?.let { id ->
                    safRoots.firstOrNull { it.id == id }?.displayName
                        ?: safFolders.firstOrNull { it.uri == id }?.label
                        ?: networkServers.firstOrNull { it.id == id }?.name
                        ?: cloudAccounts.firstOrNull { it.id == id }?.displayName
                }
                Row(
                    modifier = Modifier
                        .then(
                            if (active) {
                                Modifier
                                    .background(color.copy(alpha = 0.16f), RoundedCornerShape(50))
                                    .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50))
                            } else {
                                Modifier.liquidGlass(RoundedCornerShape(50))
                            }
                        )
                        .clip(RoundedCornerShape(50)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Rótulo e "×" são alvos IRMÃOS: um toque direto no rótulo tem
                    // prioridade sobre a área de toque expandida (48dp) do "×" —
                    // antes, tocar no nome de abas curtas (ex.: "0") fechava a aba.
                    Row(
                        modifier = Modifier
                            .clickable { onSelect(tab.id) }
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = if (tabs.size > 1) 4.dp else 12.dp)
                            .widthIn(min = 36.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(Modifier.size(7.dp).background(color, CircleShape))
                        Text(
                            text = tabLabel(tab, safName, volumes),
                            color = if (active) TextPrimary else TextSecondary,
                            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 120.dp),
                        )
                    }
                    if (tabs.size > 1) {
                        Box(
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .size(26.dp)
                                .clip(CircleShape)
                                .clickable { onClose(tab.id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = s("Fechar aba", "Close tab", "Cerrar pestaña"),
                                tint = TextSecondary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
        }
        GlassIconButton(
            icon = Icons.Rounded.Add,
            contentDescription = s("Nova aba", "New tab", "Nueva pestaña"),
            onClick = onAdd,
            size = 38.dp,
        )
    }
}

// ---------------------------------------------------------------------- storage

@Composable
private fun StorageCard(ui: RootUiState, compact: Boolean, onClick: () -> Unit = {}) {
    // Mostra o volume da aba ativa (cartão SD / USB OTG) em vez de sempre o interno.
    val activePath = ui.tabs.firstOrNull { it.id == ui.activeTabId }
        ?.takeIf { it.mode == BackendMode.LOCAL || it.mode == BackendMode.ROOT }
        ?.currentPath.orEmpty()
    val volume = ui.externalVolumes.firstOrNull { vol ->
        val vp = vol.path?.trimEnd('/') ?: return@firstOrNull false
        vol.totalBytes > 0L && (activePath == vp || activePath.startsWith("$vp/"))
    }
    val storage = if (volume != null) StorageInfo(volume.totalBytes, volume.availableBytes) else ui.storage
    val title = volume?.label ?: s("Armazenamento interno", "Internal storage", "Almacenamiento interno")
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 2.dp else 4.dp)
            // Abre "Armazenamentos & Modos" — inclusive durante Mover/Copiar,
            // quando a barra de colar cobre a barra inferior (ir ao cartão SD).
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(
            horizontal = 16.dp,
            vertical = if (compact) 8.dp else 13.dp,
        ),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (volume != null) Icons.Rounded.SdStorage else Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    color = TextPrimary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (storage != null) {
                        s(
                            "${formatSize(storage.used)} de ${formatSize(storage.total)}",
                            "${formatSize(storage.used)} of ${formatSize(storage.total)}",
                            "${formatSize(storage.used)} de ${formatSize(storage.total)}",
                        )
                    } else {
                        "…"
                    },
                    color = TextSecondary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                )
            }
            Spacer(Modifier.height(9.dp))
            GlassProgressBar(fraction = storage?.fractionUsed ?: 0f)
            if (storage != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = s(
                        "${formatSize(storage.available)} livres",
                        "${formatSize(storage.available)} free",
                        "${formatSize(storage.available)} libres",
                    ),
                    color = TextSecondary.copy(alpha = 0.8f),
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------- busca expansível

@Composable
private fun ExpandableSearchBar(
    query: String,
    compact: Boolean,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 3.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = s("Buscar nesta pasta…", "Search this folder…", "Buscar en esta carpeta…"),
            focusRequester = focusRequester,
            modifier = Modifier.weight(1f),
        )
        GlassIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = s("Fechar busca", "Close search", "Cerrar búsqueda"),
            onClick = onClose,
            size = if (compact) 38.dp else 42.dp,
        )
    }
}

// ---------------------------------------------------------------------- atalhos

private data class Shortcut(val label: String, val path: String, val icon: ImageVector)

@Composable
private fun ShortcutRow(
    currentPath: String,
    settings: AppSettings,
    onClick: (String) -> Unit,
    onCustomize: () -> Unit,
) {
    val lang = LocalAppLang.current
    val shortcuts = remember(lang, settings.hiddenBuiltinShortcuts, settings.customShortcuts) {
        fun pub(type: String) = Environment.getExternalStoragePublicDirectory(type).absolutePath
        val builtins = buildList {
            if ("INTERNAL" !in settings.hiddenBuiltinShortcuts) {
                add(Shortcut(tr("Interno", "Internal", "Interno", lang), "/storage/emulated/0", Icons.Rounded.PhoneAndroid))
            }
            if ("DOWNLOADS" !in settings.hiddenBuiltinShortcuts) {
                add(Shortcut(tr("Downloads", "Downloads", "Descargas", lang), pub(Environment.DIRECTORY_DOWNLOADS), Icons.Rounded.Download))
            }
            if ("DOCUMENTS" !in settings.hiddenBuiltinShortcuts) {
                add(Shortcut(tr("Documentos", "Documents", "Documentos", lang), pub(Environment.DIRECTORY_DOCUMENTS), Icons.Rounded.Description))
            }
            if ("PICTURES" !in settings.hiddenBuiltinShortcuts) {
                add(Shortcut(tr("Imagens", "Pictures", "Imágenes", lang), pub(Environment.DIRECTORY_PICTURES), Icons.Rounded.Image))
            }
            if ("MUSIC" !in settings.hiddenBuiltinShortcuts) {
                add(Shortcut(tr("Músicas", "Music", "Música", lang), pub(Environment.DIRECTORY_MUSIC), Icons.Rounded.MusicNote))
            }
        }
        val custom = settings.customShortcuts
            .filter { it.showInTopBar }
            .map { Shortcut(it.label, it.path, Icons.Rounded.Folder) }
        (builtins + custom).distinctBy { it.path }
    }
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(shortcuts, key = { it.path }) { shortcut ->
            GlassChip(
                text = shortcut.label,
                onClick = { onClick(shortcut.path) },
                icon = shortcut.icon,
                selected = currentPath == shortcut.path,
            )
        }
        item(key = "__customize_shortcuts__") {
            GlassIconButton(
                icon = Icons.Rounded.Tune,
                contentDescription = s("Personalizar atalhos", "Customize shortcuts", "Personalizar atajos"),
                onClick = onCustomize,
                size = 34.dp,
            )
        }
    }
}

// ---------------------------------------------------------------------- lista

@Composable
private fun FileList(
    items: List<BackendEntry>,
    selection: Set<String>,
    lastSelectedPath: String? = null,
    folderCounts: Map<String, Int> = emptyMap(),
    query: String,
    currentPath: String = "",
    loading: Boolean,
    isGridView: Boolean = false,
    compactMode: Boolean = false,
    detailLevel: DetailLevel = DetailLevel.STANDARD,
    dragToSelectEnabled: Boolean = true,
    tabError: String? = null,
    onRequestArchivePassword: (() -> Unit)? = null,
    scrollTracker: AutoHideTracker,
    iconLoader: suspend (BackendEntry) -> android.graphics.drawable.Drawable?,
    onItemMoreClick: (BackendEntry) -> Unit,
    onItemBodyClick: (BackendEntry) -> Unit,
    onItemCornerSelect: (BackendEntry) -> Unit,
    onSetSelection: (Set<String>, String?) -> Unit = { _, _ -> },
    onDragSelectingChanged: (Boolean) -> Unit = {},
    /** Etapa 2: índice do primeiro item visível a restaurar (scroll por aba). */
    restoreIndex: Int = 0,
    /** Etapa 2: offset em pixels do item [restoreIndex] a restaurar. */
    restoreOffset: Int = 0,
    /** Etapa 2: publica a posição de rolagem atual (salva no BrowserTabState). */
    onScrollPosition: ((Int, Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        if (items.isEmpty() && !loading) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    // Acima da LazyColumn (declarada depois): sem isso a lista
                    // vazia captura o toque e "Informar senha" não respondia.
                    .zIndex(1f)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LiquidGlassCard(
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(28.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = when {
                                tabError != null -> Icons.Rounded.Lock
                                query.isNotEmpty() -> Icons.Rounded.Search
                                else -> Icons.Rounded.Folder
                            },
                            contentDescription = null,
                            tint = if (tabError != null) Color(0xFFFBBF24) else TextSecondary,
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = when {
                                tabError != null -> tabError
                                query.isNotEmpty() -> s(
                                    "Nenhum resultado para \"$query\"",
                                    "No results for \"$query\"",
                                    "Sin resultados para \"$query\"",
                                )
                                else -> s("Pasta vazia", "Empty folder", "Carpeta vacía")
                            },
                            color = if (tabError != null) TextPrimary else TextSecondary,
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        )
                        if (tabError != null &&
                            (tabError.contains("Senha", ignoreCase = true) ||
                                tabError.contains("Password", ignoreCase = true) ||
                                tabError.contains("Contraseña", ignoreCase = true)) &&
                            onRequestArchivePassword != null
                        ) {
                            Spacer(Modifier.height(12.dp))
                            GlassButton(
                                text = s("Informar senha", "Enter password", "Ingresar contraseña"),
                                onClick = onRequestArchivePassword,
                                fill = true,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }

        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottomListPadding = 148.dp + navBottom
        val selectionActive = selection.isNotEmpty()
        val dragScope = rememberCoroutineScope()
        val dragDensity = LocalDensity.current
        val haptics = LocalHapticFeedback.current
        val currentItems by rememberUpdatedState(items)
        val currentSelection by rememberUpdatedState(selection)
        val currentLastSelectedPath by rememberUpdatedState(lastSelectedPath)
        val latestOnSetSelection by rememberUpdatedState(onSetSelection)
        val latestOnDragChanged by rememberUpdatedState(onDragSelectingChanged)
        val latestDragToSelectEnabled by rememberUpdatedState(dragToSelectEnabled)

        fun resolveRangeAnchorIndex(pressedIdx: Int, baseSelection: Set<String>): Int {
            if (baseSelection.isEmpty()) return pressedIdx
            val list = currentItems
            val lastPath = currentLastSelectedPath
            if (lastPath != null && lastPath in baseSelection) {
                val idx = list.indexOfFirst { it.path == lastPath }
                if (idx >= 0) return idx
            }
            return list.indices
                .filter { list[it].path in baseSelection }
                .minByOrNull { kotlin.math.abs(it - pressedIdx) }
                ?: pressedIdx
        }

        fun applyRangeSelection(
            anchorIndex: Int,
            targetIndex: Int,
            baseSelection: Set<String>,
            selectMode: Boolean,
            anchorPath: String? = null,
        ) {
            val list = currentItems
            if (list.isEmpty()) return
            val lo = minOf(anchorIndex, targetIndex).coerceIn(0, list.lastIndex)
            val hi = maxOf(anchorIndex, targetIndex).coerceIn(0, list.lastIndex)
            val rangePaths = HashSet<String>(hi - lo + 1)
            for (i in lo..hi) {
                rangePaths.add(list[i].path)
            }
            val next = if (selectMode) baseSelection + rangePaths else baseSelection - rangePaths
            latestOnSetSelection(next, anchorPath)
        }

        if (isGridView) {
            val gridState = rememberLazyGridState()
            var gridInitPath by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(currentPath) {
                if (gridInitPath == null) {
                    gridInitPath = currentPath
                } else if (gridInitPath != currentPath) {
                    gridInitPath = currentPath
                    runCatching { gridState.scrollToItem(0, 0) }
                }
            }
            LaunchedEffect(gridState) {
                if (restoreIndex > 0) runCatching { gridState.scrollToItem(restoreIndex, restoreOffset) }
                snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
                    .collect { (i, o) -> onScrollPosition?.invoke(i, o) }
            }

            var gridHeightPx by remember { mutableStateOf(0) }
            var dragging by remember { mutableStateOf(false) }
            var autoScrollJob by remember { mutableStateOf<Job?>(null) }
            val startPadPx = with(dragDensity) { (if (compactMode) 8.dp else 12.dp).toPx() }
            val edgePx = with(dragDensity) { 96.dp.toPx() }

            fun stopAutoScroll() {
                autoScrollJob?.cancel()
                autoScrollJob = null
            }

            DisposableEffect(Unit) {
                onDispose {
                    stopAutoScroll()
                    latestOnDragChanged(false)
                }
            }

            fun hitTestGridIndex(x: Float, y: Float): Int? {
                val maxIdx = currentItems.lastIndex
                if (maxIdx < 0) return null
                val adjX = x - startPadPx
                val adjY = y - gridState.layoutInfo.beforeContentPadding
                val visible = gridState.layoutInfo.visibleItemsInfo.filter { it.index in 0..maxIdx }
                visible.firstOrNull { item ->
                    adjX >= item.offset.x && adjX < item.offset.x + item.size.width &&
                        adjY >= item.offset.y && adjY < item.offset.y + item.size.height
                }?.let { return it.index }
                // Fallback suave em gaps entre cards na mesma faixa Y
                val gapTol = with(dragDensity) { 14.dp.toPx() }
                return visible.minByOrNull { item ->
                    val dx = when {
                        adjX < item.offset.x -> item.offset.x - adjX
                        adjX > item.offset.x + item.size.width -> adjX - (item.offset.x + item.size.width)
                        else -> 0f
                    }
                    val dy = when {
                        adjY < item.offset.y -> item.offset.y - adjY
                        adjY > item.offset.y + item.size.height -> adjY - (item.offset.y + item.size.height)
                        else -> 0f
                    }
                    dx * dx + dy * dy
                }?.takeIf { item ->
                    adjX >= item.offset.x - gapTol && adjX <= item.offset.x + item.size.width + gapTol &&
                        adjY >= item.offset.y - gapTol && adjY <= item.offset.y + item.size.height + gapTol
                }?.index
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = if (compactMode) 88.dp else 104.dp),
                state = gridState,
                userScrollEnabled = !dragging,
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { gridHeightPx = it.height }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val lp = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                            val pressedIdx = hitTestGridIndex(lp.position.x, lp.position.y) ?: return@awaitEachGesture
                            val pressedEntry = currentItems.getOrNull(pressedIdx) ?: return@awaitEachGesture

                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val baseSelection = currentSelection
                            val selectMode = pressedEntry.path !in baseSelection
                            val anchorIdx = if (baseSelection.isNotEmpty() && selectMode) {
                                resolveRangeAnchorIndex(pressedIdx, baseSelection)
                            } else {
                                pressedIdx
                            }
                            applyRangeSelection(
                                anchorIndex = anchorIdx,
                                targetIndex = pressedIdx,
                                baseSelection = baseSelection,
                                selectMode = selectMode,
                                anchorPath = if (selectMode) pressedEntry.path else null,
                            )
                            if (!latestDragToSelectEnabled) {
                                lp.consume()
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    val ch = ev.changes.firstOrNull { it.id == lp.id } ?: break
                                    ch.consume()
                                    if (!ch.pressed || ev.type == PointerEventType.Release) break
                                }
                                return@awaitEachGesture
                            }
                            var currentIdx = pressedIdx
                            var lastPointerPos = lp.position
                            dragging = true
                            latestOnDragChanged(true)

                            fun startGridAutoScroll(direction: Int) {
                                if (autoScrollJob?.isActive == true) return
                                autoScrollJob = dragScope.launch {
                                    while (dragging) {
                                        gridState.scroll(MutatePriority.UserInput) { scrollBy(direction * 24f) }
                                        hitTestGridIndex(lastPointerPos.x, lastPointerPos.y)?.let { idx ->
                                            if (idx != currentIdx) {
                                                currentIdx = idx
                                                val targetPath = if (selectMode) currentItems.getOrNull(currentIdx)?.path else null
                                                applyRangeSelection(anchorIdx, currentIdx, baseSelection, selectMode, targetPath)
                                            }
                                        }
                                        delay(16)
                                    }
                                }
                            }

                            try {
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    val ch = ev.changes.firstOrNull { it.id == lp.id } ?: break
                                    ch.consume()
                                    if (!ch.pressed || ev.type == PointerEventType.Release) break
                                    lastPointerPos = ch.position
                                    hitTestGridIndex(ch.position.x, ch.position.y)?.let { idx ->
                                        if (idx != currentIdx) {
                                            currentIdx = idx
                                            val targetPath = if (selectMode) currentItems.getOrNull(currentIdx)?.path else null
                                            applyRangeSelection(anchorIdx, currentIdx, baseSelection, selectMode, targetPath)
                                        }
                                    }
                                    val h = gridHeightPx
                                    if (h > 0) {
                                        when {
                                            ch.position.y < edgePx -> startGridAutoScroll(-1)
                                            ch.position.y > h - edgePx -> startGridAutoScroll(1)
                                            else -> stopAutoScroll()
                                        }
                                    }
                                }
                            } finally {
                                dragging = false
                                stopAutoScroll()
                                latestOnDragChanged(false)
                            }
                        }
                    }
                    .nestedScroll(scrollTracker)
                    .frostedScrollEdge(gridState),
                contentPadding = PaddingValues(
                    start = if (compactMode) 8.dp else 12.dp,
                    end = if (compactMode) 8.dp else 12.dp,
                    top = 6.dp,
                    bottom = bottomListPadding,
                ),
                horizontalArrangement = Arrangement.spacedBy(if (compactMode) 6.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(if (compactMode) 6.dp else 10.dp),
            ) {
                gridItemsIndexed(items, key = { _, entry -> entry.path }) { _, entry ->
                    FileGridItem(
                        entry = entry,
                        selected = entry.path in selection,
                        selectionActive = selectionActive,
                        folderCounts = folderCounts,
                        compactMode = compactMode,
                        detailLevel = detailLevel,
                        iconLoader = iconLoader,
                        onMoreClick = { onItemMoreClick(entry) },
                        onBodyTap = { onItemBodyClick(entry) },
                        onCornerSelect = { onItemCornerSelect(entry) },
                    )
                }
                if (items.isNotEmpty()) {
                    item(key = "__bottom_spacer__", span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(Modifier.height(48.dp))
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()

            // Reseta rolagem ao navegar para outro diretório dentro da mesma aba
            var initializedPath by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(currentPath) {
                if (initializedPath == null) {
                    initializedPath = currentPath
                } else if (initializedPath != currentPath) {
                    initializedPath = currentPath
                    runCatching { listState.scrollToItem(0, 0) }
                }
            }

            // Etapa 2: restaura a posição de rolagem salva quando a página é
            // recomposta e publica a posição atual ao rolar (persistida no
            // BrowserTabState via saveTabScroll).
            LaunchedEffect(listState) {
                if (restoreIndex > 0) runCatching { listState.scrollToItem(restoreIndex, restoreOffset) }
                snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                    .collect { (i, o) -> onScrollPosition?.invoke(i, o) }
            }

            var listHeightPx by remember { mutableStateOf(0) }
            var dragging by remember { mutableStateOf(false) }
            var autoScrollJob by remember { mutableStateOf<Job?>(null) }
            val edgePx = with(dragDensity) { 96.dp.toPx() }

            fun stopAutoScroll() {
                autoScrollJob?.cancel()
                autoScrollJob = null
            }

            DisposableEffect(Unit) {
                onDispose {
                    stopAutoScroll()
                    latestOnDragChanged(false)
                }
            }

            fun hitTestListIndex(y: Float): Int? {
                val maxIdx = currentItems.lastIndex
                if (maxIdx < 0) return null
                val adjY = y - listState.layoutInfo.beforeContentPadding
                val visible = listState.layoutInfo.visibleItemsInfo.filter { it.index in 0..maxIdx }
                visible.firstOrNull { adjY >= it.offset && adjY < it.offset + it.size }?.let { return it.index }
                val gapTol = with(dragDensity) { 8.dp.toPx() }
                return visible.minByOrNull { item ->
                    when {
                        adjY < item.offset -> item.offset - adjY
                        adjY > item.offset + item.size -> adjY - (item.offset + item.size)
                        else -> 0f
                    }
                }?.takeIf { item ->
                    adjY >= item.offset - gapTol && adjY <= item.offset + item.size + gapTol
                }?.index
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { listHeightPx = it.height }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val lp = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                            val pressedIdx = hitTestListIndex(lp.position.y) ?: return@awaitEachGesture
                            val pressedEntry = currentItems.getOrNull(pressedIdx) ?: return@awaitEachGesture

                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val baseSelection = currentSelection
                            val selectMode = pressedEntry.path !in baseSelection
                            val anchorIdx = if (baseSelection.isNotEmpty() && selectMode) {
                                resolveRangeAnchorIndex(pressedIdx, baseSelection)
                            } else {
                                pressedIdx
                            }
                            applyRangeSelection(
                                anchorIndex = anchorIdx,
                                targetIndex = pressedIdx,
                                baseSelection = baseSelection,
                                selectMode = selectMode,
                                anchorPath = if (selectMode) pressedEntry.path else null,
                            )
                            if (!latestDragToSelectEnabled) {
                                lp.consume()
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    val ch = ev.changes.firstOrNull { it.id == lp.id } ?: break
                                    ch.consume()
                                    if (!ch.pressed || ev.type == PointerEventType.Release) break
                                }
                                return@awaitEachGesture
                            }
                            var currentIdx = pressedIdx
                            var lastPointerY = lp.position.y
                            dragging = true
                            latestOnDragChanged(true)

                            fun startListAutoScroll(direction: Int) {
                                if (autoScrollJob?.isActive == true) return
                                autoScrollJob = dragScope.launch {
                                    while (dragging) {
                                        listState.scroll(MutatePriority.UserInput) { scrollBy(direction * 24f) }
                                        hitTestListIndex(lastPointerY)?.let { idx ->
                                            if (idx != currentIdx) {
                                                currentIdx = idx
                                                val targetPath = if (selectMode) currentItems.getOrNull(currentIdx)?.path else null
                                                applyRangeSelection(anchorIdx, currentIdx, baseSelection, selectMode, targetPath)
                                            }
                                        }
                                        delay(16)
                                    }
                                }
                            }

                            try {
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    val ch = ev.changes.firstOrNull { it.id == lp.id } ?: break
                                    ch.consume()
                                    if (!ch.pressed || ev.type == PointerEventType.Release) break
                                    lastPointerY = ch.position.y
                                    hitTestListIndex(ch.position.y)?.let { idx ->
                                        if (idx != currentIdx) {
                                            currentIdx = idx
                                            val targetPath = if (selectMode) currentItems.getOrNull(currentIdx)?.path else null
                                            applyRangeSelection(anchorIdx, currentIdx, baseSelection, selectMode, targetPath)
                                        }
                                    }
                                    val h = listHeightPx
                                    if (h > 0) {
                                        when {
                                            ch.position.y < edgePx -> startListAutoScroll(-1)
                                            ch.position.y > h - edgePx -> startListAutoScroll(1)
                                            else -> stopAutoScroll()
                                        }
                                    }
                                }
                            } finally {
                                dragging = false
                                stopAutoScroll()
                                latestOnDragChanged(false)
                            }
                        }
                    }
                    // Esconde/mostra a barra superior conforme a direção da rolagem
                    .nestedScroll(scrollTracker)
                    // Esmaecimento em vidro fosco nas bordas (tema ativo)
                    .frostedScrollEdge(listState),
                contentPadding = PaddingValues(
                    start = if (compactMode) 10.dp else 14.dp,
                    end = if (compactMode) 10.dp else 14.dp,
                    top = 4.dp,
                    bottom = bottomListPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(if (compactMode) 1.dp else 2.dp),
                state = listState,
                userScrollEnabled = !dragging,
            ) {
                itemsIndexed(items, key = { _, entry -> entry.path }) { index, entry ->
                    FileRow(
                        entry = entry,
                        index = index,
                        listState = listState,
                        selected = entry.path in selection,
                        selectionActive = selectionActive,
                        folderCounts = folderCounts,
                        compactMode = compactMode,
                        detailLevel = detailLevel,
                        iconLoader = iconLoader,
                        onMoreClick = { onItemMoreClick(entry) },
                        onBodyTap = { onItemBodyClick(entry) },
                        onCornerSelect = { onItemCornerSelect(entry) },
                    )
                }
                if (items.isNotEmpty()) {
                    item(key = "__bottom_spacer__") {
                        Spacer(Modifier.height(48.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FileGridItem(
    entry: BackendEntry,
    selected: Boolean,
    selectionActive: Boolean,
    folderCounts: Map<String, Int>,
    compactMode: Boolean,
    detailLevel: DetailLevel,
    iconLoader: suspend (BackendEntry) -> android.graphics.drawable.Drawable?,
    onMoreClick: () -> Unit,
    onBodyTap: () -> Unit,
    onCornerSelect: () -> Unit,
) {
    val iconColor = kindColor(entry.kind)
    val cardRadius = if (compactMode) 16.dp else 20.dp
    val latestBodyTap by rememberUpdatedState(onBodyTap)
    val latestCornerSelect by rememberUpdatedState(onCornerSelect)
    val apkIcon by androidx.compose.runtime.produceState<android.graphics.drawable.Drawable?>(
        initialValue = null,
        entry.path,
    ) {
        value = if (entry.kind == com.dfdx047.liquidfiles.data.FileKind.APK) {
            runCatching { iconLoader(entry) }.getOrNull()
        } else {
            null
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(cardRadius))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
                RoundedCornerShape(cardRadius),
            )
            .border(
                width = if (selected) 1.5.dp else 0.dp,
                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else Color.Transparent,
                shape = RoundedCornerShape(cardRadius),
            )
            .pointerInput(entry.path) {
                detectTapGestures(
                    onTap = { latestBodyTap() },
                )
            }
            .padding(if (compactMode) 5.dp else 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.18f)
                .clip(RoundedCornerShape(if (compactMode) 11.dp else 14.dp))
                .background(
                    if (!entry.isDirectory && isViewableImageName(entry.name)) {
                        Color.Transparent
                    } else {
                        iconColor.copy(alpha = 0.10f)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!entry.isDirectory && isViewableImageName(entry.name)) {
                MediaThumbnail(
                    entry = entry,
                    thumbnailSizePx = 256,
                    fallbackIconSize = if (compactMode) 24.dp else 32.dp,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val apkBitmap = remember(apkIcon) { apkIcon?.toImageBitmap() }
                if (apkBitmap != null) {
                    androidx.compose.foundation.Image(
                        bitmap = apkBitmap,
                        contentDescription = null,
                        modifier = Modifier
                            .size(if (compactMode) 34.dp else 46.dp)
                            .clip(RoundedCornerShape(9.dp)),
                    )
                } else {
                    Icon(
                        imageVector = kindIcon(entry.kind),
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(if (compactMode) 26.dp else 36.dp),
                    )
                }
            }

            // Canto superior esquerdo com hitbox confortável (44dp): seleciona direto sem abrir
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(44.dp)
                    .pointerInput(entry.path) {
                        detectTapGestures(
                            onTap = { latestCornerSelect() },
                        )
                    }
                    .padding(5.dp),
                contentAlignment = Alignment.TopStart,
            ) {
                when {
                    selected -> Box(
                        modifier = Modifier
                            .size(21.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    selectionActive -> Box(
                        modifier = Modifier
                            .size(21.dp)
                            .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                            .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                    )
                    else -> Box(
                        modifier = Modifier
                            .size(16.dp)
                            .background(Color.Black.copy(alpha = 0.16f), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(if (compactMode) 22.dp else 26.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(onClick = onMoreClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = s(
                        "Opções de ${entry.name}",
                        "Options for ${entry.name}",
                        "Opciones de ${entry.name}",
                    ),
                    tint = Color.White,
                    modifier = Modifier.size(if (compactMode) 12.dp else 14.dp),
                )
            }
        }

        Spacer(Modifier.height(if (compactMode) 4.dp else 7.dp))

        Text(
            text = entry.name,
            color = TextPrimary,
            style = if (compactMode) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compactMode) 28.dp else 34.dp),
        )

        if (detailLevel != DetailLevel.MINIMAL) {
            val lang = LocalAppLang.current
            val extTag = if (!entry.isDirectory) {
                entry.name.substringAfterLast('.', "").uppercase(java.util.Locale.ROOT).takeIf { it.isNotBlank() && it.length <= 6 }
            } else null
            val metaText = when {
                detailLevel == DetailLevel.FULL -> buildList {
                    if (entry.isDirectory) add(formatFolderSubtitle(entry, folderCounts, lang))
                    else if (entry.size >= 0) add(formatSize(entry.size))
                    if (entry.lastModified > 0L) add(formatDate(entry.lastModified))
                    if (extTag != null) add(extTag)
                    entry.modeString?.takeIf { it.isNotBlank() }?.let { add(it) }
                }.joinToString(" · ")
                entry.isDirectory -> formatFolderSubtitle(entry, folderCounts, lang)
                entry.size >= 0 -> formatSize(entry.size)
                else -> ""
            }
            if (metaText.isNotEmpty()) {
                Text(
                    text = metaText,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    maxLines = if (detailLevel == DetailLevel.FULL) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FileRow(
    entry: BackendEntry,
    index: Int,
    listState: androidx.compose.foundation.lazy.LazyListState,
    selected: Boolean,
    selectionActive: Boolean,
    folderCounts: Map<String, Int>,
    compactMode: Boolean,
    detailLevel: DetailLevel,
    iconLoader: suspend (BackendEntry) -> android.graphics.drawable.Drawable?,
    onMoreClick: () -> Unit,
    onBodyTap: () -> Unit,
    onCornerSelect: () -> Unit,
) {
    val iconColor = kindColor(entry.kind)
    val thumbSize = if (compactMode) 30.dp else 42.dp
    val iconBoxSize = if (compactMode) 30.dp else 40.dp
    val latestBodyTap by rememberUpdatedState(onBodyTap)
    val latestCornerSelect by rememberUpdatedState(onCornerSelect)
    // Fase 2: ícone real de APK/XAPK carregado de forma assíncrona (com cache)
    val apkIcon by androidx.compose.runtime.produceState<android.graphics.drawable.Drawable?>(
        initialValue = null,
        entry.path,
    ) {
        value = if (entry.kind == com.dfdx047.liquidfiles.data.FileKind.APK) {
            runCatching { iconLoader(entry) }.getOrNull()
        } else {
            null
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .frostedItemEdge(listState, index)
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)
                else Color.Transparent,
                RoundedCornerShape(if (compactMode) 14.dp else 18.dp),
            )
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                else Color.Transparent,
                shape = RoundedCornerShape(if (compactMode) 14.dp else 18.dp),
            )
            .pointerInput(entry.path) {
                detectTapGestures(
                    onTap = { latestBodyTap() },
                )
            }
            .padding(
                start = if (compactMode) 4.dp else 6.dp,
                end = if (compactMode) 8.dp else 12.dp,
                top = if (compactMode) 3.dp else 6.dp,
                bottom = if (compactMode) 3.dp else 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Hitbox confortável (>= 48dp) na área esquerda do ícone/miniatura para selecionar sem abrir
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .pointerInput(entry.path) {
                    detectTapGestures(
                        onTap = { latestCornerSelect() },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            if (!entry.isDirectory && isViewableImageName(entry.name)) {
                MediaThumbnail(
                    entry = entry,
                    modifier = Modifier
                        .size(thumbSize)
                        .clip(RoundedCornerShape(if (compactMode) 9.dp else 12.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(if (compactMode) 9.dp else 12.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(iconBoxSize)
                        .background(iconColor.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    val apkBitmap = remember(apkIcon) { apkIcon?.toImageBitmap() }
                    if (apkBitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = apkBitmap,
                            contentDescription = null,
                            modifier = Modifier
                                .size(if (compactMode) 22.dp else 28.dp)
                                .clip(RoundedCornerShape(7.dp)),
                        )
                    } else {
                        Icon(
                            imageVector = kindIcon(entry.kind),
                            contentDescription = null,
                            tint = iconColor,
                            modifier = Modifier.size(if (compactMode) 17.dp else 21.dp),
                        )
                    }
                }
            }

            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(2.dp)
                        .size(18.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .border(1.5.dp, Color.Black.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(11.dp),
                    )
                }
            } else if (selectionActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(2.dp)
                        .size(18.dp)
                        .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        .border(1.5.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = if (compactMode) 9.dp else 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (entry.isSymlink) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = s("Atalho", "Symlink", "Enlace simbólico"),
                        tint = TextSecondary,
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(13.dp),
                    )
                }
                Text(
                    text = entry.name,
                    color = TextPrimary,
                    style = if (compactMode) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (detailLevel != DetailLevel.MINIMAL) {
                val lang = LocalAppLang.current
                val subtitle = when {
                    entry.isSymlink && entry.symlinkTarget != null -> "→ ${entry.symlinkTarget}"
                    detailLevel == DetailLevel.FULL -> buildList {
                        if (entry.isDirectory) {
                            add(formatFolderSubtitle(entry, folderCounts, lang))
                        } else {
                            if (entry.size >= 0) add(formatSize(entry.size))
                            val ext = entry.name.substringAfterLast('.', "").uppercase(java.util.Locale.ROOT)
                            if (ext.isNotBlank() && ext.length <= 6) add(ext)
                        }
                        if (entry.lastModified > 0L) add(formatDate(entry.lastModified))
                        entry.modeString?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }.joinToString(" · ")
                    entry.isDirectory -> formatFolderSubtitle(entry, folderCounts, lang)
                    entry.size >= 0 -> "${formatSize(entry.size)} · ${formatDate(entry.lastModified)}"
                    else -> tr("Arquivo", "File", "Archivo", lang)
                }
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detailLevel == DetailLevel.FULL) {
                    val parent = shortParentPath(entry.path, lang)
                    if (parent.isNotEmpty()) {
                        Text(
                            text = parent,
                            color = TextSecondary.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        // v0.1-beta: menu de contexto (⋮) — abrir, abrir como texto, compactar…
        Box(
            modifier = Modifier
                .size(if (compactMode) 28.dp else 34.dp)
                .clip(CircleShape)
                .clickable(onClick = onMoreClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = s(
                    "Opções de ${entry.name}",
                    "Options for ${entry.name}",
                    "Opciones de ${entry.name}",
                ),
                tint = TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------- helpers

private fun kindIcon(kind: com.dfdx047.liquidfiles.data.FileKind): ImageVector = when (kind) {
    com.dfdx047.liquidfiles.data.FileKind.FOLDER -> Icons.Rounded.Folder
    com.dfdx047.liquidfiles.data.FileKind.IMAGE -> Icons.Rounded.Image
    com.dfdx047.liquidfiles.data.FileKind.VIDEO -> Icons.Rounded.Movie
    com.dfdx047.liquidfiles.data.FileKind.AUDIO -> Icons.Rounded.MusicNote
    com.dfdx047.liquidfiles.data.FileKind.APK -> Icons.Rounded.Android
    com.dfdx047.liquidfiles.data.FileKind.ARCHIVE -> Icons.Rounded.FolderZip
    com.dfdx047.liquidfiles.data.FileKind.CODE -> Icons.Rounded.Code
    com.dfdx047.liquidfiles.data.FileKind.TEXT -> Icons.Rounded.Description
    com.dfdx047.liquidfiles.data.FileKind.GENERIC -> Icons.Rounded.InsertDriveFile
}

private fun kindColor(kind: com.dfdx047.liquidfiles.data.FileKind): Color = when (kind) {
    com.dfdx047.liquidfiles.data.FileKind.FOLDER -> Color(0xFFFCD34D)
    com.dfdx047.liquidfiles.data.FileKind.IMAGE -> Color(0xFF22D3EE)
    com.dfdx047.liquidfiles.data.FileKind.VIDEO -> Color(0xFFA78BFA)
    com.dfdx047.liquidfiles.data.FileKind.AUDIO -> Color(0xFFF472B6)
    com.dfdx047.liquidfiles.data.FileKind.APK -> Color(0xFF4ADE80)
    com.dfdx047.liquidfiles.data.FileKind.ARCHIVE -> Color(0xFFFBBF24)
    com.dfdx047.liquidfiles.data.FileKind.CODE -> Color(0xFF60A5FA)
    com.dfdx047.liquidfiles.data.FileKind.TEXT -> Color(0xFF94A3B8)
    com.dfdx047.liquidfiles.data.FileKind.GENERIC -> Color(0xFF94A3B8)
}

@Composable
private fun BusyOverlay(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        LiquidGlassCard(shape = RoundedCornerShape(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 3.dp,
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = text,
                    color = TextPrimary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------- Fase 2: helpers

private val PACKAGE_EXTENSIONS = setOf("apk", "xapk", "apks", "apkm")

/** true para .apk/.xapk/.apks/.apkm (oferece instalação no menu rápido e na seleção). */
private fun isPackageName(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext in PACKAGE_EXTENSIONS
}

/** true para arquivos .apk ou .obb (elegíveis para empacotamento em XAPK). */
private fun isApkOrObb(entry: BackendEntry): Boolean {
    if (entry.isDirectory) return false
    val lower = entry.name.lowercase()
    return lower.endsWith(".apk") || lower.endsWith(".obb")
}

/** Nome padrão sugerido no diálogo de Compactar. */
private fun defaultArchiveName(entries: List<BackendEntry>, currentPath: String): String {
    if (entries.size == 1) {
        val base = entries.first().name.substringBeforeLast('.')
        if (base.isNotBlank()) return base
    }
    val folder = currentPath.trimEnd('/').substringAfterLast('/')
        .ifBlank { tr("Arquivo", "Archive", "Archivo") }
    val stamp = java.text.SimpleDateFormat("dd-MM_HHmm", java.util.Locale.getDefault())
        .format(java.util.Date())
    return "${folder}_$stamp"
}
/** Drawable → ImageBitmap para exibição via Image. */
private fun android.graphics.drawable.Drawable.toImageBitmap(): androidx.compose.ui.graphics.ImageBitmap {
    val w = intrinsicWidth.coerceAtLeast(1)
    val h = intrinsicHeight.coerceAtLeast(1)
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    setBounds(0, 0, w, h)
    draw(canvas)
    return bmp.asImageBitmap()
}

private fun shortParentPath(path: String, lang: AppLang): String {
    val parent = path.substringBeforeLast('/', "").trim()
    if (parent.isBlank() || parent == "/") return ""
    return parent.replace("/storage/emulated/0", tr("Interno", "Internal", "Interno", lang))
}

private fun formatFolderSubtitle(
    entry: BackendEntry,
    folderCounts: Map<String, Int>,
    lang: AppLang,
): String {
    val count = entry.itemCount ?: folderCounts[entry.path]
    return when {
        count == null -> "..."
        count == 0 -> tr("Pasta vazia", "Empty folder", "Carpeta vacía", lang)
        count == 1 -> tr("1 item", "1 item", "1 elemento", lang)
        count > 1 -> tr("$count itens", "$count items", "$count elementos", lang)
        else -> tr("Pasta", "Folder", "Carpeta", lang)
    }
}
