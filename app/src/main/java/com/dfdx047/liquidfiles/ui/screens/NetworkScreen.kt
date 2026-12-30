// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.dfdx047.liquidfiles.data.network.DiscoveredHost
import com.dfdx047.liquidfiles.data.network.FtpFileBackend
import com.dfdx047.liquidfiles.data.network.LanScanner
import com.dfdx047.liquidfiles.data.network.NetworkProtocol
import com.dfdx047.liquidfiles.data.network.NetworkServer
import com.dfdx047.liquidfiles.data.network.NetworkStore
import com.dfdx047.liquidfiles.data.network.SmbFileBackend
import com.dfdx047.liquidfiles.data.network.defaultPortFor
import com.dfdx047.liquidfiles.service.LocalNetworkServerService
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.GlassPill
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.dialogs.DialogScrollContent
import com.dfdx047.liquidfiles.ui.dialogs.GlassDialog
import com.dfdx047.liquidfiles.ui.dialogs.GlassTextField
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Tela de Rede Local (SMB / FTP / FTPS):
 *  - Compartilhar este aparelho na rede Wi-Fi via Servidor FTP embutido;
 *  - Conexões salvas para PC, NAS ou outros celulares;
 *  - Scanner automático da sub-rede Wi-Fi (LAN).
 */
