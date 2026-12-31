// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.North
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.dfdx047.liquidfiles.R
import com.dfdx047.liquidfiles.data.FileKind
import com.dfdx047.liquidfiles.data.apps.AppFilter
import com.dfdx047.liquidfiles.data.apps.InstalledApp
import com.dfdx047.liquidfiles.data.apps.InstalledAppsRepository
import com.dfdx047.liquidfiles.data.apps.LibraryCategory
import com.dfdx047.liquidfiles.data.apps.LibraryItem
import com.dfdx047.liquidfiles.data.apps.LibraryRepository
import com.dfdx047.liquidfiles.data.apps.LibrarySortBy
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.DefaultAppStore
import com.dfdx047.liquidfiles.data.backend.FileOpener
import com.dfdx047.liquidfiles.data.backend.LocalFileBackend
import com.dfdx047.liquidfiles.data.backend.ResolvedOpenTarget
import com.dfdx047.liquidfiles.data.backend.SavedDefaultApp
import com.dfdx047.liquidfiles.data.formatDate
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.data.isEditableTextName
import com.dfdx047.liquidfiles.data.kindOfName
import com.dfdx047.liquidfiles.data.settings.DetailLevel
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.settings.ViewModeContext
import com.dfdx047.liquidfiles.ui.AppsViewModel
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.GlassPill
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.MediaThumbnail
import com.dfdx047.liquidfiles.ui.components.VideoThumbnail
import com.dfdx047.liquidfiles.ui.components.frostedScrollEdge
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.dialogs.ApkToolMode
import com.dfdx047.liquidfiles.ui.dialogs.ApkToolsDialog
import com.dfdx047.liquidfiles.ui.dialogs.DeleteDialog
import com.dfdx047.liquidfiles.ui.dialogs.DetailsDialog
import com.dfdx047.liquidfiles.ui.dialogs.GlassDialog
import com.dfdx047.liquidfiles.ui.dialogs.GlassTextField
import com.dfdx047.liquidfiles.ui.dialogs.OpenWithDialog
import com.dfdx047.liquidfiles.ui.i18n.AppLang
import com.dfdx047.liquidfiles.ui.i18n.LocalAppLang
import com.dfdx047.liquidfiles.ui.i18n.localizedLabel
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.i18n.xmlString
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Central de Biblioteca: Apps Instalados, Imagens, Vídeos e Documentos com
 * alternância Lista <-> Grade, modo compacto, nível de detalhes, busca,
 * ordenação e ações rápidas (Visualizar, Abrir pasta, Compartilhar, Lixeira,
 * Propriedades SHA-256).
 */
