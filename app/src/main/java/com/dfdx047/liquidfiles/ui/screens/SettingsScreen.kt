package com.dfdx047.liquidfiles.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import com.dfdx047.liquidfiles.BuildConfig
import com.dfdx047.liquidfiles.data.settings.AccentColor
import com.dfdx047.liquidfiles.data.settings.AppThemeMode
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.settings.StartupFolder
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.frostedScrollEdge
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.theme.DeepBackground
import com.dfdx047.liquidfiles.ui.theme.DeepSurface
import com.dfdx047.liquidfiles.ui.theme.LiquidCyan
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.SynthElectricViolet
import com.dfdx047.liquidfiles.ui.theme.SynthMagenta
import com.dfdx047.liquidfiles.ui.theme.SynthNight
import com.dfdx047.liquidfiles.ui.theme.SynthNightSurface
import com.dfdx047.liquidfiles.ui.theme.SynthNeonCyan
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

/**
 * Tela de Configurações (PT-BR): Aparência com prévia dos 3 temas, cor de
 * destaque personalizada + Material You (Android 12+), pasta inicial,
 * arquivos ocultos por padrão e a seção Sobre com os links do projeto.
 */
@Composable
fun SettingsScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val settings by SettingsRepository.settings.collectAsState()
    val palette = LocalLiquidPalette.current
    val scrollState = rememberScrollState()
    val downloadsPath = remember {
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
    }
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // ------------------------------------------------------------ top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Voltar",
                onClick = onClose,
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
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Configurações",
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // ------------------------------------------------------------ conteúdo
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .frostedScrollEdge(scrollState)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 150.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // ------------------------------------------------ Aparência
                SectionLabel("APARÊNCIA — TEMA")

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        ThemePreviewCard(
                            mode = mode,
                            selected = settings.themeMode == mode,
                            accent = palette.accent,
                            accentHex = settings.accent.corHex,
                            onClick = { SettingsRepository.setThemeMode(mode) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Cor de destaque (somente no tema Sólido)
                if (settings.themeMode == AppThemeMode.SOLID) {
                    LiquidGlassCard(shape = RoundedCornerShape(20.dp)) {
                        Column {
                            Text(
                                text = "Cor de destaque",
                                color = TextPrimary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = if (settings.materialYou && supportsDynamic) {
                                    "Material You está ativo — desative para escolher a cor."
                                } else {
                                    "Escolha a cor principal da interface (tema Sólido)."
                                },
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val enabled = !(settings.materialYou && supportsDynamic)
                                AccentColor.entries.forEach { accent ->
                                    AccentDot(
                                        accent = accent,
                                        selected = settings.accent == accent,
                                        enabled = enabled,
                                        onClick = { SettingsRepository.setAccent(accent) },
                                    )
                                }
                            }
                        }
                    }
                }

                SwitchRow(
                    title = "Material You (Cores Dinâmicas)",
                    subtitle = if (supportsDynamic) {
                        "No tema Sólido, usa as cores do papel de parede do sistema (Android 12+)."
                    } else {
                        "Indisponível neste aparelho (requer Android 12+)."
                    },
                    checked = settings.materialYou && supportsDynamic,
                    enabled = supportsDynamic,
                    onCheckedChange = { SettingsRepository.setMaterialYou(it) },
                )

                // ------------------------------------------------ Arquivos
                SectionLabel("ARQUIVOS")

                LiquidGlassCard(shape = RoundedCornerShape(20.dp)) {
                    Column {
                        Text(
                            text = "Pasta inicial ao abrir o app",
                            color = TextPrimary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.height(6.dp))
                        StartupOptionRow(
                            icon = Icons.Rounded.PhoneAndroid,
                            title = "Armazenamento Interno",
                            subtitle = "/storage/emulated/0",
                            selected = settings.startupFolder == StartupFolder.INTERNAL,
                            onClick = { SettingsRepository.setStartupFolder(StartupFolder.INTERNAL) },
                        )
                        StartupOptionRow(
                            icon = Icons.Rounded.Download,
                            title = "Downloads",
                            subtitle = downloadsPath,
                            selected = settings.startupFolder == StartupFolder.DOWNLOADS,
                            onClick = { SettingsRepository.setStartupFolder(StartupFolder.DOWNLOADS) },
                        )
                        StartupOptionRow(
                            icon = Icons.Rounded.History,
                            title = "Última pasta aberta",
                            subtitle = settings.lastOpenedPath ?: "Nenhuma pasta aberta ainda",
                            selected = settings.startupFolder == StartupFolder.LAST_OPENED,
                            onClick = { SettingsRepository.setStartupFolder(StartupFolder.LAST_OPENED) },
                        )
                    }
                }

                SwitchRow(
                    title = "Mostrar arquivos ocultos",
                    subtitle = "Itens iniciados por “.” visíveis por padrão nas abas.",
                    checked = settings.showHiddenByDefault,
                    onCheckedChange = { SettingsRepository.setShowHiddenByDefault(it) },
                )

                // ------------------------------------------------ Sobre
                SectionLabel("SOBRE")

                AboutCard(context)

                AboutLinkRow(
                    icon = Icons.Rounded.Code,
                    tint = Color(0xFFC9D1D9),
                    title = "GitHub",
                    subtitle = "github.com/dfdx047",
                    url = "https://github.com/dfdx047",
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
                    title = "Ko-fi — Apoiar o projeto",
                    subtitle = "ko-fi.com/dfdx047",
                    url = "https://ko-fi.com/dfdx047",
                )
            }
        }
    }
}

