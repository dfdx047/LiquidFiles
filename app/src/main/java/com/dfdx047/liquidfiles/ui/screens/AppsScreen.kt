package com.dfdx047.liquidfiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.apps.AppFilter
import com.dfdx047.liquidfiles.data.apps.InstalledApp
import com.dfdx047.liquidfiles.data.apps.InstalledAppsRepository
import com.dfdx047.liquidfiles.data.formatSize
import com.dfdx047.liquidfiles.ui.AppsUiState
import com.dfdx047.liquidfiles.ui.AppsViewModel
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.GlassPill
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.frostedScrollEdge
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.dialogs.GlassTextField
import com.dfdx047.liquidfiles.ui.i18n.LocalAppLang
import com.dfdx047.liquidfiles.ui.i18n.localizedLabel
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

/**
 * Tela "Apps Instalados": lista em vidro com filtro Usuário/Sistema/Todos,
 * busca instantânea, ícone real, seleção múltipla e ações em lote
 * (Backup APK, Desinstalar, Limpar cache, Info do sistema).
 */
@Composable
fun AppsScreen(
    viewModel: AppsViewModel,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val ui = viewModel.uiState

    // Voltar: limpa a seleção ativa ou fecha a tela e volta para Arquivos —
    // nunca sai do aplicativo
    BackHandler {
        if (ui.selectionMode && ui.selection.isNotEmpty()) {
            viewModel.clearSelection()
        } else {
            onClose()
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // ------------------------------------------------------------ topo
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = s("Apps Instalados", "Installed Apps", "Apps instaladas"),
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (!ui.selectionMode) {
                GlassIconButton(
                    icon = Icons.Rounded.SelectAll,
                    contentDescription = s("Selecionar tudo", "Select all", "Seleccionar todo"),
                    onClick = { viewModel.selectAll() },
                )
            }
        }

        // ------------------------------------------------------------ busca + filtros (empilhados em 2 linhas para zero corte em 360dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassTextField(
                value = ui.query,
                onValueChange = { viewModel.setQuery(it) },
                placeholder = s(
                    "Buscar app ou pacote…",
                    "Search app or package…",
                    "Buscar app o paquete…",
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            val lang = LocalAppLang.current
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AppFilter.entries.forEach { filter ->
                    GlassChip(
                        text = filter.localizedLabel(lang),
                        onClick = { viewModel.setFilter(filter) },
                        selected = ui.filter == filter,
                    )
                }
            }
        }

        // ------------------------------------------------------------ lista
        Box(Modifier.fillMaxSize()) {
            val listState = rememberLazyListState()
            if (ui.apps.isEmpty() && ui.loading) {
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        s("Carregando apps…", "Loading apps…", "Cargando apps…"),
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else if (ui.apps.isEmpty()) {
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LiquidGlassCard(shape = RoundedCornerShape(24.dp), contentPadding = PaddingValues(28.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.Search, null, tint = TextSecondary, modifier = Modifier.size(36.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (ui.query.isNotEmpty()) {
                                    s(
                                        "Nenhum resultado para \"${ui.query}\"",
                                        "No results for \"${ui.query}\"",
                                        "Sin resultados para \"${ui.query}\"",
                                    )
                                } else {
                                    s("Nenhum app", "No apps", "Ninguna app")
                                },
                                color = TextSecondary,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    // Esmaecimento em vidro fosco nas bordas (tema ativo)
                    .frostedScrollEdge(listState),
                state = listState,
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 160.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(ui.apps, key = { it.packageName }) { app ->
                    AppRow(
                        app = app,
                        selected = app.packageName in ui.selection,
                        onTap = {
                            if (ui.selectionMode) viewModel.toggleSelection(app.packageName)
                            else viewModel.openDetails(app.packageName)
                        },
                        onLongPress = { viewModel.toggleSelection(app.packageName) },
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------ barras flutuantes
    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(bottom = 12.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedVisibility(
                visible = ui.message != null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                ui.message?.let { msg ->
                    GlassPill(
                        modifier = Modifier.padding(bottom = 8.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp),
                    ) {
                        Text(msg, color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            AnimatedVisibility(
                visible = ui.selectionMode && ui.selection.isNotEmpty(),
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
            ) {
                GlassPill(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(
                        text = s(
                            "${ui.selection.size} selecionado(s)",
                            "${ui.selection.size} selected",
                            "${ui.selection.size} seleccionado(s)",
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassIconButton(
                            icon = Icons.Rounded.Backup,
                            contentDescription = s("Backup APK", "Backup APK", "Copia de APK"),
                            onClick = { viewModel.backupSelected() },
                            size = 40.dp,
                        )
                        GlassIconButton(
                            icon = Icons.Rounded.Delete,
                            contentDescription = s("Desinstalar", "Uninstall", "Desinstalar"),
                            onClick = { viewModel.uninstallSelected() },
                            size = 40.dp,
                            tint = Color(0xFFFF8A96),
                        )
                        if (ui.isPrivileged) {
                            GlassIconButton(
                                icon = Icons.Rounded.DeleteSweep,
                                contentDescription = s("Limpar cache", "Clear cache", "Limpiar caché"),
                                onClick = { viewModel.clearCacheSelected() },
                                size = 40.dp,
                            )
                        }
                        if (ui.selection.size == 1) {
                            GlassIconButton(
                                icon = Icons.Rounded.Info,
                                contentDescription = s("Info do sistema", "System info", "Info del sistema"),
                                onClick = {
                                    viewModel.openDetails(ui.selection.first())
                                    viewModel.clearSelection()
                                },
                                size = 40.dp,
                            )
                        }
                        GlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = s("Fechar seleção", "Close selection", "Cerrar selección"),
                            onClick = { viewModel.clearSelection() },
                            size = 40.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRow(
    app: InstalledApp,
    selected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    val context = LocalContext.current
    val icon by produceState<android.graphics.drawable.Drawable?>(initialValue = null, app.packageName) {
        value = InstalledAppsRepository.iconFor(context, app.packageName)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f), RoundedCornerShape(18.dp))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                } else {
                    Modifier
                }
            )
            .pointerInput(app.packageName) {
                detectTapGestures(onTap = { onTap() }, onLongPress = { onLongPress() })
            }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                val bitmap = remember(icon) { icon!!.toImageBitmap() }
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Icon(Icons.Rounded.Android, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = app.label,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${app.packageName} · v${app.versionName} · ${formatSize(app.sizeBytes)}" +
                    if (app.splitCount > 0) {
                        " · ${app.splitCount + 1} splits"
                    } else if (app.isSystem) {
                        s(" · Sistema", " · System", " · Sistema")
                    } else {
                        ""
                    },
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Check,
                    null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
/** Drawable → ImageBitmap para exibição via Image. */
private fun android.graphics.drawable.Drawable.toImageBitmap(): androidx.compose.ui.graphics.ImageBitmap {
    val w = intrinsicWidth.coerceAtLeast(1)
    val h = intrinsicHeight.coerceAtLeast(1)
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    setBounds(0, 0, w, h)
    draw(canvas)
    return bmp.asImageBitmap()
}
