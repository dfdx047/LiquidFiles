package com.dfdx047.liquidfiles.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.formatDate
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import java.text.DecimalFormat

@Composable
fun CreateFolderDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("Nova Pasta") }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Nova pasta",
        confirmText = "Criar",
        confirmEnabled = name.isNotBlank(),
        onConfirm = { onCreate(name.trim()) },
    ) {
        GlassTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = "Nome da pasta",
            onImeDone = { if (name.isNotBlank()) onCreate(name.trim()) },
        )
    }
}

/** Chips rápidos de extensão do diálogo "Novo Arquivo". */
private val FILE_EXT_CHIPS = listOf(".txt", ".md", ".xml", ".json", ".sh", ".ini")

/**
 * Diálogo "Novo Arquivo": nome + chips rápidos de extensão (.txt, .md, .xml,
 * .json, .sh, .ini) ou extensão livre, com opção de abrir no editor embutido
 * logo após a criação.
 */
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
    val valid = finalName.isNotBlank() && !finalName.contains('/')

    GlassDialog(
        onDismiss = onDismiss,
        title = "Novo arquivo",
        confirmText = "Criar",
        confirmEnabled = valid,
        onConfirm = { if (valid) onCreate(finalName, openInEditor) },
    ) {
        DialogScrollContent {
            GlassTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "Nome do arquivo",
                onImeDone = { if (valid) onCreate(finalName, openInEditor) },
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Extensões rápidas",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                placeholder = "Extensão livre (ex.: yaml)",
            )
            if (finalName.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Será criado: $finalName",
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
                    text = "Abrir no editor após criar",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
            }
        }
    }
}

/** Ações do menu de contexto de um arquivo/pasta. */
enum class FileAction {
    OPEN, OPEN_AS_TEXT, COMPRESS, RENAME, DETAILS, DELETE, INSTALL,
    /** Etapa 2: cópia direta para o currentPath da outra aba (um toque). */
    COPY_TO_OTHER_TAB,
    /** Etapa 2: movimento direto para o currentPath da outra aba (um toque). */
    MOVE_TO_OTHER_TAB,
}

