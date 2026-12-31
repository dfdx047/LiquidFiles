// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Task
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.ExternalStorage
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbStatus
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbTcpProvider
import com.dfdx047.liquidfiles.data.backend.adb.PrivilegedShellRouter
import com.dfdx047.liquidfiles.data.backend.root.RootStatus
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuStatus
import com.dfdx047.liquidfiles.data.cloud.CloudAccount
import com.dfdx047.liquidfiles.data.cloud.CloudAccountStore
import com.dfdx047.liquidfiles.data.cloud.CloudProvider
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.tasks.TaskQueueManager
import com.dfdx047.liquidfiles.data.tasks.TaskStatus
import com.dfdx047.liquidfiles.service.LocalNetworkServerService
import com.dfdx047.liquidfiles.ui.FileManagerViewModel
import com.dfdx047.liquidfiles.ui.RootUiState
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.dialogs.AdbConnectDialog
import com.dfdx047.liquidfiles.ui.dialogs.GlassDialog
import com.dfdx047.liquidfiles.ui.dialogs.GlassProgressBar
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.theme.LiquidViolet
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Gaveta "Armazenamentos & Modos" enxuta em Liquid Glass com fechamento
 * imediato (skipPartiallyExpanded = true), nuvem integrada e acesso avançado compacto.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageModeSheet(
    ui: RootUiState,
    viewModel: FileManagerViewModel,
    onMountSaf: () -> Unit,
    onOpenApps: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenTrash: () -> Unit,
    onOpenTasks: () -> Unit = {},
    onOpenNetwork: () -> Unit = {},
    onOpenSafFolder: (uri: String) -> Unit = {},
    onPickSafFolder: () -> Unit = { viewModel.hideSheet(); onMountSaf() },
    onOpenCloudAccount: (accountId: String) -> Unit = {},
    onAddCloud: () -> Unit = {},
    onDeleteCloudAccount: (accountId: String) -> Unit = {},
    onAddStorage: () -> Unit = {},
    onCustomizeShortcuts: () -> Unit = {},
) {
    val context = LocalContext.current
    val palette = LocalLiquidPalette.current
    val settings by SettingsRepository.settings.collectAsState()
    val directAdb by DirectAdbTcpProvider.state.collectAsState()
    val ftpServer by LocalNetworkServerService.state.collectAsState()
    val cloudAccounts by CloudAccountStore.accounts.collectAsState()
    val tasks by TaskQueueManager.tasks.collectAsState()
    val runningTaskCount = remember(tasks) {
        tasks.count { it.status == TaskStatus.RUNNING || it.status == TaskStatus.QUEUED }
    }

    var showAdbDialog by remember { mutableStateOf(false) }
    var privilegesExpanded by remember { mutableStateOf(false) }
    var pendingDisconnectAccount by remember { mutableStateOf<CloudAccount?>(null) }
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(Unit) {
        viewModel.refreshStorage()
        viewModel.refreshExternalVolumes()
    }

    val safVolumeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data ?: return@rememberLauncherForActivityResult
            val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, rwFlags)
            }.onFailure {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
            scope.launch {
                val label = withContext(Dispatchers.IO) {
                    runCatching { DocumentFile.fromTreeUri(context, uri)?.name }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                } ?: tr("Armazenamento Externo", "External Storage", "Almacenamiento externo")
                SettingsRepository.addSafFolder(uri.toString(), label)
                viewModel.refreshSafRoots()
                viewModel.openSafFolder(uri.toString())
                viewModel.hideSheet()
            }
        }
    }

    fun launchVolumeSafAccess(volume: com.dfdx047.liquidfiles.data.backend.ExternalVolume) {
        val intent = runCatching { volume.storageVolume.createOpenDocumentTreeIntent() }.getOrNull()
        if (intent != null) {
            runCatching { safVolumeLauncher.launch(intent) }
                .onFailure {
                    viewModel.hideSheet()
                    onPickSafFolder()
                }
        } else {
            viewModel.hideSheet()
            onPickSafFolder()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { viewModel.hideSheet() },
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
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = s("Armazenamentos & Modos", "Storage & Modes", "Almacenamiento y Modos"),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                GlassIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = s("Fechar", "Close", "Cerrar"),
                    onClick = { viewModel.hideSheet() },
                    size = 34.dp,
                )
            }
            Spacer(Modifier.height(10.dp))

            GlassButton(
                text = s("Adicionar Armazenamento", "Add Storage", "Añadir Almacenamiento"),
                icon = Icons.Rounded.Add,
                fill = true,
                onClick = onAddStorage,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(14.dp))

            // ---------------------------------------------------- 1. Armazenamentos
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(
                    text = s("ARMAZENAMENTOS", "STORAGE", "ALMACENAMIENTO"),
                    modifier = Modifier.weight(1f),
                )
                GlassChip(
                    text = s("Personalizar", "Customize", "Personalizar"),
                    icon = Icons.Rounded.Tune,
                    onClick = onCustomizeShortcuts,
                )
            }

            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clickable {
                        val existing = ui.tabs.firstOrNull { it.mode == BackendMode.LOCAL }
                        if (existing != null) viewModel.switchTab(existing.id)
                        else viewModel.addTab(BackendMode.LOCAL, null)
                        viewModel.hideSheet()
                    },
                shape = RoundedCornerShape(18.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = s("Armazenamento Interno", "Internal Storage", "Almacenamiento interno"),
                            color = TextPrimary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.weight(1f))
                        val storage = ui.storage
                        Text(
                            text = if (storage != null) {
                                s(
                                    "${formatSize(storage.used)} de ${formatSize(storage.total)}",
                                    "${formatSize(storage.used)} of ${formatSize(storage.total)}",
                                    "${formatSize(storage.used)} de ${formatSize(storage.total)}",
                                )
                            } else {
                                "…"
                            },
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassProgressBar(fraction = ui.storage?.fractionUsed ?: 0f)
                    val storage = ui.storage
                    if (storage != null) {
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = s(
                                "${formatSize(storage.available)} livres · /storage/emulated/0",
                                "${formatSize(storage.available)} free · /storage/emulated/0",
                                "${formatSize(storage.available)} libres · /storage/emulated/0",
                            ),
                            color = TextSecondary.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }

            // Volumes removíveis (SD / USB OTG)
            ui.externalVolumes.forEach { vol ->
                val safLinked = ExternalStorage.findMatchingSafUri(vol.uuid) != null
                val spaceText = if (vol.totalBytes > 0L) {
                    s(
                        "${formatSize(vol.availableBytes)} livres de ${formatSize(vol.totalBytes)}",
                        "${formatSize(vol.availableBytes)} free of ${formatSize(vol.totalBytes)}",
                        "${formatSize(vol.availableBytes)} libres de ${formatSize(vol.totalBytes)}",
                    )
                } else {
                    vol.path ?: "SAF"
                }
                val subtitle = when {
                    !vol.canReadDirect -> "$spaceText · SAF"
                    !vol.canWriteDirect && !safLinked -> "$spaceText · " + s("somente leitura", "read-only", "solo lectura")
                    !vol.canWriteDirect && safLinked -> "$spaceText · SAF"
                    else -> spaceText
                }
                StorageRow(
                    icon = if (vol.isUsbOtg) Icons.Rounded.Usb else Icons.Rounded.SdStorage,
                    tint = Color(0xFF38BDF8),
                    title = vol.label,
                    subtitle = subtitle,
                    onClick = {
                        var launchedSaf = false
                        viewModel.openExternalVolume(vol) { target ->
                            launchedSaf = true
                            launchVolumeSafAccess(target)
                        }
                        if (!launchedSaf) viewModel.hideSheet()
                    },
                    trailing = if (!vol.canWriteDirect && !safLinked) {
                        {
                            Box(
                                Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable { launchVolumeSafAccess(vol) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LockOpen,
                                    contentDescription = s(
                                        "Conceder escrita via SAF",
                                        "Grant write via SAF",
                                        "Conceder escritura vía SAF",
                                    ),
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                )
            }

            // Rede Local (SMB / FTP)
            StorageRow(
                icon = Icons.Rounded.Wifi,
                tint = Color(0xFF34D399),
                title = s("Rede Local (SMB / FTP)", "Local Network (SMB / FTP)", "Red local (SMB / FTP)"),
                subtitle = if (ftpServer.running && ftpServer.url.isNotBlank()) {
                    s(
                        "${ftpServer.url} · Servidor ativo",
                        "${ftpServer.url} · Server active",
                        "${ftpServer.url} · Servidor activo",
                    )
                } else {
                    s(
                        "Conectar a PC/NAS ou compartilhar via Wi-Fi",
                        "Connect to PC/NAS or share over Wi-Fi",
                        "Conectar a PC/NAS o compartir por Wi-Fi",
                    )
                },
                onClick = {
                    onOpenNetwork()
                    viewModel.hideSheet()
                },
                trailing = if (ftpServer.running) {
                    {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .background(Color(0xFF34D399), CircleShape),
                            )
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = TextSecondary.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
            )

            Spacer(Modifier.height(10.dp))

            // Subseção Nuvem
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(
                    text = s("NUVEM", "CLOUD", "NUBE"),
                    modifier = Modifier.weight(1f),
                )
                GlassChip(
                    text = s("Conectar Nuvem", "Connect Cloud", "Conectar Nube"),
                    icon = Icons.Rounded.Add,
                    onClick = onAddCloud,
                )
            }

            if (cloudAccounts.isNotEmpty()) {
                cloudAccounts.forEach { acc ->
                    val quotaText = when {
                        acc.usedBytes >= 0L && acc.totalBytes > 0L ->
                            "${formatSize(acc.usedBytes)} / ${formatSize(acc.totalBytes)}"
                        acc.usedBytes >= 0L ->
                            s("${formatSize(acc.usedBytes)} usados", "${formatSize(acc.usedBytes)} used", "${formatSize(acc.usedBytes)} usados")
                        acc.emailOrUser.isNotBlank() -> acc.emailOrUser
                        else -> providerLabel(acc.provider)
                    }
                    StorageRow(
                        icon = providerIcon(acc.provider),
                        tint = providerColor(acc.provider),
                        title = acc.displayName,
                        subtitle = if (acc.emailOrUser.isNotBlank() && acc.emailOrUser != acc.displayName) {
                            "${acc.emailOrUser} · $quotaText"
                        } else {
                            quotaText
                        },
                        onClick = {
                            onOpenCloudAccount(acc.id)
                            viewModel.hideSheet()
                        },
                        trailing = {
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { pendingDisconnectAccount = acc },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = s("Desconectar", "Disconnect", "Desconectar"),
                                    tint = TextSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        },
                    )
                }
            } else {
                Text(
                    text = s(
                        "Google Drive, OneDrive, Dropbox, WebDAV ou S3.",
                        "Google Drive, OneDrive, Dropbox, WebDAV, or S3.",
                        "Google Drive, OneDrive, Dropbox, WebDAV o S3.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }

            Spacer(Modifier.height(10.dp))

            // Subseção Pastas SAF (DocumentsProvider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(
                    text = s("DOCUMENTS PROVIDER / SAF", "DOCUMENTS PROVIDER / SAF", "DOCUMENTS PROVIDER / SAF"),
                    modifier = Modifier.weight(1f),
                )
                GlassChip(
                    text = s("Conectar pasta", "Connect folder", "Conectar carpeta"),
                    icon = Icons.Rounded.Add,
                    onClick = {
                        viewModel.hideSheet()
                        onPickSafFolder()
                    },
                )
            }

            if (settings.safFolders.isNotEmpty()) {
                settings.safFolders.forEach { folder ->
                    val decodedSubtitle = runCatching {
                        Uri.decode(folder.uri).substringAfterLast(':').ifBlank { folder.uri }
                    }.getOrDefault(folder.uri)
                    StorageRow(
                        icon = Icons.Rounded.Folder,
                        tint = Color(0xFF38BDF8),
                        title = folder.label,
                        subtitle = decodedSubtitle,
                        onClick = {
                            onOpenSafFolder(folder.uri)
                            viewModel.hideSheet()
                        },
                        trailing = {
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { viewModel.removeSafRoot(folder.uri) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = s("Desconectar pasta SAF", "Disconnect SAF folder", "Desconectar carpeta SAF"),
                                    tint = TextSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        },
                    )
                }
            }

            val pinnedInStorage = settings.customShortcuts.filter { it.showInStorageSheet }
            if (pinnedInStorage.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                SectionLabel(
                    text = s("ATALHOS FIXADOS", "PINNED SHORTCUTS", "ATAJOS FIJADOS"),
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                pinnedInStorage.forEach { shortcut ->
                    StorageRow(
                        icon = Icons.Rounded.Folder,
                        tint = Color(0xFFFBBF24),
                        title = shortcut.label,
                        subtitle = shortcut.path,
                        onClick = {
                            viewModel.openAbsolute(shortcut.path)
                            viewModel.hideSheet()
                        },
                        trailing = {
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { SettingsRepository.removeCustomShortcut(shortcut.id) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = s("Remover atalho", "Remove shortcut", "Eliminar atajo"),
                                    tint = TextSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // ---------------------------------------------------- 2. Acesso Avançado (compacto)
            SectionLabel(
                text = s("ACESSO AVANÇADO", "ADVANCED ACCESS", "ACCESO AVANZADO"),
                modifier = Modifier.padding(bottom = 8.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompactShortcutChip(
                    icon = Icons.Rounded.Shield,
                    tint = Color(0xFFFBBF24),
                    label = s("Raiz /", "Root /", "Raíz /"),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        viewModel.openRootTab()
                        viewModel.hideSheet()
                    },
                )
                CompactShortcutChip(
                    icon = Icons.Rounded.Android,
                    tint = LiquidViolet,
                    label = "/Android/data",
                    modifier = Modifier.weight(1.25f),
                    onClick = {
                        viewModel.openAndroidPrivilegedTab("data")
                        viewModel.hideSheet()
                    },
                )
                CompactShortcutChip(
                    icon = Icons.Rounded.Android,
                    tint = LiquidViolet,
                    label = "/Android/obb",
                    modifier = Modifier.weight(1.25f),
                    onClick = {
                        viewModel.openAndroidPrivilegedTab("obb")
                        viewModel.hideSheet()
                    },
                )
            }

            Spacer(Modifier.height(8.dp))

            // Privilégios — Status ao Vivo (linha expansível recolhida por padrão)
            val rootOk = ui.rootStatus == RootStatus.ACTIVE
            val shizukuOk = ui.shizukuState.status == ShizukuStatus.CONNECTED
            val adbOk = directAdb.status == DirectAdbStatus.CONNECTED

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { privilegesExpanded = !privilegesExpanded },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = s("Privilégios", "Privileges", "Privilegios"),
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPillDot("Root", rootOk)
                    StatusPillDot("Shizuku", shizukuOk)
                    StatusPillDot("ADB", adbOk)
                    Icon(
                        imageVector = if (privilegesExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }

                AnimatedVisibility(visible = privilegesExpanded) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        StatusRow(
                            title = "Root",
                            statusText = when (ui.rootStatus) {
                                RootStatus.ACTIVE -> s("Ativo (uid 0)", "Active (uid 0)", "Activo (uid 0)")
                                RootStatus.AVAILABLE -> s("Disponível", "Available", "Disponible")
                                RootStatus.UNAVAILABLE -> s("Indisponível", "Unavailable", "No disponible")
                                RootStatus.UNKNOWN -> s("Verificando…", "Checking…", "Comprobando…")
                            },
                            statusColor = when (ui.rootStatus) {
                                RootStatus.ACTIVE -> Color(0xFF4ADE80)
                                RootStatus.AVAILABLE -> Color(0xFFFBBF24)
                                RootStatus.UNAVAILABLE -> Color(0xFFFF6B7A)
                                RootStatus.UNKNOWN -> TextSecondary
                            },
                            actionText = if (rootOk) s("Abrir /", "Open /", "Abrir /") else s("Ativar", "Enable", "Activar"),
                            onAction = { viewModel.openRootTab(); viewModel.hideSheet() },
                        )

                        val sz = ui.shizukuState
                        StatusRow(
                            title = "Shizuku / ADB",
                            statusText = when (sz.status) {
                                ShizukuStatus.CONNECTED ->
                                    if (sz.isRootPrivilege) s("Conectado (root)", "Connected (root)", "Conectado (root)")
                                    else s("Conectado (ADB · uid 2000)", "Connected (ADB · uid 2000)", "Conectado (ADB · uid 2000)")
                                ShizukuStatus.NEED_PERMISSION -> s("Sem permissão", "No permission", "Sin permiso")
                                ShizukuStatus.NOT_RUNNING -> s("Inativo", "Inactive", "Inactivo")
                                ShizukuStatus.NOT_INSTALLED -> s("Não instalado", "Not installed", "No instalado")
                            },
                            statusColor = when (sz.status) {
                                ShizukuStatus.CONNECTED -> Color(0xFF4ADE80)
                                ShizukuStatus.NEED_PERMISSION -> Color(0xFFFBBF24)
                                else -> Color(0xFFFF6B7A)
                            },
                            actionText = when (sz.status) {
                                ShizukuStatus.CONNECTED -> s("Verificar", "Verify", "Verificar")
                                ShizukuStatus.NEED_PERMISSION -> s("Permitir", "Grant", "Permitir")
                                ShizukuStatus.NOT_RUNNING -> s("Abrir", "Open", "Abrir")
                                ShizukuStatus.NOT_INSTALLED -> s("Instalar", "Install", "Instalar")
                            },
                            onAction = {
                                when (sz.status) {
                                    ShizukuStatus.CONNECTED -> viewModel.refreshShizuku()
                                    ShizukuStatus.NEED_PERMISSION -> viewModel.requestShizukuPermission()
                                    ShizukuStatus.NOT_RUNNING -> viewModel.openShizukuApp()
                                    ShizukuStatus.NOT_INSTALLED -> openShizukuInstall(context)
                                }
                            },
                        )

                        StatusRow(
                            title = s("ADB Direto", "Direct ADB", "ADB Directo"),
                            statusText = when (directAdb.status) {
                                DirectAdbStatus.CONNECTED -> "${directAdb.host}:${directAdb.port}"
                                DirectAdbStatus.CONNECTING -> s("Conectando…", "Connecting…", "Conectando…")
                                DirectAdbStatus.PAIRING -> s("Pareando…", "Pairing…", "Emparejando…")
                                DirectAdbStatus.DISCOVERING -> s("Buscando…", "Searching…", "Buscando…")
                                DirectAdbStatus.ERROR -> directAdb.message ?: s("Falha ADB", "ADB failed", "Error ADB")
                                DirectAdbStatus.DISCONNECTED -> s("Desconectado", "Disconnected", "Desconectado")
                            },
                            statusColor = when (directAdb.status) {
                                DirectAdbStatus.CONNECTED -> Color(0xFF4ADE80)
                                DirectAdbStatus.CONNECTING,
                                DirectAdbStatus.PAIRING,
                                DirectAdbStatus.DISCOVERING -> Color(0xFFFBBF24)
                                DirectAdbStatus.ERROR -> Color(0xFFFF6B7A)
                                DirectAdbStatus.DISCONNECTED -> TextSecondary
                            },
                            actionText = if (adbOk) {
                                s("Desconectar", "Disconnect", "Desconectar")
                            } else {
                                s("Conectar", "Connect", "Conectar")
                            },
                            onAction = {
                                if (adbOk) DirectAdbTcpProvider.disconnect() else showAdbDialog = true
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // ---------------------------------------------------- 3. Utilitários rápidos
            SectionLabel(
                text = s("UTILITÁRIOS RÁPIDOS", "QUICK UTILITIES", "UTILIDADES RÁPIDAS"),
                modifier = Modifier.padding(bottom = 8.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassButton(
                    text = s("Lixeira", "Trash", "Papelera"),
                    icon = Icons.Rounded.Delete,
                    contentColor = Color(0xFFFF8A96),
                    onClick = {
                        onOpenTrash()
                        viewModel.hideSheet()
                    },
                    modifier = Modifier.weight(1f),
                )
                GlassButton(
                    text = if (runningTaskCount > 0) {
                        s("Tarefas ($runningTaskCount)", "Tasks ($runningTaskCount)", "Tareas ($runningTaskCount)")
                    } else {
                        s("Tarefas", "Tasks", "Tareas")
                    },
                    icon = Icons.Rounded.Task,
                    onClick = {
                        onOpenTasks()
                        viewModel.hideSheet()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (showAdbDialog) {
        AdbConnectDialog(onDismiss = { showAdbDialog = false })
    }

    pendingDisconnectAccount?.let { acc ->
        GlassDialog(
            onDismiss = { pendingDisconnectAccount = null },
            title = s("Desconectar nuvem?", "Disconnect cloud?", "¿Desconectar nube?"),
            confirmText = s("Desconectar", "Disconnect", "Desconectar"),
            danger = true,
            onConfirm = {
                pendingDisconnectAccount = null
                onDeleteCloudAccount(acc.id)
            },
        ) {
            Text(
                text = s(
                    "Remover \"${acc.displayName}\" do dispositivo? Seus arquivos na nuvem não serão apagados.",
                    "Remove \"${acc.displayName}\" from this device? Your cloud files will not be deleted.",
                    "¿Quitar \"${acc.displayName}\" del dispositivo? Tus archivos en la nube no se borrarán.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
    }
}

private fun providerIcon(provider: CloudProvider): ImageVector = when (provider) {
    CloudProvider.GOOGLE_DRIVE -> Icons.Rounded.CloudQueue
    CloudProvider.ONEDRIVE -> Icons.Rounded.Cloud
    CloudProvider.DROPBOX -> Icons.Rounded.FolderShared
    CloudProvider.WEBDAV -> Icons.Rounded.Dns
    CloudProvider.S3 -> Icons.Rounded.Storage
}

private fun providerColor(provider: CloudProvider): Color = when (provider) {
    CloudProvider.GOOGLE_DRIVE -> Color(0xFF4ADE80)
    CloudProvider.ONEDRIVE -> Color(0xFF38BDF8)
    CloudProvider.DROPBOX -> Color(0xFF60A5FA)
    CloudProvider.WEBDAV -> Color(0xFFA78BFA)
    CloudProvider.S3 -> Color(0xFFFBBF24)
}

private fun providerLabel(provider: CloudProvider): String = when (provider) {
    CloudProvider.GOOGLE_DRIVE -> "Google Drive"
    CloudProvider.ONEDRIVE -> "OneDrive"
    CloudProvider.DROPBOX -> "Dropbox"
    CloudProvider.WEBDAV -> "WebDAV"
    CloudProvider.S3 -> "S3 Compatible"
}

private fun openShizukuInstall(context: Context) {
    val pkg = "moe.shizuku.manager"
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.dev"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(market) }
        .onFailure { runCatching { context.startActivity(web) } }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier,
    )
}

@Composable
private fun CompactShortcutChip(
    icon: ImageVector,
    tint: Color,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .liquidGlass(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            color = TextPrimary,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StatusPillDot(label: String, active: Boolean) {
    val dotColor = if (active) Color(0xFF4ADE80) else TextSecondary.copy(alpha = 0.45f)
    Row(
        modifier = Modifier
            .background(dotColor.copy(alpha = if (active) 0.14f else 0.08f), RoundedCornerShape(50))
            .border(1.dp, dotColor.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(6.dp).background(dotColor, CircleShape))
        Text(
            text = label,
            color = if (active) Color(0xFF4ADE80) else TextSecondary,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun StorageRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .liquidGlass(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(tint.copy(alpha = 0.14f), CircleShape)
                .border(1.dp, tint.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                title,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            trailing()
        } else {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = TextSecondary.copy(alpha = 0.5f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun StatusRow(
    title: String,
    statusText: String,
    statusColor: Color,
    actionText: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .padding(end = 10.dp),
        ) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(6.dp)
                        .background(statusColor, CircleShape),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    statusText,
                    color = statusColor,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        GlassButton(
            text = actionText,
            onClick = onAction,
        )
    }
}
