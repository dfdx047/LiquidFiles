// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.BuildConfig
import com.dfdx047.liquidfiles.data.update.AppUpdater
import com.dfdx047.liquidfiles.data.update.UpdateCheckResult
import com.dfdx047.liquidfiles.data.update.UpdateInfo
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.frostedScrollEdge
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.components.rememberAutoHideTracker
import com.dfdx047.liquidfiles.ui.dialogs.UpdateDialog
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.launch

/**
 * Sub-tela "Sobre o LiquidFiles": ícone do app, nome, versão dinâmica
 * (BuildConfig), crédito DFD / dfdx047 e os 4 links do projeto
 * (GitHub, YouTube, Discord e Ko-fi), tudo em PT-BR e Liquid Glass.
 */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalLiquidPalette.current
    val scrollState = rememberScrollState()
    val tracker = rememberAutoHideTracker()
    var pendingUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    // Botão físico/gesto de voltar fecha a sub-tela e volta para Configurações
    // — nunca sai do aplicativo
    BackHandler { onBack() }
    val appIcon = remember {
        runCatching {
            context.packageManager.getApplicationIcon(context.packageName).toImageBitmapSafe()
        }.getOrNull()
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            // Container pai acompanha o conteúdo sem "pulo seco"
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                )
            ),
    ) {
        // ------------------------------------------------------------ top bar
        // Recolhe/estende com mola + fade ao rolar (sem salto seco no conteúdo)
        AnimatedVisibility(
            visible = tracker.visible,
            enter = expandVertically(
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            ) + fadeIn(tween(220)),
            exit = shrinkVertically(
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            ) + fadeOut(tween(180)),
        ) {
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
                    onClick = onBack,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .liquidGlass(RoundedCornerShape(50)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WaterDrop,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = s("Sobre o LiquidFiles", "About LiquidFiles", "Acerca de LiquidFiles"),
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // ------------------------------------------------------------ conteúdo
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(tracker)
                    .frostedScrollEdge(scrollState)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(20.dp))
            // Ícone grande do app
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(26.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (appIcon != null) {
                    Image(
                        bitmap = appIcon,
                        contentDescription = s("Ícone do app", "App icon", "Icono de la app"),
                        modifier = Modifier
                            .size(80.dp)
                            .clip(RoundedCornerShape(20.dp)),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.WaterDrop,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(52.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "LiquidFiles",
                color = TextPrimary,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = s(
                    "Versão ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                    "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                    "Versión ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                ),
                color = TextSecondary,
                style = MaterialTheme.typography.labelMedium,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = s(
                    "Desenvolvido por DFD (dfdx047)",
                    "Developed by DFD (dfdx047)",
                    "Desarrollado por DFD (dfdx047)",
                ),
                color = palette.accent,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = s(
                    "Gerenciador de arquivos com visual Liquid Glass: navegue, organize, compacte, extraia e instale apps — com Root, Shizuku ou SAF. Seus arquivos nunca saem do aparelho.",
                    "File manager with a Liquid Glass look: browse, organize, compress, extract, and install apps — with Root, Shizuku, ADB, or SAF. Your files never leave your device.",
                    "Gestor de archivos con estilo Liquid Glass: navega, organiza, comprime, extrae e instala apps — con Root, Shizuku, ADB o SAF. Tus archivos nunca salen del dispositivo.",
                ),
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            val scope = rememberCoroutineScope()
            var checkingUpdate by remember { mutableStateOf(false) }
            var updateMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

            Spacer(Modifier.height(14.dp))
            GlassButton(
                text = if (checkingUpdate) {
                    s("Verificando atualizações…", "Checking for updates…", "Buscando actualizaciones…")
                } else {
                    s("Verificar atualizações agora", "Check for updates now", "Buscar actualizaciones ahora")
                },
                icon = Icons.Rounded.Refresh,
                enabled = !checkingUpdate,
                onClick = {
                    checkingUpdate = true
                    updateMessage = null
                    scope.launch {
                        when (val res = AppUpdater.checkForUpdates(context, respectIgnored = false)) {
                            is UpdateCheckResult.Available -> pendingUpdate = res.info
                            UpdateCheckResult.UpToDate -> updateMessage = true to tr(
                                "Você já está na versão mais recente (v${BuildConfig.VERSION_NAME})",
                                "You are already on the latest version (v${BuildConfig.VERSION_NAME})",
                                "Ya estás en la última versión (v${BuildConfig.VERSION_NAME})",
                            )
                            is UpdateCheckResult.Error -> updateMessage = false to res.message
                        }
                        checkingUpdate = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            updateMessage?.let { (ok, msg) ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = msg,
                    color = if (ok) Color(0xFF4ADE80) else Color(0xFFFF8A96),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(18.dp))

            // ------------------------------------------------------------ links
            AboutLinkRow(
                icon = Icons.Rounded.Code,
                tint = Color(0xFFC9D1D9),
                title = "GitHub · LiquidFiles",
                subtitle = "github.com/${AppUpdater.REPO_OWNER}/${AppUpdater.REPO_NAME}",
                url = AppUpdater.REPO_URL,
            )
            AboutLinkRow(
                icon = Icons.Rounded.PlayArrow,
                tint = Color(0xFFFF4E45),
                title = "YouTube",
                subtitle = "youtube.com/@DFDX47",
                url = "https://www.youtube.com/@DFDX47",
            )
            AboutLinkRow(
                icon = Icons.Rounded.Forum,
                tint = Color(0xFF5865F2),
                title = "Discord",
                subtitle = "discord.gg/nXSANX9V6k",
                url = "https://discord.gg/nXSANX9V6k",
            )
            AboutLinkRow(
                icon = Icons.Rounded.Coffee,
                tint = Color(0xFFFF5E5B),
                title = s(
                    "Ko-fi — Apoiar o projeto",
                    "Ko-fi — Support the project",
                    "Ko-fi — Apoyar el proyecto",
                ),
                subtitle = "ko-fi.com/dfdx047",
                url = "https://ko-fi.com/dfdx047",
            )
            }
        }
    }

    pendingUpdate?.let { info ->
        UpdateDialog(
            info = info,
            onDismiss = { pendingUpdate = null },
        )
    }
}

/** Linha clicável de link (GitHub/YouTube/Discord/Ko-fi) que abre no navegador. */
@Composable
private fun AboutLinkRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    url: String,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(18.dp))
            .clickable { openUrl(context, url) }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(tint.copy(alpha = 0.14f), CircleShape)
                .border(1.dp, tint.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(subtitle, color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        Icon(
            imageVector = Icons.Rounded.OpenInNew,
            contentDescription = s("Abrir no navegador", "Open in browser", "Abrir en el navegador"),
            tint = TextSecondary.copy(alpha = 0.6f),
            modifier = Modifier.size(15.dp),
        )
    }
}

private fun openUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun android.graphics.drawable.Drawable.toImageBitmapSafe(): androidx.compose.ui.graphics.ImageBitmap {
    val w = intrinsicWidth.coerceAtLeast(1)
    val h = intrinsicHeight.coerceAtLeast(1)
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    setBounds(0, 0, w, h)
    draw(canvas)
    return bmp.asImageBitmap()
}