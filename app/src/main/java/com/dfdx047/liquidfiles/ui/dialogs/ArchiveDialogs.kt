package com.dfdx047.liquidfiles.ui.dialogs

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dfdx047.liquidfiles.data.archive.ArchiveFormat
import com.dfdx047.liquidfiles.data.archive.ArchiveFormats
import com.dfdx047.liquidfiles.data.archive.ArchiveTestResult
import com.dfdx047.liquidfiles.data.archive.CompressLevel
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

/** Ações possíveis do menu rápido de um arquivo compactado. */
sealed interface ArchiveAction {
    data object Browse : ArchiveAction
    data object ExtractHere : ArchiveAction
    data object ExtractToFolder : ArchiveAction
    data object ExtractTo : ArchiveAction
    data object ExtractInPlace : ArchiveAction
    data object TestIntegrity : ArchiveAction
    data object Install : ArchiveAction
    data object InstallSilent : ArchiveAction
}

/**
 * Menu rápido Liquid Glass exibido ao tocar em um arquivo compactado
 * (.zip, .7z, .tar, .apk, .xapk, .apks…): Exibir, Extrair aqui, Extrair para
 * uma pasta homônima, Extrair para um destino…, Extrair In-Place (HatchZip),
 * Testar integridade e, para pacotes, Instalar / Instalar silencioso.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveActionsSheet(
    fileName: String,
    isZip: Boolean,
    isPackage: Boolean,
    canInstallSilent: Boolean,
    onAction: (ArchiveAction) -> Unit,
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
                text = fileName,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
            )
            Text(
                text = "Arquivo compactado",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(16.dp))

            ActionRow(Icons.Rounded.FolderOpen, "Exibir", "Navegar dentro do arquivo e extrair itens") {
                onAction(ArchiveAction.Browse)
                onDismiss()
            }
            ActionRow(Icons.Rounded.FolderZip, "Extrair aqui", "Extrair tudo na pasta atual") {
                onAction(ArchiveAction.ExtractHere)
                onDismiss()
            }
            ActionRow(Icons.Rounded.Folder, "Extrair para \"$fileName\"/", "Cria a pasta com o nome do arquivo") {
                onAction(ArchiveAction.ExtractToFolder)
                onDismiss()
            }
            ActionRow(Icons.Rounded.FolderOpen, "Extrair para…", "Escolher a pasta de destino") {
                onAction(ArchiveAction.ExtractTo)
                onDismiss()
            }
            if (isZip) {
                ActionRow(
                    Icons.Rounded.RestoreFromTrash,
                    "Extrair In-Place (Modo HatchZip)",
                    "Extrai e encolhe o ZIP no disco em tempo real",
                ) {
                    onAction(ArchiveAction.ExtractInPlace)
                    onDismiss()
                }
            }
            ActionRow(Icons.Rounded.Science, "Testar integridade", "Verifica CRC e estrutura do arquivo") {
                onAction(ArchiveAction.TestIntegrity)
                onDismiss()
            }
            if (isPackage) {
                ActionRow(Icons.Rounded.Android, "Instalar", "Instala via PackageInstaller (ou Root/Shizuku)") {
                    onAction(ArchiveAction.Install)
                    onDismiss()
                }
                if (canInstallSilent) {
                    ActionRow(Icons.Rounded.Shield, "Instalar silencioso", "Instalação rápida via Root/Shizuku") {
                        onAction(ArchiveAction.InstallSilent)
                        onDismiss()
                    }
                }
            }
        }
    }
}

@Composable
internal fun ActionRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .liquidGlass(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(subtitle, color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

/**
 * Diálogo de Compactar: formato (ZIP/7z/TAR/TAR.GZ/TAR.BZ2/TAR.XZ), nível
 * (Armazenar/Rápido/Normal/Máximo) e senha opcional (AES-256 no ZIP).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CompressDialog(
    itemCount: Int,
    defaultName: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, format: ArchiveFormat, level: CompressLevel, password: String?) -> Unit,
) {
    var name by remember { mutableStateOf(defaultName) }
    var format by remember { mutableStateOf(ArchiveFormat.ZIP) }
    var level by remember { mutableStateOf(CompressLevel.NORMAL) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val supportsPassword = ArchiveFormats.supportsPassword(format)

    GlassDialog(
        onDismiss = onDismiss,
        title = "Compactar $itemCount ${if (itemCount == 1) "item" else "itens"}",
        confirmText = "Compactar",
        confirmEnabled = name.isNotBlank(),
        onConfirm = {
            onConfirm(
                name.trim(),
                format,
                level,
                if (supportsPassword && password.isNotBlank()) password else null,
            )
        },
    ) {
        DialogScrollContent {
            GlassTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "Nome do arquivo",
            )
            Spacer(Modifier.height(12.dp))

            Text("Formato", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    ArchiveFormat.ZIP, ArchiveFormat.SEVEN_Z, ArchiveFormat.TAR,
                    ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ,
                ).forEach { f ->
                    GlassChip(
                        text = f.label,
                        onClick = { format = f },
                        selected = format == f,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("Nível de compressão", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompressLevel.entries.forEach { l ->
                    GlassChip(
                        text = l.label,
                        onClick = { level = l },
                        selected = level == l,
                    )
                }
            }

            if (format == ArchiveFormat.ZIP) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Senha (AES-256, opcional)",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                PasswordGlassField(
                    value = password,
                    visible = showPassword,
                    onValueChange = { password = it },
                    onToggleVisible = { showPassword = !showPassword },
                )
            } else {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Senha disponível apenas para ZIP (AES-256)",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary.copy(alpha = 0.7f),
                )
            }
        }
    }
}

@Composable
private fun PasswordGlassField(
    value: String,
    visible: Boolean,
    onValueChange: (String) -> Unit,
    onToggleVisible: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = "••••••••",
                    color = TextSecondary.copy(alpha = 0.5f),
                    style = TextStyle(fontSize = 15.sp),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        GlassButton(
            text = if (visible) "Ocultar" else "Mostrar",
            onClick = onToggleVisible,
        )
    }
}

/** Diálogo "Extrair para…": caminho de destino + atalhos rápidos. */
@Composable
fun ExtractTargetDialog(
    defaultPath: String,
    onDismiss: () -> Unit,
    onConfirm: (path: String) -> Unit,
) {
    var path by remember { mutableStateOf(defaultPath) }
    GlassDialog(
        onDismiss = onDismiss,
        title = "Extrair para…",
        confirmText = "Extrair",
        confirmEnabled = path.isNotBlank(),
        onConfirm = { onConfirm(path.trim()) },
    ) {
        DialogScrollContent {
            GlassTextField(
                value = path,
                onValueChange = { path = it },
                placeholder = "Caminho de destino",
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassChip(text = "Interno", onClick = { path = "/storage/emulated/0" })
                GlassChip(text = "Downloads", onClick = { path = "/storage/emulated/0/Download" })
                GlassChip(text = "Documentos", onClick = { path = "/storage/emulated/0/Documents" })
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "A pasta será criada se não existir.",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary.copy(alpha = 0.7f),
            )
        }
    }
}

