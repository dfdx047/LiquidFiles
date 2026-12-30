// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.dialogs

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import java.io.File

/**
 * Diálogo para personalizar atalhos padrão (Interno, Downloads, Documentos,
 * Imagens, Músicas) e gerenciar pastas personalizadas fixadas na barra
 * superior e na gaveta Armazenamentos & Modos.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomizeShortcutsDialog(
    initialDir: String = "/storage/emulated/0",
    onDismiss: () -> Unit,
) {
    val settings by SettingsRepository.settings.collectAsState()
    var showFolderPicker by remember { mutableStateOf(false) }
    var pendingPath by remember { mutableStateOf<String?>(null) }
    var pendingLabel by remember { mutableStateOf("") }

    val builtins = listOf(
        "INTERNAL" to s("Interno", "Internal", "Interno"),
        "DOWNLOADS" to "Downloads",
        "DOCUMENTS" to s("Documentos", "Documents", "Documentos"),
        "PICTURES" to s("Imagens", "Pictures", "Imágenes"),
        "MUSIC" to s("Músicas", "Music", "Música"),
    )

    GlassDialog(
        onDismiss = onDismiss,
        title = s("Personalizar Atalhos", "Customize Shortcuts", "Personalizar Atajos"),
        confirmText = s("Concluir", "Done", "Listo"),
        dismissText = s("Fechar", "Close", "Cerrar"),
        onConfirm = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(),  // rolagem fornecida pelo GlassDialog
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = s("ATALHOS PADRÃO", "DEFAULT SHORTCUTS", "ATAJOS PREDETERMINADOS"),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontWeight = FontWeight.SemiBold,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                builtins.forEach { (key, label) ->
                    val visible = key !in settings.hiddenBuiltinShortcuts
                    GlassChip(
                        text = label,
                        selected = visible,
                        onClick = { SettingsRepository.toggleBuiltinShortcut(key) },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Text(
                text = s("ATALHOS PERSONALIZADOS", "CUSTOM SHORTCUTS", "ATAJOS PERSONALIZADOS"),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontWeight = FontWeight.SemiBold,
            )

            if (settings.customShortcuts.isEmpty()) {
                Text(
                    text = s(
                        "Nenhuma pasta personalizada adicionada ainda.",
                        "No custom folders added yet.",
                        "Aún no hay carpetas personalizadas.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
            } else {
                settings.customShortcuts.forEach { shortcut ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = shortcut.label,
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = shortcut.path,
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { SettingsRepository.removeCustomShortcut(shortcut.id) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = s("Remover", "Remove", "Eliminar"),
                                    tint = Color(0xFFFF8A96),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlassChip(
                                text = s("Atalhos topo", "Top bar", "Barra superior"),
                                selected = shortcut.showInTopBar,
                                onClick = {
                                    SettingsRepository.updateCustomShortcut(
                                        shortcut.copy(showInTopBar = !shortcut.showInTopBar),
                                    )
                                },
                            )
                            GlassChip(
                                text = s("Armazenamentos", "Storages", "Almacenamientos"),
                                selected = shortcut.showInStorageSheet,
                                onClick = {
                                    SettingsRepository.updateCustomShortcut(
                                        shortcut.copy(showInStorageSheet = !shortcut.showInStorageSheet),
                                    )
                                },
                            )
                        }
                    }
                }
            }

            GlassButton(
                text = s("Adicionar pasta personalizada", "Add custom folder", "Añadir carpeta personalizada"),
                icon = Icons.Rounded.Add,
                onClick = { showFolderPicker = true },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (showFolderPicker) {
        FolderPickerDialog(
            initialDir = initialDir,
            onDismiss = { showFolderPicker = false },
            onSelect = { picked ->
                showFolderPicker = false
                pendingPath = picked
                pendingLabel = File(picked).name.ifBlank { picked }
            },
        )
    }

    pendingPath?.let { chosenPath ->
        GlassDialog(
            onDismiss = { pendingPath = null },
            title = s("Nome do atalho", "Shortcut name", "Nombre del atajo"),
            confirmText = s("Adicionar", "Add", "Añadir"),
            confirmEnabled = pendingLabel.isNotBlank(),
            onConfirm = {
                SettingsRepository.addCustomShortcut(
                    label = pendingLabel,
                    path = chosenPath,
                    showInTopBar = true,
                    showInStorageSheet = true,
                )
                pendingPath = null
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = chosenPath,
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                GlassTextField(
                    value = pendingLabel,
                    onValueChange = { pendingLabel = it },
                    placeholder = s("Ex: Emuladores, Projetos…", "e.g. Games, Projects…", "Ej: Juegos, Proyectos…"),
                    onImeDone = {
                        if (pendingLabel.isNotBlank()) {
                            SettingsRepository.addCustomShortcut(pendingLabel, chosenPath)
                            pendingPath = null
                        }
                    },
                )
            }
        }
    }
}
