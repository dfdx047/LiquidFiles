// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbStatus
import com.dfdx047.liquidfiles.data.backend.adb.DirectAdbTcpProvider
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private enum class AdbConnectMode { WIRELESS, LOCAL_TCP }

/**
 * Diálogo compacto para parear/conectar o provedor embutido [DirectAdbTcpProvider]
 * em Depuração Sem Fio (Android 11+) ou ADB Local (`127.0.0.1:5555`).
 */
@Composable
fun AdbConnectDialog(
    onDismiss: () -> Unit,
    onConnected: () -> Unit = {},
) {
    val adbState by DirectAdbTcpProvider.state.collectAsState()
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(AdbConnectMode.WIRELESS) }
    var host by remember { mutableStateOf(adbState.host.ifBlank { "127.0.0.1" }) }
    var tcpPort by remember { mutableStateOf(if (adbState.port > 0) adbState.port.toString() else "5555") }
    var pairingPort by remember { mutableStateOf("") }
    var pairingCode by remember { mutableStateOf("") }
    var connectPort by remember { mutableStateOf("") }

    DisposableEffect(mode) {
        if (mode == AdbConnectMode.WIRELESS) {
            DirectAdbTcpProvider.startDiscovery()
        }
        onDispose {
            DirectAdbTcpProvider.stopDiscovery()
        }
    }

    LaunchedEffect(adbState.discoveredPairingPort) {
        val p = adbState.discoveredPairingPort
        if (p != null && pairingPort.isBlank()) pairingPort = p.toString()
    }
    LaunchedEffect(adbState.discoveredConnectPort) {
        val p = adbState.discoveredConnectPort
        if (p != null && connectPort.isBlank()) connectPort = p.toString()
    }

    val busy = adbState.status == DirectAdbStatus.CONNECTING || adbState.status == DirectAdbStatus.PAIRING

    GlassDialog(
        onDismiss = onDismiss,
        title = s("Conectar ADB Direto", "Connect Direct ADB", "Conectar ADB Directo"),
        confirmText = if (adbState.status == DirectAdbStatus.CONNECTED) {
            s("Concluído", "Done", "Listo")
        } else {
            s("Conectar", "Connect", "Conectar")
        },
        confirmEnabled = !busy,
        dismissText = s("Fechar", "Close", "Cerrar"),
        onConfirm = {
            if (adbState.status == DirectAdbStatus.CONNECTED) {
                onConnected()
                onDismiss()
            } else if (mode == AdbConnectMode.LOCAL_TCP) {
                val p = tcpPort.trim().toIntOrNull() ?: 5555
                scope.launch {
                    DirectAdbTcpProvider.connectLocal(host.trim(), p).onSuccess {
                        onConnected()
                        onDismiss()
                    }
                }
            } else {
                val p = connectPort.trim().toIntOrNull() ?: return@GlassDialog
                scope.launch {
                    DirectAdbTcpProvider.connectWireless(host.trim(), p).onSuccess {
                        onConnected()
                        onDismiss()
                    }
                }
            }
        },
    ) {
        DialogScrollContent {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(
                    text = s("ADB Sem Fio", "Wireless ADB", "ADB Inalámbrico"),
                    selected = mode == AdbConnectMode.WIRELESS,
                    onClick = { mode = AdbConnectMode.WIRELESS },
                )
                GlassChip(
                    text = s("ADB Local (TCP)", "Local ADB (TCP)", "ADB Local (TCP)"),
                    selected = mode == AdbConnectMode.LOCAL_TCP,
                    onClick = { mode = AdbConnectMode.LOCAL_TCP },
                )
            }

            Spacer(Modifier.height(12.dp))

            if (mode == AdbConnectMode.WIRELESS) {
                Text(
                    text = s(
                        "1. Ative Depuração Sem Fio nas Opções do Desenvolvedor e toque em Parear com código.",
                        "1. Enable Wireless Debugging in Developer Options and tap Pair device with pairing code.",
                        "1. Activa Depuración inalámbrica en Opciones de desarrollador y toca Emparejar dispositivo con código.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    GlassTextField(
                        value = pairingPort,
                        onValueChange = { pairingPort = it.filter(Char::isDigit).take(5) },
                        placeholder = s("Porta pareamento", "Pairing port", "Puerto emparej."),
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    GlassTextField(
                        value = pairingCode,
                        onValueChange = { pairingCode = it.filter(Char::isDigit).take(6) },
                        placeholder = s("Código 6 dígitos", "6-digit code", "Código 6 dígitos"),
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                GlassButton(
                    text = if (adbState.status == DirectAdbStatus.PAIRING) {
                        s("Pareando…", "Pairing…", "Emparejando…")
                    } else {
                        s("Parear", "Pair", "Emparejar")
                    },
                    enabled = !busy && pairingPort.toIntOrNull() != null && pairingCode.length == 6,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val pp = pairingPort.trim().toIntOrNull() ?: return@GlassButton
                        scope.launch {
                            DirectAdbTcpProvider.pairWireless(host.trim(), pp, pairingCode.trim())
                                .onSuccess {
                                    if (DirectAdbTcpProvider.isAvailable()) {
                                        onConnected()
                                        onDismiss()
                                    }
                                }
                        }
                    },
                )

                Spacer(Modifier.height(12.dp))
                Text(
                    text = s(
                        "2. Conectar via TLS (porta exibida na tela de Depuração Sem Fio):",
                        "2. Connect via TLS (port shown on Wireless Debugging screen):",
                        "2. Conectar vía TLS (puerto mostrado en Depuración inalámbrica):",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    GlassTextField(
                        value = host,
                        onValueChange = { host = it },
                        placeholder = "127.0.0.1",
                        modifier = Modifier.weight(1.2f),
                    )
                    Spacer(Modifier.width(8.dp))
                    GlassTextField(
                        value = connectPort,
                        onValueChange = { connectPort = it.filter(Char::isDigit).take(5) },
                        placeholder = s("Porta TLS", "TLS port", "Puerto TLS"),
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Text(
                    text = s(
                        "Compatível com adb tcpip 5555, LADB, Brevent ou Termux ADB.",
                        "Compatible with adb tcpip 5555, LADB, Brevent, or Termux ADB.",
                        "Compatible con adb tcpip 5555, LADB, Brevent o Termux ADB.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    GlassTextField(
                        value = host,
                        onValueChange = { host = it },
                        placeholder = "Host (127.0.0.1)",
                        modifier = Modifier.weight(1.4f),
                    )
                    Spacer(Modifier.width(8.dp))
                    GlassTextField(
                        value = tcpPort,
                        onValueChange = { tcpPort = it.filter(Char::isDigit).take(5) },
                        placeholder = "5555",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            adbState.message?.takeIf { it.isNotBlank() }?.let { msg ->
                Spacer(Modifier.height(10.dp))
                val msgColor = when (adbState.status) {
                    DirectAdbStatus.CONNECTED -> Color(0xFF4ADE80)
                    DirectAdbStatus.ERROR -> Color(0xFFFF8A96)
                    else -> TextSecondary
                }
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = msgColor,
                )
            }
        }
    }
}