/** Confirmação do modo In-Place (HatchZip): espaço livre × espaço necessário. */
@Composable
fun InPlaceConfirmDialog(
    fileName: String,
    requiredBytes: Long,
    freeBytes: Long,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val enough = freeBytes < 0 || freeBytes >= requiredBytes
    GlassDialog(
        onDismiss = onDismiss,
        title = "Extrair In-Place?",
        confirmText = "Extrair e remover ZIP",
        confirmEnabled = enough,
        danger = true,
        onConfirm = onConfirm,
    ) {
        Column {
            Text(
                text = "\"$fileName\" será extraído para a pasta atual e o ZIP será " +
                    "encolhido em tempo real até ser removido do disco.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(10.dp))
            DetailRow(label = "Espaço necessário", value = formatSize(requiredBytes))
            DetailRow(
                label = "Espaço livre",
                value = if (freeBytes >= 0) formatSize(freeBytes) else "desconhecido",
            )
            if (!enough) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Espaço insuficiente para esta operação.",
                    color = Color(0xFFFF6B7A),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

/** Resultado do teste de integridade. */
@Composable
fun TestResultDialog(
    result: ArchiveTestResult,
    fileName: String,
    onDismiss: () -> Unit,
) {
    GlassDialog(
        onDismiss = onDismiss,
        title = "Testar integridade",
        confirmText = "Fechar",
        dismissText = "",
        onConfirm = onDismiss,
    ) {
        Column {
            Text(
                text = fileName,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Spacer(Modifier.height(10.dp))
            if (result.ok) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Science, null,
                        tint = Color(0xFF4ADE80), modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Arquivo íntegro", color = Color(0xFF4ADE80), style = MaterialTheme.typography.bodyLarge)
                }
                Spacer(Modifier.height(6.dp))
                DetailRow(label = "Entradas", value = "${result.entries}")
                DetailRow(label = "Bytes verificados", value = formatSize(result.bytes))
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Science, null,
                        tint = Color(0xFFFF6B7A), modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Arquivo corrompido ou ilegível",
                        color = Color(0xFFFF6B7A),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                Spacer(Modifier.height(6.dp))
                DetailRow(label = "Erro", value = result.error ?: "desconhecido")
            }
        }
    }
}