// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.BackendRouter
import com.dfdx047.liquidfiles.data.backend.LocalFileBackend
import com.dfdx047.liquidfiles.data.formatDate
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.trash.TrashManager
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.isCompactHeight
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.dialogs.GlassDialog
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tela da Lixeira (PT-BR): overlay em tela cheia com os itens excluídos,
 * carregados do índice JSON do [TrashManager]. Cada item pode ser restaurado
 * para o caminho original (via [BackendRouter], pelo backend de origem) ou
 * excluído permanentemente; a ação "Esvaziar" (com confirmação em [GlassDialog])
 * limpa a lixeira inteira. O cabeçalho mostra a retenção configurada
 * ([com.dfdx047.liquidfiles.data.settings.AppSettings.trashRetentionDays]) e o
 * total de itens/tamanho.
 */
@Composable
fun TrashScreen(onClose: () -> Unit, onRestored: () -> Unit) {
    val context = LocalContext.current
    val router = remember { BackendRouter(context) }
    val scope = rememberCoroutineScope()
    val palette = LocalLiquidPalette.current
    val compact = isCompactHeight()

    val settings by SettingsRepository.settings.collectAsState()
    val retentionDays = settings.trashRetentionDays

    var items by remember { mutableStateOf<List<TrashManager.TrashItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var showEmptyDialog by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onClose)

    // ------------------------------------------------------------ ações

    fun restoreItem(item: TrashManager.TrashItem) {
        if (busyId != null) return
        busyId = item.id
        errorMessage = null
        scope.launch {
            val backend = LocalFileBackend()
            val ok = runCatching {
                TrashManager.restoreItem(backend, item) { modeName ->
                    val mode = runCatching { BackendMode.valueOf(modeName) }.getOrNull()
                    mode?.let { router.backendFor(it) }
                }
            }.getOrDefault(false)
            backend.close()
            if (ok) {
                items = reloadTrash()
                onRestored()
            } else {
                errorMessage = tr(
                    "Não foi possível restaurar \"${item.name}\" (verifique permissões/SAF)",
                    "Could not restore \"${item.name}\" (check permissions/SAF)",
                    "No se pudo restaurar \"${item.name}\" (verifica permisos/SAF)",
                )
            }
            busyId = null
        }
    }

    fun deleteForever(item: TrashManager.TrashItem) {
        if (busyId != null) return
        busyId = item.id
        errorMessage = null
        scope.launch {
            val backend = LocalFileBackend()
            val ok = runCatching { TrashManager.deleteForever(backend, item) }.getOrDefault(false)
            backend.close()
            if (ok) items = reloadTrash()
            else errorMessage = tr(
                "Não foi possível excluir \"${item.name}\" permanentemente",
                "Could not permanently delete \"${item.name}\"",
                "No se pudo eliminar \"${item.name}\" permanentemente",
            )
            busyId = null
        }
    }

    fun emptyTrash() {
        errorMessage = null
        scope.launch {
            val backend = LocalFileBackend()
            val ok = runCatching { TrashManager.emptyTrash(backend) }.isSuccess
            backend.close()
            items = reloadTrash()
            if (!ok || items.isNotEmpty()) {
                errorMessage = tr(
                    "Alguns itens não puderam ser removidos da Lixeira",
                    "Some items could not be removed from Trash",
                    "Algunos elementos no se pudieron eliminar de la Papelera",
                )
            }
        }
    }

    // ------------------------------------------------------------ carga inicial

    LaunchedEffect(Unit) {
        items = reloadTrash()
        loading = false
    }

    val totalSize = items.sumOf { it.sizeBytes.coerceAtLeast(0) }

    // ------------------------------------------------------------ UI

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        // ------------------------------------------------ top bar (pílula liquidGlass)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = if (compact) 10.dp else 14.dp,
                    vertical = if (compact) 3.dp else 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = s("Voltar", "Back", "Volver"),
                onClick = onClose,
                size = if (compact) 36.dp else 42.dp,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .liquidGlass(RoundedCornerShape(50)),
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = if (compact) 14.dp else 18.dp,
                        end = if (compact) 6.dp else 8.dp,
                        top = if (compact) 8.dp else 12.dp,
                        bottom = if (compact) 8.dp else 12.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = s("Lixeira", "Trash", "Papelera"),
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    GlassButton(
                        text = s("Esvaziar", "Empty", "Vaciar"),
                        icon = Icons.Rounded.DeleteSweep,
                        onClick = { showEmptyDialog = true },
                        enabled = items.isNotEmpty(),
                    )
                }
            }
        }

        // ------------------------------------------------ cabeçalho informativo
        LiquidGlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 12.dp else 16.dp),
            shape = RoundedCornerShape(20.dp),
        ) {
            Column {
                Text(
                    text = s(
                        "Os itens excluídos ficam na lixeira por $retentionDays " +
                            (if (retentionDays == 1) "dia" else "dias") +
                            " antes da remoção automática definitiva.",
                        "Deleted items stay in Trash for $retentionDays " +
                            (if (retentionDays == 1) "day" else "days") +
                            " before automatic permanent removal.",
                        "Los elementos eliminados permanecen en la papelera durante $retentionDays " +
                            (if (retentionDays == 1) "día" else "días") +
                            " antes de su eliminación automática definitiva.",
                    ),
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            loading -> s("Carregando itens…", "Loading items…", "Cargando elementos…")
                            items.isEmpty() -> s("Lixeira vazia", "Trash is empty", "Papelera vacía")
                            else -> s(
                                "${items.size} " + (if (items.size == 1) "item" else "itens") +
                                    " · ${formatSize(totalSize)}",
                                "${items.size} " + (if (items.size == 1) "item" else "items") +
                                    " · ${formatSize(totalSize)}",
                                "${items.size} " + (if (items.size == 1) "elemento" else "elementos") +
                                    " · ${formatSize(totalSize)}",
                            )
                        },
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                errorMessage?.let { err ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = err,
                        color = Color(0xFFFF8A96),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }

        // ------------------------------------------------ conteúdo
        Box(Modifier.fillMaxSize()) {
            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.accent, strokeWidth = 3.dp)
                }

                items.isEmpty() -> EmptyTrashState()

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = if (compact) 12.dp else 16.dp,
                        end = if (compact) 12.dp else 16.dp,
                        top = 10.dp,
                        bottom = 48.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id }) { item ->
                        TrashItemCard(
                            item = item,
                            busy = busyId != null,
                            onRestore = { restoreItem(item) },
                            onDeleteForever = { deleteForever(item) },
                        )
                    }
                }
            }
        }
    }

    // ------------------------------------------------ confirmação de esvaziar
    if (showEmptyDialog) {
        GlassDialog(
            onDismiss = { showEmptyDialog = false },
            title = s("Esvaziar lixeira?", "Empty trash?", "¿Vaciar papelera?"),
            confirmText = s("Esvaziar", "Empty", "Vaciar"),
            danger = true,
            onConfirm = {
                showEmptyDialog = false
                emptyTrash()
            },
        ) {
            Text(
                text = s(
                    "Todos os ${items.size} " +
                        (if (items.size == 1) "item" else "itens") +
                        " serão removidos definitivamente. Essa ação não pode ser desfeita.",
                    "All ${items.size} " +
                        (if (items.size == 1) "item" else "items") +
                        " will be permanently deleted. This action cannot be undone.",
                    "Todos los ${items.size} " +
                        (if (items.size == 1) "elemento" else "elementos") +
                        " se eliminarán definitivamente. Esta acción no se puede deshacer.",
                ),
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

// ---------------------------------------------------------------------- helpers

/** Recarrega o índice da lixeira (Dispatchers.IO; índice vazio se não existir). */
private suspend fun reloadTrash(): List<TrashManager.TrashItem> =
    withContext(Dispatchers.IO) {
        val backend = LocalFileBackend()
        try {
            TrashManager.listItems(backend)
        } finally {
            backend.close()
        }
    }

/** Estado vazio amigável: nada foi excluído (ou a lixeira foi esvaziada). */
@Composable
private fun EmptyTrashState() {
    val palette = LocalLiquidPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(palette.accent.copy(alpha = 0.12f))
                .border(1.dp, palette.accent.copy(alpha = 0.30f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(34.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = s("Lixeira vazia", "Trash is empty", "Papelera vacía"),
            color = TextPrimary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = s(
                "Arquivos excluídos aparecerão aqui e poderão ser restaurados enquanto estiverem dentro do período de retenção.",
                "Deleted files will appear here and can be restored while within the retention period.",
                "Los archivos eliminados aparecerán aquí y podrán restaurarse mientras estén dentro del período de retención.",
            ),
            color = TextSecondary,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
        )
    }
}

/** Card de um item da lixeira: nome, caminho original, tamanho e data, com ações. */
@Composable
private fun TrashItemCard(
    item: TrashManager.TrashItem,
    busy: Boolean,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    LiquidGlassCard(shape = RoundedCornerShape(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accent.copy(alpha = 0.14f))
                    .border(
                        1.dp,
                        palette.accent.copy(alpha = 0.35f),
                        RoundedCornerShape(14.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (item.isDirectory) {
                        Icons.Rounded.Folder
                    } else {
                        Icons.Rounded.InsertDriveFile
                    },
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.originalPath,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = s(
                        "${formatSize(item.sizeBytes)} · excluído em ${formatDate(item.deletedAt)}",
                        "${formatSize(item.sizeBytes)} · deleted on ${formatDate(item.deletedAt)}",
                        "${formatSize(item.sizeBytes)} · eliminado el ${formatDate(item.deletedAt)}",
                    ),
                    color = TextSecondary.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            GlassIconButton(
                icon = Icons.Rounded.Restore,
                contentDescription = s(
                    "Restaurar ${item.name}",
                    "Restore ${item.name}",
                    "Restaurar ${item.name}",
                ),
                onClick = onRestore,
                size = 38.dp,
                tint = palette.accent,
                enabled = !busy,
            )
            Spacer(Modifier.width(6.dp))
            GlassIconButton(
                icon = Icons.Rounded.DeleteForever,
                contentDescription = s(
                    "Excluir ${item.name} permanentemente",
                    "Permanently delete ${item.name}",
                    "Eliminar ${item.name} permanentemente",
                ),
                onClick = onDeleteForever,
                size = 38.dp,
                tint = Color(0xFFFF8A96),
                enabled = !busy,
            )
        }
    }
}