@Composable
fun NetworkScreen(
    onClose: () -> Unit,
    onConnectServer: (NetworkServer) -> Unit,
    onDeleteServer: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalLiquidPalette.current

    val servers by NetworkStore.servers.collectAsState()
    val serverState by LocalNetworkServerService.state.collectAsState()

    var dialogDraft by remember { mutableStateOf<NetworkServer?>(null) }
    var editingExisting by remember { mutableStateOf(false) }

    var ftpAnonymous by remember { mutableStateOf(serverState.anonymous) }
    var ftpPortText by remember { mutableStateOf(serverState.port.toString()) }
    var ftpRootPath by remember { mutableStateOf(serverState.rootPath) }

    var scanning by remember { mutableStateOf(false) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    val discoveredHosts = remember { mutableStateListOf<DiscoveredHost>() }

    var bannerMessage by remember { mutableStateOf<String?>(null) }

    fun showBanner(text: String) {
        bannerMessage = text
        scope.launch {
            delay(2500)
            if (bannerMessage == text) bannerMessage = null
        }
    }

    fun startFtpServerNow() {
        val port = ftpPortText.trim().toIntOrNull()?.coerceIn(1024, 65535) ?: 2121
        ftpPortText = port.toString()
        LocalNetworkServerService.startServer(
            context = context,
            rootPath = ftpRootPath,
            port = port,
            anonymous = ftpAnonymous,
        )
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        startFtpServerNow()
    }

    fun toggleFtpServer(enable: Boolean) {
        if (!enable) {
            LocalNetworkServerService.stopServer(context)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startFtpServerNow()
        }
    }

    fun startLanScan() {
        scanJob?.cancel()
        discoveredHosts.clear()
        scanning = true
        scanJob = scope.launch {
            try {
                LanScanner.scanSubnet(context).collect { host ->
                    if (discoveredHosts.none { it.ip == host.ip }) {
                        discoveredHosts.add(host)
                    }
                }
            } finally {
                scanning = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { scanJob?.cancel() }
    }

    BackHandler {
        onClose()
    }

    val downloadsPath = remember {
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // ------------------------------------------------ topo
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = s("Voltar", "Back", "Volver"),
                    onClick = onClose,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .liquidGlass(RoundedCornerShape(50))
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Lan,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = s("Rede Local", "Local Network", "Red local"),
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
                GlassIconButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = s("Nova conexão", "New connection", "Nueva conexión"),
                    onClick = {
                        editingExisting = false
                        dialogDraft = NetworkServer(
                            name = "",
                            protocol = NetworkProtocol.SMB,
                            host = "",
                            port = 445,
                        )
                    },
                    tint = palette.accent,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // ------------------------------------------------ 1. Compartilhar este aparelho
                NetworkSectionTitle(
                    s(
                        "COMPARTILHAR ESTE APARELHO (SERVIDOR FTP)",
                        "SHARE THIS DEVICE (FTP SERVER)",
                        "COMPARTIR ESTE DISPOSITIVO (SERVIDOR FTP)",
                    ),
                )

                LiquidGlassCard(
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(
                                        (if (serverState.running) Color(0xFF34D399) else palette.accent)
                                            .copy(alpha = 0.14f),
                                        CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Wifi,
                                    contentDescription = null,
                                    tint = if (serverState.running) Color(0xFF34D399) else palette.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = s("Servidor FTP via Wi-Fi", "Wi-Fi FTP Server", "Servidor FTP por Wi-Fi"),
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = if (serverState.running) {
                                        s(
                                            "Ativo · ${serverState.activeConnections} conexão(ões)",
                                            "Running · ${serverState.activeConnections} connection(s)",
                                            "Activo · ${serverState.activeConnections} conexión(es)",
                                        )
                                    } else {
                                        s(
                                            "Acesse arquivos deste aparelho no PC ou em outro celular",
                                            "Access this device's files from a PC or another phone",
                                            "Accede a los archivos desde tu PC u otro teléfono",
                                        )
                                    },
                                    color = if (serverState.running) Color(0xFF34D399) else TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            Switch(
                                checked = serverState.running,
                                onCheckedChange = { toggleFtpServer(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF34D399),
                                    checkedTrackColor = Color(0xFF34D399).copy(alpha = 0.35f),
                                    checkedBorderColor = Color(0xFF34D399),
                                ),
                            )
                        }

                        serverState.error?.let { err ->
                            Text(
                                text = err,
                                color = Color(0xFFFF8A96),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }

                        if (serverState.running && serverState.url.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF34D399).copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                                    .border(1.dp, Color(0xFF34D399).copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = serverState.url,
                                        color = Color(0xFF34D399),
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    val credsText = if (serverState.anonymous) {
                                        s("Acesso anônimo habilitado", "Anonymous access enabled", "Acceso anónimo habilitado")
                                    } else {
                                        s(
                                            "Usuário: ${serverState.username} · Senha: ${serverState.password}",
                                            "User: ${serverState.username} · Password: ${serverState.password}",
                                            "Usuario: ${serverState.username} · Contraseña: ${serverState.password}",
                                        )
                                    }
                                    Text(
                                        text = credsText,
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }
                                GlassIconButton(
                                    icon = Icons.Rounded.ContentCopy,
                                    contentDescription = s("Copiar endereço", "Copy address", "Copiar dirección"),
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("FTP URL", serverState.url))
                                        showBanner(
                                            tr(
                                                "Endereço copiado: ${serverState.url}",
                                                "Copied: ${serverState.url}",
                                                "Copiado: ${serverState.url}",
                                            ),
                                        )
                                    },
                                    size = 36.dp,
                                    tint = Color(0xFF34D399),
                                )
                            }
                        }

                        // Opções de compartilhamento (pasta raiz, porta, anônimo)
                        if (!serverState.running) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GlassChip(
                                    text = s("Pasta: Interno", "Root: Internal", "Raíz: Interno"),
                                    selected = ftpRootPath == "/storage/emulated/0",
                                    onClick = { ftpRootPath = "/storage/emulated/0" },
                                )
                                GlassChip(
                                    text = s("Pasta: Downloads", "Root: Downloads", "Raíz: Descargas"),
                                    selected = ftpRootPath == downloadsPath,
                                    onClick = { ftpRootPath = downloadsPath },
                                )
                                GlassChip(
                                    text = if (ftpAnonymous) {
                                        s("Anônimo: Sim", "Anonymous: Yes", "Anónimo: Sí")
                                    } else {
                                        s("Anônimo: Não", "Anonymous: No", "Anónimo: No")
                                    },
                                    selected = ftpAnonymous,
                                    onClick = { ftpAnonymous = !ftpAnonymous },
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = s("Porta FTP:", "FTP Port:", "Puerto FTP:"),
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                GlassTextField(
                                    value = ftpPortText,
                                    onValueChange = { ftpPortText = it.filter { ch -> ch.isDigit() }.take(5) },
                                    placeholder = "2121",
                                    modifier = Modifier.width(100.dp),
                                )
                            }
                        }
                    }
                }

                // ------------------------------------------------ 2. Conexões salvas
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NetworkSectionTitle(
                        s(
                            "CONEXÕES SALVAS (PC / NAS / CELULARES)",
                            "SAVED CONNECTIONS (PC / NAS / PHONES)",
                            "CONEXIONES GUARDADAS (PC / NAS / TELÉFONOS)",
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }

                if (servers.isEmpty()) {
                    LiquidGlassCard(
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(16.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = s(
                                    "Nenhum servidor configurado. Adicione um computador Windows/macOS/Linux (SMB), NAS ou servidor FTP/FTPS.",
                                    "No servers saved yet. Add a Windows/macOS/Linux share (SMB), NAS, or FTP/FTPS server.",
                                    "No hay servidores guardados. Agrega un PC (SMB), NAS o servidor FTP/FTPS.",
                                ),
                                color = TextSecondary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            GlassButton(
                                text = s("Nova Conexão", "New Connection", "Nueva Conexión"),
                                icon = Icons.Rounded.Add,
                                onClick = {
                                    editingExisting = false
                                    dialogDraft = NetworkServer(
                                        name = "",
                                        protocol = NetworkProtocol.SMB,
                                        host = "",
                                        port = 445,
                                    )
                                },
                                fill = true,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                } else {
                    servers.forEach { server ->
                        SavedServerCard(
                            server = server,
                            onConnect = { onConnectServer(server) },
                            onEdit = {
                                editingExisting = true
                                dialogDraft = server
                            },
                            onDelete = {
                                NetworkStore.delete(context, server.id)
                                onDeleteServer(server.id)
                            },
                        )
                    }
                    GlassButton(
                        text = s("Nova Conexão", "New Connection", "Nueva Conexión"),
                        icon = Icons.Rounded.Add,
                        onClick = {
                            editingExisting = false
                            dialogDraft = NetworkServer(
                                name = "",
                                protocol = NetworkProtocol.SMB,
                                host = "",
                                port = 445,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // ------------------------------------------------ 3. Buscar na rede LAN
                NetworkSectionTitle(
                    s("BUSCAR NA REDE (LAN)", "DISCOVER ON NETWORK (LAN)", "BUSCAR EN LA RED (LAN)"),
                )

                LiquidGlassCard(
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = s("Scanner de dispositivos Wi-Fi", "Wi-Fi Device Scanner", "Escáner de red Wi-Fi"),
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = if (scanning) {
                                        s("Procurando portas SMB (445) e FTP (21/2121)…", "Scanning SMB (445) & FTP (21/2121) ports…", "Buscando puertos SMB (445) y FTP (21/2121)…")
                                    } else {
                                        s("Detecta PCs, roteadores e celulares na mesma rede", "Detects PCs, routers, and phones on the same Wi-Fi", "Detecta PCs, routers y teléfonos en el mismo Wi-Fi")
                                    },
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            if (scanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = palette.accent,
                                )
                                Spacer(Modifier.width(8.dp))
                                GlassButton(
                                    text = s("Parar", "Stop", "Detener"),
                                    icon = Icons.Rounded.Stop,
                                    onClick = {
                                        scanJob?.cancel()
                                        scanning = false
                                    },
                                )
                            } else {
                                GlassButton(
                                    text = s("Escanear", "Scan", "Escanear"),
                                    icon = Icons.Rounded.Radar,
                                    onClick = { startLanScan() },
                                    fill = true,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }

                        if (discoveredHosts.isEmpty() && !scanning) {
                            Text(
                                text = s(
                                    "Toque em Escanear para localizar dispositivos na rede local.",
                                    "Tap Scan to find devices on your local network.",
                                    "Toca Escanear para localizar dispositivos en la red local.",
                                ),
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        } else {
                            discoveredHosts.forEach { host ->
                                DiscoveredHostCard(
                                    host = host,
                                    onSelectProtocol = { protocol, port ->
                                        editingExisting = false
                                        dialogDraft = NetworkServer(
                                            name = host.hostname.takeIf { it != host.ip } ?: host.ip,
                                            protocol = protocol,
                                            host = host.ip,
                                            port = port,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }

        // ------------------------------------------------ Toast banner
        AnimatedVisibility(
            visible = bannerMessage != null,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            bannerMessage?.let { msg ->
                GlassPill(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp)) {
                    Text(msg, color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }

    dialogDraft?.let { initial ->
        AddNetworkServerDialog(
            initial = initial,
            isEdit = editingExisting,
            onDismiss = { dialogDraft = null },
            onSave = { saved ->
                NetworkStore.save(context, saved)
                dialogDraft = null
                showBanner(
                    tr(
                        "Conexão \"${saved.name}\" salva",
                        "Connection \"${saved.name}\" saved",
                        "Conexión \"${saved.name}\" guardada",
                    ),
                )
            },
        )
    }
}

@Composable
private fun NetworkSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun SavedServerCard(
    server: NetworkServer,
    onConnect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val protoColor = when (server.protocol) {
        NetworkProtocol.SMB -> Color(0xFF38BDF8)
        NetworkProtocol.FTP -> Color(0xFF34D399)
        NetworkProtocol.FTPS -> Color(0xFFA78BFA)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(18.dp))
            .clickable(onClick = onConnect)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(protoColor.copy(alpha = 0.14f), CircleShape)
                .border(1.dp, protoColor.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (server.protocol == NetworkProtocol.SMB) Icons.Rounded.FolderShared else Icons.Rounded.Computer,
                contentDescription = null,
                tint = protoColor,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = server.name.ifBlank { server.host },
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    modifier = Modifier
                        .background(protoColor.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = server.protocol.name,
                        color = protoColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Text(
                text = server.summarySubtitle(),
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        GlassIconButton(
            icon = Icons.Rounded.Edit,
            contentDescription = s("Editar", "Edit", "Editar"),
            onClick = onEdit,
            size = 34.dp,
        )
        Spacer(Modifier.width(4.dp))
        GlassIconButton(
            icon = Icons.Rounded.Delete,
            contentDescription = s("Excluir", "Delete", "Eliminar"),
            onClick = onDelete,
            size = 34.dp,
            tint = Color(0xFFFF8A96),
        )
    }
}

@Composable
private fun DiscoveredHostCard(
    host: DiscoveredHost,
    onSelectProtocol: (NetworkProtocol, Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(14.dp))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Router,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = host.hostname,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (host.hostname != host.ip) {
                Text(
                    text = host.ip,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (host.smbOpen) {
                GlassChip(
                    text = "SMB :445",
                    onClick = { onSelectProtocol(NetworkProtocol.SMB, 445) },
                )
            }
            host.ftpPorts.forEach { port ->
                GlassChip(
                    text = "FTP :$port",
                    onClick = { onSelectProtocol(NetworkProtocol.FTP, port) },
                )
            }
        }
    }
}

@Composable
private fun AddNetworkServerDialog(
    initial: NetworkServer,
    isEdit: Boolean,
    onDismiss: () -> Unit,
    onSave: (NetworkServer) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val palette = LocalLiquidPalette.current

    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var protocol by remember(initial.id) { mutableStateOf(initial.protocol) }
    var host by remember(initial.id) { mutableStateOf(initial.host) }
    var portText by remember(initial.id) { mutableStateOf(initial.port.toString()) }
    var shareName by remember(initial.id) { mutableStateOf(initial.shareName) }
    var basePath by remember(initial.id) { mutableStateOf(initial.basePath) }
    var anonymous by remember(initial.id) { mutableStateOf(initial.anonymous) }
    var username by remember(initial.id) { mutableStateOf(initial.username) }
    var password by remember(initial.id) { mutableStateOf(initial.password) }

    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    fun buildCandidate(): NetworkServer {
        val cleanHost = host.trim()
        val parsedPort = portText.trim().toIntOrNull()?.coerceIn(1, 65535) ?: defaultPortFor(protocol)
        return NetworkServer(
            id = if (isEdit) initial.id else UUID.randomUUID().toString(),
            name = name.trim().ifBlank { cleanHost },
            protocol = protocol,
            host = cleanHost,
            port = parsedPort,
            shareName = shareName.trim(),
            basePath = basePath.trim(),
            username = username.trim(),
            password = password,
            anonymous = anonymous,
        )
    }

    val valid = host.trim().isNotEmpty() &&
        (portText.trim().toIntOrNull() in 1..65535) &&
        (protocol != NetworkProtocol.SMB || shareName.trim().isNotEmpty())

    GlassDialog(
        onDismiss = onDismiss,
        title = if (isEdit) {
            s("Editar conexão", "Edit connection", "Editar conexión")
        } else {
            s("Nova conexão de rede", "New network connection", "Nueva conexión de red")
        },
        confirmText = s("Salvar", "Save", "Guardar"),
        confirmEnabled = valid,
        onConfirm = { if (valid) onSave(buildCandidate()) },
    ) {
        DialogScrollContent {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                NetworkProtocol.entries.forEach { p ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        GlassChip(
                            text = p.name,
                            selected = protocol == p,
                            onClick = {
                                val oldDefault = defaultPortFor(protocol).toString()
                                protocol = p
                                if (portText == oldDefault || portText.isBlank()) {
                                    portText = defaultPortFor(p).toString()
                                }
                                testResult = null
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            GlassTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = s("Nome (opcional, ex.: PC Casa)", "Display name (optional)", "Nombre (opcional)"),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassTextField(
                    value = host,
                    onValueChange = { host = it; testResult = null },
                    placeholder = s("Host ou IP (ex.: 192.168.1.10)", "Host or IP", "Host o IP"),
                    modifier = Modifier.weight(1f),
                )
                GlassTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5); testResult = null },
                    placeholder = s("Porta", "Port", "Puerto"),
                    modifier = Modifier.width(86.dp),
                )
            }
            if (protocol == NetworkProtocol.SMB) {
                Spacer(Modifier.height(8.dp))
                GlassTextField(
                    value = shareName,
                    onValueChange = { shareName = it; testResult = null },
                    placeholder = s("Compartilhamento SMB (obrigatório, ex.: Public)", "SMB Share Name (required)", "Recurso compartido SMB (obligatorio)"),
                )
            }
            Spacer(Modifier.height(8.dp))
            GlassTextField(
                value = basePath,
                onValueChange = { basePath = it },
                placeholder = s("Subpasta inicial (opcional)", "Initial subfolder (optional)", "Subcarpeta inicial (opcional)"),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { anonymous = !anonymous; testResult = null }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = s("Acesso anônimo / convidado", "Anonymous / guest login", "Acceso anónimo / invitado"),
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = anonymous,
                    onCheckedChange = { anonymous = it; testResult = null },
                    colors = SwitchDefaults.colors(checkedThumbColor = palette.accent),
                )
            }
            if (!anonymous) {
                Spacer(Modifier.height(6.dp))
                GlassTextField(
                    value = username,
                    onValueChange = { username = it; testResult = null },
                    placeholder = s("Usuário", "Username", "Usuario"),
                )
                Spacer(Modifier.height(8.dp))
                GlassTextField(
                    value = password,
                    onValueChange = { password = it; testResult = null },
                    placeholder = s("Senha", "Password", "Contraseña"),
                )
            }

            Spacer(Modifier.height(10.dp))
            GlassButton(
                text = if (testing) {
                    s("Testando…", "Testing…", "Probando…")
                } else {
                    s("Testar Conexão", "Test Connection", "Probar conexión")
                },
                enabled = valid && !testing,
                onClick = {
                    val candidate = buildCandidate()
                    testing = true
                    testResult = null
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            if (candidate.protocol == NetworkProtocol.SMB) {
                                val b = SmbFileBackend(candidate)
                                try {
                                    b.testConnection()
                                } finally {
                                    b.close()
                                }
                            } else {
                                val b = FtpFileBackend(candidate)
                                try {
                                    b.testConnection()
                                } finally {
                                    b.close()
                                }
                            }
                        }
                        testing = false
                        testResult = res.fold(
                            onSuccess = {
                                true to tr("Conexão bem-sucedida", "Connection successful", "Conexión exitosa")
                            },
                            onFailure = { err ->
                                false to (err.message ?: tr("Falha na conexão", "Connection failed", "Error de conexión"))
                            },
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            testResult?.let { (ok, message) ->
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = if (ok) Color(0xFF4ADE80) else Color(0xFFFF8A96),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = message,
                        color = if (ok) Color(0xFF4ADE80) else Color(0xFFFF8A96),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}
