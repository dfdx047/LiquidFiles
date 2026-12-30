// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

/**
 * Diálogo unificado "Adicionar Armazenamento" para conectar DocumentsProvider/SAF,
 * conta em Nuvem, servidor de Rede Local ou fixar pasta local personalizada.
 */
@Composable
fun AddStorageDialog(
    onDismiss: () -> Unit,
    onPickDocumentsProvider: () -> Unit,
    onAddCloud: () -> Unit,
    onOpenNetwork: () -> Unit,
    onCustomizeShortcuts: () -> Unit,
) {
    GlassDialog(
        onDismiss = onDismiss,
        title = s("Adicionar Armazenamento", "Add Storage", "Añadir Almacenamiento"),
        confirmText = s("Fechar", "Close", "Cerrar"),
        dismissText = s("Cancelar", "Cancel", "Cancelar"),
        onConfirm = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = s(
                    "Escolha o tipo de origem para montar no LiquidFiles:",
                    "Choose the source type to mount in LiquidFiles:",
                    "Elige el tipo de origen para montar en LiquidFiles:",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )

            StorageOptionCard(
                icon = Icons.Rounded.FolderOpen,
                tint = Color(0xFF60A5FA),
                title = s("DocumentsProvider / SAF", "DocumentsProvider / SAF", "DocumentsProvider / SAF"),
                subtitle = s(
                    "Termux, emuladores, apps injetados ou cartão SD",
                    "Termux, emulators, injected apps, or SD card",
                    "Termux, emuladores, apps inyectadas o tarjeta SD",
                ),
                onClick = {
                    onDismiss()
                    onPickDocumentsProvider()
                },
            )

            StorageOptionCard(
                icon = Icons.Rounded.Cloud,
                tint = Color(0xFF818CF8),
                title = s("Nuvem", "Cloud Storage", "Nube"),
                subtitle = "Google Drive · OneDrive · Dropbox · WebDAV · S3",
                onClick = {
                    onDismiss()
                    onAddCloud()
                },
            )

            StorageOptionCard(
                icon = Icons.Rounded.Wifi,
                tint = Color(0xFF34D399),
                title = s("Rede Local (SMB / FTP)", "Local Network (SMB / FTP)", "Red local (SMB / FTP)"),
                subtitle = s(
                    "Conectar PC/NAS ou iniciar servidor Wi-Fi",
                    "Connect PC/NAS or start Wi-Fi server",
                    "Conectar PC/NAS o iniciar servidor Wi-Fi",
                ),
                onClick = {
                    onDismiss()
                    onOpenNetwork()
                },
            )

            StorageOptionCard(
                icon = Icons.Rounded.CreateNewFolder,
                tint = Color(0xFFFBBF24),
                title = s("Atalho de Pasta", "Folder Shortcut", "Atajo de Carpeta"),
                subtitle = s(
                    "Fixar ou personalizar atalhos nos armazenamentos",
                    "Pin or customize shortcuts in storages",
                    "Fijar o personalizar atajos en almacenamientos",
                ),
                onClick = {
                    onDismiss()
                    onCustomizeShortcuts()
                },
            )
        }
    }
}

@Composable
private fun StorageOptionCard(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(tint.copy(alpha = 0.14f), CircleShape)
                .border(1.dp, tint.copy(alpha = 0.36f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = TextPrimary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = TextSecondary.copy(alpha = 0.55f),
            modifier = Modifier.size(18.dp),
        )
    }
}
