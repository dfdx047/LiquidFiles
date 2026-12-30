// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.dialogs

import com.dfdx047.liquidfiles.data.FileNames
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dfdx047.liquidfiles.R
import com.dfdx047.liquidfiles.data.archive.ArchiveFormat
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.BackendRouter
import com.dfdx047.liquidfiles.data.backend.FileBackend
import com.dfdx047.liquidfiles.data.formatDate
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.tasks.ConflictInfo
import com.dfdx047.liquidfiles.data.tasks.ConflictResolution
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.i18n.xmlString
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import java.security.MessageDigest
import java.text.DecimalFormat
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CreateFolderDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    val defaultName = s("Nova Pasta", "New Folder", "Nueva carpeta")
    var name by remember { mutableStateOf(defaultName) }
    val problem = FileNames.validate(name)
    GlassDialog(
        onDismiss = onDismiss,
        title = s("Nova pasta", "New folder", "Nueva carpeta"),
        confirmText = s("Criar", "Create", "Crear"),
        confirmEnabled = problem == null,
        onConfirm = { if (problem == null) onCreate(name.trim()) },
    ) {
        GlassTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = s("Nome da pasta", "Folder name", "Nombre de la carpeta"),
            onImeDone = { if (problem == null) onCreate(name.trim()) },
        )
        if (problem != null && problem != FileNames.Problem.EMPTY) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = FileNames.message(problem),
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFFF8A96),
            )
        }
    }
}

/** Chips rápidos de extensão do diálogo "Novo Arquivo". */
private val FILE_EXT_CHIPS = listOf(".txt", ".md", ".xml", ".json", ".sh", ".ini")

/**
 * Diálogo "Novo Arquivo": nome + chips rápidos de extensão (.txt, .md, .xml,
 * .json, .sh, .ini) ou extensão livre, com opção de abrir no editor embutido
 * logo após a criação.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateFileDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, openInEditor: Boolean) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var ext by remember { mutableStateOf("") }
    var openInEditor by remember { mutableStateOf(true) }

    val finalName = when {
        name.isBlank() -> ""
        ext.isBlank() -> name.trim()
        else -> "${name.trim()}.${ext.trim().trimStart('.')}"
    }
    val problem = FileNames.validate(finalName)
    val valid = problem == null

    GlassDialog(
        onDismiss = onDismiss,
        title = s("Novo arquivo", "New file", "Nuevo archivo"),
        confirmText = s("Criar", "Create", "Crear"),
        confirmEnabled = valid,
        onConfirm = { if (valid) onCreate(finalName, openInEditor) },
    ) {
        DialogScrollContent {
            GlassTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = s("Nome do arquivo", "File name", "Nombre del archivo"),
                onImeDone = { if (valid) onCreate(finalName, openInEditor) },
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = s("Extensões rápidas", "Quick extensions", "Extensiones rápidas"),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FILE_EXT_CHIPS.forEach { chip ->
                    GlassChip(
                        text = chip,
                        onClick = { ext = chip.trimStart('.') },
                        selected = ext.equals(chip.trimStart('.'), ignoreCase = true),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            GlassTextField(
                value = ext,
                onValueChange = { ext = it },
                placeholder = s(
                    "Extensão livre (ex.: yaml)",
                    "Custom extension (e.g. yaml)",
                    "Extensión libre (ej.: yaml)",
                ),
            )
            if (finalName.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = problem?.let { FileNames.message(it) }
                        ?: s("Será criado: $finalName", "Will create: $finalName", "Se creará: $finalName"),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (valid) MaterialTheme.colorScheme.primary else Color(0xFFFF8A96),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassCheck(
                    checked = openInEditor,
                    onClick = { openInEditor = !openInEditor },
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = s(
                        "Abrir no editor após criar",
                        "Open in editor after creation",
                        "Abrir en el editor al crear",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
            }
        }
    }
}

/** Ações do menu de contexto de um arquivo/pasta. */
enum class FileAction {
    OPEN, OPEN_WITH, COPY, MOVE, OPEN_AS_TEXT, COMPRESS,
    /** Etapa 4: extrai um arquivo compactado (visível só para formatos reconhecidos). */
    EXTRACT,
    RENAME, DETAILS, DELETE, INSTALL,
    /** Etapa 5: empacota `.apk` e/ou `.obb` em um arquivo `.xapk`. */
    PACK_AS_XAPK,
    /** Etapa 2: cópia direta para o currentPath da outra aba (um toque). */
    COPY_TO_OTHER_TAB,
    /** Etapa 2: movimento direto para o currentPath da outra aba (um toque). */
    MOVE_TO_OTHER_TAB,
    /** Envia o item diretamente para uma conta em nuvem conectada. */
    SEND_TO_CLOUD,
    /** Fixar pasta nos atalhos e armazenamentos. */
    PIN_SHORTCUT,
    /** Clonar APK com novo package name + assinatura. */
    CLONE_APK,
    /** Assinar APK (chave embutida v1/v2/v3 ou keystore própria). */
    SIGN_APK,
    /** Injetar DocumentsProvider no APK para acesso SAF a /data/data e Android/data. */
    INJECT_DOC_PROVIDER,
}