/**
 * Menu de contexto (gaveta) de um único arquivo ou pasta: Abrir, Abrir como
 * texto (editor embutido), Compactar, Copiar/Mover para a outra aba (quando
 * houver 2+ abas abertas), Renomear, Detalhes, Excluir e Instalar (quando o
 * item for um pacote .apk/.xapk/.apks/.apkm).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionsSheet(
    entry: BackendEntry,
    isPackage: Boolean,
    hasOtherTab: Boolean = false,
    onAction: (FileAction) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF20B1020),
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
                .padding(horizontal = 18.dp)
                .padding(bottom = 30.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                maxLines = 2,
            )
            Text(
                text = if (entry.isDirectory) "Pasta" else "Arquivo",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(16.dp))

            if (!entry.isDirectory) {
                ActionRow(Icons.Rounded.OpenInNew, "Abrir", "Abre com o app padrão do sistema") {
                    onAction(FileAction.OPEN)
                    onDismiss()
                }
                ActionRow(Icons.Rounded.Description, "Abrir como texto", "Editor embutido do LiquidFiles (ler/editar)") {
                    onAction(FileAction.OPEN_AS_TEXT)
                    onDismiss()
                }
            }
            ActionRow(Icons.Rounded.FolderZip, "Compactar", "Criar ZIP/7Z/TAR/TAR.GZ/TAR.BZ2/TAR.XZ na pasta atual") {
                onAction(FileAction.COMPRESS)
                onDismiss()
            }
            if (hasOtherTab) {
                ActionRow(Icons.Rounded.ContentCopy, "Copiar para a outra aba", "Copia direto para a pasta atual da outra aba") {
                    onAction(FileAction.COPY_TO_OTHER_TAB)
                    onDismiss()
                }
                ActionRow(Icons.Rounded.DriveFileMove, "Mover para a outra aba", "Move direto para a pasta atual da outra aba") {
                    onAction(FileAction.MOVE_TO_OTHER_TAB)
                    onDismiss()
                }
            }
            ActionRow(Icons.Rounded.DriveFileRenameOutline, "Renomear", "Mudar o nome do item") {
                onAction(FileAction.RENAME)
                onDismiss()
            }
            ActionRow(Icons.Rounded.Info, "Detalhes", "Tamanho, datas, permissões e dono/grupo") {
                onAction(FileAction.DETAILS)
                onDismiss()
            }
            if (isPackage) {
                ActionRow(Icons.Rounded.Android, "Instalar", "Instala via PackageInstaller (ou Root/Shizuku)") {
                    onAction(FileAction.INSTALL)
                    onDismiss()
                }
            }
            ActionRow(Icons.Rounded.Delete, "Excluir", "Move para a Lixeira (.LiquidTrash) ou exclui permanentemente") {
                onAction(FileAction.DELETE)
                onDismiss()
            }
        }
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
        title = "Renomear",
        confirmText = "Renomear",
        confirmEnabled = name.isNotBlank() && name != entry.name,
        onConfirm = { onRename(entry, name.trim()) },
    ) {
        GlassTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = "Novo nome",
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
    val retentionDays = SettingsRepository.settings.value.trashRetentionDays
    val single = entries.size == 1
    GlassDialog(
        onDismiss = onDismiss,
        title = if (single) "Excluir item?" else "Excluir ${entries.size} itens?",
        confirmText = "Mover para a Lixeira",
        onConfirm = { onDelete(entries, true) },
    ) {
        DialogScrollContent {
            Text(
                text = if (single) {
                    "\"${entries.first().name}\" será movido para a Lixeira e poderá ser " +
                        "restaurado por até $retentionDays dias."
                } else {
                    "Os itens selecionados serão movidos para a Lixeira e poderão ser " +
                        "restaurados por até $retentionDays dias:"
                },
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(8.dp))
            entries.take(8).forEach { entry ->
                Text(
                    text = "• ${entry.name}",
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
            }
            if (entries.size > 8) {
                Text(
                    text = "… e mais ${entries.size - 8}",
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
            Spacer(Modifier.height(14.dp))
            GlassButton(
                text = "Excluir permanentemente",
                onClick = { onDelete(entries, false) },
                icon = Icons.Rounded.DeleteForever,
                contentColor = Color(0xFFFF8A96),
            )
        }
    }
}

// ---------------------------------------------------------------------- detalhes v2

@Composable
fun DetailsDialog(
    entry: BackendEntry,
    supportsMetadata: Boolean,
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

    GlassDialog(
        onDismiss = onDismiss,
        title = "Detalhes",
        confirmText = "Fechar",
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
            DetailRow(label = "Caminho completo", value = entry.path)
            DetailRow(
                label = "Tipo",
                value = when {
                    entry.isDirectory -> "Pasta"
                    entry.isSymlink -> "Atalho (symlink)"
                    else -> "Arquivo"
                },
            )
            if (!entry.isDirectory) {
                DetailRow(
                    label = "Tamanho exato",
                    value = if (entry.size >= 0) {
                        "${df.format(entry.size)} bytes (${formatSize(entry.size)})"
                    } else "—",
                )
            }
            if (entry.lastModified > 0) {
                DetailRow(label = "Última modificação", value = formatDate(entry.lastModified))
            }
            entry.symlinkTarget?.let { target ->
                DetailRow(label = "Symlink aponta para", value = target)
            }

            if (supportsMetadata) {
                Spacer(Modifier.height(10.dp))
                DetailRow(
                    label = "Dono / Grupo atual",
                    value = "${entry.owner ?: "?"} : ${entry.group ?: "?"}",
                )

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Permissões (chmod)",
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
                        val digits = raw.filter { it.isDigit() }.takeLast(4)
                        octal = digits
                    },
                    placeholder = "Octal (ex: 755)",
                    keyboardType = KeyboardType.Number,
                )
                Spacer(Modifier.height(10.dp))
                GlassButton(
                    text = "Aplicar permissões",
                    onClick = { onChmod(octal) },
                    enabled = octal.length in 3..4,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Dono / Grupo (chown)",
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassTextField(
                        value = owner,
                        onValueChange = { owner = it },
                        placeholder = "dono (ex: root)",
                        modifier = Modifier.weight(1f),
                    )
                    GlassTextField(
                        value = group,
                        onValueChange = { group = it },
                        placeholder = "grupo (ex: system)",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                GlassButton(
                    text = "Aplicar dono/grupo",
                    onClick = { onChown(owner.trim(), group.trim()) },
                    enabled = owner.isNotBlank() || group.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                DetailRow(
                    label = "Permissões",
                    value = entry.modeString ?: "— (disponível em modo Root/Shizuku)",
                )
            }
        }
    }
}

/** Grade 3×3: Dono/Grupo/Outros × Leitura/Escrita/Execução. */
@Composable
private fun ChmodGrid(octal: String, onOctalChange: (String) -> Unit) {
    val normalized = octal.padStart(3, '0').takeLast(3)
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
        listOf("Dono", "Grupo", "Outros").forEachIndexed { rowIndex, rowLabel ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = rowLabel,
                    color = TextSecondary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    modifier = Modifier.width(66.dp),
                )
                listOf(4, 2, 1).forEachIndexed { colIndex, bit ->
                    val pos = rowIndex * 3 + colIndex
                    val digit = normalized.getOrNull(pos)?.digitToIntOrNull() ?: 0
                    val checked = digit and bit != 0
                    GlassCheck(
                        checked = checked,
                        onClick = {
                            val chars = normalized.toCharArray()
                            val current = chars[pos].digitToIntOrNull() ?: 0
                            chars[pos] = (if (checked) current and bit.inv() else current or bit).toString()[0]
                            onOctalChange(String(chars))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassCheck(checked: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(
                if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                else Color.White.copy(alpha = 0.07f)
            )
            .border(
                1.dp,
                if (checked) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.18f),
                RoundedCornerShape(9.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = Color(0xFF04222B),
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