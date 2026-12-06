package com.dfdx047.liquidfiles.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dfdx047.liquidfiles.data.FileItem
import com.dfdx047.liquidfiles.data.formatDate
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.theme.LiquidCyan
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import java.io.File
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

@Composable
fun RenameDialog(item: FileItem, onDismiss: () -> Unit, onRename: (File, String) -> Unit) {
    var name by remember { mutableStateOf(item.name) }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Renomear",
        confirmText = "Renomear",
        confirmEnabled = name.isNotBlank() && name != item.name,
        onConfirm = { onRename(item.file, name.trim()) },
    ) {
        GlassTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = "Novo nome",
            onImeDone = { if (name.isNotBlank()) onRename(item.file, name.trim()) },
        )
    }
}

@Composable
fun DeleteDialog(items: List<FileItem>, onDismiss: () -> Unit, onDelete: (List<File>) -> Unit) {
    GlassDialog(
        onDismiss = onDismiss,
        title = if (items.size == 1) "Excluir item?" else "Excluir ${items.size} itens?",
        confirmText = "Excluir",
        danger = true,
        onConfirm = { onDelete(items.map { it.file }) },
    ) {
        DialogScrollContent {
            Text(
                text = if (items.size == 1) {
                    "\"${items.first().name}\" será excluído permanentemente. Esta ação não pode ser desfeita."
                } else {
                    "Os itens selecionados serão excluídos permanentemente. Esta ação não pode ser desfeita:"
                },
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(8.dp))
            items.take(8).forEach { item ->
                Text(
                    text = "• ${item.name}",
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
            }
            if (items.size > 8) {
                Text(
                    text = "… e mais ${items.size - 8}",
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
fun DetailsDialog(item: FileItem, onDismiss: () -> Unit) {
    val f = item.file
    val df = remember { DecimalFormat("#,##0") }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Detalhes",
        confirmText = "Fechar",
        onConfirm = onDismiss,
        dismissText = "",
    ) {
        DialogScrollContent {
            Text(
                text = item.name,
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Spacer(Modifier.height(10.dp))
            DetailRow(label = "Caminho completo", value = f.absolutePath)
            DetailRow(
                label = "Tipo",
                value = if (item.isDirectory) "Pasta" else "Arquivo",
            )
            if (!item.isDirectory) {
                DetailRow(
                    label = "Tamanho exato",
                    value = "${df.format(item.size)} bytes (${formatSize(item.size)})",
                )
            }
            DetailRow(label = "Última modificação", value = formatDate(item.lastModified))
            DetailRow(
                label = "Permissões",
                value = buildString {
                    append(if (f.canRead()) "Leitura" else "Sem leitura")
                    append(" · ")
                    append(if (f.canWrite()) "Escrita" else "Somente leitura")
                    append(" · ")
                    append(if (f.canExecute()) "Executável" else "Não executável")
                },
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
            cursorBrush = SolidColor(LiquidCyan),
            textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onImeDone() }),
            modifier = Modifier.fillMaxWidth(),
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
                            LiquidCyan.copy(alpha = 0.9f),
                            androidx.compose.ui.graphics.Color(0xFF6366F1).copy(alpha = 0.9f),
                        )
                    ),
                    RoundedCornerShape(50),
                )
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50)),
        )
    }
}

@Composable
fun EmptyHint(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = TextSecondary.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
    }
}