// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.dialogs

import android.content.pm.PackageInstaller
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.data.packages.InspectedPackage
import com.dfdx047.liquidfiles.data.packages.InstallOutcome
import com.dfdx047.liquidfiles.data.packages.ObbInfo
import com.dfdx047.liquidfiles.data.packages.SplitCategory
import com.dfdx047.liquidfiles.data.packages.SplitInfo
import com.dfdx047.liquidfiles.data.packages.XapkInstaller
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.theme.LiquidViolet
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private enum class InstallFeedbackTone {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

/**
 * Folha modal em Liquid Glass que exibe o resultado da inspeção de um pacote
 * Android (`.apk`, `.xapk`, `.apks`, `.apkm`) e permite instalá-lo com feedback
 * em tempo real.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PackageInspectorSheet(
    pkg: InspectedPackage,
    onDismiss: () -> Unit,
    onInstallSuccess: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val palette = LocalLiquidPalette.current
    val scope = rememberCoroutineScope()

    var isInstalling by remember(pkg.sourcePath) { mutableStateOf(false) }
    var progressFraction by remember(pkg.sourcePath) { mutableStateOf<Float?>(null) }
    var currentEntryName by remember(pkg.sourcePath) { mutableStateOf<String?>(null) }
    var activeSessionId by remember(pkg.sourcePath) { mutableStateOf<Int?>(null) }
    var statusMessage by remember(pkg.sourcePath) { mutableStateOf<String?>(null) }
    var statusTone by remember(pkg.sourcePath) { mutableStateOf(InstallFeedbackTone.INFO) }
    var obbWarning by remember(pkg.sourcePath) { mutableStateOf<String?>(null) }

    LaunchedEffect(pkg.sourcePath) {
        XapkInstaller.statusEvents.collect { event ->
            val targetSession = activeSessionId
            if (targetSession == null || event.sessionId != targetSession) return@collect

            when (event.status) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    statusTone = InstallFeedbackTone.INFO
                    statusMessage = tr(
                        "Aguardando confirmação do sistema…",
                        "Waiting for system confirmation…",
                        "Esperando confirmación del sistema…",
                    )
                    event.confirmIntent?.let { runCatching { context.startActivity(it) } }
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    isInstalling = false
                    progressFraction = 1f
                    statusTone = InstallFeedbackTone.SUCCESS
                    statusMessage = tr(
                        "Aplicativo instalado com sucesso!",
                        "App installed successfully!",
                        "¡Aplicación instalada correctamente!",
                    )
                    onInstallSuccess?.invoke()
                }
                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    isInstalling = false
                    statusTone = InstallFeedbackTone.WARNING
                    statusMessage = tr(
                        "Instalação cancelada pelo usuário.",
                        "Installation cancelled by user.",
                        "Instalación cancelada por el usuario.",
                    )
                }
                else -> {
                    isInstalling = false
                    statusTone = InstallFeedbackTone.ERROR
                    statusMessage = formatInstallFailureMessage(event.status, event.message)
                }
            }
        }
    }

    val totalPackageBytes = remember(pkg) {
        pkg.splits.sumOf { it.sizeBytes.coerceAtLeast(0L) } +
            pkg.obbs.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }
    val compatibleSplitCount = remember(pkg) { pkg.splits.count { it.isCompatible } }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
        ) {
            // ---------------------------------------------------- Cabeçalho do pacote
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PackageIconBadge(pkg = pkg)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pkg.appName.ifBlank {
                            pkg.packageName.ifBlank {
                                s("Pacote Android", "Android Package", "Paquete Android")
                            }
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (pkg.packageName.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = pkg.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    val versionLabel = buildString {
                        append("v")
                        append(pkg.versionName.ifBlank { "—" })
                        if (pkg.versionCode > 0L) {
                            append(" (")
                            append(pkg.versionCode)
                            append(")")
                        }
                    }
                    Text(
                        text = versionLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // ---------------------------------------------------- Badges (formato, SDKs, tamanho)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetadataBadge(
                    text = pkg.kind.name,
                    tint = LiquidViolet,
                )
                pkg.minSdk?.let { minSdk ->
                    MetadataBadge(
                        text = "minSdk $minSdk",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                pkg.targetSdk?.let { targetSdk ->
                    MetadataBadge(
                        text = "targetSdk $targetSdk",
                        tint = Color(0xFF4ADE80),
                    )
                }
                if (totalPackageBytes > 0L) {
                    MetadataBadge(
                        text = formatSize(totalPackageBytes),
                        tint = TextSecondary,
                    )
                }
            }

            // ---------------------------------------------------- Banner de conflito de ABI
            if (pkg.hasAbiConflict) {
                Spacer(Modifier.height(14.dp))
                AbiConflictBanner(
                    packageAbis = pkg.unsupportedAbis,
                    deviceAbis = Build.SUPPORTED_ABIS.toList(),
                )
            }

            // ---------------------------------------------------- Lista compacta de Splits
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = s(
                        "SPLITS (${pkg.splits.size})",
                        "SPLITS (${pkg.splits.size})",
                        "SPLITS (${pkg.splits.size})",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = s(
                        "$compatibleSplitCount compatíveis",
                        "$compatibleSplitCount compatible",
                        "$compatibleSplitCount compatibles",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (pkg.hasAbiConflict) Color(0xFFFF8A96) else TextSecondary,
                )
            }
            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                pkg.splits.forEachIndexed { index, split ->
                    SplitRow(split = split)
                    if (index < pkg.splits.lastIndex) {
                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.08f),
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                    }
                }
            }

            // ---------------------------------------------------- Arquivos OBB (se houver)
            if (pkg.obbs.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = s(
                        "ARQUIVOS OBB (${pkg.obbs.size})",
                        "OBB FILES (${pkg.obbs.size})",
                        "ARCHIVOS OBB (${pkg.obbs.size})",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    pkg.obbs.forEachIndexed { index, obb ->
                        ObbRow(obb = obb)
                        if (index < pkg.obbs.lastIndex) {
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.08f),
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            // ---------------------------------------------------- Progresso e status da instalação
            if (isInstalling) {
                Spacer(Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(RoundedCornerShape(16.dp))
                        .padding(12.dp),
                ) {
                    val pctText = progressFraction?.let { "${(it * 100).toInt()}%" } ?: "…"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = currentEntryName?.let {
                                s("Preparando: $it", "Preparing: $it", "Preparando: $it")
                            } ?: s(
                                "Preparando instalação…",
                                "Preparing installation…",
                                "Preparando instalación…",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = pctText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassProgressBar(fraction = progressFraction ?: 0.08f)
                }
            }

            statusMessage?.let { msg ->
                Spacer(Modifier.height(12.dp))
                InstallFeedbackBanner(
                    message = msg,
                    tone = statusTone,
                )
            }

            obbWarning?.let { warning ->
                Spacer(Modifier.height(10.dp))
                InstallFeedbackBanner(
                    message = warning,
                    tone = InstallFeedbackTone.WARNING,
                )
            }

            // ---------------------------------------------------- Ações
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassButton(
                    text = s("Fechar", "Close", "Cerrar"),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                GlassButton(
                    text = when {
                        isInstalling -> s("Instalando…", "Installing…", "Instalando…")
                        pkg.hasAbiConflict -> s("ABI incompatível", "Incompatible ABI", "ABI incompatible")
                        else -> s("Instalar", "Install", "Instalar")
                    },
                    icon = Icons.Rounded.InstallMobile,
                    enabled = !isInstalling && !pkg.hasAbiConflict,
                    contentColor = if (pkg.hasAbiConflict) Color(0xFFFF8A96) else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1.5f),
                    onClick = {
                        if (!XapkInstaller.canRequestPackageInstalls(context)) {
                            runCatching {
                                context.startActivity(XapkInstaller.buildInstallPermissionIntent(context))
                            }
                            statusTone = InstallFeedbackTone.WARNING
                            statusMessage = tr(
                                "Conceda permissão para instalar apps desconhecidos nas Configurações e toque em Instalar novamente.",
                                "Grant permission to install unknown apps in Settings and tap Install again.",
                                "Concede permiso para instalar apps desconocidas en Ajustes y toca Instalar de nuevo.",
                            )
                            return@GlassButton
                        }

                        isInstalling = true
                        progressFraction = 0f
                        currentEntryName = null
                        statusMessage = null
                        obbWarning = null

                        scope.launch {
                            val outcome = XapkInstaller.install(
                                context = context,
                                archivePath = pkg.sourcePath,
                                inspected = pkg,
                                onProgress = { entry, written, total ->
                                    currentEntryName = entry
                                    progressFraction = if (total > 0L) {
                                        (written.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                    } else {
                                        null
                                    }
                                },
                            )
                            when (outcome) {
                                is InstallOutcome.PermissionRequired -> {
                                    isInstalling = false
                                    runCatching { context.startActivity(outcome.settingsIntent) }
                                    statusTone = InstallFeedbackTone.WARNING
                                    statusMessage = tr(
                                        "Permissão de instalação necessária. Habilite nas Configurações e tente novamente.",
                                        "Install permission required. Enable it in Settings and try again.",
                                        "Se requiere permiso de instalación. Actívalo en Ajustes e inténtalo de nuevo.",
                                    )
                                }
                                is InstallOutcome.AbiConflict -> {
                                    isInstalling = false
                                    statusTone = InstallFeedbackTone.ERROR
                                    statusMessage = tr(
                                        "Nenhuma ABI compatível encontrada (${outcome.unsupportedAbis.joinToString(", ")}).",
                                        "No compatible ABI found (${outcome.unsupportedAbis.joinToString(", ")}).",
                                        "No se encontró ninguna ABI compatible (${outcome.unsupportedAbis.joinToString(", ")}).",
                                    )
                                }
                                is InstallOutcome.SessionCommitted -> {
                                    activeSessionId = outcome.sessionId
                                    obbWarning = outcome.obbWarning
                                    statusTone = InstallFeedbackTone.INFO
                                    statusMessage = tr(
                                        "Sessão enviada ao sistema (${outcome.installedSplits.size} APK(s)). Confirme a instalação.",
                                        "Session sent to system (${outcome.installedSplits.size} APK(s)). Confirm installation.",
                                        "Sesión enviada al sistema (${outcome.installedSplits.size} APK(s)). Confirma la instalación.",
                                    )
                                }
                                is InstallOutcome.Failed -> {
                                    isInstalling = false
                                    statusTone = InstallFeedbackTone.ERROR
                                    statusMessage = outcome.message
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun PackageIconBadge(pkg: InspectedPackage) {
    val imageBitmap = remember(pkg.iconBitmap) { pkg.iconBitmap?.asImageBitmap() }
    val boxShape = RoundedCornerShape(16.dp)
    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap,
            contentDescription = pkg.appName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(56.dp)
                .clip(boxShape)
                .border(1.dp, Color.White.copy(alpha = 0.22f), boxShape),
        )
    } else {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(boxShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), boxShape)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), boxShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Android,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

@Composable
private fun MetadataBadge(text: String, tint: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (tint == TextSecondary) TextPrimary else tint,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun AbiConflictBanner(
    packageAbis: List<String>,
    deviceAbis: List<String>,
) {
    val alertColor = Color(0xFFFF6B7A)
    val warnAccent = Color(0xFFFBBF24)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(alertColor.copy(alpha = 0.14f))
            .border(1.dp, warnAccent.copy(alpha = 0.50f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = Icons.Rounded.Warning,
            contentDescription = null,
            tint = warnAccent,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = s(
                    "Arquitetura incompatível com este aparelho",
                    "Incompatible architecture for this device",
                    "Arquitectura incompatible con este dispositivo",
                ),
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFFFFB4BC),
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = s(
                    "ABIs do pacote: ${packageAbis.ifEmpty { listOf("desconhecida") }.joinToString(", ")}",
                    "Package ABIs: ${packageAbis.ifEmpty { listOf("unknown") }.joinToString(", ")}",
                    "ABIs del paquete: ${packageAbis.ifEmpty { listOf("desconocida") }.joinToString(", ")}",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary,
            )
            Text(
                text = s(
                    "Suportadas pelo aparelho: ${deviceAbis.ifEmpty { listOf("—") }.joinToString(", ")}",
                    "Supported by device: ${deviceAbis.ifEmpty { listOf("—") }.joinToString(", ")}",
                    "Compatibles con el dispositivo: ${deviceAbis.ifEmpty { listOf("—") }.joinToString(", ")}",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun SplitRow(split: SplitInfo) {
    val categoryTint = when (split.category) {
        SplitCategory.BASE -> MaterialTheme.colorScheme.primary
        SplitCategory.ABI -> Color(0xFFFBBF24)
        SplitCategory.DPI -> LiquidViolet
        SplitCategory.LANG -> Color(0xFF4ADE80)
        else -> TextSecondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(categoryTint.copy(alpha = 0.14f))
                .border(1.dp, categoryTint.copy(alpha = 0.32f), RoundedCornerShape(8.dp))
                .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Text(
                text = split.category,
                style = MaterialTheme.typography.labelSmall,
                color = if (categoryTint == TextSecondary) TextPrimary else categoryTint,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = split.value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (split.isCompatible) TextPrimary else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = split.fileName,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formatSize(split.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(6.dp)
                        .background(
                            if (split.isCompatible) Color(0xFF4ADE80) else Color(0xFFFF8A96),
                            CircleShape,
                        ),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (split.isCompatible) {
                        s("Compatível", "Compatible", "Compatible")
                    } else {
                        s("Incompatível", "Incompatible", "Incompatible")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (split.isCompatible) Color(0xFF4ADE80) else Color(0xFFFF8A96),
                )
            }
        }
    }
}

@Composable
private fun ObbRow(obb: ObbInfo) {
    val fileName = obb.entryPath.substringAfterLast('/')
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.FolderZip,
            contentDescription = null,
            tint = Color(0xFF60A5FA),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = fileName,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = obb.targetRelativePath,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = formatSize(obb.sizeBytes),
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
        )
    }
}

@Composable
private fun InstallFeedbackBanner(
    message: String,
    tone: InstallFeedbackTone,
) {
    val (tint, icon) = when (tone) {
        InstallFeedbackTone.INFO -> MaterialTheme.colorScheme.primary to Icons.Rounded.InstallMobile
        InstallFeedbackTone.SUCCESS -> Color(0xFF4ADE80) to Icons.Rounded.CheckCircle
        InstallFeedbackTone.WARNING -> Color(0xFFFBBF24) to Icons.Rounded.Warning
        InstallFeedbackTone.ERROR -> Color(0xFFFF6B7A) to Icons.Rounded.ErrorOutline
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.13f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
        )
    }
}

private fun formatInstallFailureMessage(status: Int, rawMessage: String?): String {
    val base = when (status) {
        PackageInstaller.STATUS_FAILURE_BLOCKED -> tr(
            "Instalação bloqueada pelo dispositivo.",
            "Installation blocked by device.",
            "Instalación bloqueada por el dispositivo.",
        )
        PackageInstaller.STATUS_FAILURE_CONFLICT -> tr(
            "Conflito com versão ou assinatura já instalada.",
            "Conflict with an already installed version or signature.",
            "Conflicto con una versión o firma ya instalada.",
        )
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> tr(
            "Pacote incompatível com este aparelho.",
            "Package incompatible with this device.",
            "Paquete incompatible con este dispositivo.",
        )
        PackageInstaller.STATUS_FAILURE_INVALID -> tr(
            "Arquivo de pacote inválido ou corrompido.",
            "Invalid or corrupted package file.",
            "Archivo de paquete inválido o dañado.",
        )
        PackageInstaller.STATUS_FAILURE_STORAGE -> tr(
            "Espaço insuficiente no armazenamento.",
            "Insufficient storage space.",
            "Espacio de almacenamiento insuficiente.",
        )
        else -> tr(
            "Falha ao instalar o pacote.",
            "Failed to install package.",
            "Error al instalar el paquete.",
        )
    }
    return if (!rawMessage.isNullOrBlank()) "$base ($rawMessage)" else base
}