/**
 * Menu de contexto (gaveta) de um único arquivo ou pasta: Abrir, Abrir como
 * texto (editor embutido), Compactar, Extrair (somente para arquivos
 * compactados reconhecidos), Copiar/Mover para a outra aba (quando houver
 * 2+ abas abertas), Renomear, Detalhes, Excluir e Instalar (quando o item
 * for um pacote .apk/.xapk/.apks/.apkm).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionsSheet(
    entry: BackendEntry,
    isPackage: Boolean,
    hasOtherTab: Boolean = false,
    hasCloudAccounts: Boolean = false,
    onAction: (FileAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isApkOrObb = !entry.isDirectory &&
        (entry.name.endsWith(".apk", ignoreCase = true) ||
            entry.name.endsWith(".obb", ignoreCase = true))
    val isArchive = !entry.isDirectory &&
        (ArchiveFormat.fromFileName(entry.name) != null || isPackage)
    val isApk = !entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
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
                .padding(bottom = 22.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Cabeçalho compacto com ícone + nome + meta
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val badgeColor = when {
                    entry.isDirectory -> Color(0xFFFBBF24)
                    isPackage -> Color(0xFF4ADE80)
                    isArchive -> Color(0xFF38BDF8)
                    else -> MaterialTheme.colorScheme.primary
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(badgeColor.copy(alpha = 0.14f), CircleShape)
                        .border(1.dp, badgeColor.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when {
                            entry.isDirectory -> Icons.Rounded.Folder
                            isPackage -> Icons.Rounded.Android
                            isArchive -> Icons.Rounded.FolderZip
                            else -> Icons.Rounded.InsertDriveFile
                        },
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildList {
                        add(if (entry.isDirectory) s("Pasta", "Folder", "Carpeta") else s("Arquivo", "File", "Archivo"))
                        if (!entry.isDirectory && entry.size >= 0L) add(formatSize(entry.size))
                    }.joinToString(" · ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                    )
                }
            }

            // Barra horizontal de 5 ações rápidas no topo
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                QuickActionTile(
                    icon = Icons.Rounded.OpenInNew,
                    label = s("Abrir", "Open", "Abrir"),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                    onClick = { onAction(FileAction.OPEN); onDismiss() },
                )
                QuickActionTile(
                    icon = Icons.Rounded.ContentCopy,
                    label = s("Copiar", "Copy", "Copiar"),
                    tint = TextPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = { onAction(FileAction.COPY); onDismiss() },
                )
                QuickActionTile(
                    icon = Icons.Rounded.DriveFileMove,
                    label = s("Mover", "Move", "Mover"),
                    tint = TextPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = { onAction(FileAction.MOVE); onDismiss() },
                )
                QuickActionTile(
                    icon = Icons.Rounded.DriveFileRenameOutline,
                    label = s("Renomear", "Rename", "Renombrar"),
                    tint = TextPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = { onAction(FileAction.RENAME); onDismiss() },
                )
                QuickActionTile(
                    icon = Icons.Rounded.Delete,
                    label = s("Excluir", "Delete", "Eliminar"),
                    tint = Color(0xFFFF8A96),
                    modifier = Modifier.weight(1f),
                    onClick = { onAction(FileAction.DELETE); onDismiss() },
                )
            }

            // Grupo 1: Arquivo / Compactação & Organização
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = s("ARQUIVO & AÇÕES", "FILE & ACTIONS", "ARCHIVO Y ACCIONES"),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(RoundedCornerShape(18.dp)),
                ) {
                    val fileRows = buildList {
                        if (!entry.isDirectory) {
                            add(
                                Triple(
                                    Icons.Rounded.OpenInNew,
                                    xmlString(R.string.open_with_action),
                                ) { onAction(FileAction.OPEN_WITH); onDismiss() },
                            )
                            add(
                                Triple(
                                    Icons.Rounded.Description,
                                    s("Abrir como texto", "Open as text", "Abrir como texto"),
                                ) { onAction(FileAction.OPEN_AS_TEXT); onDismiss() },
                            )
                        }
                        add(
                            Triple(
                                Icons.Rounded.FolderZip,
                                s("Compactar", "Compress", "Comprimir"),
                            ) { onAction(FileAction.COMPRESS); onDismiss() },
                        )
                        if (isArchive) {
                            add(
                                Triple(
                                    Icons.Rounded.Unarchive,
                                    s("Extrair", "Extract", "Extraer"),
                                ) { onAction(FileAction.EXTRACT); onDismiss() },
                            )
                        }
                        if (entry.isDirectory) {
                            add(
                                Triple(
                                    Icons.Rounded.PushPin,
                                    s("Fixar nos atalhos", "Pin to shortcuts", "Fijar en atajos"),
                                ) { onAction(FileAction.PIN_SHORTCUT); onDismiss() },
                            )
                        }
                        if (hasOtherTab) {
                            add(
                                Triple(
                                    Icons.Rounded.ContentCopy,
                                    s("Copiar para a outra aba", "Copy to other tab", "Copiar a otra pestaña"),
                                ) { onAction(FileAction.COPY_TO_OTHER_TAB); onDismiss() },
                            )
                            add(
                                Triple(
                                    Icons.Rounded.DriveFileMove,
                                    s("Mover para a outra aba", "Move to other tab", "Mover a otra pestaña"),
                                ) { onAction(FileAction.MOVE_TO_OTHER_TAB); onDismiss() },
                            )
                        }
                        if (hasCloudAccounts) {
                            add(
                                Triple(
                                    Icons.Rounded.CloudUpload,
                                    s("Enviar para a Nuvem", "Send to Cloud", "Enviar a la Nube"),
                                ) { onAction(FileAction.SEND_TO_CLOUD); onDismiss() },
                            )
                        }
                        add(
                            Triple(
                                Icons.Rounded.Info,
                                s("Detalhes", "Details", "Detalles"),
                            ) { onAction(FileAction.DETAILS); onDismiss() },
                        )
                    }
                    fileRows.forEachIndexed { idx, (icon, label, click) ->
                        CompactSheetRow(icon = icon, label = label, onClick = click)
                        if (idx < fileRows.lastIndex) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        }
                    }
                }
            }

            // Grupo 2: Ferramentas APK (apenas para pacotes / .apk / .obb)
            if (isPackage || isApkOrObb) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = s("FERRAMENTAS APK", "APK TOOLS", "HERRAMIENTAS APK"),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(RoundedCornerShape(18.dp)),
                    ) {
                        val apkRows = buildList {
                            if (isPackage) {
                                add(
                                    Triple(
                                        Icons.Rounded.Android,
                                        s("Instalar", "Install", "Instalar"),
                                    ) { onAction(FileAction.INSTALL); onDismiss() },
                                )
                            }
                            if (isApkOrObb) {
                                add(
                                    Triple(
                                        Icons.Rounded.Archive,
                                        s("Empacotar como XAPK", "Pack as XAPK", "Empaquetar como XAPK"),
                                    ) { onAction(FileAction.PACK_AS_XAPK); onDismiss() },
                                )
                            }
                            if (isApk) {
                                add(
                                    Triple(
                                        Icons.Rounded.Build,
                                        s("Clonar APK", "Clone APK", "Clonar APK"),
                                    ) { onAction(FileAction.CLONE_APK); onDismiss() },
                                )
                                add(
                                    Triple(
                                        Icons.Rounded.Verified,
                                        s("Assinar APK", "Sign APK", "Firmar APK"),
                                    ) { onAction(FileAction.SIGN_APK); onDismiss() },
                                )
                                add(
                                    Triple(
                                        Icons.Rounded.Extension,
                                        s("Injetar DocumentsProvider", "Inject DocumentsProvider", "Inyectar DocumentsProvider"),
                                    ) { onAction(FileAction.INJECT_DOC_PROVIDER); onDismiss() },
                                )
                            }
                        }
                        apkRows.forEachIndexed { idx, (icon, label, click) ->
                            CompactSheetRow(
                                icon = icon,
                                label = label,
                                tint = Color(0xFF4ADE80),
                                onClick = click,
                            )
                            if (idx < apkRows.lastIndex) {
                                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .liquidGlass(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompactSheetRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        Text(
            text = label,
            color = TextPrimary,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = TextSecondary.copy(alpha = 0.45f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
fun RenameDialog(
    entry: BackendEntry,
    onDismiss: () -> Unit,
    onRename: (BackendEntry, String) -> Unit,
) {
    var name by remember { mutableStateOf(entry.name) }
    GlassDialog(
        onDismiss = onDismiss,
        title = s("Renomear", "Rename", "Renombrar"),
        confirmText = s("Renomear", "Rename", "Renombrar"),
        confirmEnabled = name.isNotBlank() && name != entry.name,
        onConfirm = { onRename(entry, name.trim()) },
    ) {
        GlassTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = s("Novo nome", "New name", "Nuevo nombre"),
            onImeDone = { if (name.isNotBlank()) onRename(entry, name.trim()) },
        )
    }
}

/**
 * Diálogo de exclusão (Etapa 2 — Lixeira Inteligente): a ação principal move
 * os itens para a Lixeira (.LiquidTrash, restauráveis por
 * [SettingsRepository]'s `trashRetentionDays`); o botão secundário destrutivo
 * exclui permanentemente (com fallback automático quando a Lixeira falha).
 */
