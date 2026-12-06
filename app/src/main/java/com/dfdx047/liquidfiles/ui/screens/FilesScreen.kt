package com.dfdx047.liquidfiles.ui.screens

import android.content.Intent
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.North
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Task
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.dfdx047.liquidfiles.data.StoragePermission
import com.dfdx047.liquidfiles.data.archive.ArchiveFormats
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.formatDate
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.data.installer.InstallMode
import com.dfdx047.liquidfiles.data.isEditableTextName
import com.dfdx047.liquidfiles.data.settings.AppSettings
import com.dfdx047.liquidfiles.data.settings.FabStyle
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.tasks.TaskQueueManager
import com.dfdx047.liquidfiles.ui.FileManagerViewModel
import com.dfdx047.liquidfiles.ui.EditorUi
import com.dfdx047.liquidfiles.ui.GlobalClipboardState
import com.dfdx047.liquidfiles.ui.RootUiState
import com.dfdx047.liquidfiles.ui.SortBy
import com.dfdx047.liquidfiles.ui.BrowserTabState
import com.dfdx047.liquidfiles.ui.crumbsFor
import com.dfdx047.liquidfiles.ui.components.AutoHideTracker
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.GlassPill
import com.dfdx047.liquidfiles.ui.components.LiquidAmbientBackground
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.frostedItemEdge
import com.dfdx047.liquidfiles.ui.components.frostedScrollEdge
import com.dfdx047.liquidfiles.ui.components.isCompactHeight
import com.dfdx047.liquidfiles.ui.components.isWideLayout
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.components.rememberAutoHideTracker
import com.dfdx047.liquidfiles.ui.dialogs.ArchiveAction
import com.dfdx047.liquidfiles.ui.dialogs.ArchiveActionsSheet
import com.dfdx047.liquidfiles.ui.dialogs.CompressDialog
import com.dfdx047.liquidfiles.ui.dialogs.CreateFileDialog
import com.dfdx047.liquidfiles.ui.dialogs.CreateFolderDialog
import com.dfdx047.liquidfiles.ui.dialogs.DeleteDialog
import com.dfdx047.liquidfiles.ui.dialogs.DetailsDialog
import com.dfdx047.liquidfiles.ui.dialogs.ExtractTargetDialog
import com.dfdx047.liquidfiles.ui.dialogs.FileAction
import com.dfdx047.liquidfiles.ui.dialogs.FileActionsSheet
import com.dfdx047.liquidfiles.ui.dialogs.GlassProgressBar
import com.dfdx047.liquidfiles.ui.dialogs.GlassTextField
import com.dfdx047.liquidfiles.ui.dialogs.InPlaceConfirmDialog
import com.dfdx047.liquidfiles.ui.dialogs.RenameDialog
import com.dfdx047.liquidfiles.ui.dialogs.TestResultDialog
import com.dfdx047.liquidfiles.ui.theme.LiquidViolet
import com.dfdx047.liquidfiles.ui.theme.LocalGlassOpacity
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

