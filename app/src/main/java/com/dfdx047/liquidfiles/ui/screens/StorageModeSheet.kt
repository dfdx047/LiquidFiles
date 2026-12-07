package com.dfdx047.liquidfiles.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbStatus
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbTcpProvider
import com.dfdx047.liquidfiles.data.backend.adb.PrivilegedShellRouter
import com.dfdx047.liquidfiles.data.backend.root.RootStatus
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuStatus
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.ui.FileManagerViewModel
import com.dfdx047.liquidfiles.ui.RootUiState
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.dialogs.AdbConnectDialog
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
    onOpenSafFolder: (uri: String) -> Unit = {},
    onPickSafFolder: () -> Unit = onMountSaf,
) {
    val context = LocalContext.current
    val palette = LocalLiquidPalette.current
    val settings by SettingsRepository.settings.collectAsState()
    val directAdb by DirectAdbTcpProvider.state.collectAsState()
    var showAdbDialog by remember { mutableStateOf(false) }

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
                text = "Armazenamentos & Modos",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )
            Spacer(Modifier.height(14.dp))

            // ---------------------------------------------------- armazenamentos
            SectionLabel("ARMAZENAMENTOS")

            StorageRow(
                icon = Icons.Rounded.PhoneAndroid,
                tint = MaterialTheme.colorScheme.primary,
                title = "Armazenamento Interno",
                subtitle = "/storage/emulated/0",
                onClick = {
                    val existing = ui.tabs.firstOrNull { it.mode == BackendMode.LOCAL }
                    if (existing != null) viewModel.switchTab(existing.id)
                    else viewModel.addTab(BackendMode.LOCAL, null)
                    viewModel.hideSheet()
                },
            )

            StorageRow(
                icon = Icons.Rounded.Shield,
                tint = Color(0xFFFBBF24),
                title = "Raiz do Sistema  /",
                subtitle = if (ui.rootStatus == RootStatus.ACTIVE) "Root ativo — tocar para abrir"
                else "Requer root (Magisk / KernelSU / APatch)",
                onClick = {
                    viewModel.openRootTab()
                    viewModel.hideSheet()
                },
            )

            val androidSubProvider = PrivilegedShellRouter.bestAvailable()?.displayName
                ?: "Shizuku, ADB Direto ou Root"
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

            ui.safRoots.forEach { root ->
                StorageRow(
                    icon = Icons.Rounded.Folder,
                    tint = Color(0xFF60A5FA),
                    title = root.displayName,
                    subtitle = "Pasta SAF montada",
                    onClick = {
                        val existing = ui.tabs.firstOrNull {
                            it.mode == BackendMode.SAF && it.safRootId == root.id
                        }
                        if (existing != null) viewModel.switchTab(existing.id)
                        else viewModel.addTab(BackendMode.SAF, root.id, "")
                        viewModel.hideSheet()
                    },
                    trailing = {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable { viewModel.removeSafRoot(root.id) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Desmontar",
                                tint = TextSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    },
                )
            }

            Spacer(Modifier.height(10.dp))

            GlassButton(
                text = "Montar pasta SAF",
                onClick = onMountSaf,
                icon = Icons.Rounded.Add,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(20.dp))

            // ---------------------------------------------------- pastas de apps (SAF)
            SectionLabel("PASTAS DE APPS (SAF)")

            if (settings.safFolders.isEmpty()) {
                Text(
                    text = "Nenhuma pasta conectada. Conecte pastas do Termux, emuladores ou outros apps via SAF.",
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
                                    .clickable { SettingsRepository.removeSafFolder(folder.uri) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remover pasta SAF",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        },
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            GlassButton(
                text = "+ Conectar pasta de app (Termux / Emuladores)",
                onClick = {
                    viewModel.hideSheet()
                    onPickSafFolder()
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(20.dp))

            // ---------------------------------------------------- fase 2: apps
            SectionLabel("APPS")

            StorageRow(
                icon = Icons.Rounded.Apps,
                tint = Color(0xFF4ADE80),
                title = "Apps Instalados",
                subtitle = "Backup de APK, desinstalar, limpar cache e info",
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
                title = "Configurações",
                subtitle = "Temas, pasta inicial, arquivos ocultos e Sobre",
                onClick = {
                    onOpenSettings()
                    viewModel.hideSheet()
                },
            )

            StorageRow(
                icon = Icons.Rounded.Delete,
                tint = Color(0xFFFF8A96),
                title = "Lixeira",
                subtitle = "Restaurar ou excluir definitivamente os arquivos excluídos",
                onClick = {
                    onOpenTrash()
                    viewModel.hideSheet()
                },
            )

            Spacer(Modifier.height(16.dp))

            // ---------------------------------------------------- privilégios
            SectionLabel("PRIVILÉGIOS — STATUS AO VIVO")

            StatusRow(
                title = "Root",
                statusText = when (ui.rootStatus) {
                    RootStatus.ACTIVE -> "Ativo (uid 0)"
                    RootStatus.AVAILABLE -> "Disponível — aguardando concessão"
                    RootStatus.UNAVAILABLE -> "Indisponível"
                    RootStatus.UNKNOWN -> "Verificando…"
                },
                statusColor = when (ui.rootStatus) {
                    RootStatus.ACTIVE -> Color(0xFF4ADE80)
                    RootStatus.AVAILABLE -> Color(0xFFFBBF24)
                    RootStatus.UNAVAILABLE -> Color(0xFFFF6B7A)
                    RootStatus.UNKNOWN -> TextSecondary
                },
                actionText = if (ui.rootStatus == RootStatus.ACTIVE) "Abrir /" else "Ativar root",
                onAction = { viewModel.openRootTab(); viewModel.hideSheet() },
            )

            val sz = ui.shizukuState
            StatusRow(
                title = "Shizuku / ADB",
                statusText = when (sz.status) {
                    ShizukuStatus.CONNECTED ->
                        if (sz.isRootPrivilege) "Conectado (root)" else "Conectado (ADB · uid 2000)"
                    ShizukuStatus.NEED_PERMISSION -> "Sem permissão"
                    ShizukuStatus.NOT_RUNNING -> "Inativo — servidor parado"
                    ShizukuStatus.NOT_INSTALLED -> "Não instalado"
                },
                statusColor = when (sz.status) {
                    ShizukuStatus.CONNECTED -> Color(0xFF4ADE80)
                    ShizukuStatus.NEED_PERMISSION -> Color(0xFFFBBF24)
                    else -> Color(0xFFFF6B7A)
                },
                actionText = when (sz.status) {
                    ShizukuStatus.CONNECTED -> "Verificar"
                    ShizukuStatus.NEED_PERMISSION -> "Conceder permissão"
                    ShizukuStatus.NOT_RUNNING -> "Abrir Shizuku"
                    ShizukuStatus.NOT_INSTALLED -> "Instalar"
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
                title = "ADB Direto (Sem Fio / Local)",
                statusText = when (directAdb.status) {
                    DirectAdbStatus.CONNECTED ->
                        "Conectado (${directAdb.host}:${directAdb.port} · uid ${directAdb.uid})"
                    DirectAdbStatus.CONNECTING -> "Conectando…"
                    DirectAdbStatus.PAIRING -> "Pareando…"
                    DirectAdbStatus.DISCOVERING -> "Buscando serviço sem fio…"
                    DirectAdbStatus.ERROR -> directAdb.message ?: "Falha na conexão ADB"
                    DirectAdbStatus.DISCONNECTED -> "Desconectado — Wireless / tcpip 5555"
                },
                statusColor = when (directAdb.status) {
                    DirectAdbStatus.CONNECTED -> Color(0xFF4ADE80)
                    DirectAdbStatus.CONNECTING,
                    DirectAdbStatus.PAIRING,
                    DirectAdbStatus.DISCOVERING -> Color(0xFFFBBF24)
                    DirectAdbStatus.ERROR -> Color(0xFFFF6B7A)
                    DirectAdbStatus.DISCONNECTED -> TextSecondary
                },
                actionText = if (directAdb.status == DirectAdbStatus.CONNECTED) "Desconectar" else "Conectar",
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