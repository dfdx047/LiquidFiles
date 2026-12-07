package com.dfdx047.liquidfiles.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.BuildConfig
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.update.AppUpdater
import com.dfdx047.liquidfiles.data.update.InstallLaunchResult
import com.dfdx047.liquidfiles.data.update.UpdateDownloadState
import com.dfdx047.liquidfiles.data.update.UpdateInfo
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.i18n.AppLanguage
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.screens.MarkdownPreview
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Diálogo Liquid Glass de Auto-Update com prévia trilíngue de changelog (`PT` · `EN` · `ES`),
 * barra de progresso em tempo real e ações Atualizar / Depois / Ignorar esta versão.
 */
@Composable
fun UpdateDialog(
    info: UpdateInfo,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalLiquidPalette.current
    val downloadState by AppUpdater.downloadState.collectAsState()

    val initialLang = remember { AppLanguage.resolve(context) }
    var selectedLang by remember(info.versionName) { mutableStateOf(initialLang) }
    var installHint by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            if (AppUpdater.downloadState.value !is UpdateDownloadState.Downloading) {
                AppUpdater.resetDownloadState()
            }
        }
    }

    val isDownloading = downloadState is UpdateDownloadState.Downloading
    val readyFile = (downloadState as? UpdateDownloadState.ReadyToInstall)?.apkFile

    val confirmLabel = when {
        readyFile != null -> s("Instalar", "Install", "Instalar")
        isDownloading -> s("Baixando…", "Downloading…", "Descargando…")
        downloadState is UpdateDownloadState.Error -> s("Tentar novamente", "Retry", "Reintentar")
        else -> s("Atualizar", "Update", "Actualizar")
    }

    GlassDialog(
        onDismiss = {
            AppUpdater.cancelActiveDownload()
            AppUpdater.resetDownloadState()
            onDismiss()
        },
        title = s("Atualização disponível", "Update available", "Actualización disponible"),
        confirmText = confirmLabel,
        confirmEnabled = !isDownloading,
        dismissText = s("Depois", "Later", "Después"),
        onConfirm = {
            installHint = null
            if (readyFile != null) {
                when (AppUpdater.installApk(context, readyFile)) {
                    InstallLaunchResult.LAUNCHED -> Unit
                    InstallLaunchResult.NEED_UNKNOWN_SOURCES_PERMISSION -> {
                        installHint = tr(
                            "Conceda permissão para instalar apps desconhecidos e toque em Instalar.",
                            "Allow installing unknown apps, then tap Install.",
                            "Permite instalar apps desconocidas y toca Instalar.",
                        )
                    }
                    InstallLaunchResult.FAILED -> {
                        installHint = tr(
                            "Não foi possível abrir o instalador do sistema.",
                            "Could not launch the system package installer.",
                            "No se pudo abrir el instalador del sistema.",
                        )
                    }
                }
            } else {
                scope.launch {
                    AppUpdater.downloadUpdate(context, info)
                    val ready = (AppUpdater.downloadState.value as? UpdateDownloadState.ReadyToInstall)?.apkFile
                    if (ready != null) {
                        when (AppUpdater.installApk(context, ready)) {
                            InstallLaunchResult.LAUNCHED -> Unit
                            InstallLaunchResult.NEED_UNKNOWN_SOURCES_PERMISSION -> {
                                installHint = tr(
                                    "Conceda permissão para instalar apps desconhecidos e toque em Instalar.",
                                    "Allow installing unknown apps, then tap Install.",
                                    "Permite instalar apps desconocidas y toca Instalar.",
                                )
                            }
                            InstallLaunchResult.FAILED -> {
                                installHint = tr(
                                    "Não foi possível abrir o instalador do sistema.",
                                    "Could not launch the system package installer.",
                                    "No se pudo abrir el instalador del sistema.",
                                )
                            }
                        }
                    }
                }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // ---------------------------------------------------- cabeçalho versão + tamanho
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.accent.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                    .border(1.dp, palette.accent.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.NewReleases,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}  →  v${info.versionName}",
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (info.apkSizeBytes > 0L) {
                        Text(
                            text = s(
                                "Tamanho do APK: ${formatSize(info.apkSizeBytes)}",
                                "APK size: ${formatSize(info.apkSizeBytes)}",
                                "Tamaño del APK: ${formatSize(info.apkSizeBytes)}",
                            ),
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }

            // ---------------------------------------------------- seletor PT · EN · ES
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = s("NOVIDADES", "WHAT'S NEW", "NOVEDADES"),
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("pt" to "PT", "en" to "EN", "es" to "ES").forEach { (code, label) ->
                        GlassChip(
                            text = label,
                            selected = selectedLang == code,
                            onClick = { selectedLang = code },
                        )
                    }
                }
            }

            // ---------------------------------------------------- prévia rolável do changelog
            val (changelogText, matchedLang) = remember(info, selectedLang) {
                info.changelogFor(selectedLang)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 90.dp, max = 210.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                    .verticalScroll(rememberScrollState()),
            ) {
                if (changelogText.isNotBlank()) {
                    Column {
                        if (matchedLang != selectedLang && info.changelogs.isNotEmpty()) {
                            Text(
                                text = s(
                                    "Exibindo fallback em ${matchedLang.uppercase()}",
                                    "Showing fallback in ${matchedLang.uppercase()}",
                                    "Mostrando respaldo en ${matchedLang.uppercase()}",
                                ),
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(start = 16.dp, top = 10.dp, end = 16.dp),
                            )
                        }
                        MarkdownPreview(text = changelogText)
                    }
                } else {
                    Text(
                        text = s(
                            "Nova versão disponível para instalação.",
                            "New release available for installation.",
                            "Nueva versión disponible para instalar.",
                        ),
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            // ---------------------------------------------------- progresso / erro / permissão
            when (val st = downloadState) {
                is UpdateDownloadState.Downloading -> {
                    val pct = (st.progress * 100f).roundToInt().coerceIn(0, 100)
                    val totalText = if (st.totalBytes > 0L) formatSize(st.totalBytes) else "…"
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        GlassProgressBar(fraction = st.progress)
                        Row(Modifier.fillMaxWidth()) {
                            Text(
                                text = "${formatSize(st.bytesDownloaded)} / $totalText",
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "$pct%",
                                color = palette.accent,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                is UpdateDownloadState.ReadyToInstall -> {
                    Text(
                        text = s(
                            "Download concluído. Pronto para instalar.",
                            "Download complete. Ready to install.",
                            "Descarga completada. Listo para instalar.",
                        ),
                        color = Color(0xFF4ADE80),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                is UpdateDownloadState.Error -> {
                    Text(
                        text = st.message,
                        color = Color(0xFFFF8A96),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                UpdateDownloadState.Idle -> Unit
            }

            installHint?.let { hint ->
                Text(
                    text = hint,
                    color = Color(0xFFFBBF24),
                    style = MaterialTheme.typography.labelSmall,
                )
            }

            if (!isDownloading) {
                GlassButton(
                    text = s("Ignorar esta versão", "Ignore this version", "Ignorar esta versión"),
                    icon = Icons.Rounded.Block,
                    onClick = {
                        SettingsRepository.setIgnoredUpdateVersion(info.versionName)
                        AppUpdater.resetDownloadState()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