@Composable
fun DeleteDialog(
    entries: List<BackendEntry>,
    onDismiss: () -> Unit,
    onDelete: (List<BackendEntry>, Boolean) -> Unit,
) {
    val retentionDays = SettingsRepository.settings.collectAsState().value.trashRetentionDays
    val single = entries.size == 1
    var deletePermanently by remember { mutableStateOf(false) }
    val narrowScreen = LocalConfiguration.current.screenWidthDp < 380

    GlassDialog(
        onDismiss = onDismiss,
        title = if (single) {
            s("Excluir item?", "Delete item?", "¿Eliminar elemento?")
        } else {
            s(
                "Excluir ${entries.size} itens?",
                "Delete ${entries.size} items?",
                "¿Eliminar ${entries.size} elementos?",
            )
        },
        confirmText = if (deletePermanently) {
            s("Excluir", "Delete", "Eliminar")
        } else if (narrowScreen) {
            s("Lixeira", "Trash", "Papelera")
        } else {
            s("Mover para a Lixeira", "Move to Trash", "Mover a la Papelera")
        },
        danger = deletePermanently,
        onConfirm = { onDelete(entries, !deletePermanently) },
    ) {
        DialogScrollContent {
            Text(
                text = when {
                    deletePermanently && single -> s(
                        "\"${entries.first().name}\" será apagado permanentemente e não poderá ser recuperado.",
                        "\"${entries.first().name}\" will be deleted permanently and cannot be undone.",
                        "\"${entries.first().name}\" se eliminará permanentemente y no podrá recuperarse.",
                    )
                    deletePermanently && !single -> s(
                        "Os ${entries.size} itens selecionados serão apagados permanentemente:",
                        "The ${entries.size} selected items will be deleted permanently:",
                        "Los ${entries.size} elementos seleccionados se eliminarán permanentemente:",
                    )
                    single -> s(
                        "\"${entries.first().name}\" será movido para a Lixeira e poderá ser restaurado por até $retentionDays dias.",
                        "\"${entries.first().name}\" will be moved to Trash and can be restored for up to $retentionDays days.",
                        "\"${entries.first().name}\" se moverá a la Papelera y podrá restaurarse durante $retentionDays días.",
                    )
                    else -> s(
                        "Os itens selecionados serão movidos para a Lixeira e poderão ser restaurados por até $retentionDays dias:",
                        "The selected items will be moved to Trash and can be restored for up to $retentionDays days:",
                        "Los elementos seleccionados se moverán a la Papelera y podrán restaurarse durante $retentionDays días:",
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )

            if (!single) {
                Spacer(Modifier.height(8.dp))
                entries.take(8).forEach { entry ->
                    Text(
                        text = "• ${entry.name}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                }
                if (entries.size > 8) {
                    Text(
                        text = s(
                            "… e mais ${entries.size - 8}",
                            "… and ${entries.size - 8} more",
                            "… y ${entries.size - 8} más",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { deletePermanently = !deletePermanently }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassCheck(
                    checked = deletePermanently,
                    onClick = { deletePermanently = !deletePermanently },
                    checkedColor = Color(0xFFE53935),
                    checkIconTint = Color.White,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = s("Excluir permanentemente", "Delete permanently", "Eliminar permanentemente"),
                        color = if (deletePermanently) Color(0xFFFF8A96) else TextPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = s("Ignora a Lixeira (.LiquidTrash)", "Bypasses Trash (.LiquidTrash)", "Omite la Papelera (.LiquidTrash)"),
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------- Etapa 3B: conflitos

/**
 * Diálogo de conflito de destino (Etapa 3B — fila de tarefas): comparação
 * Origem × Destino (nome, tamanho formatado e data de modificação) e as
 * decisões **Substituir** (confirmar), **Manter (Pular)**, **Manter ambos** e
 * **Mesclar** (visível apenas quando o item é pasta), com a opção "Aplicar a
 * todos os próximos conflitos desta tarefa". Fechar sem decidir cancela a
 * tarefa ([onCancelTask]).
 */
@Composable
fun ConflictDialog(
    conflict: ConflictInfo,
    onResolve: (ConflictResolution, Boolean) -> Unit,
    onCancelTask: () -> Unit,
) {
    var applyToAll by remember { mutableStateOf(false) }
    GlassDialog(
        onDismiss = onCancelTask,
        title = s("Conflito no destino", "Destination conflict", "Conflicto en el destino"),
        confirmText = s("Substituir", "Replace", "Reemplazar"),
        onConfirm = { onResolve(ConflictResolution.REPLACE, applyToAll) },
        dismissText = s("Cancelar tarefa", "Cancel task", "Cancelar tarea"),
    ) {
        DialogScrollContent {
            Text(
                text = s(
                    "\"${conflict.sourceName}\" já existe no destino. O que deseja fazer?",
                    "\"${conflict.sourceName}\" already exists at destination. What would you like to do?",
                    "\"${conflict.sourceName}\" ya existe en el destino. ¿Qué deseas hacer?",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(12.dp))

            // ---- comparação Origem × Destino
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConflictSide(
                    label = s("Origem", "Source", "Origen"),
                    name = conflict.sourceName,
                    size = conflict.sourceSize,
                    modified = conflict.sourceModified,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
                ConflictSide(
                    label = s("Destino", "Destination", "Destino"),
                    name = conflict.destPath.substringAfterLast('/').ifBlank { conflict.destPath },
                    size = conflict.destSize,
                    modified = conflict.destModified,
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(14.dp))

            // ---- aplicar a todos os conflitos da mesma tarefa
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassCheck(
                    checked = applyToAll,
                    onClick = { applyToAll = !applyToAll },
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = s(
                        "Aplicar a todos os próximos conflitos desta tarefa",
                        "Apply to all remaining conflicts in this task",
                        "Aplicar a todos los próximos conflictos de esta tarea",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    modifier = Modifier.clickable { applyToAll = !applyToAll },
                )
            }

            Spacer(Modifier.height(14.dp))

            // ---- decisões alternativas
            if (conflict.isDirectory) {
                GlassButton(
                    text = s("Mesclar as pastas", "Merge folders", "Combinar carpetas"),
                    onClick = { onResolve(ConflictResolution.MERGE, applyToAll) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = s("Manter (Pular)", "Keep (Skip)", "Mantener (Omitir)"),
                    onClick = { onResolve(ConflictResolution.SKIP, applyToAll) },
                    modifier = Modifier.weight(1f),
                )
                GlassButton(
                    text = s("Manter ambos", "Keep both", "Mantener ambos"),
                    onClick = { onResolve(ConflictResolution.KEEP_BOTH, applyToAll) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Metade da comparação Origem × Destino do [ConflictDialog]. */
@Composable
private fun ConflictSide(
    label: String,
    name: String,
    size: Long,
    modified: Long,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.10f))
            .border(1.dp, tint.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
            .padding(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (size >= 0) formatSize(size) else s("tamanho desconhecido", "unknown size", "tamaño desconocido"),
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
        )
        Text(
            text = if (modified > 0) formatDate(modified) else s("data desconhecida", "unknown date", "fecha desconocida"),
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
        )
    }
}

// ---------------------------------------------------------------------- detalhes v2

@Composable
fun DetailsDialog(
    entry: BackendEntry,
    supportsMetadata: Boolean,
    backendMode: BackendMode? = null,
    safRootId: String? = null,
    onDismiss: () -> Unit,
    onChmod: (String) -> Unit,
    onChown: (String, String) -> Unit,
) {
    val df = remember { DecimalFormat("#,##0") }
    var octal by remember {
        mutableStateOf(entry.modeOctal?.padStart(3, '0')?.takeLast(3) ?: "644")
    }
    var owner by remember { mutableStateOf(entry.owner ?: "") }
    var group by remember { mutableStateOf(entry.group ?: "") }

    val context = LocalContext.current
    val router = remember { BackendRouter(context.applicationContext) }
    val scope = rememberCoroutineScope()

    // ---- Etapa 3B: pasta → tamanho total + contagem recursiva (Dispatchers.IO)
    var folderStats by remember { mutableStateOf<FolderStats?>(null) }
    var folderLoading by remember { mutableStateOf(false) }
    LaunchedEffect(entry.path, backendMode, safRootId) {
        folderStats = null
        folderLoading = false
        if (entry.isDirectory) {
            folderLoading = true
            folderStats = withContext(Dispatchers.IO) {
                val backend = runCatching {
                    router.backendFor(backendMode ?: router.routeFor(entry.path), safRootId)
                }.getOrNull()
                try {
                    backend?.let { computeFolderStats(it, entry.path) }
                } finally {
                    backend?.close()
                }
            }
            folderLoading = false
        }
    }

    // ---- Etapa 3B: arquivo → SHA-256 em blocos de 64 KB com progresso
    var shaRunning by remember { mutableStateOf(false) }
    var shaHash by remember { mutableStateOf<String?>(null) }
    var shaError by remember { mutableStateOf<String?>(null) }
    val shaProgressFlow = remember { MutableStateFlow<Float?>(null) }
    val shaProgress by shaProgressFlow.collectAsState()
    var hashCopied by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current

    LaunchedEffect(hashCopied) {
        if (hashCopied) {
            delay(1600)
            hashCopied = false
        }
    }

    fun startShaCompute() {
        if (shaRunning) return
        shaRunning = true
        shaHash = null
        shaError = null
        shaProgressFlow.value = 0f
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val backend = runCatching {
                        router.backendFor(backendMode ?: router.routeFor(entry.path), safRootId)
                    }.getOrNull() ?: error(
                        tr(
                            "Backend indisponível para ${entry.path}",
                            "Backend unavailable for ${entry.path}",
                            "Backend no disponible para ${entry.path}",
                        ),
                    )
                    try {
                        val digest = MessageDigest.getInstance("SHA-256")
                        val input = backend.openInputStream(entry.path)
                            ?: error(
                                tr(
                                    "Falha ao abrir ${entry.path}",
                                    "Failed to open ${entry.path}",
                                    "Error al abrir ${entry.path}",
                                ),
                            )
                        input.use { stream ->
                            val buffer = ByteArray(64 * 1024)
                            var processed = 0L
                            var lastPublish = 0L
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = stream.read(buffer)
                                if (read < 0) break
                                digest.update(buffer, 0, read)
                                processed += read
                                val now = System.currentTimeMillis()
                                if (now - lastPublish >= 150) {
                                    shaProgressFlow.value = if (entry.size > 0) {
                                        (processed.toFloat() / entry.size).coerceIn(0f, 1f)
                                    } else {
                                        null
                                    }
                                    lastPublish = now
                                }
                            }
                        }
                        digest.digest().joinToString("") { "%02x".format(it) }
                    } finally {
                        backend.close()
                    }
                }
            }
            result.onSuccess { hash -> shaHash = hash }
                .onFailure { err ->
                    shaError = err.message ?: tr(
                        "Falha ao calcular o SHA-256",
                        "Failed to compute SHA-256",
                        "Error al calcular SHA-256",
                    )
                }
            shaRunning = false
            shaProgressFlow.value = null
        }
    }

    GlassDialog(
        onDismiss = onDismiss,
        title = s("Detalhes", "Details", "Detalles"),
        confirmText = s("Fechar", "Close", "Cerrar"),
        onConfirm = onDismiss,
        dismissText = "",
    ) {
        DialogScrollContent {
            Text(
                text = entry.name,
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Spacer(Modifier.height(10.dp))
            DetailRow(label = s("Caminho completo", "Full path", "Ruta completa"), value = entry.path)
            DetailRow(
                label = s("Tipo", "Type", "Tipo"),
                value = when {
                    entry.isDirectory -> s("Pasta", "Folder", "Carpeta")
                    entry.isSymlink -> s("Atalho (symlink)", "Symbolic link (symlink)", "Enlace simbólico (symlink)")
                    else -> s("Arquivo", "File", "Archivo")
                },
            )
            if (!entry.isDirectory) {
                DetailRow(
                    label = s("Tamanho exato", "Exact size", "Tamaño exacto"),
                    value = if (entry.size >= 0) {
                        "${df.format(entry.size)} bytes (${formatSize(entry.size)})"
                    } else "—",
                )
            }
            if (entry.lastModified > 0) {
                DetailRow(
                    label = s("Última modificação", "Last modified", "Última modificación"),
                    value = formatDate(entry.lastModified),
                )
            }
            entry.symlinkTarget?.let { target ->
                DetailRow(
                    label = s("Symlink aponta para", "Symlink target", "Destino del enlace"),
                    value = target,
                )
            }

            // ---- Etapa 3B: pasta → tamanho total + contagem (recursivo, IO)
            if (entry.isDirectory) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = s("Conteúdo da pasta", "Folder contents", "Contenido de la carpeta"),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                when {
                    folderLoading -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = s(
                                "Calculando tamanho e contagem…",
                                "Calculating size and count…",
                                "Calculando tamaño y conteo…",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                        )
                    }

                    folderStats != null -> {
                        val stats = folderStats!!
                        DetailRow(
                            label = s("Tamanho total", "Total size", "Tamaño total"),
                            value = "${df.format(stats.totalBytes)} bytes " +
                                "(${formatSize(stats.totalBytes)})",
                        )
                        DetailRow(label = s("Arquivos", "Files", "Archivos"), value = "${stats.fileCount}")
                        DetailRow(label = s("Subpastas", "Subfolders", "Subcarpetas"), value = "${stats.folderCount}")
                    }

                    else -> DetailRow(
                        label = s("Tamanho total", "Total size", "Tamaño total"),
                        value = s("— (pasta não acessível)", "— (folder not accessible)", "— (carpeta no accesible)"),
                    )
                }
            }

            // ---- Etapa 3B: arquivo → SHA-256 (blocos de 64 KB, IO)
            if (!entry.isDirectory) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "SHA-256",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = s(
                        "Verificação de integridade do arquivo.",
                        "File integrity verification.",
                        "Verificación de integridad del archivo.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton(
                        text = if (shaRunning) {
                            s("Calculando…", "Calculating…", "Calculando…")
                        } else {
                            s("Calcular SHA-256", "Compute SHA-256", "Calcular SHA-256")
                        },
                        onClick = { startShaCompute() },
                        enabled = !shaRunning,
                        icon = Icons.Rounded.Fingerprint,
                        modifier = Modifier.weight(1f),
                    )
                    GlassButton(
                        text = if (hashCopied) {
                            s("Copiado!", "Copied!", "¡Copiado!")
                        } else {
                            s("Copiar hash", "Copy hash", "Copiar hash")
                        },
                        onClick = {
                            shaHash?.let { clipboardManager.setText(AnnotatedString(it)) }
                            hashCopied = true
                        },
                        enabled = shaHash != null,
                        icon = if (hashCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (shaRunning && shaProgress != null) {
                    Spacer(Modifier.height(8.dp))
                    GlassProgressBar(shaProgress!!)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${(shaProgress!! * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
                shaHash?.let { hash ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = hash,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                shaError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFF8A96),
                    )
                }
            }

            if (supportsMetadata) {
                Spacer(Modifier.height(10.dp))
                DetailRow(
                    label = s("Dono / Grupo atual", "Current Owner / Group", "Dueño / Grupo actual"),
                    value = "${entry.owner ?: "?"} : ${entry.group ?: "?"}",
                )

                Spacer(Modifier.height(12.dp))
                Text(
                    text = s("Permissões (chmod)", "Permissions (chmod)", "Permisos (chmod)"),
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                )
                if (entry.modeString != null) {
                    Text(
                        text = entry.modeString!!,
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                ChmodGrid(
                    octal = octal,
                    onOctalChange = { octal = it },
                )
                Spacer(Modifier.height(10.dp))
                GlassTextField(
                    value = octal,
                    onValueChange = { raw ->
                        val digits = raw.filter { it in '0'..'7' }.takeLast(4)
                        octal = digits
                    },
                    placeholder = s("Octal (ex: 755)", "Octal (e.g. 755)", "Octal (ej: 755)"),
                    keyboardType = KeyboardType.Number,
                )
                Spacer(Modifier.height(10.dp))
                GlassButton(
                    text = s("Aplicar permissões", "Apply permissions", "Aplicar permisos"),
                    onClick = { onChmod(octal) },
                    enabled = octal.length in 3..4,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(16.dp))
                Text(
                    text = s("Dono / Grupo (chown)", "Owner / Group (chown)", "Dueño / Grupo (chown)"),
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassTextField(
                        value = owner,
                        onValueChange = { owner = it },
                        placeholder = s("dono (ex: root)", "owner (e.g. root)", "dueño (ej: root)"),
                        modifier = Modifier.weight(1f),
                    )
                    GlassTextField(
                        value = group,
                        onValueChange = { group = it },
                        placeholder = s("grupo (ex: system)", "group (e.g. system)", "grupo (ej: system)"),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                GlassButton(
                    text = s("Aplicar dono/grupo", "Apply owner/group", "Aplicar dueño/grupo"),
                    onClick = { onChown(owner.trim(), group.trim()) },
                    enabled = owner.isNotBlank() || group.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                DetailRow(
                    label = s("Permissões", "Permissions", "Permisos"),
                    value = entry.modeString ?: s(
                        "— (disponível em modo Root/Shizuku)",
                        "— (available in Root/Shizuku mode)",
                        "— (disponible en modo Root/Shizuku)",
                    ),
                )
            }
        }
    }
}

/** Grade 3×3: Dono/Grupo/Outros × Leitura/Escrita/Execução. */
@Composable
private fun ChmodGrid(octal: String, onOctalChange: (String) -> Unit) {
    val clean = octal.filter { it in '0'..'7' }
    val prefix = if (clean.length == 4) clean.take(1) else ""
    val normalized = clean.padStart(3, '0').takeLast(3)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.padding(start = 74.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("R", "W", "X").forEach { label ->
                Text(
                    text = label,
                    color = TextSecondary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    modifier = Modifier.width(30.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        listOf(
            s("Dono", "Owner", "Dueño"),
            s("Grupo", "Group", "Grupo"),
            s("Outros", "Others", "Otros"),
        ).forEachIndexed { rowIndex, rowLabel ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = rowLabel,
                    color = TextSecondary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    modifier = Modifier.width(66.dp),
                )
                listOf(4, 2, 1).forEach { bit ->
                    val pos = rowIndex
                    val digit = normalized.getOrNull(pos)?.digitToIntOrNull() ?: 0
                    val checked = digit and bit != 0
                    GlassCheck(
                        checked = checked,
                        onClick = {
                            val chars = normalized.toCharArray()
                            val current = chars[pos].digitToIntOrNull() ?: 0
                            chars[pos] = (if (checked) current and bit.inv() else current or bit).toString()[0]
                            onOctalChange(prefix + String(chars))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassCheck(
    checked: Boolean,
    onClick: () -> Unit,
    checkedColor: Color = MaterialTheme.colorScheme.primary,
    checkIconTint: Color = MaterialTheme.colorScheme.onPrimary,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(
                if (checked) checkedColor.copy(alpha = 0.90f)
                else Color.White.copy(alpha = 0.07f)
            )
            .border(
                1.dp,
                if (checked) checkedColor else Color.White.copy(alpha = 0.18f),
                RoundedCornerShape(9.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = checkIconTint,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/** Campo de texto translúcido em pill de vidro. */
@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onImeDone: () -> Unit = {},
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                color = TextSecondary.copy(alpha = 0.6f),
                style = TextStyle(fontSize = 15.sp),
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Done,
                keyboardType = keyboardType,
            ),
            keyboardActions = KeyboardActions(onDone = { onImeDone() }),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        )
    }
}

/** Barra de progresso de vidro (usada no card de armazenamento). */
@Composable
fun GlassProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(50)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                .height(10.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                            Color(0xFF6366F1).copy(alpha = 0.9f),
                        )
                    ),
                    RoundedCornerShape(50),
                )
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50)),
        )
    }
}

// ---------------------------------------------------------------------- Etapa 3B: estatísticas de pasta

/** Resultado da varredura recursiva de uma pasta (tamanho + contagens). */
private class FolderStats(
    val totalBytes: Long,
    val fileCount: Int,
    val folderCount: Int,
)

/**
 * Percorre a pasta [root] somando o tamanho dos arquivos e contando
 * subpastas. Itens inacessíveis são ignorados (melhor esforço). Chamador deve
 * executar em [kotlinx.coroutines.Dispatchers.IO].
 */
private suspend fun computeFolderStats(backend: FileBackend, root: String): FolderStats {
    var bytes = 0L
    var files = 0
    var folders = 0
    val visited = mutableSetOf<String>()
    suspend fun walk(path: String) {
        coroutineContext.ensureActive()
        if (!visited.add(path)) return
        val children = runCatching { backend.list(path) }.getOrDefault(emptyList())
        for (child in children) {
            coroutineContext.ensureActive()
            if (child.isDirectory && !child.isSymlink) {
                folders++
                walk(child.path)
            } else {
                files++
                bytes += child.size.coerceAtLeast(0L)
            }
        }
    }
    walk(root)
    return FolderStats(bytes, files, folders)
}