// ---------------------------------------------------------------------- helpers

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp, bottom = 0.dp),
    )
}

/** Cartão de prévia dos temas (miniatura do visual de cada modo). */
@Composable
private fun ThemePreviewCard(
    mode: AppThemeMode,
    selected: Boolean,
    accent: Color,
    accentHex: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                when (mode) {
                    AppThemeMode.LIQUID_GLASS -> Brush.verticalGradient(listOf(DeepBackground, DeepSurface))
                    AppThemeMode.SOLID -> Brush.verticalGradient(listOf(Color(0xFF0A0A0E), Color(0xFF101014)))
                    AppThemeMode.SYNTHWAVE -> Brush.verticalGradient(listOf(SynthNight, SynthNightSurface))
                }
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) accent else Color.White.copy(alpha = 0.10f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    when (mode) {
                        AppThemeMode.LIQUID_GLASS -> Brush.verticalGradient(listOf(Color(0xFF081020), Color(0xFF0B1020)))
                        AppThemeMode.SOLID -> Brush.verticalGradient(listOf(Color(0xFF08080C), Color(0xFF08080C)))
                        AppThemeMode.SYNTHWAVE -> Brush.verticalGradient(listOf(Color(0xFF120826), SynthNight))
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (mode) {
                AppThemeMode.LIQUID_GLASS -> {
                    // brilho ciano + mini card de vidro
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .size(40.dp)
                            .background(
                                Brush.radialGradient(
                                    0f to LiquidCyan.copy(alpha = 0.5f),
                                    1f to Color.Transparent,
                                )
                            )
                    )
                    Box(
                        Modifier
                            .size(width = 46.dp, height = 22.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                    )
                }
                AppThemeMode.SOLID -> {
                    Row(
                        modifier = Modifier
                            .size(width = 46.dp, height = 22.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1A1A21))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(9.dp).background(Color(accentHex), CircleShape))
                        Spacer(Modifier.width(5.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .background(Color.White.copy(alpha = 0.15f), CircleShape)
                        )
                    }
                }
                AppThemeMode.SYNTHWAVE -> {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(44.dp)
                            .background(
                                Brush.radialGradient(
                                    0f to SynthMagenta.copy(alpha = 0.4f),
                                    1f to Color.Transparent,
                                )
                            )
                    )
                    Box(
                        Modifier
                            .size(width = 46.dp, height = 22.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(SynthNightSurface)
                            .border(
                                1.dp,
                                Brush.horizontalGradient(listOf(SynthMagenta, SynthNeonCyan)),
                                RoundedCornerShape(8.dp),
                            )
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(3.dp))
            }
            Text(
                text = mode.rotulo,
                color = if (selected) accent else TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Círculo clicável da paleta de cor de destaque. */
@Composable
private fun AccentDot(
    accent: AccentColor,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val color = Color(accent.corHex)
    val onColor = if (color.luminance() > 0.5f) Color.Black.copy(alpha = 0.75f) else Color.White
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (enabled) color else color.copy(alpha = 0.3f))
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = when {
                    !enabled -> Color.White.copy(alpha = 0.08f)
                    selected -> TextPrimary
                    else -> Color.White.copy(alpha = 0.20f)
                },
                shape = CircleShape,
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected && enabled) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = accent.rotulo,
                tint = onColor,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/** Linha com switch (Material 3) dentro de um card de vidro. */
@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val palette = LocalLiquidPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        ) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.accent,
                checkedTrackColor = palette.accent.copy(alpha = 0.40f),
                checkedBorderColor = palette.accent,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = Color.White.copy(alpha = 0.10f),
                uncheckedBorderColor = Color.White.copy(alpha = 0.25f),
            ),
        )
    }
}

/** Opção de pasta inicial com rádio circular. */
@Composable
private fun StartupOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .border(
                    width = if (selected) 2.dp else 1.5.dp,
                    color = if (selected) palette.accent else Color.White.copy(alpha = 0.30f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    Modifier
                        .size(11.dp)
                        .background(palette.accent, CircleShape)
                )
            }
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) palette.accent else TextSecondary,
            modifier = Modifier
                .padding(start = 12.dp)
                .size(17.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        ) {
            Text(
                text = title,
                color = if (selected) TextPrimary else TextSecondary,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                color = TextSecondary.copy(alpha = 0.8f),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Cartão "Sobre": ícone do app, nome, versão dinâmica e crédito. */
@Composable
private fun AboutCard(context: Context) {
    val palette = LocalLiquidPalette.current
    val appIcon = remember {
        runCatching {
            context.packageManager.getApplicationIcon(context.packageName).toImageBitmapSafe()
        }.getOrNull()
    }
    LiquidGlassCard(shape = RoundedCornerShape(22.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(Color.White.copy(alpha = 0.06f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (appIcon != null) {
                        Image(
                            bitmap = appIcon,
                            contentDescription = "Ícone do app",
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.WaterDrop,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = "LiquidFiles",
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Versão ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Gerenciador de arquivos com visual Liquid Glass: navegue, organize, " +
                    "compacte, extraia e instale apps — com Root, Shizuku ou SAF. " +
                    "Seus arquivos nunca saem do aparelho.",
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Desenvolvido por DFD / dfdx047",
                color = palette.accent,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** Linha clicável de link (GitHub/YouTube/Discord/Ko-fi) que abre no navegador. */
@Composable
private fun AboutLinkRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
            contentDescription = "Abrir no navegador",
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