private sealed interface FilesDialog {
    data object CreateFolder : FilesDialog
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
) {
    val context = LocalContext.current
    val ui = viewModel.uiState
    var dialog by remember { mutableStateOf<FilesDialog?>(null) }

    // Fase 2: menu rápido de arquivos compactados + diálogos
    var archiveMenuEntry by remember { mutableStateOf<BackendEntry?>(null) }
    var compressDialogOpen by remember { mutableStateOf(false) }
    var extractTargetEntry by remember { mutableStateOf<BackendEntry?>(null) }

    // v0.1-beta: menu de contexto + compactação de item único + editor embutido
    var contextMenuEntry by remember { mutableStateOf<BackendEntry?>(null) }
    var compressSingleEntry by remember { mutableStateOf<BackendEntry?>(null) }
    // Último editor aberto: mantém o conteúdo visível durante a animação de saída
    var lastEditor by remember { mutableStateOf<EditorUi?>(null) }
    val editorState = ui.editor
    LaunchedEffect(editorState) {
        if (editorState != null) lastEditor = editorState
    }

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

    // Etapa 3: fila de tarefas em segundo plano — pílula clicável na top bar
    val queueTasks by TaskQueueManager.tasks.collectAsState()
    val activeTaskCount = queueTasks.count { it.status.isActive }
    val compact = isCompactHeight()
    val tracker = rememberAutoHideTracker()
    val searchFocus = remember { FocusRequester() }
    val downloadsPath = remember {
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
    }

    // Painel duplo: dois painéis independentes (lado a lado no horizontal/tablet
    // ou topo/base no retrato) → garante 2 abas abertas com conteúdo já carregado
    val dualPanelRequested = settings.dualPanelEnabled
    LaunchedEffect(dualPanelRequested, ui.tabs.size) {
        if (dualPanelRequested && ui.tabs.size < 2) {
            viewModel.addTab(BackendMode.LOCAL, null, downloadsPath)
        }
    }
    val dualPanel = dualPanelRequested && ui.tabs.size >= 2
    val panelsSideBySide = isWideLayout()
    val tabB = if (dualPanel) ui.tabs.firstOrNull { it.id != ui.activeTabId } else null
    val safRootNameB = tabB?.safRootId?.let { id ->
        ui.safRoots.firstOrNull { it.id == id }?.displayName
    }

    // Abre já com a pasta inicial (Interno/Downloads/Última pasta) carregada,
    // sem exigir nenhum toque do usuário
    LaunchedEffect(Unit) {
        viewModel.ensureStartupLoaded()
    }
    val filteredB = remember(tabB?.items, tabB?.query) {
        val items = tabB?.items ?: emptyList()
        val q = tabB?.query?.trim() ?: ""
        if (q.isEmpty()) items else items.filter { it.name.contains(q, ignoreCase = true) }
    }

    val tab = ui.tabs.firstOrNull { it.id == ui.activeTabId }
    val safRootName = tab?.safRootId?.let { id -> ui.safRoots.firstOrNull { it.id == id }?.displayName }

    // ------------------------------------------------------------ Etapa 2: abas laterais com swipe
    // HorizontalPager em tela cheia (1 página além do viewport), com scroll
    // independente por aba. Sincronização bidirecional com a aba ativa do VM:
    //  - swipe → snapshotFlow(currentPage) → switchTab
    //  - toque na TabStrip / abertura de aba → animateScrollToPage
    val pagerState = rememberPagerState(pageCount = { ui.tabs.size })
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            val pageTab = ui.tabs.getOrNull(page)
            if (pageTab != null && pageTab.id != ui.activeTabId) {
                viewModel.switchTab(pageTab.id)
            }
        }
    }
    LaunchedEffect(ui.activeTabId, ui.tabs.size) {
        val idx = ui.tabs.indexOfFirst { it.id == ui.activeTabId }
        if (idx >= 0 && idx != pagerState.currentPage) {
            runCatching { pagerState.animateScrollToPage(idx) }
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

    // Botão físico/gesto de voltar — respeita a pilha da aba ATIVA (a página
    // corrente do HorizontalPager é sincronizada com activeTabId): limpa a
    // seleção, cancela o clipboard global ou sobe um diretório da aba atual.
    // Com o editor embutido aberto, o BackHandler do editor tem prioridade.
    BackHandler(
        enabled = ui.editor == null &&
            ((tab?.selectionActive == true) || ui.clipboard != null || (tab?.canGoBack == true))
    ) {
        when {
            tab?.selectionActive == true -> viewModel.clearSelection()
            ui.clipboard != null -> viewModel.cancelPending()
            else -> viewModel.goBack()
        }
    }

    val filteredItems = remember(tab?.items, tab?.query) {
        val items = tab?.items ?: emptyList()
        val q = tab?.query?.trim() ?: ""
        if (q.isEmpty()) items else items.filter { it.name.contains(q, ignoreCase = true) }
    }
    val selectedEntries = remember(tab?.items, tab?.selectedPaths) {
        val sel = tab?.selectedPaths ?: emptySet()
        (tab?.items ?: emptyList()).filter { it.path in sel }
    }
    val supportsMetadata = tab?.mode == BackendMode.ROOT || tab?.mode == BackendMode.SHIZUKU

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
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
                TopBar(
                    tab = tab,
                    safRootName = safRootName,
                    compact = compact || settings.topBarCompact,
                    searchFocusRequester = searchFocus,
                    onBack = { viewModel.goBack() },
                    onJump = { viewModel.jumpTo(it) },
                    onOpenSettings = onOpenSettings,
                    activeTaskCount = activeTaskCount,
                    onOpenTasks = onOpenTasks,
                )
            }

            TabStrip(
                tabs = ui.tabs,
                activeId = ui.activeTabId,
                safRoots = ui.safRoots,
                compact = compact,
                onSelect = { viewModel.switchTab(it) },
                onClose = { viewModel.closeTab(it) },
                onAdd = { viewModel.addTabSameModeAsActive() },
            )

            StorageCard(ui, compact = compact)

            SearchRow(
                tab = tab,
                compact = compact,
                focusRequester = searchFocus,
                onQueryChange = { viewModel.setQuery(it) },
                onCycleSort = { cycleSort() },
                onToggleDirection = { viewModel.toggleAscending() },
                onToggleHidden = { viewModel.toggleHidden() },
            )

            // Fase 2: seleção turbinada (tudo / inverter / intervalo)
            if (tab?.selectionActive == true) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlassChip(text = "Selecionar tudo", onClick = { viewModel.selectAllFiles() })
                    GlassChip(text = "Inverter seleção", onClick = { viewModel.invertSelection() })
                    GlassChip(
                        text = "Selecionar intervalo",
                        onClick = { viewModel.selectRange() },
                        enabled = (tab.selectedPaths.size >= 2),
                    )
                }
            }

            if (tab != null && tab.mode != BackendMode.SAF) {
                ShortcutRow(
                    currentPath = tab.currentPath,
                    onClick = { viewModel.openAbsolute(it) },
                )
            }

            if (dualPanel && tab != null && tabB != null) {
                // --------------------------------- painel duplo: 2 pastas simultâneas
                // Lado a lado no horizontal/tablet; topo e base no modo retrato.
                // A borda destaca o painel ativo; tocar em qualquer um o ativa.
                if (panelsSideBySide) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DualPanelSurface(
                            active = true,
                            label = tabLabel(tab, safRootName),
                            onActivate = {},
                            modifier = Modifier.weight(1f),
                        ) {
                            FileList(
                                items = filteredItems,
                                selection = tab.selectedPaths,
                                query = tab.query,
                                loading = tab.isLoading,
                                scrollTracker = tracker,
                                iconLoader = { viewModel.apkIconFor(it) },
                                onItemMoreClick = { contextMenuEntry = it },
                                onItemClick = { entry ->
                                    if (tab.selectionActive) {
                                        viewModel.toggleSelection(entry.path)
                                    } else if (ArchiveFormats.isSupported(entry.name)) {
                                        archiveMenuEntry = entry
                                    } else if (!entry.isDirectory && isEditableTextName(entry.name)) {
                                        // v0.1-beta: texto/XML/Markdown/código abrem no editor embutido
                                        viewModel.openTextEditor(entry)
                                    } else {
                                        viewModel.openEntry(entry)
                                    }
                                },
                                onItemLongClick = { entry -> viewModel.toggleSelection(entry.path) },
                                onDragBegin = { entry -> viewModel.beginDragSelection(entry.path) },
                                onDragExtend = { paths -> viewModel.extendDragSelection(paths) },
                            )
                        }
                        DualPanelSurface(
                            active = false,
                            label = tabLabel(tabB, safRootNameB),
                            onActivate = { viewModel.switchTab(tabB.id) },
                            modifier = Modifier.weight(1f),
                        ) {
                            FileList(
                                items = filteredB,
                                selection = tabB.selectedPaths,
                                query = tabB.query,
                                loading = tabB.isLoading,
                                scrollTracker = tracker,
                                iconLoader = { viewModel.apkIconFor(it) },
                                onItemMoreClick = {
                                    // Ações no painel secundário ativam a aba correspondente
                                    viewModel.switchTab(tabB.id)
                                    contextMenuEntry = it
                                },
                                onItemClick = { entry ->
                                    // Ações no painel secundário ativam a aba correspondente
                                    viewModel.switchTab(tabB.id)
                                    if (tabB.selectionActive) {
                                        viewModel.toggleSelection(entry.path)
                                    } else if (ArchiveFormats.isSupported(entry.name)) {
                                        archiveMenuEntry = entry
                                    } else if (!entry.isDirectory && isEditableTextName(entry.name)) {
                                        viewModel.openTextEditor(entry)
                                    } else {
                                        viewModel.openEntry(entry)
                                    }
                                },
                                onItemLongClick = { entry ->
                                    viewModel.switchTab(tabB.id)
                                    viewModel.toggleSelection(entry.path)
                                },
                                onDragBegin = { entry ->
                                    viewModel.switchTab(tabB.id)
                                    viewModel.beginDragSelection(entry.path)
                                },
                                onDragExtend = { paths ->
                                    viewModel.switchTab(tabB.id)
                                    viewModel.extendDragSelection(paths)
                                },
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DualPanelSurface(
                            active = true,
                            label = tabLabel(tab, safRootName),
                            onActivate = {},
                            modifier = Modifier.weight(1f),
                        ) {
                            FileList(
                                items = filteredItems,
                                selection = tab.selectedPaths,
                                query = tab.query,
                                loading = tab.isLoading,
                                scrollTracker = tracker,
                                iconLoader = { viewModel.apkIconFor(it) },
                                onItemMoreClick = { contextMenuEntry = it },
                                onItemClick = { entry ->
                                    if (tab.selectionActive) {
                                        viewModel.toggleSelection(entry.path)
                                    } else if (ArchiveFormats.isSupported(entry.name)) {
                                        archiveMenuEntry = entry
                                    } else if (!entry.isDirectory && isEditableTextName(entry.name)) {
                                        // v0.1-beta: texto/XML/Markdown/código abrem no editor embutido
                                        viewModel.openTextEditor(entry)
                                    } else {
                                        viewModel.openEntry(entry)
                                    }
                                },
                                onItemLongClick = { entry -> viewModel.toggleSelection(entry.path) },
                                onDragBegin = { entry -> viewModel.beginDragSelection(entry.path) },
                                onDragExtend = { paths -> viewModel.extendDragSelection(paths) },
                            )
                        }
                        DualPanelSurface(
                            active = false,
                            label = tabLabel(tabB, safRootNameB),
                            onActivate = { viewModel.switchTab(tabB.id) },
                            modifier = Modifier.weight(1f),
                        ) {
                            FileList(
                                items = filteredB,
                                selection = tabB.selectedPaths,
                                query = tabB.query,
                                loading = tabB.isLoading,
                                scrollTracker = tracker,
                                iconLoader = { viewModel.apkIconFor(it) },
                                onItemMoreClick = {
                                    viewModel.switchTab(tabB.id)
                                    contextMenuEntry = it
                                },
                                onItemClick = { entry ->
                                    viewModel.switchTab(tabB.id)
                                    if (tabB.selectionActive) {
                                        viewModel.toggleSelection(entry.path)
                                    } else if (ArchiveFormats.isSupported(entry.name)) {
                                        archiveMenuEntry = entry
                                    } else if (!entry.isDirectory && isEditableTextName(entry.name)) {
                                        viewModel.openTextEditor(entry)
                                    } else {
                                        viewModel.openEntry(entry)
                                    }
                                },
                                onItemLongClick = { entry ->
                                    viewModel.switchTab(tabB.id)
                                    viewModel.toggleSelection(entry.path)
                                },
                                onDragBegin = { entry ->
                                    viewModel.switchTab(tabB.id)
                                    viewModel.beginDragSelection(entry.path)
                                },
                                onDragExtend = { paths ->
                                    viewModel.switchTab(tabB.id)
                                    viewModel.extendDragSelection(paths)
                                },
                            )
                        }
                    }
                }
            } else {
                // Etapa 2: abas laterais com swipe — HorizontalPager em tela
                // cheia (beyondViewportPageCount = 1 mantém a aba vizinha
                // composta para troca fluida), com scroll independente por aba.
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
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
                            query = pageTab.query,
                            loading = pageTab.isLoading,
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
                            onItemClick = { entry ->
                                viewModel.switchTab(pageId)
                                if (pageTab.selectionActive) {
                                    viewModel.toggleSelection(entry.path)
                                } else if (ArchiveFormats.isSupported(entry.name)) {
                                    // Tocar em .zip/.7z/.tar*/.apk/.xapk/.apks abre o menu rápido
                                    archiveMenuEntry = entry
                                } else if (!entry.isDirectory && isEditableTextName(entry.name)) {
                                    // v0.1-beta: texto/XML/Markdown/código abrem no editor embutido
                                    viewModel.openTextEditor(entry)
                                } else {
                                    viewModel.openEntry(entry)
                                }
                            },
                            onItemLongClick = { entry ->
                                viewModel.switchTab(pageId)
                                viewModel.toggleSelection(entry.path)
                            },
                            onDragBegin = { entry ->
                                viewModel.switchTab(pageId)
                                viewModel.beginDragSelection(entry.path)
                            },
                            onDragExtend = { paths ->
                                viewModel.switchTab(pageId)
                                viewModel.extendDragSelection(paths)
                            },
                        )
                    }
                }
            }
        }

        // ------------------------------------------------------------ barras flutuantes
        // Opacidade controlada em Configurações ("Opacidade da barra de tarefas")
        CompositionLocalProvider(LocalGlassOpacity provides settings.bottomBarOpacity) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(
                        start = 14.dp,
                        end = 14.dp,
                        top = 10.dp,
                        // Barra acoplada na base: sobe as pílulas para não sobrepor
                        bottom = if (settings.fabStyle == FabStyle.BARRA_BASE) 78.dp else 10.dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            AnimatedVisibility(
                visible = ui.message != null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                ui.message?.let { msg ->
                    GlassPill(
                        modifier = Modifier.padding(bottom = 8.dp),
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

            // Etapa 2: Clipboard global — fica FORA do HorizontalPager (overlay
            // inferior), então permanece visível ao deslizar entre as abas com
            // itens copiados/movidos pendentes.
            ClipboardActionBar(
                clipboard = ui.clipboard,
                onPaste = { viewModel.pasteHere() },
                onCancel = { viewModel.cancelPending() },
            )

            AnimatedVisibility(
                visible = tab?.selectionActive == true,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                GlassPill(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "${tab?.selectedPaths?.size ?: 0} selecionado(s)",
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
                            contentDescription = "Copiar",
                            onClick = { viewModel.beginTransfer(move = false) },
                            size = 40.dp,
                        )
                        GlassIconButton(
                            icon = Icons.Rounded.DriveFileMove,
                            contentDescription = "Mover",
                            onClick = { viewModel.beginTransfer(move = true) },
                            size = 40.dp,
                        )
                        GlassIconButton(
                            icon = Icons.Rounded.FolderZip,
                            contentDescription = "Compactar",
                            onClick = { compressDialogOpen = true },
                            size = 40.dp,
                        )
                        if (selectedEntries.any { isPackageName(it.name) }) {
                            GlassIconButton(
                                icon = Icons.Rounded.Android,
                                contentDescription = "Instalar selecionados",
                                onClick = {
                                    viewModel.installPackages(
                                        selectedEntries.filter { isPackageName(it.name) },
                                        InstallMode.AUTO,
                                    )
                                    viewModel.clearSelection()
                                },
                                size = 40.dp,
                                tint = Color(0xFF4ADE80),
                            )
                        }
                        if (selectedEntries.size == 1) {
                            GlassIconButton(
                                icon = Icons.Rounded.Edit,
                                contentDescription = "Renomear",
                                onClick = { dialog = FilesDialog.Rename(selectedEntries.first()) },
                                size = 40.dp,
                            )
                            GlassIconButton(
                                icon = Icons.Rounded.Info,
                                contentDescription = "Detalhes",
                                onClick = {
                                    dialog = FilesDialog.Details(selectedEntries.first(), supportsMetadata)
                                },
                                size = 40.dp,
                            )
                        }
                        GlassIconButton(
                            icon = Icons.Rounded.Delete,
                            contentDescription = "Excluir",
                            onClick = { dialog = FilesDialog.Delete(selectedEntries) },
                            size = 40.dp,
                            tint = Color(0xFFFF8A96),
                        )
                        GlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = "Fechar seleção",
                            onClick = { viewModel.clearSelection() },
                            size = 40.dp,
                        )
                    }
                }
            }
            }
        }

        // Menu flutuante (FAB / barra de ações) — estilo escolhido em Configurações
        FloatingMenu(
            settings = settings,
            hidden = !tracker.visible,
            selectionActive = (tab?.selectionActive == true),
            onNewFolder = { dialog = FilesDialog.CreateFolder },
            onNewFile = { dialog = FilesDialog.CreateFile },
            onOpenSheet = { viewModel.showSheet() },
            onOpenApps = onOpenApps,
            onOpenSettings = onOpenSettings,
        )

        // v0.1-beta: editor embutido de Texto/XML/Markdown/código (overlay em
        // tela cheia com o tema ativo por trás; fechar volta para os arquivos)
        AnimatedVisibility(
            visible = editorState != null,
            enter = fadeIn(tween(220)) +
                slideInVertically(tween(300)) { it / 10 } +
                scaleIn(tween(240), initialScale = 0.98f),
            exit = fadeOut(tween(180)) +
                slideOutVertically(tween(260)) { it / 10 } +
                scaleOut(tween(200), targetScale = 0.98f),
        ) {
            lastEditor?.let { ed ->
                Box(Modifier.fillMaxSize()) {
                    LiquidAmbientBackground()
                    TextEditorScreen(
                        editor = ed,
                        onSave = { content -> viewModel.saveTextEditor(content) },
                        onClose = { viewModel.closeTextEditor() },
                    )
                }
            }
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
        )
    }

    // ------------------------------------------------------------ diálogos Fase 2

    archiveMenuEntry?.let { entry ->
        val isZip = entry.name.lowercase().endsWith(".zip")
        ArchiveActionsSheet(
            fileName = entry.name,
            isZip = isZip,
            isPackage = isPackageName(entry.name),
            canInstallSilent = viewModel.canInstallSilent(),
            onAction = { action ->
                when (action) {
                    ArchiveAction.Browse -> viewModel.openArchiveBrowser(entry)
                    ArchiveAction.ExtractHere -> viewModel.extractHere(entry)
                    ArchiveAction.ExtractToFolder -> viewModel.extractToFolder(entry)
                    ArchiveAction.ExtractTo -> extractTargetEntry = entry
                    ArchiveAction.ExtractInPlace -> viewModel.prepareInPlace(entry)
                    ArchiveAction.TestIntegrity -> viewModel.testArchive(entry)
                    ArchiveAction.Install -> viewModel.installPackages(listOf(entry), InstallMode.AUTO)
                    ArchiveAction.InstallSilent -> viewModel.installPackages(listOf(entry), InstallMode.SILENT)
                }
            },
            onDismiss = { archiveMenuEntry = null },
        )
    }

    extractTargetEntry?.let { entry ->
        ExtractTargetDialog(
            defaultPath = tab?.currentPath ?: "/storage/emulated/0",
            onDismiss = { extractTargetEntry = null },
            onConfirm = { path ->
                extractTargetEntry = null
                viewModel.extractToPath(entry, path)
            },
        )
    }

    ui.inPlace?.let { ip ->
        InPlaceConfirmDialog(
            fileName = ip.entry.name,
            requiredBytes = ip.requiredBytes,
            freeBytes = ip.freeBytes,
            onDismiss = { viewModel.cancelInPlaceDialog() },
            onConfirm = { viewModel.confirmInPlace() },
        )
    }

    ui.testResult?.let { tr ->
        TestResultDialog(
            result = tr.result,
            fileName = tr.entry.name,
            onDismiss = { viewModel.clearTestResult() },
        )
    }

    ui.archiveBrowser?.let { browser ->
        ArchiveBrowserSheet(
            state = browser,
            onEnter = { dir -> viewModel.archiveBrowseTo(dir) },
            onJumpTo = { dir -> viewModel.archiveBrowseTo(dir) },
            onToggle = { name -> viewModel.toggleArchiveEntry(name) },
            onExtractSelected = { viewModel.extractBrowserSelection() },
            onExtractAll = { viewModel.extractBrowserAll() },
            onDismiss = { viewModel.closeArchiveBrowser() },
        )
    }

    if (compressDialogOpen) {
        CompressDialog(
            itemCount = selectedEntries.size,
            defaultName = defaultArchiveName(selectedEntries, tab?.currentPath ?: ""),
            onDismiss = { compressDialogOpen = false },
            onConfirm = { name, format, level, password ->
                compressDialogOpen = false
                viewModel.compressEntries(selectedEntries, format, level, password, name)
                viewModel.clearSelection()
            },
        )
    }

    // v0.1-beta: Compactar um único arquivo/pasta (menu de contexto ⋮)
    compressSingleEntry?.let { entry ->
        CompressDialog(
            itemCount = 1,
            defaultName = defaultArchiveName(listOf(entry), tab?.currentPath ?: ""),
            onDismiss = { compressSingleEntry = null },
            onConfirm = { name, format, level, password ->
                compressSingleEntry = null
                viewModel.compressEntries(listOf(entry), format, level, password, name)
            },
        )
    }

    // v0.1-beta: menu de contexto de um arquivo/pasta (botão ⋮ da linha)
    contextMenuEntry?.let { entry ->
        FileActionsSheet(
            entry = entry,
            isPackage = isPackageName(entry.name),
            hasOtherTab = ui.tabs.size >= 2,
            onAction = { action ->
                when (action) {
                    FileAction.OPEN -> viewModel.openEntry(entry)
                    FileAction.OPEN_AS_TEXT -> viewModel.openTextEditor(entry)
                    FileAction.COMPRESS -> compressSingleEntry = entry
                    FileAction.RENAME -> dialog = FilesDialog.Rename(entry)
                    FileAction.DETAILS -> dialog = FilesDialog.Details(entry, supportsMetadata)
                    FileAction.DELETE -> dialog = FilesDialog.Delete(listOf(entry))
                    FileAction.INSTALL ->
                        viewModel.installPackages(listOf(entry), InstallMode.AUTO)
                    // Etapa 2: um toque envia direto para a pasta da outra aba
                    FileAction.COPY_TO_OTHER_TAB ->
                        viewModel.transferEntriesToOtherTab(listOf(entry), move = false)
                    FileAction.MOVE_TO_OTHER_TAB ->
                        viewModel.transferEntriesToOtherTab(listOf(entry), move = true)
                }
            },
            onDismiss = { contextMenuEntry = null },
        )
    }

    // ------------------------------------------------------------ diálogos
    when (val d = dialog) {
        FilesDialog.CreateFolder -> CreateFolderDialog(
            onDismiss = { dialog = null },
            onCreate = { dialog = null; viewModel.createFolder(it) },
        )
        FilesDialog.CreateFile -> CreateFileDialog(
            onDismiss = { dialog = null },
            onCreate = { name, openInEditor ->
                dialog = null
                viewModel.createFile(name, openInEditor)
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
@Composable
private fun TopBar(
    tab: BrowserTabState?,
    safRootName: String?,
    compact: Boolean,
    searchFocusRequester: FocusRequester,
    onBack: () -> Unit,
    onJump: (String) -> Unit,
    onOpenSettings: () -> Unit,
    activeTaskCount: Int = 0,
    onOpenTasks: () -> Unit = {},
) {
    val hPad = if (compact) 10.dp else 14.dp
    val vPad = if (compact) 3.dp else 8.dp
    val btnSize = if (compact) 36.dp else 42.dp
    val gap = if (compact) 6.dp else 10.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = hPad, vertical = vPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        GlassIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Voltar",
            onClick = onBack,
            enabled = tab?.canGoBack == true,
            size = btnSize,
        )

        // Breadcrumb clicável (com espaço de sobra — nada corta o título)
        Box(
            modifier = Modifier
                .weight(1f)
                .liquidGlass(RoundedCornerShape(50)),
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(
                        horizontal = if (compact) 12.dp else 16.dp,
                        vertical = if (compact) 8.dp else 12.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tab != null) {
                    val crumbs = crumbsFor(tab, safRootName)
                    crumbs.forEachIndexed { index, (label, path) ->
                        if (index > 0) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = TextSecondary.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .size(16.dp),
                            )
                        }
                        val isLast = index == crumbs.lastIndex
                        Text(
                            text = label,
                            color = if (isLast) TextPrimary else TextSecondary,
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onJump(path) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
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

        // Etapa 3: pílula da fila de tarefas (toque abre TasksScreen) quando há
        // tarefas em andamento/na fila
        if (activeTaskCount > 0) {
            Row(
                modifier = Modifier
                    .liquidGlass(RoundedCornerShape(50))
                    .clickable(onClick = onOpenTasks)
                    .padding(
                        horizontal = if (compact) 8.dp else 10.dp,
                        vertical = if (compact) 7.dp else 9.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Task,
                    contentDescription = "Tarefas em segundo plano",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "$activeTaskCount",
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Ícones discretos — sem expandir nada que corte o título
        GlassIconButton(
            icon = Icons.Rounded.Search,
            contentDescription = "Buscar nesta pasta",
            onClick = { runCatching { searchFocusRequester.requestFocus() } },
            size = btnSize,
        )
        GlassIconButton(
            icon = Icons.Rounded.Settings,
            contentDescription = "Configurações",
            onClick = onOpenSettings,
            size = btnSize,
        )
    }
}

/**
 * Superfície de um dos dois painéis do "Painel Duplo": etiqueta com o nome da
 * pasta, borda de destaque no painel ativo e toque para ativá-lo.
 */
@Composable
private fun DualPanelSurface(
    active: Boolean,
    label: String,
    onActivate: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    Column(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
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
                    text = "ATIVO",
                    color = palette.accent,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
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
private fun ClipboardActionBar(
    clipboard: GlobalClipboardState?,
    onPaste: () -> Unit,
    onCancel: () -> Unit,
) {
    AnimatedVisibility(
        visible = clipboard != null,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
    ) {
        if (clipboard != null) {
            val count = clipboard.sources.size
            GlassPill(
                modifier = Modifier.padding(bottom = 8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "$count ${if (count == 1) "item" else "itens"} — " +
                        if (clipboard.isMove) "mover" else "copiar",
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
                Spacer(Modifier.width(4.dp))
                GlassButton(
                    text = "Colar aqui",
                    onClick = onPaste,
                    icon = Icons.Rounded.ContentPaste,
                    fill = true,
                    contentColor = Color(0xFF04222B),
                )
                GlassButton(
                    text = "Cancelar",
                    onClick = onCancel,
                )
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
                        text = "Ações",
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
                        contentDescription = "Novo arquivo",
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
                    contentDescription = "Nova pasta",
                    onClick = onNewFolder,
                    size = 40.dp,
                )
                GlassIconButton(
                    icon = Icons.Rounded.NoteAdd,
                    contentDescription = "Novo arquivo",
                    onClick = onNewFile,
                    size = 40.dp,
                )
                GlassIconButton(
                    icon = Icons.Rounded.Layers,
                    contentDescription = "Armazenamentos & Modos",
                    onClick = onOpenSheet,
                    size = 40.dp,
                )
                GlassIconButton(
                    icon = Icons.Rounded.Android,
                    contentDescription = "Apps Instalados",
                    onClick = onOpenApps,
                    size = 40.dp,
                )
                GlassIconButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = "Configurações",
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
                FabMiniButton(Icons.Rounded.CreateNewFolder, "Nova pasta") {
                    expanded = false
                    onNewFolder()
                }
                FabMiniButton(Icons.Rounded.NoteAdd, "Novo arquivo") {
                    expanded = false
                    onNewFile()
                }
                FabMiniButton(Icons.Rounded.Layers, "Armazenamentos & Modos") {
                    expanded = false
                    onOpenSheet()
                }
                FabMiniButton(Icons.Rounded.Android, "Apps Instalados") {
                    expanded = false
                    onOpenApps()
                }
                FabMiniButton(Icons.Rounded.Settings, "Configurações") {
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
                contentDescription = if (expanded) "Fechar menu" else "Abrir menu de ações",
                tint = if (palette.accent.luminance() > 0.5f) Color(0xFF04222B) else Color.White,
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
}

private fun tabLabel(tab: BrowserTabState, safRootName: String?): String {
    if (tab.mode == BackendMode.SAF) return safRootName ?: "SAF"
    val path = tab.currentPath
    if (path == "/") return "Root /"
    val last = path.trimEnd('/').substringAfterLast('/')
    return last.ifBlank { "Início" }
}

@Composable
private fun TabStrip(
    tabs: List<BrowserTabState>,
    activeId: Int,
    safRoots: List<com.dfdx047.liquidfiles.data.backend.saf.SafRoot>,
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
                val safName = tab.safRootId?.let { id -> safRoots.firstOrNull { it.id == id }?.displayName }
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
                        .clickable { onSelect(tab.id) }
                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = if (tabs.size > 1) 6.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(Modifier.size(7.dp).background(color, CircleShape))
                    Text(
                        text = tabLabel(tab, safName),
                        color = if (active) TextPrimary else TextSecondary,
                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 120.dp),
                    )
                    if (tabs.size > 1) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .clickable { onClose(tab.id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Fechar aba",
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
            contentDescription = "Nova aba",
            onClick = onAdd,
            size = 38.dp,
        )
    }
}

// ---------------------------------------------------------------------- storage

@Composable
private fun StorageCard(ui: RootUiState, compact: Boolean) {
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 2.dp else 4.dp),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(
            horizontal = 16.dp,
            vertical = if (compact) 8.dp else 13.dp,
        ),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Armazenamento interno",
                    color = TextPrimary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.weight(1f))
                val storage = ui.storage
                Text(
                    text = if (storage != null) {
                        "${formatSize(storage.used)} de ${formatSize(storage.total)}"
                    } else {
                        "…"
                    },
                    color = TextSecondary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                )
            }
            Spacer(Modifier.height(9.dp))
            GlassProgressBar(fraction = ui.storage?.fractionUsed ?: 0f)
            val storage = ui.storage
            if (storage != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${formatSize(storage.available)} livres",
                    color = TextSecondary.copy(alpha = 0.8f),
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------- busca

@Composable
private fun SearchRow(
    tab: BrowserTabState?,
    compact: Boolean,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onCycleSort: () -> Unit,
    onToggleDirection: () -> Unit,
    onToggleHidden: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 3.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassTextField(
            value = tab?.query ?: "",
            onValueChange = onQueryChange,
            placeholder = "Buscar nesta pasta…",
            focusRequester = focusRequester,
            modifier = Modifier.weight(1f),
        )
        GlassChip(
            text = when (tab?.sortBy) {
                SortBy.NAME -> "Nome"
                SortBy.DATE -> "Data"
                else -> "Tamanho"
            },
            onClick = onCycleSort,
            icon = Icons.Rounded.Sort,
        )
        GlassIconButton(
            icon = if (tab?.ascending == true) Icons.Rounded.North else Icons.Rounded.South,
            contentDescription = "Inverter ordem",
            onClick = onToggleDirection,
            size = 44.dp,
        )
        GlassIconButton(
            icon = if (tab?.showHidden == true) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
            contentDescription = "Mostrar/ocultar arquivos ocultos",
            onClick = onToggleHidden,
            size = 44.dp,
            tint = if (tab?.showHidden == true) MaterialTheme.colorScheme.primary else TextPrimary,
        )
    }
}

// ---------------------------------------------------------------------- atalhos

private data class Shortcut(val label: String, val path: String, val icon: ImageVector)

@Composable
private fun ShortcutRow(
    currentPath: String,
    onClick: (String) -> Unit,
) {
    val shortcuts = remember {
        fun pub(type: String) = Environment.getExternalStoragePublicDirectory(type).absolutePath
        listOf(
            Shortcut("Interno", "/storage/emulated/0", Icons.Rounded.PhoneAndroid),
            Shortcut("Downloads", pub(Environment.DIRECTORY_DOWNLOADS), Icons.Rounded.Download),
            Shortcut("Documentos", pub(Environment.DIRECTORY_DOCUMENTS), Icons.Rounded.Description),
            Shortcut("Imagens", pub(Environment.DIRECTORY_PICTURES), Icons.Rounded.Image),
            Shortcut("Músicas", pub(Environment.DIRECTORY_MUSIC), Icons.Rounded.MusicNote),
        )
    }
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(shortcuts, key = { it.path }) { shortcut ->
            GlassChip(
                text = shortcut.label,
                onClick = { onClick(shortcut.path) },
                icon = shortcut.icon,
                selected = currentPath == shortcut.path,
            )
        }
    }
}

// ---------------------------------------------------------------------- lista

@Composable
private fun FileList(
    items: List<BackendEntry>,
    selection: Set<String>,
    query: String,
    loading: Boolean,
    scrollTracker: AutoHideTracker,
    iconLoader: suspend (BackendEntry) -> android.graphics.drawable.Drawable?,
    onItemMoreClick: (BackendEntry) -> Unit,
    onItemClick: (BackendEntry) -> Unit,
    onItemLongClick: (BackendEntry) -> Unit,
    onDragBegin: (BackendEntry) -> Unit = {},
    onDragExtend: (List<String>) -> Unit = {},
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
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LiquidGlassCard(
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(28.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (query.isNotEmpty()) {
                                Icons.Rounded.Search
                            } else {
                                Icons.Rounded.Folder
                            },
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = if (query.isNotEmpty()) {
                                "Nenhum resultado para \"$query\""
                            } else {
                                "Pasta vazia"
                            },
                            color = TextSecondary,
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        val listState = rememberLazyListState()

        // Etapa 2: restaura a posição de rolagem salva quando a página é
        // recomposta e publica a posição atual ao rolar (persistida no
        // BrowserTabState via saveTabScroll).
        LaunchedEffect(listState) {
            if (restoreIndex > 0) runCatching { listState.scrollToItem(restoreIndex, restoreOffset) }
            snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                .collect { (i, o) -> onScrollPosition?.invoke(i, o) }
        }

        // ------------------------------------------------- seleção contínua por arraste
        // v0.1.1: segurar + deslizar (estilo Solid Explorer) seleciona todos os
        // itens percorridos, com auto-rolagem perto das bordas da lista
        val dragScope = rememberCoroutineScope()
        val dragDensity = LocalDensity.current
        var listHeightPx by remember { mutableStateOf(0) }
        var dragging by remember { mutableStateOf(false) }
        var lastIndex by remember { mutableStateOf(-1) }
        var autoScrollJob by remember { mutableStateOf<Job?>(null) }

        fun stopAutoScroll() {
            autoScrollJob?.cancel()
            autoScrollJob = null
        }

        /** Seleciona a faixa entre o último índice tocado e o item em [y]. */
        fun selectAtViewportY(y: Float) {
            val current = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { y >= it.offset && y < it.offset + it.size }?.index ?: return
            if (current == lastIndex) return
            val lo = minOf(lastIndex, current)
            val hi = maxOf(lastIndex, current)
            val paths = buildList {
                for (i in lo..hi) items.getOrNull(i)?.let { add(it.path) }
            }
            onDragExtend(paths)
            lastIndex = current
        }

        /** Rolagem automática suave quando o dedo chega perto das bordas. */
        fun startAutoScroll(direction: Int) {
            if (autoScrollJob?.isActive == true) return
            val edgePx = with(dragDensity) { 96.dp.toPx() }
            autoScrollJob = dragScope.launch {
                while (dragging) {
                    // rolagem suave em pixels via ScrollScope (API pública)
                    listState.scroll(MutatePriority.UserInput) { scrollBy(direction * 26f) }
                    // dedo parado na borda: a seleção continua avançando
                    selectAtViewportY(
                        if (direction < 0) edgePx * 0.6f
                        else listHeightPx - edgePx * 0.6f
                    )
                    delay(16)
                }
            }
        }

        fun onDragStart(index: Int, entry: BackendEntry) {
            dragging = true
            lastIndex = index
            onDragBegin(entry)
        }

        fun onDragMove(index: Int, change: PointerInputChange) {
            val rowTop = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == index }?.offset ?: return
            val y = rowTop + change.position.y
            selectAtViewportY(y)
            val h = listHeightPx
            val edgePx = with(dragDensity) { 96.dp.toPx() }
            if (h > 0) {
                when {
                    y < edgePx -> startAutoScroll(-1)
                    y > h - edgePx -> startAutoScroll(1)
                    else -> stopAutoScroll()
                }
            }
        }

        fun onDragEnd() {
            dragging = false
            lastIndex = -1
            stopAutoScroll()
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                // v0.1.1.2: seleção por arraste em nível da LISTA — a posição do
                // ponteiro aqui é o espaço do viewport da lista (mesmo espaço de
                // visibleItemsInfo.offset), eliminando o mapeamento Y→índice por
                // linha (que produzia coordenadas locais inconsistentes) e o
                // pointerInput duplicado por row
                .pointerInput(items) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val lp = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                        val startIdx = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull {
                                lp.position.y >= it.offset && lp.position.y < it.offset + it.size
                            }?.index ?: return@awaitEachGesture
                        onDragStart(startIdx, items[startIdx])
                        while (true) {
                            val ev = awaitPointerEvent()
                            val tn = ev.type.toString()
                            val ch = ev.changes.firstOrNull { it.id == lp.id } ?: break
                            if (tn == "Up" || tn == "Other") break
                            ch.consume()
                            selectAtViewportY(ch.position.y)
                            val h = listHeightPx
                            val edgePx = with(dragDensity) { 96.dp.toPx() }
                            if (h > 0) {
                                when {
                                    ch.position.y < edgePx -> startAutoScroll(-1)
                                    ch.position.y > h - edgePx -> startAutoScroll(1)
                                    else -> stopAutoScroll()
                                }
                            }
                        }
                        onDragEnd()
                    }
                }
                // Esconde/mostra a barra superior conforme a direção da rolagem
                .nestedScroll(scrollTracker)
                // Esmaecimento em vidro fosco nas bordas (tema ativo)
                .frostedScrollEdge(listState)
                .onSizeChanged { listHeightPx = it.height },
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            state = listState,
            // v0.1.1.2: rolagem manual desligada durante o arraste de seleção
            userScrollEnabled = !dragging,
        ) {
            itemsIndexed(items, key = { _, entry -> entry.path }) { index, entry ->
                FileRow(
                    entry = entry,
                    index = index,
                    listState = listState,
                    selected = entry.path in selection,
                    iconLoader = iconLoader,
                    onMoreClick = { onItemMoreClick(entry) },
                    onTap = { onItemClick(entry) },
                    onLongPress = { onItemLongClick(entry) },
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
    iconLoader: suspend (BackendEntry) -> android.graphics.drawable.Drawable?,
    onMoreClick: () -> Unit,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    dragModifier: Modifier = Modifier,
) {
    val iconColor = kindColor(entry.kind)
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
            // Itens mergulham suavemente no vidro fosco ao entrar/sair das bordas
            .frostedItemEdge(listState, index)
            // v0.1.1.1: highlight com modifiers SEMPRE presentes na cadeia
            // (só os parâmetros mudam). Um `.then(if (selected) …)` alternava a
            // presença de nós e recriava o pointerInput do arraste a cada
            // seleção, cancelando o loop em ~5 ms após onDragStart (nenhum
            // onDrag → a faixa nunca estendia)
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)
                else Color.Transparent,
                RoundedCornerShape(18.dp),
            )
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                else Color.Transparent,
                shape = RoundedCornerShape(18.dp),
            )
            // v0.1.1: segurar + arrastar seleciona continuamente (em paralelo
            // ao toque curto/toque longo simples acima)
            .then(dragModifier)
            .pointerInput(entry.path) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
                )
            }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(iconColor.copy(alpha = 0.13f), CircleShape)
                .border(1.dp, iconColor.copy(alpha = 0.3f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (apkIcon != null) {
                androidx.compose.foundation.Image(
                    bitmap = apkIcon!!.toImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp)),
                )
            } else {
                Icon(
                    imageVector = kindIcon(entry.kind),
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (entry.isSymlink) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = "Atalho",
                        tint = TextSecondary,
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(13.dp),
                    )
                }
                Text(
                    text = entry.name,
                    color = TextPrimary,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = when {
                    entry.isSymlink && entry.symlinkTarget != null -> "→ ${entry.symlinkTarget}"
                    entry.isDirectory -> "Pasta"
                    entry.size >= 0 -> "${formatSize(entry.size)} · ${formatDate(entry.lastModified)}"
                    else -> "Arquivo"
                },
                color = TextSecondary,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // v0.1-beta: menu de contexto (⋮) — abrir, abrir como texto, compactar…
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .clickable(onClick = onMoreClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Opções de ${entry.name}",
                tint = TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color(0xFF04222B),
                    modifier = Modifier.size(16.dp),
                )
            }
        } else if (entry.isDirectory) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(18.dp),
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
            .background(Color.Black.copy(alpha = 0.45f)),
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

/** Nome padrão sugerido no diálogo de Compactar. */
private fun defaultArchiveName(entries: List<BackendEntry>, currentPath: String): String {
    if (entries.size == 1) {
        val base = entries.first().name.substringBeforeLast('.')
        if (base.isNotBlank()) return base
    }
    val folder = currentPath.trimEnd('/').substringAfterLast('/').ifBlank { "Arquivo" }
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
