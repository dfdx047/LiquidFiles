package com.dfdx047.liquidfiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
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
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.North
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.dfdx047.liquidfiles.data.FileItem
import com.dfdx047.liquidfiles.data.FileKind
import com.dfdx047.liquidfiles.data.StoragePermission
import com.dfdx047.liquidfiles.data.formatDate
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.ui.FileManagerViewModel
import com.dfdx047.liquidfiles.ui.FilesUiState
import com.dfdx047.liquidfiles.ui.Shortcut
import com.dfdx047.liquidfiles.ui.SortBy
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.GlassPill
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.dialogs.CreateFolderDialog
import com.dfdx047.liquidfiles.ui.dialogs.DeleteDialog
import com.dfdx047.liquidfiles.ui.dialogs.DetailsDialog
import com.dfdx047.liquidfiles.ui.dialogs.GlassProgressBar
import com.dfdx047.liquidfiles.ui.dialogs.GlassTextField
import com.dfdx047.liquidfiles.ui.dialogs.RenameDialog
import com.dfdx047.liquidfiles.ui.theme.LiquidCyan
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

private sealed interface FilesDialog {
    data object CreateFolder : FilesDialog
    data class Rename(val item: FileItem) : FilesDialog
    data class Delete(val items: List<FileItem>) : FilesDialog
    data class Details(val item: FileItem) : FilesDialog
}

