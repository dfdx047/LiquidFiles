// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.cloud.CloudAccount
import com.dfdx047.liquidfiles.data.cloud.CloudFileBackend
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Seletor rápido de conta e pasta na nuvem para ação "Enviar para a Nuvem",
 * incluindo criação de nova pasta diretamente no destino.
 */
@Composable
fun SendToCloudDialog(
    entries: List<BackendEntry>,
    accounts: List<CloudAccount>,
    onDismiss: () -> Unit,
    onConfirm: (accountId: String, targetDir: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedAccountId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id.orEmpty()) }
    var currentPath by remember(selectedAccountId) { mutableStateOf("/") }
    var folders by remember { mutableStateOf<List<BackendEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var creatingFolder by remember { mutableStateOf(false) }
    var newFolderDraft by remember { mutableStateOf("") }
    var refreshNonce by remember { mutableStateOf(0) }

    val selectedAccount = accounts.firstOrNull { it.id == selectedAccountId }

    LaunchedEffect(selectedAccountId, currentPath, refreshNonce) {
        val acc = accounts.firstOrNull { it.id == selectedAccountId } ?: return@LaunchedEffect
        loading = true
        errorMsg = null
        val res = withContext(Dispatchers.IO) {
            runCatching {
                CloudFileBackend(context, acc).list(currentPath)
                    .filter { it.isDirectory }
                    .sortedBy { it.name.lowercase() }
            }
        }
        loading = false
        res.onSuccess { folders = it }
            .onFailure {
                folders = emptyList()
                errorMsg = it.message ?: "Error"
            }
    }

    GlassDialog(
        onDismiss = onDismiss,
        title = s("Enviar para a Nuvem", "Send to Cloud", "Enviar a la Nube"),
        confirmText = s("Enviar", "Upload", "Subir"),
        confirmEnabled = selectedAccount != null && !loading,
        onConfirm = {
            if (selectedAccount != null) {
                onConfirm(selectedAccount.id, currentPath)
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (entries.size == 1) {
                    s("Item: ${entries.first().name}", "Item: ${entries.first().name}", "Elemento: ${entries.first().name}")
                } else {
                    s("${entries.size} itens selecionados", "${entries.size} items selected", "${entries.size} elementos seleccionados")
                },
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // Contas conectadas
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                accounts.forEach { acc ->
                    GlassChip(
                        text = acc.displayName,
                        selected = acc.id == selectedAccountId,
                        onClick = {
                            if (selectedAccountId != acc.id) {
                                selectedAccountId = acc.id
                                currentPath = "/"
                            }
                        },
                    )
                }
            }

            // Caminho atual + botão voltar + botão "Nova pasta"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (currentPath != "/") {
                    GlassIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = s("Voltar", "Back", "Volver"),
                        onClick = {
                            val parent = currentPath.trimEnd('/').substringBeforeLast('/').ifBlank { "/" }
                            currentPath = parent
                        },
                        size = 34.dp,
                    )
                }
                Text(
                    text = "${selectedAccount?.displayName ?: ""}$currentPath",
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                GlassChip(
                    text = s("Nova pasta", "New folder", "Nueva carpeta"),
                    icon = Icons.Rounded.CreateNewFolder,
                    onClick = {
                        newFolderDraft = ""
                        creatingFolder = !creatingFolder
                    },
                )
            }

            if (creatingFolder && selectedAccount != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassTextField(
                        value = newFolderDraft,
                        onValueChange = { newFolderDraft = it },
                        placeholder = s("Nome da pasta", "Folder name", "Nombre de carpeta"),
                        modifier = Modifier.weight(1f),
                    )
                    GlassChip(
                        text = s("Criar", "Create", "Crear"),
                        enabled = newFolderDraft.isNotBlank() && !loading,
                        onClick = {
                            val name = newFolderDraft.trim()
                            creatingFolder = false
                            loading = true
                            scope.launch {
                                val target = if (currentPath == "/") "/$name" else "${currentPath.trimEnd('/')}/$name"
                                val ok = withContext(Dispatchers.IO) {
                                    runCatching { CloudFileBackend(context, selectedAccount).mkdir(target) }.getOrDefault(false)
                                }
                                loading = false
                                if (ok) {
                                    currentPath = target
                                } else {
                                    errorMsg = tr("Falha ao criar pasta", "Failed to create folder", "Error al crear carpeta")
                                    refreshNonce++
                                }
                            }
                        },
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 240.dp)
                    .liquidGlass(RoundedCornerShape(16.dp))
                    .padding(8.dp),
            ) {
                when {
                    loading -> {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(24.dp)
                                .align(Alignment.Center),
                            strokeWidth = 2.dp,
                        )
                    }
                    errorMsg != null -> {
                        Text(
                            text = errorMsg!!,
                            color = Color(0xFFFF8A96),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    folders.isEmpty() -> {
                        Text(
                            text = s(
                                "Nenhuma subpasta aqui. Os arquivos serão enviados para esta pasta.",
                                "No subfolders here. Files will be uploaded to this folder.",
                                "Sin subcarpetas aquí. Los archivos se subirán a esta carpeta.",
                            ),
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(12.dp),
                        )
                    }
                    else -> {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(folders, key = { it.path }) { folder ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { currentPath = folder.path }
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = Color(0xFF818CF8),
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = folder.name,
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}
