package com.dfdx047.liquidfiles.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Task
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.ExternalStorage
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbStatus
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbTcpProvider
import com.dfdx047.liquidfiles.data.backend.adb.PrivilegedShellRouter
import com.dfdx047.liquidfiles.data.backend.root.RootStatus
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuStatus
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.service.LocalNetworkServerService
import com.dfdx047.liquidfiles.ui.FileManagerViewModel
import com.dfdx047.liquidfiles.ui.RootUiState
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.dialogs.AdbConnectDialog
import com.dfdx047.liquidfiles.ui.dialogs.GlassProgressBar
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.dfdx047.liquidfiles.ui.theme.LiquidViolet
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

/**
 * Gaveta "Armazenamentos & Modos" em vidro fosco: internos, root, Shizuku,
 * SAF e status ao vivo dos privilégios.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageModeSheet(
    ui: RootUiState,
    viewModel: FileManagerViewModel,
    onMountSaf: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenTasks: () -> Unit = {},
    onOpenNetwork: () -> Unit = {},
    onOpenSafFolder: (uri: String) -> Unit = {},
    onPickSafFolder: () -> Unit = { viewModel.hideSheet(); onMountSaf() },
) {
    val context = LocalContext.current
    val palette = LocalLiquidPalette.current
    val settings by SettingsRepository.settings.collectAsState()
    val directAdb by DirectAdbTcpProvider.state.collectAsState()
    val ftpServer by LocalNetworkServerService.state.collectAsState()
    var showAdbDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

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
            Text(
                text = s("Armazenamentos & Modos", "Storage & Modes", "Almacenamiento y Modos"),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
            Spacer(Modifier.height(14.dp))

            // ---------------------------------------------------- armazenamentos
            SectionLabel(s("ARMAZENAMENTOS", "STORAGE", "ALMACENAMIENTO"))

            // Resumo de espaço interno (movido do topo de FilesScreen)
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

            // Volumes removíveis detectados (SD Card / USB OTG)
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

            StorageRow(
                icon = Icons.Rounded.Shield,
                tint = Color(0xFFFBBF24),
                title = s("Raiz do Sistema  /", "System Root  /", "Raíz del sistema  /"),
                subtitle = if (ui.rootStatus == RootStatus.ACTIVE) {
                    s("Root ativo — tocar para abrir", "Root active — tap to open", "Root activo — tocar para abrir")
                } else {
                    s(
                        "Requer root (Magisk / KernelSU / APatch)",
                        "Requires root (Magisk / KernelSU / APatch)",
                        "Requiere root (Magisk / KernelSU / APatch)",
                    )
                },
                onClick = {
                    viewModel.openRootTab()
                    viewModel.hideSheet()
                },
            )

            val androidSubProvider = PrivilegedShellRouter.bestAvailable()?.displayName
                ?: s("Shizuku, ADB Direto ou Root", "Shizuku, Direct ADB, or Root", "Shizuku, ADB Directo o Root")
            StorageRow(
                icon = Icons.Rounded.Android,
                tint = LiquidViolet,
                title = "/Android/data",
                subtitle = androidSubProvider,
                onClick = {
                    viewModel.openAndroidPrivilegedTab("data")
                    viewModel.hideSheet()
                },
            )

            StorageRow(
                icon = Icons.Rounded.Android,
                tint = LiquidViolet,
                title = "/Android/obb",
                subtitle = androidSubProvider,
                onClick = {
                    viewModel.openAndroidPrivilegedTab("obb")
                    viewModel.hideSheet()
                },
            )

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
                        "Conectar a PC/NAS ou compartilhar aparelho via Wi-Fi",
                        "Connect to PC/NAS or share device over Wi-Fi",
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

            // ---------------------------------------------------- pastas SAF conectadas (fonte única)
            SectionLabel(s("PASTAS SAF CONECTADAS", "CONNECTED SAF FOLDERS", "CARPETAS SAF CONECTADAS"))

            if (settings.safFolders.isEmpty()) {
                Text(
                    text = s(
                        "Nenhuma pasta conectada. Monte pastas de apps (Termux, emuladores, Android/obb) ou cartões SD via SAF.",
                        "No folder connected. Mount app folders (Termux, emulators, Android/obb) or SD cards via SAF.",
                        "Ninguna carpeta conectada. Monta carpetas de apps (Termux, emuladores, Android/obb) o tarjetas SD vía SAF.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            } else {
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
                                    contentDescription = s(
                                        "Desconectar pasta SAF",
                                        "Disconnect SAF folder",
                                        "Desconectar carpeta SAF",
                                    ),
                                    tint = TextSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            GlassButton(
                text = s("Conectar pasta SAF", "Connect SAF folder", "Conectar carpeta SAF"),
                onClick = {
                    viewModel.hideSheet()
                    onPickSafFolder()
                },
                icon = Icons.Rounded.Add,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(20.dp))

            // ---------------------------------------------------- fase 2: central de biblioteca
            SectionLabel(s("BIBLIOTECA", "LIBRARY", "BIBLIOTECA"))

            StorageRow(
                icon = Icons.Rounded.Apps,
                tint = Color(0xFF4ADE80),
                title = s("Biblioteca & Apps", "Library & Apps", "Biblioteca y Apps"),
                subtitle = s(
                    "Apps, Imagens, Vídeos e Documentos",
                    "Apps, Images, Videos, and Documents",
                    "Apps, Imágenes, Vídeos y Documentos",
                ),
                onClick = {
                    onOpenApps()
                    viewModel.hideSheet()
                },
            )

            Spacer(Modifier.height(16.dp))

            // ---------------------------------------------------- configurações
            SectionLabel("APP")

            StorageRow(
                icon = Icons.Rounded.Settings,
                tint = MaterialTheme.colorScheme.primary,
                title = s("Configurações", "Settings", "Ajustes"),
                subtitle = s(
                    "Temas, pasta inicial, arquivos ocultos e Sobre",
                    "Themes, startup folder, hidden files, and About",
                    "Temas, carpeta inicial, archivos ocultos y Acerca de",
                ),
                onClick = {
                    onOpenSettings()
                    viewModel.hideSheet()
                },
            )

            StorageRow(
                icon = Icons.Rounded.Task,
                tint = MaterialTheme.colorScheme.primary,
                title = s("Tarefas em segundo plano", "Background Tasks", "Tareas en segundo plano"),
                subtitle = s(
                    "Progresso, fila e histórico de operações",
                    "Operation progress, queue, and history",
                    "Progreso, cola e historial de operaciones",
                ),
                onClick = {
                    onOpenTasks()
                    viewModel.hideSheet()
                },
            )

            StorageRow(
                icon = Icons.Rounded.Delete,
                tint = Color(0xFFFF8A96),
                title = s("Lixeira", "Trash", "Papelera"),
                subtitle = s(
                    "Restaurar ou excluir definitivamente os arquivos excluídos",
                    "Restore or permanently delete removed files",
                    "Restaurar o eliminar definitivamente archivos borrados",
                ),
                onClick = {
                    onOpenTrash()
                    viewModel.hideSheet()
                },
            )

            Spacer(Modifier.height(16.dp))

            // ---------------------------------------------------- privilégios
            SectionLabel(s("PRIVILÉGIOS — STATUS AO VIVO", "PRIVILEGES — LIVE STATUS", "PRIVILEGIOS — ESTADO EN VIVO"))

            StatusRow(
                title = "Root",
                statusText = when (ui.rootStatus) {
                    RootStatus.ACTIVE -> s("Ativo (uid 0)", "Active (uid 0)", "Activo (uid 0)")
                    RootStatus.AVAILABLE -> s("Disponível — aguardando concessão", "Available — awaiting grant", "Disponible — esperando permiso")
                    RootStatus.UNAVAILABLE -> s("Indisponível", "Unavailable", "No disponible")
                    RootStatus.UNKNOWN -> s("Verificando…", "Checking…", "Comprobando…")
                },
                statusColor = when (ui.rootStatus) {
                    RootStatus.ACTIVE -> Color(0xFF4ADE80)
                    RootStatus.AVAILABLE -> Color(0xFFFBBF24)
                    RootStatus.UNAVAILABLE -> Color(0xFFFF6B7A)
                    RootStatus.UNKNOWN -> TextSecondary
                },
                actionText = if (ui.rootStatus == RootStatus.ACTIVE) {
                    s("Abrir /", "Open /", "Abrir /")
                } else {
                    s("Ativar root", "Enable root", "Activar root")
                },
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
                    ShizukuStatus.NOT_RUNNING -> s("Inativo — servidor parado", "Inactive — server stopped", "Inactivo — servidor detenido")
                    ShizukuStatus.NOT_INSTALLED -> s("Não instalado", "Not installed", "No instalado")
                },
                statusColor = when (sz.status) {
                    ShizukuStatus.CONNECTED -> Color(0xFF4ADE80)
                    ShizukuStatus.NEED_PERMISSION -> Color(0xFFFBBF24)
                    else -> Color(0xFFFF6B7A)
                },
                actionText = when (sz.status) {
                    ShizukuStatus.CONNECTED -> s("Verificar", "Verify", "Verificar")
                    ShizukuStatus.NEED_PERMISSION -> s("Conceder permissão", "Grant permission", "Conceder permiso")
                    ShizukuStatus.NOT_RUNNING -> s("Abrir Shizuku", "Open Shizuku", "Abrir Shizuku")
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
                title = s("ADB Direto (Sem Fio / Local)", "Direct ADB (Wireless / Local)", "ADB Directo (Inalámbrico / Local)"),
                statusText = when (directAdb.status) {
                    DirectAdbStatus.CONNECTED ->
                        s(
                            "Conectado (${directAdb.host}:${directAdb.port} · uid ${directAdb.uid})",
                            "Connected (${directAdb.host}:${directAdb.port} · uid ${directAdb.uid})",
                            "Conectado (${directAdb.host}:${directAdb.port} · uid ${directAdb.uid})",
                        )
                    DirectAdbStatus.CONNECTING -> s("Conectando…", "Connecting…", "Conectando…")
                    DirectAdbStatus.PAIRING -> s("Pareando…", "Pairing…", "Emparejando…")
                    DirectAdbStatus.DISCOVERING -> s("Buscando serviço sem fio…", "Searching wireless service…", "Buscando servicio inalámbrico…")
                    DirectAdbStatus.ERROR -> directAdb.message ?: s("Falha na conexão ADB", "ADB connection failed", "Error en la conexión ADB")
                    DirectAdbStatus.DISCONNECTED -> s(
                        "Desconectado — Wireless / tcpip 5555",
                        "Disconnected — Wireless / tcpip 5555",
                        "Desconectado — Wireless / tcpip 5555",
                    )
                },
                statusColor = when (directAdb.status) {
                    DirectAdbStatus.CONNECTED -> Color(0xFF4ADE80)
                    DirectAdbStatus.CONNECTING,
                    DirectAdbStatus.PAIRING,
                    DirectAdbStatus.DISCOVERING -> Color(0xFFFBBF24)
                    DirectAdbStatus.ERROR -> Color(0xFFFF6B7A)
                    DirectAdbStatus.DISCONNECTED -> TextSecondary
                },
                actionText = if (directAdb.status == DirectAdbStatus.CONNECTED) {
                    s("Desconectar", "Disconnect", "Desconectar")
                } else {
                    s("Conectar", "Connect", "Conectar")
                },
                onAction = {
                    if (directAdb.status == DirectAdbStatus.CONNECTED) {
                        DirectAdbTcpProvider.disconnect()
                    } else {
                        showAdbDialog = true
                    }
                },
            )
        }
    }

    if (showAdbDialog) {
        AdbConnectDialog(onDismiss = { showAdbDialog = false })
    }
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
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 8.dp),
    )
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
            .padding(vertical = 4.dp)
            .liquidGlass(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .background(tint.copy(alpha = 0.14f), CircleShape)
                .border(1.dp, tint.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(
                subtitle,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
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
            .padding(vertical = 4.dp)
            .liquidGlass(RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .padding(end = 10.dp),
        ) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.bodyLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(7.dp)
                        .background(statusColor, CircleShape),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    statusText,
                    color = statusColor,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        GlassButton(
            text = actionText,
            onClick = onAction,
        )
    }
}