@Composable
fun FilesScreen(
    viewModel: FileManagerViewModel,
    onPermissionRevoked: () -> Unit,
) {
    val context = LocalContext.current
    val uiState = viewModel.uiState
    var dialog by remember { mutableStateOf<FilesDialog?>(null) }

    // Revogação de permissão detectada ao voltar do sistema
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!StoragePermission.hasAccess(context)) onPermissionRevoked()
    }

    // Botão físico/gesto de voltar
    BackHandler(
        enabled = uiState.selectionActive || uiState.pending != null || uiState.canGoBack
    ) {
        when {
            uiState.selectionActive -> viewModel.clearSelection()
            uiState.pending != null -> viewModel.cancelPending()
            else -> viewModel.goBack()
        }
    }

    val filteredItems = remember(uiState.items, uiState.query) {
        val q = uiState.query.trim()
        if (q.isEmpty()) uiState.items
        else uiState.items.filter { it.name.contains(q, ignoreCase = true) }
    }
    val selectedItems = remember(uiState.items, uiState.selection) {
        uiState.items.filter { it.file.absolutePath in uiState.selection }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar(
                uiState = uiState,
                onBack = { viewModel.goBack() },
                onJump = { viewModel.jumpTo(it) },
                onNewFolder = { dialog = FilesDialog.CreateFolder },
            )

            StorageCard(uiState)

            SearchRow(
                uiState = uiState,
                onQueryChange = { viewModel.setQuery(it) },
                onCycleSort = {
                    viewModel.setSortBy(
                        when (uiState.sortBy) {
                            SortBy.NAME -> SortBy.DATE
                            SortBy.DATE -> SortBy.SIZE
                            SortBy.SIZE -> SortBy.NAME
                        }
                    )
                },
                onToggleDirection = { viewModel.toggleAscending() },
                onToggleHidden = { viewModel.toggleHidden() },
            )

            ShortcutRow(
                shortcuts = uiState.shortcuts,
                currentPath = uiState.currentPath,
                onClick = { viewModel.navigateTo(it.path) },
            )

            FileList(
                items = filteredItems,
                selection = uiState.selection,
                query = uiState.query,
                loading = uiState.loading,
                onItemClick = { item ->
                    if (uiState.selectionActive) {
                        viewModel.toggleSelection(item.file.absolutePath)
                    } else {
                        viewModel.openFile(context, item)
                    }
                },
                onItemLongClick = { item ->
                    viewModel.toggleSelection(item.file.absolutePath)
                },
            )
        }

        // Barras flutuantes na parte de baixo
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(
                visible = uiState.message != null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                uiState.message?.let { msg ->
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

            AnimatedVisibility(
                visible = uiState.pending != null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                val pending = uiState.pending
                if (pending != null) {
                    GlassPill(
                        modifier = Modifier.padding(bottom = 8.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "Colar ${pending.sources.size} " +
                                if (pending.sources.size == 1) "item" else "itens" +
                                (if (pending.move) " (mover)" else " (copiar)"),
                            color = TextSecondary,
                            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(4.dp))
                        GlassButton(
                            text = "Colar aqui",
                            onClick = { viewModel.pasteHere() },
                            icon = Icons.Rounded.ContentPaste,
                            fill = true,
                            contentColor = Color(0xFF04222B),
                        )
                        GlassButton(
                            text = "Cancelar",
                            onClick = { viewModel.cancelPending() },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = uiState.selectionActive,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                GlassPill(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "${uiState.selection.size} selecionado(s)",
                        color = LiquidCyan,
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
                        if (selectedItems.size == 1) {
                            GlassIconButton(
                                icon = Icons.Rounded.Edit,
                                contentDescription = "Renomear",
                                onClick = { dialog = FilesDialog.Rename(selectedItems.first()) },
                                size = 40.dp,
                            )
                            GlassIconButton(
                                icon = Icons.Rounded.Info,
                                contentDescription = "Detalhes",
                                onClick = { dialog = FilesDialog.Details(selectedItems.first()) },
                                size = 40.dp,
                            )
                        }
                        GlassIconButton(
                            icon = Icons.Rounded.Delete,
                            contentDescription = "Excluir",
                            onClick = { dialog = FilesDialog.Delete(selectedItems) },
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

        if (uiState.busy) {
            BusyOverlay()
        }
    }

    // Diálogos
    when (val d = dialog) {
        FilesDialog.CreateFolder -> CreateFolderDialog(
            onDismiss = { dialog = null },
            onCreate = {
                dialog = null
                viewModel.createFolder(it)
            },
        )
        is FilesDialog.Rename -> RenameDialog(
            item = d.item,
            onDismiss = { dialog = null },
            onRename = { file, newName ->
                dialog = null
                viewModel.renameItem(file, newName)
            },
        )
        is FilesDialog.Delete -> DeleteDialog(
            items = d.items,
            onDismiss = { dialog = null },
            onDelete = { files ->
                dialog = null
                viewModel.deleteItems(files)
            },
        )
        is FilesDialog.Details -> DetailsDialog(
            item = d.item,
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

// ---------------------------------------------------------------------- top bar

@Composable
private fun TopBar(
    uiState: FilesUiState,
    onBack: () -> Unit,
    onJump: (String) -> Unit,
    onNewFolder: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlassIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Voltar",
            onClick = onBack,
            enabled = uiState.canGoBack,
        )

        // Breadcrumb clicável
        Box(
            modifier = Modifier
                .weight(1f)
                .liquidGlass(RoundedCornerShape(50)),
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                crumbsOf(uiState.currentPath).forEachIndexed { index, (label, path) ->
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
                    val isLast = index == crumbsOf(uiState.currentPath).lastIndex
                    Text(
                        text = label,
                        color = if (isLast) TextPrimary else TextSecondary,
                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickableNoRipple { onJump(path) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                if (uiState.loading) {
                    Spacer(Modifier.width(8.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = LiquidCyan,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }

        GlassIconButton(
            icon = Icons.Rounded.CreateNewFolder,
            contentDescription = "Nova pasta",
            onClick = onNewFolder,
        )
    }
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.clickable(interactionSource = null, indication = null, onClick = onClick)

private fun crumbsOf(path: String): List<Pair<String, String>> {
    val segments = path.split("/").filter { it.isNotBlank() }
    if (segments.size >= 3 && segments.take(3) == listOf("storage", "emulated", "0")) {
        val rootPath = "/" + segments.take(3).joinToString("/")
        val rest = segments.drop(3).mapIndexed { i, seg ->
            seg to ("/" + segments.take(4 + i).joinToString("/"))
        }
        return listOf("Interno" to rootPath) + rest
    }
    return segments.mapIndexed { i, seg ->
        seg to ("/" + segments.take(i + 1).joinToString("/"))
    }
}

// ---------------------------------------------------------------------- storage

@Composable
private fun StorageCard(uiState: FilesUiState) {
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = LiquidCyan,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Armazenamento interno",
                    color = TextPrimary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.weight(1f))
                val storage = uiState.storage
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
            GlassProgressBar(fraction = uiState.storage?.fractionUsed ?: 0f)
            val storage = uiState.storage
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
    uiState: FilesUiState,
    onQueryChange: (String) -> Unit,
    onCycleSort: () -> Unit,
    onToggleDirection: () -> Unit,
    onToggleHidden: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassTextField(
            value = uiState.query,
            onValueChange = onQueryChange,
            placeholder = "Buscar nesta pasta…",
            modifier = Modifier.weight(1f),
        )
        GlassChip(
            text = when (uiState.sortBy) {
                SortBy.NAME -> "Nome"
                SortBy.DATE -> "Data"
                SortBy.SIZE -> "Tamanho"
            },
            onClick = onCycleSort,
            icon = Icons.Rounded.Sort,
        )
        GlassIconButton(
            icon = if (uiState.ascending) Icons.Rounded.North else Icons.Rounded.South,
            contentDescription = "Inverter ordem",
            onClick = onToggleDirection,
            size = 44.dp,
        )
        GlassIconButton(
            icon = if (uiState.showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
            contentDescription = "Mostrar/ocultar arquivos ocultos",
            onClick = onToggleHidden,
            size = 44.dp,
            tint = if (uiState.showHidden) LiquidCyan else TextPrimary,
        )
    }
}

// ---------------------------------------------------------------------- atalhos

@Composable
private fun ShortcutRow(
    shortcuts: List<Shortcut>,
    currentPath: String,
    onClick: (Shortcut) -> Unit,
) {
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
                onClick = { onClick(shortcut) },
                icon = when (shortcut.label) {
                    "Interno" -> Icons.Rounded.PhoneAndroid
                    "Downloads" -> Icons.Rounded.Download
                    "Documentos" -> Icons.Rounded.Description
                    "Imagens" -> Icons.Rounded.Image
                    else -> Icons.Rounded.MusicNote
                },
                selected = currentPath == shortcut.path,
                enabled = shortcut.exists,
            )
        }
    }
}

// ---------------------------------------------------------------------- lista

@Composable
private fun FileList(
    items: List<FileItem>,
    selection: Set<String>,
    query: String,
    loading: Boolean,
    onItemClick: (FileItem) -> Unit,
    onItemLongClick: (FileItem) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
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

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(items, key = { it.file.absolutePath }) { item ->
                FileRow(
                    item = item,
                    selected = item.file.absolutePath in selection,
                    onTap = { onItemClick(item) },
                    onLongPress = { onItemLongClick(item) },
                )
            }
        }
    }
}

@Composable
private fun FileRow(
    item: FileItem,
    selected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    val iconColor = kindColor(item.kind)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier
                        .background(LiquidCyan.copy(alpha = 0.13f), RoundedCornerShape(18.dp))
                        .border(1.dp, LiquidCyan.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                } else {
                    Modifier
                }
            )
            .pointerInputTapAndHold(item.file.absolutePath, onTap, onLongPress)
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
            Icon(
                imageVector = kindIcon(item.kind),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(21.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = item.name,
                color = TextPrimary,
                style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (item.isDirectory) {
                    "Pasta"
                } else {
                    "${formatSize(item.size)} · ${formatDate(item.lastModified)}"
                },
                color = TextSecondary,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(LiquidCyan, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color(0xFF04222B),
                    modifier = Modifier.size(16.dp),
                )
            }
        } else if (item.isDirectory) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun Modifier.pointerInputTapAndHold(
    key: Any?,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
): Modifier = this.pointerInput(key) {
    detectTapGestures(
        onTap = { onTap() },
        onLongPress = { onLongPress() },
    )
}

// ---------------------------------------------------------------------- helpers

private fun kindIcon(kind: FileKind): ImageVector = when (kind) {
    FileKind.FOLDER -> Icons.Rounded.Folder
    FileKind.IMAGE -> Icons.Rounded.Image
    FileKind.VIDEO -> Icons.Rounded.Movie
    FileKind.AUDIO -> Icons.Rounded.MusicNote
    FileKind.APK -> Icons.Rounded.Android
    FileKind.ARCHIVE -> Icons.Rounded.FolderZip
    FileKind.CODE -> Icons.Rounded.Code
    FileKind.TEXT -> Icons.Rounded.Description
    FileKind.GENERIC -> Icons.Rounded.InsertDriveFile
}

private fun kindColor(kind: FileKind): Color = when (kind) {
    FileKind.FOLDER -> Color(0xFFFCD34D)
    FileKind.IMAGE -> Color(0xFF22D3EE)
    FileKind.VIDEO -> Color(0xFFA78BFA)
    FileKind.AUDIO -> Color(0xFFF472B6)
    FileKind.APK -> Color(0xFF4ADE80)
    FileKind.ARCHIVE -> Color(0xFFFBBF24)
    FileKind.CODE -> Color(0xFF60A5FA)
    FileKind.TEXT -> Color(0xFF94A3B8)
    FileKind.GENERIC -> Color(0xFF94A3B8)
}

@Composable
private fun BusyOverlay() {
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
                    color = LiquidCyan,
                    strokeWidth = 3.dp,
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = "Processando…",
                    color = TextPrimary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}