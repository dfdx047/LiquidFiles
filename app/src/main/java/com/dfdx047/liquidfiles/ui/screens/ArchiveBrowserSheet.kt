package com.dfdx047.liquidfiles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.archive.ArchiveEntry
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.ui.ArchiveBrowserUi
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.GlassPill
import com.dfdx047.liquidfiles.ui.components.frostedScrollEdge
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

/**
 * Navegador interno de arquivos compactados ("Exibir"): lista entradas como se
 * fosse uma pasta, permite navegar entre diretórios internos, selecionar um ou
 * vários itens e extrair apenas a seleção.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveBrowserSheet(
    state: ArchiveBrowserUi,
    onEnter: (String) -> Unit,
    onJumpTo: (String) -> Unit,
    onToggle: (String) -> Unit,
    onExtractSelected: () -> Unit,
    onExtractAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Entradas do diretório atual (filtra por prefixo e profundidade 1)
    val dirEntries = remember2(state) {
        val prefix = state.currentDir
        state.entries
            .filter { it.name.startsWith(prefix) }
            .mapNotNull { child ->
                val rest = child.name.removePrefix(prefix)
                if (rest.isEmpty()) return@mapNotNull null
                val slash = rest.indexOf('/')
                if (slash < 0) {
                    ArchiveEntry(
                        name = rest,
                        size = child.size,
                        compressedSize = child.compressedSize,
                        isDirectory = false,
                        lastModified = child.lastModified,
                    ) to child.name
                } else {
                    ArchiveEntry(
                        name = rest.substring(0, slash),
                        size = -1,
                        isDirectory = true,
                    ) to null
                }
            }
            .distinctBy { it.first.name }
            .sortedWith(
                compareByDescending<Pair<ArchiveEntry, String?>> { it.first.isDirectory }
                    .thenBy { it.first.name.lowercase() }
            )
            .map { it.first }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette.current.surface.copy(alpha = 0.97f),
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
                .height(520.dp)
                .padding(horizontal = 18.dp)
                .navigationBarsPadding()
                .padding(bottom = 14.dp),
        ) {
            Text(
                text = state.entry.name,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // Breadcrumb interno do arquivo
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Crumb("Arquivo", state.currentDir.isEmpty(), onClick = { if (state.currentDir.isNotEmpty()) onJumpTo("") })
                if (state.currentDir.isNotEmpty()) {
                    val segs = state.currentDir.split("/").filter { it.isNotEmpty() }
                    segs.forEachIndexed { i, seg ->
                        Icon(Icons.Rounded.ChevronRight, null, tint = TextSecondary.copy(alpha = 0.5f), modifier = Modifier.size(14.dp))
                        val path = segs.take(i + 1).joinToString("/") + "/"
                        Crumb(seg, i == segs.lastIndex, onClick = { onJumpTo(path) })
                    }
                }
            }

            if (state.loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Carregando…", color = TextSecondary)
                }
            } else if (state.error != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Não foi possível abrir o arquivo", color = Color(0xFFFF6B7A))
                        Text(state.error!!, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            } else if (dirEntries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Pasta vazia", color = TextSecondary)
                }
            } else {
                val listState = rememberLazyListState()
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        // Esmaecimento em vidro fosco nas bordas (tema ativo)
                        .frostedScrollEdge(listState),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(dirEntries, key = { it.name }) { entry ->
                        val fullPath = state.currentDir + entry.name + if (entry.isDirectory) "/" else ""
                        BrowserRow(
                            entry = entry,
                            selected = entry.name in state.selection,
                            onTap = {
                                if (entry.isDirectory) onEnter(fullPath) else onToggle(entry.name)
                            },
                            onLongPress = { onToggle(entry.name) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(
                    text = if (state.selection.isEmpty()) "Extrair tudo" else "Extrair ${state.selection.size} selecionado(s)",
                    onClick = { if (state.selection.isEmpty()) onExtractAll() else onExtractSelected() },
                    fill = true,
                    contentColor = Color(0xFF04222B),
                    modifier = Modifier.weight(1f),
                )
                GlassButton(
                    text = "Fechar",
                    onClick = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun Crumb(label: String, last: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        color = if (last) TextPrimary else TextSecondary,
        fontWeight = if (last) FontWeight.SemiBold else FontWeight.Normal,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        maxLines = 1,
    )
}

@Composable
private fun BrowserRow(
    entry: ArchiveEntry,
    selected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    val iconColor = if (entry.isDirectory) Color(0xFFFCD34D) else MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f), RoundedCornerShape(16.dp))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                } else {
                    Modifier
                }
            )
            .pointerInput(entry.name) {
                detectTapGestures(onTap = { onTap() }, onLongPress = { onLongPress() })
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(iconColor.copy(alpha = 0.13f), CircleShape)
                .border(1.dp, iconColor.copy(alpha = 0.3f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        ) {
            Text(
                text = entry.name,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!entry.isDirectory) {
                Text(
                    text = formatSize(entry.size),
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, null, tint = Color(0xFF04222B), modifier = Modifier.size(14.dp))
            }
        } else if (entry.isDirectory) {
            Icon(Icons.Rounded.ChevronRight, null, tint = TextSecondary.copy(alpha = 0.4f), modifier = Modifier.size(16.dp))
        }
    }
}

/** remember estável para o estado do navegador (evita recálculo a cada recomposição). */
@Composable
private fun <T> remember2(state: ArchiveBrowserUi, calculator: () -> T): T =
    androidx.compose.runtime.remember(state.entries, state.currentDir, calculator)