@Composable
fun AppsScreen(
    viewModel: AppsViewModel,
    onClose: () -> Unit,
    onOpenImageViewer: (images: List<BackendEntry>, index: Int) -> Unit = { _, _ -> },
    onOpenTextEditor: (entry: BackendEntry) -> Unit = {},
    onOpenFolder: (path: String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui = viewModel.uiState
    val settings by SettingsRepository.settings.collectAsState()
    val lang = LocalAppLang.current
    val palette = LocalLiquidPalette.current

    val compact = settings.topBarCompact
    val detailLevel = settings.detailLevel
    val viewModeContext = when (ui.category) {
        LibraryCategory.APPS -> ViewModeContext.LIBRARY_APPS
        LibraryCategory.IMAGES -> ViewModeContext.LIBRARY_IMAGES
        LibraryCategory.VIDEOS -> ViewModeContext.LIBRARY_VIDEOS
        LibraryCategory.DOCUMENTS -> ViewModeContext.LIBRARY_DOCS
    }
    val isGrid = settings.isGridFor(viewModeContext)

    var contextItem by remember { mutableStateOf<LibraryItem?>(null) }
    var detailsTarget by remember { mutableStateOf<BackendEntry?>(null) }
    var deleteTargets by remember { mutableStateOf<List<BackendEntry>?>(null) }
    var apkToolChooserPkg by remember { mutableStateOf<InstalledApp?>(null) }
    var activeApkTool by remember { mutableStateOf<Triple<File, String, ApkToolMode>?>(null) }

    val hasSelection = if (ui.category == LibraryCategory.APPS) {
        ui.selection.isNotEmpty()
    } else {
        ui.mediaSelection.isNotEmpty()
    }

    BackHandler {
        if (hasSelection || ui.selectionMode) {
            viewModel.clearSelection()
        } else {
            onClose()
        }
    }

    var pendingOpenWith by remember { mutableStateOf<ResolvedOpenTarget?>(null) }

    fun openExternalItem(item: LibraryItem) {
        scope.launch {
            val target = withContext(Dispatchers.IO) {
                val backend = LocalFileBackend()
                try {
                    FileOpener.resolveOpenTarget(context, backend, item.toBackendEntry())
                } finally {
                    backend.close()
                }
            }
            if (target == null) {
                viewModel.showMessage(context.xmlString(R.string.open_with_failed))
                return@launch
            }
            if (target.savedDefault != null) {
                if (FileOpener.tryLaunchSavedDefault(context, target)) return@launch
                val cleaned = target.copy(savedDefault = null)
                if (cleaned.candidates.isNotEmpty()) {
                    pendingOpenWith = cleaned
                    return@launch
                }
            }
            if (target.candidates.size == 1) {
                val only = target.candidates.first()
                if (FileOpener.launchInPackage(context, target, only.packageName)) return@launch
            }
            if (target.candidates.isNotEmpty()) {
                pendingOpenWith = target
            } else if (!FileOpener.launchSystemFallback(context, target)) {
                viewModel.showMessage(context.xmlString(R.string.open_with_no_apps))
            }
        }
    }

    fun openMediaItem(item: LibraryItem, index: Int) {
        when (item.category) {
            LibraryCategory.IMAGES -> {
                val entries = ui.items.map { it.toBackendEntry() }
                onOpenImageViewer(entries, index.coerceIn(0, (entries.size - 1).coerceAtLeast(0)))
            }
            LibraryCategory.DOCUMENTS -> {
                if (isEditableTextName(item.name)) {
                    onOpenTextEditor(item.toBackendEntry())
                } else {
                    openExternalItem(item)
                }
            }
            LibraryCategory.VIDEOS -> openExternalItem(item)
            LibraryCategory.APPS -> Unit
        }
    }

    fun shareMediaItems(items: List<LibraryItem>) {
        if (items.isEmpty()) return
        scope.launch {
            val intent = buildShareIntent(context, items)
            if (intent != null) {
                runCatching { context.startActivity(intent) }
            } else {
                viewModel.showMessage(
                    tr("Não foi possível compartilhar", "Could not share selection", "No se pudo compartir"),
                )
            }
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().displayCutoutPadding()) {
        // ------------------------------------------------------------ topo
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = s("Voltar", "Back", "Volver"),
                onClick = onClose,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .liquidGlass(RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = categoryIcon(ui.category),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = s("Biblioteca", "Library", "Biblioteca"),
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    if (!ui.loading) {
                        Text(
                            text = "${ui.currentCount}",
                            color = palette.accent,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            GlassIconButton(
                icon = if (isGrid) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                contentDescription = if (isGrid) {
                    s("Modo Lista", "List View", "Vista de lista")
                } else {
                    s("Modo Grade", "Grid View", "Vista de cuadrícula")
                },
                onClick = { SettingsRepository.toggleViewMode(viewModeContext) },
                tint = if (isGrid) palette.accent else TextPrimary,
            )
            if (!hasSelection) {
                GlassIconButton(
                    icon = Icons.Rounded.SelectAll,
                    contentDescription = s("Selecionar tudo", "Select all", "Seleccionar todo"),
                    onClick = { viewModel.selectAll() },
                )
            }
        }

        // ------------------------------------------------------------ abas horizontais Liquid Glass
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LibraryCategory.entries.forEach { cat ->
                val count = ui.categoryCounts[cat]
                val label = if (count != null) {
                    "${cat.localizedLabel(lang)} ($count)"
                } else {
                    cat.localizedLabel(lang)
                }
                GlassChip(
                    text = label,
                    icon = categoryIcon(cat),
                    selected = ui.category == cat,
                    onClick = { viewModel.selectCategory(cat) },
                )
            }
        }

        // ------------------------------------------------------------ busca + filtros/ordenação
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassTextField(
                value = ui.query,
                onValueChange = { viewModel.setQuery(it) },
                placeholder = if (ui.category == LibraryCategory.APPS) {
                    s("Buscar app ou pacote…", "Search app or package…", "Buscar app o paquete…")
                } else {
                    s("Buscar por nome ou pasta…", "Search by name or folder…", "Buscar por nombre o carpeta…")
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ui.category == LibraryCategory.APPS) {
                    AppFilter.entries.forEach { filter ->
                        GlassChip(
                            text = filter.localizedLabel(lang),
                            onClick = { viewModel.setFilter(filter) },
                            selected = ui.filter == filter,
                        )
                    }
                } else {
                    LibrarySortBy.entries.forEach { sort ->
                        GlassChip(
                            text = sort.localizedLabel(lang),
                            onClick = { viewModel.setSortBy(sort) },
                            selected = ui.sortBy == sort,
                        )
                    }
                    GlassChip(
                        text = if (ui.ascending) {
                            s("Crescente", "Asc", "Asc")
                        } else {
                            s("Decrescente", "Desc", "Desc")
                        },
                        icon = if (ui.ascending) Icons.Rounded.North else Icons.Rounded.South,
                        onClick = { viewModel.toggleAscending() },
                        selected = true,
                    )
                }
            }
        }

        // ------------------------------------------------------------ conteúdo da aba
        Box(Modifier.fillMaxSize()) {
            val emptyList = if (ui.category == LibraryCategory.APPS) ui.apps.isEmpty() else ui.items.isEmpty()
            if (emptyList && ui.loading) {
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        s("Carregando…", "Loading…", "Cargando…"),
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else if (emptyList) {
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LiquidGlassCard(shape = RoundedCornerShape(24.dp), contentPadding = PaddingValues(28.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.Search, null, tint = TextSecondary, modifier = Modifier.size(36.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (ui.query.isNotEmpty()) {
                                    s(
                                        "Nenhum resultado para \"${ui.query}\"",
                                        "No results for \"${ui.query}\"",
                                        "Sin resultados para \"${ui.query}\"",
                                    )
                                } else {
                                    s("Nenhum item encontrado", "No items found", "No se encontraron elementos")
                                },
                                color = TextSecondary,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            } else if (ui.category == LibraryCategory.APPS) {
                if (isGrid) {
                    val gridState = rememberLazyGridState()
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = if (compact) 92.dp else 108.dp),
                        state = gridState,
                        modifier = Modifier
                            .fillMaxSize()
                            .frostedScrollEdge(gridState),
                        contentPadding = PaddingValues(
                            start = if (compact) 8.dp else 12.dp,
                            end = if (compact) 8.dp else 12.dp,
                            top = 4.dp,
                            bottom = 160.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                    ) {
                        gridItems(ui.apps, key = { it.packageName }) { app ->
                            AppGridCard(
                                app = app,
                                selected = app.packageName in ui.selection,
                                compactMode = compact,
                                detailLevel = detailLevel,
                                onTap = {
                                    if (ui.selectionMode) viewModel.toggleSelection(app.packageName)
                                    else viewModel.openDetails(app.packageName)
                                },
                                onLongPress = { viewModel.longPressSelection(app.packageName) },
                            )
                        }
                    }
                } else {
                    val listState = rememberLazyListState()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .frostedScrollEdge(listState),
                        state = listState,
                        contentPadding = PaddingValues(
                            start = if (compact) 10.dp else 14.dp,
                            end = if (compact) 10.dp else 14.dp,
                            top = 4.dp,
                            bottom = 160.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 2.dp),
                    ) {
                        items(ui.apps, key = { it.packageName }) { app ->
                            AppRow(
                                app = app,
                                selected = app.packageName in ui.selection,
                                compactMode = compact,
                                detailLevel = detailLevel,
                                onTap = {
                                    if (ui.selectionMode) viewModel.toggleSelection(app.packageName)
                                    else viewModel.openDetails(app.packageName)
                                },
                                onLongPress = { viewModel.longPressSelection(app.packageName) },
                            )
                        }
                    }
                }
            } else {
                if (isGrid) {
                    val gridState = rememberLazyGridState()
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = if (compact) 92.dp else 108.dp),
                        state = gridState,
                        modifier = Modifier
                            .fillMaxSize()
                            .frostedScrollEdge(gridState),
                        contentPadding = PaddingValues(
                            start = if (compact) 8.dp else 12.dp,
                            end = if (compact) 8.dp else 12.dp,
                            top = 4.dp,
                            bottom = 160.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                    ) {
                        gridItemsIndexed(ui.items, key = { _, item -> item.path }) { index, item ->
                            LibraryGridCard(
                                item = item,
                                selected = item.path in ui.mediaSelection,
                                compactMode = compact,
                                detailLevel = detailLevel,
                                onTap = {
                                    if (ui.selectionMode) viewModel.toggleMediaSelection(item.path)
                                    else openMediaItem(item, index)
                                },
                                onLongPress = { viewModel.longPressMediaSelection(item.path) },
                                onMoreClick = { contextItem = item },
                            )
                        }
                    }
                } else {
                    val listState = rememberLazyListState()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .frostedScrollEdge(listState),
                        state = listState,
                        contentPadding = PaddingValues(
                            start = if (compact) 10.dp else 14.dp,
                            end = if (compact) 10.dp else 14.dp,
                            top = 4.dp,
                            bottom = 160.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 2.dp),
                    ) {
                        itemsIndexed(ui.items, key = { _, item -> item.path }) { index, item ->
                            LibraryRow(
                                item = item,
                                selected = item.path in ui.mediaSelection,
                                compactMode = compact,
                                detailLevel = detailLevel,
                                onTap = {
                                    if (ui.selectionMode) viewModel.toggleMediaSelection(item.path)
                                    else openMediaItem(item, index)
                                },
                                onLongPress = { viewModel.longPressMediaSelection(item.path) },
                                onMoreClick = { contextItem = item },
                            )
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------ barras flutuantes (zero sobreposição)
    val bottomClearance by animateDpAsState(
        targetValue = 14.dp,
        animationSpec = tween(180),
        label = "appsBottomClearance",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, bottom = bottomClearance),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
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
                        Text(msg, color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            AnimatedVisibility(
                visible = ui.category == LibraryCategory.APPS && ui.selectionMode && ui.selection.isNotEmpty(),
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                GlassPill(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(
                        text = s(
                            "${ui.selection.size} selecionado(s)",
                            "${ui.selection.size} selected",
                            "${ui.selection.size} seleccionado(s)",
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassIconButton(
                            icon = Icons.Rounded.Backup,
                            contentDescription = s("Backup APK", "Backup APK", "Copia de APK"),
                            onClick = { viewModel.backupSelected() },
                            size = 40.dp,
                        )
                        GlassIconButton(
                            icon = Icons.Rounded.Delete,
                            contentDescription = s("Desinstalar", "Uninstall", "Desinstalar"),
                            onClick = { viewModel.uninstallSelected() },
                            size = 40.dp,
                            tint = Color(0xFFFF8A96),
                        )
                        if (ui.isPrivileged) {
                            GlassIconButton(
                                icon = Icons.Rounded.DeleteSweep,
                                contentDescription = s("Limpar cache", "Clear cache", "Limpiar caché"),
                                onClick = { viewModel.clearCacheSelected() },
                                size = 40.dp,
                            )
                        }
                        if (ui.selection.size == 1) {
                            GlassIconButton(
                                icon = Icons.Rounded.Build,
                                contentDescription = s("Ferramentas APK", "APK Tools", "Herramientas APK"),
                                onClick = {
                                    val pkg = ui.selection.first()
                                    val app = ui.apps.firstOrNull { it.packageName == pkg }
                                    if (app != null) apkToolChooserPkg = app
                                },
                                size = 40.dp,
                            )
                            GlassIconButton(
                                icon = Icons.Rounded.Info,
                                contentDescription = s("Info do sistema", "System info", "Info del sistema"),
                                onClick = {
                                    viewModel.openDetails(ui.selection.first())
                                    viewModel.clearSelection()
                                },
                                size = 40.dp,
                            )
                        }
                        GlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = s("Fechar seleção", "Close selection", "Cerrar selección"),
                            onClick = { viewModel.clearSelection() },
                            size = 40.dp,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = ui.category != LibraryCategory.APPS && ui.mediaSelection.isNotEmpty(),
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                val selectedItems = remember(ui.items, ui.mediaSelection) {
                    ui.items.filter { it.path in ui.mediaSelection }
                }
                GlassPill(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(
                        text = s(
                            "${ui.mediaSelection.size} selecionado(s)",
                            "${ui.mediaSelection.size} selected",
                            "${ui.mediaSelection.size} seleccionado(s)",
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassIconButton(
                            icon = Icons.Rounded.Share,
                            contentDescription = s("Compartilhar", "Share", "Compartir"),
                            onClick = {
                                shareMediaItems(selectedItems)
                                viewModel.clearSelection()
                            },
                            size = 40.dp,
                        )
                        if (selectedItems.size == 1) {
                            GlassIconButton(
                                icon = Icons.Rounded.FolderOpen,
                                contentDescription = s("Abrir pasta do arquivo", "Open file folder", "Abrir carpeta del archivo"),
                                onClick = {
                                    val parent = selectedItems.first().parentPath
                                    viewModel.clearSelection()
                                    onOpenFolder(parent)
                                },
                                size = 40.dp,
                            )
                            GlassIconButton(
                                icon = Icons.Rounded.Info,
                                contentDescription = s("Propriedades", "Properties", "Propiedades"),
                                onClick = {
                                    detailsTarget = selectedItems.first().toBackendEntry()
                                    viewModel.clearSelection()
                                },
                                size = 40.dp,
                            )
                        }
                        GlassIconButton(
                            icon = Icons.Rounded.Delete,
                            contentDescription = s("Excluir", "Delete", "Eliminar"),
                            onClick = {
                                deleteTargets = selectedItems.map { it.toBackendEntry() }
                            },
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

    // ------------------------------------------------------------ menu de contexto de mídia/documento
    contextItem?.let { item ->
        LibraryItemActionsSheet(
            item = item,
            onDismiss = { contextItem = null },
            onOpen = {
                val idx = ui.items.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
                contextItem = null
                openMediaItem(item, idx)
            },
            onOpenFolder = {
                val parent = item.parentPath
                contextItem = null
                onOpenFolder(parent)
            },
            onShare = {
                contextItem = null
                shareMediaItems(listOf(item))
            },
            onProperties = {
                contextItem = null
                detailsTarget = item.toBackendEntry()
            },
            onDelete = {
                contextItem = null
                deleteTargets = listOf(item.toBackendEntry())
            },
        )
    }

    detailsTarget?.let { entry ->
        DetailsDialog(
            entry = entry,
            supportsMetadata = false,
            backendMode = BackendMode.LOCAL,
            safRootId = null,
            onDismiss = { detailsTarget = null },
            onChmod = {},
            onChown = { _, _ -> },
        )
    }

    deleteTargets?.let { entries ->
        DeleteDialog(
            entries = entries,
            onDismiss = { deleteTargets = null },
            onDelete = { items, toTrash ->
                deleteTargets = null
                viewModel.deleteMediaEntries(items, toTrash)
            },
        )
    }

    apkToolChooserPkg?.let { targetApp ->
        GlassDialog(
            onDismiss = { apkToolChooserPkg = null },
            title = s("Ferramentas APK", "APK Tools", "Herramientas APK"),
            confirmText = s("Fechar", "Close", "Cerrar"),
            dismissText = s("Cancelar", "Cancel", "Cancelar"),
            onConfirm = { apkToolChooserPkg = null },
        ) {
            val outDir = "/storage/emulated/0/LiquidFiles/Backups"
            val apkFile = remember(targetApp.packageName) {
                runCatching {
                    File(context.packageManager.getApplicationInfo(targetApp.packageName, 0).sourceDir)
                }.getOrNull()
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${targetApp.label} (${targetApp.packageName})",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
                if (apkFile == null || !apkFile.isFile) {
                    Text(
                        text = s("APK não acessível diretamente.", "APK not directly accessible.", "APK no accesible."),
                        color = Color(0xFFFF8A96),
                        style = MaterialTheme.typography.labelSmall,
                    )
                } else {
                    listOf(
                        Triple(ApkToolMode.CLONE, s("Clonar APK", "Clone APK", "Clonar APK"), Color(0xFF38BDF8)),
                        Triple(ApkToolMode.SIGN, s("Assinar APK", "Sign APK", "Firmar APK"), Color(0xFF4ADE80)),
                        Triple(
                            ApkToolMode.INJECT_DOC_PROVIDER,
                            s("Injetar DocumentsProvider", "Inject DocumentsProvider", "Inyectar DocumentsProvider"),
                            Color(0xFFA78BFA),
                        ),
                    ).forEach { (toolMode, label, tint) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidGlass(RoundedCornerShape(14.dp))
                                .clickable {
                                    apkToolChooserPkg = null
                                    activeApkTool = Triple(apkFile, "${targetApp.label}.apk", toolMode)
                                    viewModel.clearSelection()
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Build, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                            Text(label, color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Text(
                        text = s("Saída em: $outDir", "Output: $outDir", "Salida: $outDir"),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
            }
        }
    }

    activeApkTool?.let { (srcFile, name, toolMode) ->
        ApkToolsDialog(
            sourceApkFile = srcFile,
            displayName = name,
            mode = toolMode,
            outputDir = "/storage/emulated/0/LiquidFiles/Backups",
            onDismiss = { activeApkTool = null },
            onCompleted = {},
            onInstallOutput = { outApk ->
                activeApkTool = null
                runCatching {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outApk)
                    val intent = Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
            },
        )
    }

    pendingOpenWith?.let { target ->
        OpenWithDialog(
            target = target,
            onDismiss = { pendingOpenWith = null },
            onOpen = { candidate, always ->
                pendingOpenWith = null
                if (always) {
                    DefaultAppStore.setDefault(
                        target.categoryKey,
                        SavedDefaultApp(
                            packageName = candidate.packageName,
                            activityName = candidate.activityName,
                            label = candidate.label,
                        ),
                    )
                }
                val ok = FileOpener.launchInPackage(context, target, candidate.packageName)
                if (!ok) {
                    if (always) DefaultAppStore.clearDefault(target.categoryKey)
                    viewModel.showMessage(context.xmlString(R.string.open_with_failed))
                }
            },
            onClearDefault = {
                DefaultAppStore.clearDefault(target.categoryKey)
                pendingOpenWith = target.copy(savedDefault = null)
                viewModel.showMessage(context.xmlString(R.string.default_apps_cleared))
            },
        )
    }
}

// ------------------------------------------------------------ cards e linhas

@Composable
private fun AppRow(
    app: InstalledApp,
    selected: Boolean,
    compactMode: Boolean,
    detailLevel: DetailLevel,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    val context = LocalContext.current
    val icon by produceState<android.graphics.drawable.Drawable?>(initialValue = null, app.packageName) {
        value = InstalledAppsRepository.iconFor(context, app.packageName)
    }
    val boxSize = if (compactMode) 34.dp else 44.dp
    val imgSize = if (compactMode) 24.dp else 30.dp
    val radius = if (compactMode) 14.dp else 18.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f), RoundedCornerShape(radius))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(radius))
                } else {
                    Modifier
                }
            )
            .pointerInput(app.packageName) {
                detectTapGestures(onTap = { onTap() }, onLongPress = { onLongPress() })
            }
            .padding(
                horizontal = if (compactMode) 8.dp else 12.dp,
                vertical = if (compactMode) 5.dp else 9.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(boxSize)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                val bitmap = remember(icon) { icon!!.toImageBitmap() }
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier.size(imgSize).clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Icon(Icons.Rounded.Android, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(if (compactMode) 18.dp else 22.dp))
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = if (compactMode) 9.dp else 12.dp),
        ) {
            Text(
                text = app.label,
                color = TextPrimary,
                style = if (compactMode) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detailLevel != DetailLevel.MINIMAL) {
                val sub = buildList {
                    if (detailLevel == DetailLevel.FULL) add(app.packageName)
                    add("v${app.versionName}")
                    add(formatSize(app.sizeBytes))
                    if (app.splitCount > 0) add("${app.splitCount + 1} splits")
                    if (app.isSystem) add(tr("Sistema", "System", "Sistema", LocalAppLang.current))
                }.joinToString(" · ")
                Text(
                    text = sub,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            SelectedBadge()
        }
    }
}

@Composable
private fun AppGridCard(
    app: InstalledApp,
    selected: Boolean,
    compactMode: Boolean,
    detailLevel: DetailLevel,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    val context = LocalContext.current
    val icon by produceState<android.graphics.drawable.Drawable?>(initialValue = null, app.packageName) {
        value = InstalledAppsRepository.iconFor(context, app.packageName)
    }
    val cardRadius = if (compactMode) 16.dp else 20.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), RoundedCornerShape(cardRadius))
                        .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), RoundedCornerShape(cardRadius))
                } else {
                    Modifier.liquidGlass(RoundedCornerShape(cardRadius))
                },
            )
            .pointerInput(app.packageName) {
                detectTapGestures(onTap = { onTap() }, onLongPress = { onLongPress() })
            }
            .padding(if (compactMode) 6.dp else 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.25f)
                .clip(RoundedCornerShape(if (compactMode) 11.dp else 14.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.09f)),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                val bitmap = remember(icon) { icon!!.toImageBitmap() }
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier
                        .size(if (compactMode) 36.dp else 46.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Android,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(if (compactMode) 28.dp else 36.dp),
                )
            }
            if (selected) {
                Box(Modifier.align(Alignment.TopStart).padding(5.dp)) {
                    SelectedBadge(small = true)
                }
            }
        }
        Spacer(Modifier.height(if (compactMode) 4.dp else 7.dp))
        Text(
            text = app.label,
            color = TextPrimary,
            style = if (compactMode) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().height(if (compactMode) 28.dp else 34.dp),
        )
        if (detailLevel != DetailLevel.MINIMAL) {
            val meta = if (detailLevel == DetailLevel.FULL) {
                "v${app.versionName} · ${formatSize(app.sizeBytes)}"
            } else {
                formatSize(app.sizeBytes)
            }
            Text(
                text = meta,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LibraryRow(
    item: LibraryItem,
    selected: Boolean,
    compactMode: Boolean,
    detailLevel: DetailLevel,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val lang = LocalAppLang.current
    val thumbSize = if (compactMode) 34.dp else 44.dp
    val radius = if (compactMode) 14.dp else 18.dp
    val docColor = documentColor(item.name)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f), RoundedCornerShape(radius))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(radius))
                } else {
                    Modifier
                }
            )
            .pointerInput(item.path) {
                detectTapGestures(onTap = { onTap() }, onLongPress = { onLongPress() })
            }
            .padding(
                horizontal = if (compactMode) 8.dp else 12.dp,
                vertical = if (compactMode) 4.dp else 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (item.category) {
            LibraryCategory.IMAGES -> {
                MediaThumbnail(
                    entry = item.toBackendEntry(),
                    thumbnailSizePx = 140,
                    modifier = Modifier
                        .size(thumbSize)
                        .clip(RoundedCornerShape(if (compactMode) 9.dp else 12.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(if (compactMode) 9.dp else 12.dp)),
                )
            }
            LibraryCategory.VIDEOS -> {
                VideoThumbnail(
                    contentUri = item.contentUri,
                    filePath = item.path,
                    name = item.name,
                    thumbnailSizePx = 140,
                    fallbackIconSize = if (compactMode) 18.dp else 22.dp,
                    modifier = Modifier
                        .size(thumbSize)
                        .clip(RoundedCornerShape(if (compactMode) 9.dp else 12.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(if (compactMode) 9.dp else 12.dp)),
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .size(thumbSize)
                        .background(docColor.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = documentIcon(item.name),
                        contentDescription = null,
                        tint = docColor,
                        modifier = Modifier.size(if (compactMode) 18.dp else 22.dp),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = if (compactMode) 9.dp else 12.dp),
        ) {
            Text(
                text = item.name,
                color = TextPrimary,
                style = if (compactMode) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detailLevel != DetailLevel.MINIMAL) {
                val dur = if (item.durationMs > 0L) LibraryRepository.formatDuration(item.durationMs) else ""
                val res = if (item.width > 0 && item.height > 0) "${item.width}x${item.height}" else ""
                val ext = item.name.substringAfterLast('.', "").uppercase(Locale.ROOT)
                val line1 = buildList {
                    add(formatSize(item.size))
                    if (dur.isNotEmpty()) add(dur)
                    if (detailLevel == DetailLevel.FULL && res.isNotEmpty()) add(res)
                    if (detailLevel == DetailLevel.FULL && item.category == LibraryCategory.DOCUMENTS && ext.isNotEmpty()) add(ext)
                    add(formatDate(item.lastModified))
                }.joinToString(" · ")
                Text(
                    text = line1,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detailLevel == DetailLevel.FULL) {
                    val parentLabel = item.parentPath.replace("/storage/emulated/0", tr("Interno", "Internal", "Interno", lang))
                    Text(
                        text = parentLabel,
                        color = TextSecondary.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .size(if (compactMode) 28.dp else 34.dp)
                .clip(CircleShape)
                .clickable(onClick = onMoreClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = s("Opções de ${item.name}", "Options for ${item.name}", "Opciones de ${item.name}"),
                tint = TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
        if (selected) {
            SelectedBadge()
        }
    }
}

@Composable
private fun LibraryGridCard(
    item: LibraryItem,
    selected: Boolean,
    compactMode: Boolean,
    detailLevel: DetailLevel,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val cardRadius = if (compactMode) 16.dp else 20.dp
    val docColor = documentColor(item.name)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), RoundedCornerShape(cardRadius))
                        .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), RoundedCornerShape(cardRadius))
                } else {
                    Modifier.liquidGlass(RoundedCornerShape(cardRadius))
                },
            )
            .pointerInput(item.path) {
                detectTapGestures(onTap = { onTap() }, onLongPress = { onLongPress() })
            }
            .padding(if (compactMode) 5.dp else 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.12f)
                .clip(RoundedCornerShape(if (compactMode) 11.dp else 14.dp))
                .background(
                    if (item.category == LibraryCategory.DOCUMENTS) docColor.copy(alpha = 0.12f)
                    else Color.Transparent,
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (item.category) {
                LibraryCategory.IMAGES -> {
                    MediaThumbnail(
                        entry = item.toBackendEntry(),
                        thumbnailSizePx = 280,
                        fallbackIconSize = if (compactMode) 24.dp else 32.dp,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                LibraryCategory.VIDEOS -> {
                    VideoThumbnail(
                        contentUri = item.contentUri,
                        filePath = item.path,
                        name = item.name,
                        thumbnailSizePx = 280,
                        fallbackIconSize = if (compactMode) 24.dp else 32.dp,
                        modifier = Modifier.fillMaxSize(),
                    )
                    val dur = LibraryRepository.formatDuration(item.durationMs)
                    if (dur.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(5.dp)
                                .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = dur,
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
                else -> {
                    Icon(
                        imageVector = documentIcon(item.name),
                        contentDescription = null,
                        tint = docColor,
                        modifier = Modifier.size(if (compactMode) 28.dp else 36.dp),
                    )
                }
            }

            if (selected) {
                Box(Modifier.align(Alignment.TopStart).padding(5.dp)) {
                    SelectedBadge(small = true)
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(if (compactMode) 22.dp else 26.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.40f))
                    .clickable(onClick = onMoreClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = s("Opções de ${item.name}", "Options for ${item.name}", "Opciones de ${item.name}"),
                    tint = Color.White,
                    modifier = Modifier.size(if (compactMode) 12.dp else 14.dp),
                )
            }
        }

        Spacer(Modifier.height(if (compactMode) 4.dp else 7.dp))

        Text(
            text = item.name,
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
            val res = if (item.width > 0 && item.height > 0) "${item.width}x${item.height}" else ""
            val meta = if (detailLevel == DetailLevel.FULL) {
                buildList {
                    add(formatSize(item.size))
                    if (res.isNotEmpty()) add(res)
                    add(formatDate(item.lastModified))
                }.joinToString(" · ")
            } else {
                formatSize(item.size)
            }
            Text(
                text = meta,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                maxLines = if (detailLevel == DetailLevel.FULL) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryItemActionsSheet(
    item: LibraryItem,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onOpenFolder: () -> Unit,
    onShare: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface.copy(alpha = 0.97f),
        scrimColor = Color.Black.copy(alpha = 0.6f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp)
                    .size(width = 44.dp, height = 5.dp)
                    .background(Color.White.copy(alpha = 0.25f), CircleShape),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
            )
            Text(
                text = "${formatSize(item.size)} · ${item.parentPath}",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))

            LibraryActionRow(
                icon = Icons.Rounded.OpenInNew,
                title = s("Abrir", "Open", "Abrir"),
                subtitle = s("Abrir arquivo no visualizador ou app padrão", "Open in built-in viewer or default app", "Abrir en visor integrado o app predeterminada"),
                onClick = onOpen,
            )
            LibraryActionRow(
                icon = Icons.Rounded.FolderOpen,
                title = s("Abrir pasta do arquivo", "Open file folder", "Abrir carpeta del archivo"),
                subtitle = item.parentPath,
                onClick = onOpenFolder,
            )
            LibraryActionRow(
                icon = Icons.Rounded.Share,
                title = s("Compartilhar", "Share", "Compartir"),
                subtitle = s("Enviar para outro aplicativo", "Send to another app", "Enviar a otra aplicación"),
                onClick = onShare,
            )
            LibraryActionRow(
                icon = Icons.Rounded.Info,
                title = s("Propriedades (SHA-256)", "Properties (SHA-256)", "Propiedades (SHA-256)"),
                subtitle = s("Tamanho, datas e soma de verificação SHA-256", "Size, dates, and SHA-256 checksum", "Tamaño, fechas y suma SHA-256"),
                onClick = onProperties,
            )
            LibraryActionRow(
                icon = Icons.Rounded.Delete,
                title = s("Excluir (Lixeira)", "Delete (Trash)", "Eliminar (Papelera)"),
                subtitle = s("Mover para a Lixeira ou remover definitivamente", "Move to Trash or delete permanently", "Mover a la Papelera o eliminar"),
                tint = Color(0xFFFF8A96),
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun LibraryActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(16.dp))
            .liquidGlass(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(
                subtitle,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SelectedBadge(small: Boolean = false) {
    Box(
        modifier = Modifier
            .size(if (small) 20.dp else 24.dp)
            .background(MaterialTheme.colorScheme.primary, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.Check,
            null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(if (small) 13.dp else 16.dp),
        )
    }
}

private fun categoryIcon(category: LibraryCategory): ImageVector = when (category) {
    LibraryCategory.APPS -> Icons.Rounded.Apps
    LibraryCategory.IMAGES -> Icons.Rounded.Image
    LibraryCategory.VIDEOS -> Icons.Rounded.Movie
    LibraryCategory.DOCUMENTS -> Icons.Rounded.Description
}

private fun documentIcon(name: String): ImageVector {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return when (ext) {
        "pdf" -> Icons.Rounded.PictureAsPdf
        "zip", "rar", "7z", "tar", "gz" -> Icons.Rounded.FolderZip
        else -> when (kindOfName(name, false)) {
            FileKind.CODE -> Icons.Rounded.Code
            FileKind.AUDIO -> Icons.Rounded.AudioFile
            FileKind.TEXT -> Icons.Rounded.Description
            else -> Icons.Rounded.InsertDriveFile
        }
    }
}

private fun documentColor(name: String): Color {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return when (ext) {
        "pdf" -> Color(0xFFFF6B7A)
        "doc", "docx", "odt", "rtf" -> Color(0xFF60A5FA)
        "xls", "xlsx", "ods", "csv" -> Color(0xFF4ADE80)
        "ppt", "pptx", "odp" -> Color(0xFFFB923C)
        "epub" -> Color(0xFFA78BFA)
        else -> Color(0xFF38BDF8)
    }
}

private suspend fun buildShareIntent(context: Context, items: List<LibraryItem>): Intent? =
    withContext(Dispatchers.IO) {
        val uris = items.mapNotNull { item ->
            val file = File(item.path)
            if (!file.isFile) return@mapNotNull null
            runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrNull() ?: item.contentUri
        }
        if (uris.isEmpty()) return@withContext null
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND)
                .setType(items.first().mimeType.ifBlank { "*/*" })
                .putExtra(Intent.EXTRA_STREAM, uris.first())
                .apply { clipData = ClipData.newRawUri(items.first().name, uris.first()) }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .setType("*/*")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Intent.createChooser(intent, tr("Compartilhar", "Share", "Compartir"))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

/** Drawable -> ImageBitmap para exibição via Image. */
private fun android.graphics.drawable.Drawable.toImageBitmap(): androidx.compose.ui.graphics.ImageBitmap {
    val w = intrinsicWidth.coerceAtLeast(1)
    val h = intrinsicHeight.coerceAtLeast(1)
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    setBounds(0, 0, w, h)
    draw(canvas)
    return bmp.asImageBitmap()
}
