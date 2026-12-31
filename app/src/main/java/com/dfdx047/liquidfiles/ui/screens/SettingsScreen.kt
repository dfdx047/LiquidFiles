// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import android.os.Build
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BorderBottom
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import com.dfdx047.liquidfiles.BuildConfig
import com.dfdx047.liquidfiles.R
import com.dfdx047.liquidfiles.data.backend.DefaultAppStore
import com.dfdx047.liquidfiles.data.settings.AccentColor
import com.dfdx047.liquidfiles.data.settings.AppThemeMode
import com.dfdx047.liquidfiles.data.settings.DetailLevel
import com.dfdx047.liquidfiles.data.settings.FabStyle
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.settings.StartupBehavior
import com.dfdx047.liquidfiles.data.settings.StartupFolder
import com.dfdx047.liquidfiles.data.update.AppUpdater
import com.dfdx047.liquidfiles.data.update.UpdateCheckResult
import com.dfdx047.liquidfiles.data.update.UpdateInfo
import com.dfdx047.liquidfiles.data.update.UpdateNotifier
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.dialogs.UpdateDialog
import kotlinx.coroutines.launch
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.frostedScrollEdge
import com.dfdx047.liquidfiles.ui.components.isCompactHeight
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.components.rememberAutoHideTracker
import com.dfdx047.liquidfiles.ui.i18n.LocalAppLang
import com.dfdx047.liquidfiles.ui.i18n.localizedDescription
import com.dfdx047.liquidfiles.ui.i18n.localizedLabel
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.i18n.xmlString
import com.dfdx047.liquidfiles.ui.theme.DeepBackground
import com.dfdx047.liquidfiles.ui.theme.DeepSurface
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.PureBlack
import com.dfdx047.liquidfiles.ui.theme.SynthMagenta
import com.dfdx047.liquidfiles.ui.theme.SynthNight
import com.dfdx047.liquidfiles.ui.theme.SynthNightSurface
import com.dfdx047.liquidfiles.ui.theme.SynthNeonCyan
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlin.math.roundToInt

/**
 * Tela de Configurações (PT-BR): Aparência com prévia dos 3 temas, cor de
 * destaque personalizada + Material You (Android 12+) — inclusive no Liquid
 * Glass —, Preto Puro (OLED), controles de desfoque/transparência do Liquid
 * Glass, modo compacto da barra superior, menu flutuante (FAB), modo duas
 * abas/painel duplo, margem de espaço livre para extrações, retenção da
 * lixeira, opacidade da barra de tarefas e o card clicável "Sobre o
 * LiquidFiles" que abre a sub-tela dedicada.
 */
@Composable
fun SettingsScreen(
    onClose: () -> Unit,
    onOpenOnboarding: () -> Unit = {},
) {
    var showAbout by remember { mutableStateOf(false) }

    // Pilha de voltar real: "Sobre" fecha primeiro e volta para Configurações;
    // com Configurações aberta, voltar fecha-a e volta para a tela de arquivos
    // — nunca sai do aplicativo.
    BackHandler(enabled = showAbout) { showAbout = false }
    BackHandler(enabled = !showAbout) { onClose() }

    // Transição suave entre Configurações e a sub-tela "Sobre"
    AnimatedContent(
        targetState = showAbout,
        label = "settingsAbout",
        transitionSpec = {
            (
                fadeIn(tween(220)) +
                    slideInVertically(tween(280)) { it / 12 } +
                    scaleIn(tween(220), initialScale = 0.98f)
                ) togetherWith (
                fadeOut(tween(160)) +
                    slideOutVertically(tween(240)) { it / 12 } +
                    scaleOut(tween(160), targetScale = 0.98f)
                )
        },
    ) { about ->
        if (about) {
            AboutScreen(onBack = { showAbout = false })
        } else {
            SettingsBody(
                onClose = onClose,
                onOpenAbout = { showAbout = true },
                onOpenOnboarding = onOpenOnboarding,
            )
        }
    }
}

private enum class SettingsCategory {
    APPEARANCE,
    VIEW_GESTURES,
    TABS_STORAGE,
    SYSTEM,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsBody(
    onClose: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenOnboarding: () -> Unit,
) {
    val settings by SettingsRepository.settings.collectAsState()

    val palette = LocalLiquidPalette.current
    val lang = LocalAppLang.current
    val scrollState = rememberScrollState()
    val tracker = rememberAutoHideTracker()
    val compact = isCompactHeight()
    var selectedCategory by remember { mutableStateOf(SettingsCategory.APPEARANCE) }
    LaunchedEffect(selectedCategory) {
        scrollState.scrollTo(0)
    }
    val updateContext = LocalContext.current
    val updateScope = rememberCoroutineScope()
    var checkingUpdates by remember { mutableStateOf(false) }
    var updateFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var pendingUpdateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    val savedDefaultApps by DefaultAppStore.defaults.collectAsState()
    var defaultsClearedMsg by remember { mutableStateOf<String?>(null) }
    val downloadsPath = remember {
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
    }
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // Paleta e Material You valem para Liquid Glass e Sólido
    val showsAccentPalette = settings.themeMode != AppThemeMode.SYNTHWAVE

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().displayCutoutPadding()) {
        // ------------------------------------------------------------ top bar (auto-ocultável)
        // Recolhe/estende com mola + fade: o conteúdo abaixo desliza sem pulo seco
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
                    .padding(
                        horizontal = if (compact) 10.dp else 14.dp,
                        vertical = if (compact) 3.dp else 8.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = s("Voltar", "Back", "Volver"),
                    onClick = onClose,
                    size = if (compact) 36.dp else 42.dp,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .liquidGlass(RoundedCornerShape(50)),
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (compact) 14.dp else 18.dp,
                            vertical = if (compact) 8.dp else 12.dp,
                        ),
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
                            text = s("Configurações", "Settings", "Ajustes"),
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // ------------------------------------------------------------ categorias
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(
                    horizontal = if (compact) 12.dp else 16.dp,
                    vertical = 6.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                SettingsCategory.APPEARANCE to s("Aparência & Tema", "Appearance & Theme", "Apariencia y Tema"),
                SettingsCategory.VIEW_GESTURES to s("Visualização & Gestos", "View & Gestures", "Vista y Gestos"),
                SettingsCategory.TABS_STORAGE to s("Abas & Armazenamento", "Tabs & Storage", "Pestañas y Almacén"),
                SettingsCategory.SYSTEM to s("Sistema & Idioma", "System & Language", "Sistema e Idioma"),
            ).forEach { (category, label) ->
                GlassChip(
                    text = label,
                    selected = selectedCategory == category,
                    onClick = { selectedCategory = category },
                )
            }
        }

        // ------------------------------------------------------------ conteúdo
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // Container acompanha o conteúdo sem pulo seco ao recolher a barra
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        )
                    )
                    .nestedScroll(tracker)
                    .frostedScrollEdge(scrollState)
                    .verticalScroll(scrollState)
                    .padding(horizontal = if (compact) 12.dp else 16.dp)
                    .padding(bottom = 60.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (selectedCategory) {
                    SettingsCategory.APPEARANCE -> {
                        // ------------------------------------------------ Aparência
                        SectionLabel(s("APARÊNCIA — TEMA", "APPEARANCE — THEME", "APARIENCIA — TEMA"))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        ThemePreviewCard(
                            mode = mode,
                            selected = settings.themeMode == mode,
                            pureBlack = settings.pureBlack,
                            accent = palette.accent,
                            accentHex = settings.accent.corHex,
                            onClick = { SettingsRepository.setThemeMode(mode) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Cor de destaque (Liquid Glass e Sólido)
                if (showsAccentPalette) {
                    LiquidGlassCard(shape = RoundedCornerShape(20.dp)) {
                        Column {
                            Text(
                                text = s("Cor de destaque", "Accent color", "Color de acento"),
                                color = TextPrimary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = if (settings.materialYou && supportsDynamic) {
                                    s(
                                        "Material You está ativo — desative para escolher a cor.",
                                        "Material You is active — turn it off to pick a color.",
                                        "Material You está activo — desactívalo para elegir el color.",
                                    )
                                } else {
                                    s(
                                        "A cor escolhida tinge orbes, brilhos, botões e seleções (Liquid Glass e Sólido).",
                                        "The chosen color tints orbs, highlights, buttons, and selections (Liquid Glass and Solid).",
                                        "El color elegido tiñe orbes, brillos, botones y selecciones (Liquid Glass y Sólido).",
                                    )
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

                // Material You só faz sentido nos temas Sólido e Liquid Glass —
                //some suavemente quando o tema Synthwave está ativo
                AnimatedVisibility(
                    visible = settings.themeMode != AppThemeMode.SYNTHWAVE,
                    enter = expandVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    ) + fadeIn(tween(220)),
                    exit = shrinkVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    ) + fadeOut(tween(180)),
                ) {
                    SwitchRow(
                        title = s(
                            "Material You (Cores Dinâmicas)",
                            "Material You (Dynamic Colors)",
                            "Material You (Colores dinámicos)",
                        ),
                        subtitle = if (supportsDynamic) {
                            s(
                                "Usa as cores do papel de parede do sistema (Android 12+) no Liquid Glass e no tema Sólido.",
                                "Uses your system wallpaper colors (Android 12+) in Liquid Glass and Solid themes.",
                                "Usa los colores del fondo de pantalla del sistema (Android 12+) en los temas Liquid Glass y Sólido.",
                            )
                        } else {
                            s(
                                "Indisponível neste aparelho (requer Android 12+).",
                                "Unavailable on this device (requires Android 12+).",
                                "No disponible en este dispositivo (requiere Android 12+).",
                            )
                        },
                        checked = settings.materialYou && supportsDynamic,
                        enabled = supportsDynamic,
                        onCheckedChange = { SettingsRepository.setMaterialYou(it) },
                    )
                }

                // Preto Puro (OLED): funciona nos 3 temas — fundo #000000 com o
                // vidro/orbes preservados por cima do preto
                SwitchRow(
                    title = s(
                        "Preto Puro (Telas OLED)",
                        "Pure Black (OLED Screens)",
                        "Negro puro (Pantallas OLED)",
                    ),
                    subtitle = s(
                        "Fundo #000000 para economizar energia em telas OLED/AMOLED, mantendo os efeitos de vidro e transparência.",
                        "#000000 background to save power on OLED/AMOLED screens while preserving glass and transparency effects.",
                        "Fondo #000000 para ahorrar energía en pantallas OLED/AMOLED, manteniendo los efectos de vidrio y transparencia.",
                    ),
                    checked = settings.pureBlack,
                    onCheckedChange = { SettingsRepository.setPureBlack(it) },
                )

                // ------------------------------------------------ Liquid Glass (desfoque/transparência)
                AnimatedVisibility(
                    visible = settings.themeMode == AppThemeMode.LIQUID_GLASS,
                    enter = expandVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    ) + fadeIn(tween(220)),
                    exit = shrinkVertically(
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    ) + fadeOut(tween(180)),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel("LIQUID GLASS")

                        LiquidGlassCard(shape = RoundedCornerShape(20.dp)) {
                            Column {
                                // ---- Intensidade do desfoque
                                var blurDraft by remember(settings.liquidBlurIntensity) {
                                    mutableFloatStateOf(settings.liquidBlurIntensity)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = s("Intensidade do Desfoque", "Blur Intensity", "Intensidad del desenfoque"),
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        text = "${(blurDraft * 100).roundToInt()}%",
                                        color = palette.accent,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = s(
                                        "Controla o blur dos orbes do fundo e o brilho das superfícies em vidro (0% a 100%).",
                                        "Controls background orb blur and glass surface glow (0% to 100%).",
                                        "Controla el desenfoque de los orbes del fondo y el brillo de las superficies de vidrio (0% a 100%).",
                                    ),
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Slider(
                                    value = blurDraft,
                                    onValueChange = { blurDraft = it },
                                    onValueChangeFinished = { SettingsRepository.setLiquidBlurIntensity(blurDraft) },
                                    valueRange = 0f..1f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = palette.accent,
                                        activeTrackColor = palette.accent,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                                    ),
                                )
                                Row {
                                    Text(
                                        text = "0%",
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        text = "100%",
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }

                                Spacer(Modifier.height(14.dp))

                                // ---- Transparência do vidro
                                var transpDraft by remember(settings.liquidTransparency) {
                                    mutableFloatStateOf(settings.liquidTransparency)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = s("Transparência do Vidro", "Glass Transparency", "Transparencia del vidrio"),
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        text = "${(transpDraft * 100).roundToInt()}%",
                                        color = palette.accent,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = s(
                                        "Controla quão transparente ficam os cards e componentes em vidro (15% a 95%).",
                                        "Controls how transparent glass cards and components appear (15% to 95%).",
                                        "Controla qué tan transparentes se ven las tarjetas y componentes de vidrio (15% a 95%).",
                                    ),
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Slider(
                                    value = transpDraft,
                                    onValueChange = { transpDraft = it },
                                    onValueChangeFinished = { SettingsRepository.setLiquidTransparency(transpDraft) },
                                    valueRange = 0.15f..0.95f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = palette.accent,
                                        activeTrackColor = palette.accent,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                                    ),
                                )
                                Row {
                                    Text(
                                        text = "15%",
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        text = "95%",
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                }

                // ------------------------------------------------ Opacidade da barra
                SectionLabel(
                    s(
                        "OPACIDADE DA BARRA DE TAREFAS",
                        "TASKBAR OPACITY",
                        "OPACIDAD DE LA BARRA DE TAREAS",
                    ),
                )

                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        var opacityDraft by remember(settings.bottomBarOpacity) {
                            mutableFloatStateOf(settings.bottomBarOpacity)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = s(
                                    "Barra inferior e painéis flutuantes",
                                    "Bottom bar & floating panels",
                                    "Barra inferior y paneles flotantes",
                                ),
                                color = TextPrimary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "${(opacityDraft * 100).roundToInt()}%",
                                color = palette.accent,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = s(
                                "Controla quão opaca ou translúcida fica a barra de tarefas/ações inferior (0% a 100%).",
                                "Controls how opaque or translucent the bottom taskbar/action bar is (0% to 100%).",
                                "Controla qué tan opaca o translúcida se ve la barra inferior de tareas/acciones (0% a 100%).",
                            ),
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Slider(
                            value = opacityDraft,
                            onValueChange = { opacityDraft = it },
                            onValueChangeFinished = { SettingsRepository.setBottomBarOpacity(opacityDraft) },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                            ),
                        )
                        Row {
                            Text(
                                text = "0%",
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "100%",
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }

            SettingsCategory.VIEW_GESTURES -> {
                // ------------------------------------------------ Visualização e interação
                SectionLabel(s("VISUALIZAÇÃO E INTERAÇÃO", "VIEW & INTERACTION", "VISTA E INTERACCIÓN"))

                SwitchRow(
                    title = s(
                        "Deslizar para selecionar",
                        "Drag to select",
                        "Deslizar para seleccionar",
                    ),
                    subtitle = s(
                        "Pressionar e segurar um item permite deslizar o dedo pela lista ou grade para selecionar vários itens.",
                        "Long-pressing an item lets you drag across the list or grid to select multiple items.",
                        "Mantener pulsado un elemento permite deslizar el dedo por la lista o cuadrícula para seleccionar varios.",
                    ),
                    checked = settings.dragToSelectEnabled,
                    onCheckedChange = { SettingsRepository.setDragToSelectEnabled(it) },
                )

                SwitchRow(
                    title = s(
                        "Modo compacto",
                        "Compact mode",
                        "Modo compacto",
                    ),
                    subtitle = s(
                        "Reduz altura das linhas, paddings e ícones para caberem mais arquivos na tela.",
                        "Reduces row height, padding, and icon sizes to fit more files on screen.",
                        "Reduce la altura de las filas, márgenes e iconos para ver más archivos.",
                    ),
                    checked = settings.topBarCompact,
                    onCheckedChange = { SettingsRepository.setTopBarCompact(it) },
                )

                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            text = s("Nível de detalhes", "Detail level", "Nivel de detalles"),
                            color = TextPrimary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.height(6.dp))
                        DetailLevel.entries.forEach { level ->
                            StartupOptionRow(
                                icon = when (level) {
                                    DetailLevel.MINIMAL -> Icons.Rounded.ViewHeadline
                                    DetailLevel.STANDARD -> Icons.Rounded.ViewStream
                                    DetailLevel.FULL -> Icons.Rounded.ViewAgenda
                                },
                                title = level.localizedLabel(lang),
                                subtitle = level.localizedDescription(lang),
                                selected = settings.detailLevel == level,
                                onClick = { SettingsRepository.setDetailLevel(level) },
                            )
                        }
                    }
                }

                SwitchRow(
                    title = s(
                        "Mostrar resumo de armazenamento no topo",
                        "Show storage summary at top",
                        "Mostrar resumen de almacenamiento arriba",
                    ),
                    subtitle = s(
                        "Exibe o card com espaço usado/livre acima da lista (também acessível em Armazenamentos & Modos).",
                        "Shows the used/free space card above the list (also available in Storage & Modes).",
                        "Muestra la tarjeta con espacio usado/libre sobre la lista (también en Almacenamiento y Modos).",
                    ),
                    checked = settings.showStorageCardTop,
                    onCheckedChange = { SettingsRepository.setShowStorageCardTop(it) },
                )

                SwitchRow(
                    title = s(
                        "Mostrar atalhos de categoria no topo",
                        "Show category shortcuts at top",
                        "Mostrar accesos de categoría arriba",
                    ),
                    subtitle = s(
                        "Exibe chips rápidos de Interno, Downloads, Documentos, Imagens e Músicas.",
                        "Shows quick chips for Internal, Downloads, Documents, Pictures, and Music.",
                        "Muestra chips rápidos de Interno, Descargas, Documentos, Imágenes y Música.",
                    ),
                    checked = settings.showCategoryShortcutsTop,
                    onCheckedChange = { SettingsRepository.setShowCategoryShortcutsTop(it) },
                )

                // ------------------------------------------------ Menu flutuante
                SectionLabel(
                    s(
                        "MENU FLUTUANTE (FAB / BARRA DE AÇÕES)",
                        "FLOATING MENU (FAB / ACTION BAR)",
                        "MENÚ FLOTANTE (FAB / BARRA DE ACCIONES)",
                    ),
                )

                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            text = s("Aparência", "Appearance", "Apariencia"),
                            color = TextPrimary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.height(6.dp))
                        FabStyle.entries.forEach { style ->
                            StartupOptionRow(
                                icon = when (style) {
                                    FabStyle.CAPSULA -> Icons.Rounded.Bolt
                                    FabStyle.BARRA_BASE -> Icons.Rounded.BorderBottom
                                    FabStyle.FAB_CIRCULAR -> Icons.Rounded.Circle
                                },
                                title = style.localizedLabel(lang),
                                subtitle = style.localizedDescription(lang),
                                selected = settings.fabStyle == style,
                                onClick = { SettingsRepository.setFabStyle(style) },
                            )
                        }
                    }
                }

                SwitchRow(
                    title = s("Esconder ao rolar", "Hide on scroll", "Ocultar al desplazar"),
                    subtitle = s(
                        "O menu flutuante some ao rolar para baixo e volta ao rolar para cima.",
                        "The floating menu hides when scrolling down and returns when scrolling up.",
                        "El menú flotante se oculta al desplazar hacia abajo y vuelve al subir.",
                    ),
                    checked = settings.fabHideOnScroll,
                    onCheckedChange = { SettingsRepository.setFabHideOnScroll(it) },
                )

                // ------------------------------------------------ Abas / painel duplo
            }

            SettingsCategory.TABS_STORAGE -> {
                SectionLabel(
                    s(
                        "ABAS E PAINEL DUAS ABAS",
                        "TABS & DUAL PANEL",
                        "PESTAÑAS Y PANEL DOBLE",
                    ),
                )

                SwitchRow(
                    title = s("Modo multi-abas (2 abas)", "Multi-tab mode (2 tabs)", "Modo multipestaña (2 pestañas)"),
                    subtitle = s(
                        "Mantém a faixa de abas visível e inicia com 2 abas (Interno + Downloads) para deslizar entre pastas.",
                        "Keeps the tab strip visible and opens with 2 tabs (Internal + Downloads) to swipe between folders.",
                        "Mantiene la barra de pestañas visible e inicia con 2 pestañas (Interno + Descargas) para deslizar entre carpetas.",
                    ),
                    checked = settings.multiTabEnabled,
                    onCheckedChange = { SettingsRepository.setMultiTabEnabled(it) },
                    enabled = true,
                )

                SwitchRow(
                    title = s(
                        "Painel duplo (duas pastas)",
                        "Dual panel (two folders)",
                        "Panel doble (dos carpetas)",
                    ),
                    subtitle = s(
                        "Exibe duas abas simultâneas — lado a lado no horizontal/tablet, topo e base no retrato. Toque em um painel para ativá-lo e copiar/mover entre eles.",
                        "Displays two tabs at once — side by side on landscape/tablet, top and bottom in portrait. Tap a panel to activate it and copy/move between them.",
                        "Muestra dos pestañas simultáneas — lado a lado en horizontal/tablet, arriba y abajo en vertical. Toca un panel para activarlo y copiar/mover entre ellos.",
                    ),
                    checked = settings.dualPanelEnabled,
                    onCheckedChange = { SettingsRepository.setDualPanelEnabled(it) },
                )

                // ------------------------------------------------ Comportamento ao iniciar
                SectionLabel(xmlString(R.string.startup_behavior_section))

                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            text = xmlString(R.string.startup_behavior_title),
                            color = TextPrimary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.height(6.dp))
                        StartupOptionRow(
                            icon = Icons.Rounded.History,
                            title = xmlString(R.string.startup_restore_session),
                            subtitle = xmlString(R.string.startup_restore_session_desc),
                            selected = settings.startupBehavior == StartupBehavior.RESTORE_LAST_SESSION,
                            onClick = { SettingsRepository.setStartupBehavior(StartupBehavior.RESTORE_LAST_SESSION) },
                        )
                        StartupOptionRow(
                            icon = Icons.Rounded.Home,
                            title = xmlString(R.string.startup_open_home),
                            subtitle = xmlString(R.string.startup_open_home_desc),
                            selected = settings.startupBehavior == StartupBehavior.OPEN_HOME_FOLDER,
                            onClick = { SettingsRepository.setStartupBehavior(StartupBehavior.OPEN_HOME_FOLDER) },
                        )
                    }
                }

                // ------------------------------------------------ Arquivos
                SectionLabel(s("ARQUIVOS", "FILES", "ARCHIVOS"))

                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            text = xmlString(R.string.startup_home_folder_title),
                            color = TextPrimary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.height(6.dp))
                        StartupOptionRow(
                            icon = Icons.Rounded.PhoneAndroid,
                            title = StartupFolder.INTERNAL.localizedLabel(lang),
                            subtitle = "/storage/emulated/0",
                            selected = settings.startupFolder != StartupFolder.DOWNLOADS,
                            onClick = { SettingsRepository.setStartupFolder(StartupFolder.INTERNAL) },
                        )
                        StartupOptionRow(
                            icon = Icons.Rounded.Download,
                            title = StartupFolder.DOWNLOADS.localizedLabel(lang),
                            subtitle = downloadsPath,
                            selected = settings.startupFolder == StartupFolder.DOWNLOADS,
                            onClick = { SettingsRepository.setStartupFolder(StartupFolder.DOWNLOADS) },
                        )
                    }
                }

                SwitchRow(
                    title = s("Mostrar arquivos ocultos", "Show hidden files", "Mostrar archivos ocultos"),
                    subtitle = s(
                        "Itens iniciados por “.” visíveis por padrão nas abas.",
                        "Items starting with “.” visible by default in tabs.",
                        "Elementos que empiezan por “.” visibles por defecto en las pestañas.",
                    ),
                    checked = settings.showHiddenByDefault,
                    onCheckedChange = { SettingsRepository.setShowHiddenByDefault(it) },
                )

                // ------------------------------------------------ Extração e lixeira
                SectionLabel(
                    s(
                        "EXTRAÇÃO E LIXEIRA",
                        "EXTRACTION & TRASH",
                        "EXTRACCIÓN Y PAPELERA",
                    ),
                )

                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        // ---- Margem de espaço livre (keepFreeMb)
                        var keepFreeDraft by remember(settings.keepFreeMb) {
                            mutableIntStateOf(settings.keepFreeMb)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = s(
                                    "Margem de espaço livre",
                                    "Free space reserve",
                                    "Margen de espacio libre",
                                ),
                                color = TextPrimary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "$keepFreeDraft MB",
                                color = palette.accent,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = s(
                                "Espaço mínimo a manter livre no armazenamento antes de extrair ou compactar arquivos (segurança contra disco cheio).",
                                "Minimum free storage space to keep before extracting or compressing files (safety against full disk).",
                                "Espacio mínimo a mantener libre en el almacenamiento antes de extraer o comprimir archivos (protección contra disco lleno).",
                            ),
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Slider(
                            value = keepFreeDraft.toFloat(),
                            onValueChange = {
                                keepFreeDraft = ((it / 64f).roundToInt() * 64).coerceIn(64, 8192)
                            },
                            onValueChangeFinished = { SettingsRepository.setKeepFreeMb(keepFreeDraft) },
                            valueRange = 64f..8192f,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                            ),
                        )
                        Row {
                            Text(
                                text = "64 MB",
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "8 GB",
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        // ---- Retenção da lixeira (trashRetentionDays)
                        var retentionDraft by remember(settings.trashRetentionDays) {
                            mutableIntStateOf(settings.trashRetentionDays)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = s("Limpeza da lixeira", "Trash retention", "Limpieza de la papelera"),
                                color = TextPrimary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = s(
                                    "$retentionDraft ${if (retentionDraft == 1) "dia" else "dias"}",
                                    "$retentionDraft ${if (retentionDraft == 1) "day" else "days"}",
                                    "$retentionDraft ${if (retentionDraft == 1) "día" else "días"}",
                                ),
                                color = palette.accent,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = s(
                                "Itens excluídos ficam na lixeira por este período antes da remoção automática definitiva.",
                                "Deleted items stay in Trash for this duration before automatic permanent removal.",
                                "Los elementos eliminados permanecen en la papelera durante este período antes de borrarse definitivamente.",
                            ),
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Slider(
                            value = retentionDraft.toFloat(),
                            onValueChange = { retentionDraft = it.roundToInt().coerceIn(1, 365) },
                            onValueChangeFinished = { SettingsRepository.setTrashRetentionDays(retentionDraft) },
                            valueRange = 1f..365f,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                            ),
                        )
                        Row {
                            Text(
                                text = s("1 dia", "1 day", "1 día"),
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = s("365 dias", "365 days", "365 días"),
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

            }

            SettingsCategory.SYSTEM -> {
                // ------------------------------------------------ Idioma
                SectionLabel(s("IDIOMA", "LANGUAGE", "IDIOMA"))

                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = s("Idioma do aplicativo", "App language", "Idioma de la app"),
                                color = TextPrimary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                null to s("Automático", "Auto", "Automático"),
                                "pt" to "Português",
                                "en" to "English",
                                "es" to "Español",
                            ).forEach { (code, label) ->
                                GlassChip(
                                    text = label,
                                    selected = settings.appLanguage == code,
                                    onClick = { SettingsRepository.setAppLanguage(code) },
                                )
                            }
                        }
                    }
                }

                // ------------------------------------------------ Apps padrão
                SectionLabel(xmlString(R.string.default_apps_section))

                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Apps,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = xmlString(R.string.default_apps_title),
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = xmlString(R.string.default_apps_subtitle),
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }

                        if (savedDefaultApps.isEmpty()) {
                            Text(
                                text = xmlString(R.string.default_apps_empty),
                                color = TextSecondary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            savedDefaultApps.entries.sortedBy { it.key }.forEach { (categoryKey, app) ->
                                val categoryLabel = when (categoryKey) {
                                    "video/*" -> xmlString(R.string.default_apps_category_video)
                                    "audio/*" -> xmlString(R.string.default_apps_category_audio)
                                    "image/*" -> xmlString(R.string.default_apps_category_image)
                                    "application/pdf" -> xmlString(R.string.default_apps_category_pdf)
                                    "text/*" -> xmlString(R.string.default_apps_category_text)
                                    else -> categoryKey
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.05f))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = categoryLabel,
                                            color = TextPrimary,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = app.label.ifBlank { app.packageName },
                                            color = TextSecondary,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                DefaultAppStore.clearDefault(categoryKey)
                                                defaultsClearedMsg = updateContext.xmlString(R.string.default_apps_cleared)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = xmlString(R.string.default_apps_remove_one),
                                            tint = Color(0xFFFF8A96),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                            GlassButton(
                                text = xmlString(R.string.default_apps_clear_all),
                                icon = Icons.Rounded.DeleteSweep,
                                onClick = {
                                    DefaultAppStore.clearAll()
                                    defaultsClearedMsg = updateContext.xmlString(R.string.default_apps_cleared)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        defaultsClearedMsg?.let { msg ->
                            Text(
                                text = msg,
                                color = Color(0xFF4ADE80),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                // ------------------------------------------------ Atualizações
                SectionLabel(s("ATUALIZAÇÕES", "UPDATES", "ACTUALIZACIONES"))

                SwitchRow(
                    title = s(
                        "Verificar atualizações automaticamente",
                        "Check for updates automatically",
                        "Buscar actualizaciones automáticamente",
                    ),
                    subtitle = s(
                        "Verifica silenciosamente no GitHub a cada 24 horas ao abrir o aplicativo.",
                        "Silently checks GitHub Releases every 24 hours on startup.",
                        "Comprueba silenciosamente en GitHub Releases cada 24 horas al iniciar.",
                    ),
                    checked = settings.autoCheckUpdates,
                    onCheckedChange = { SettingsRepository.setAutoCheckUpdates(it) },
                )

                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = s(
                                        "Versão instalada: v${BuildConfig.VERSION_NAME}",
                                        "Installed version: v${BuildConfig.VERSION_NAME}",
                                        "Versión instalada: v${BuildConfig.VERSION_NAME}",
                                    ),
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }
                        GlassButton(
                            text = if (checkingUpdates) {
                                xmlString(R.string.update_checking)
                            } else {
                                s("Verificar atualizações agora", "Check for updates now", "Buscar actualizaciones ahora")
                            },
                            icon = Icons.Rounded.Refresh,
                            enabled = !checkingUpdates,
                            onClick = {
                                checkingUpdates = true
                                updateFeedback = null
                                updateScope.launch {
                                    when (val res = AppUpdater.checkForUpdates(updateContext, respectIgnored = false)) {
                                        is UpdateCheckResult.Available -> {
                                            UpdateNotifier.notifyUpdateAvailable(updateContext, res.info)
                                            pendingUpdateInfo = res.info
                                        }
                                        UpdateCheckResult.UpToDate -> {
                                            updateFeedback = true to "${updateContext.xmlString(R.string.update_up_to_date)} (v${BuildConfig.VERSION_NAME})"
                                        }
                                        is UpdateCheckResult.Error -> {
                                            updateFeedback = false to res.message
                                        }
                                    }
                                    checkingUpdates = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        updateFeedback?.let { (ok, msg) ->
                            Text(
                                text = msg,
                                color = if (ok) Color(0xFF4ADE80) else Color(0xFFFF8A96),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                pendingUpdateInfo?.let { info ->
                    UpdateDialog(
                        info = info,
                        onDismiss = { pendingUpdateInfo = null },
                    )
                }

                // ------------------------------------------------ Assistente inicial + Sobre
                SectionLabel(s("SOBRE", "ABOUT", "ACERCA DE"))

                LiquidGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenOnboarding),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.accent.copy(alpha = 0.14f))
                                .border(
                                    1.dp,
                                    palette.accent.copy(alpha = 0.35f),
                                    RoundedCornerShape(14.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s(
                                    "Assistente de configuração inicial",
                                    "Initial setup wizard",
                                    "Asistente de configuración inicial",
                                ),
                                color = TextPrimary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = s(
                                    "Rever idioma, tema, layout e gestos com prévia ao vivo",
                                    "Revisit language, theme, layout, and gestures with live preview",
                                    "Revisar idioma, tema, diseño y gestos con vista previa",
                                ),
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = TextSecondary.copy(alpha = 0.7f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                LiquidGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenAbout),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.accent.copy(alpha = 0.14f))
                                .border(
                                    1.dp,
                                    palette.accent.copy(alpha = 0.35f),
                                    RoundedCornerShape(14.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WaterDrop,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s("Sobre o LiquidFiles", "About LiquidFiles", "Acerca de LiquidFiles"),
                                color = TextPrimary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = s(
                                    "Versão ${BuildConfig.VERSION_NAME} · DFD / dfdx047 · links do projeto",
                                    "Version ${BuildConfig.VERSION_NAME} · DFD / dfdx047 · project links",
                                    "Versión ${BuildConfig.VERSION_NAME} · DFD / dfdx047 · enlaces del proyecto",
                                ),
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = s("Abrir Sobre", "Open About", "Abrir Acerca de"),
                            tint = TextSecondary.copy(alpha = 0.7f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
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
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
}

/** Cartão de prévia dos temas (miniatura do visual de cada modo). */
@Composable
private fun ThemePreviewCard(
    mode: AppThemeMode,
    selected: Boolean,
    pureBlack: Boolean,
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
                when {
                    pureBlack -> androidx.compose.ui.graphics.Brush.verticalGradient(listOf(PureBlack, PureBlack))
                    mode == AppThemeMode.LIQUID_GLASS -> androidx.compose.ui.graphics.Brush.verticalGradient(listOf(DeepBackground, DeepSurface))
                    mode == AppThemeMode.SOLID -> androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF0A0A0E), Color(0xFF101014)))
                    else -> androidx.compose.ui.graphics.Brush.verticalGradient(listOf(SynthNight, SynthNightSurface))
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
                    when {
                        pureBlack -> androidx.compose.ui.graphics.Brush.verticalGradient(listOf(PureBlack, PureBlack))
                        mode == AppThemeMode.LIQUID_GLASS -> androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF081020), Color(0xFF0B1020)))
                        mode == AppThemeMode.SOLID -> androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF08080C), Color(0xFF08080C)))
                        else -> androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF120826), SynthNight))
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (mode) {
                AppThemeMode.LIQUID_GLASS -> {
                    // brilho na cor de destaque + mini card de vidro
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .size(40.dp)
                            .background(
                                androidx.compose.ui.graphics.Brush.radialGradient(
                                    0f to accent.copy(alpha = 0.5f),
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
                                androidx.compose.ui.graphics.Brush.radialGradient(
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
                                androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(SynthMagenta, SynthNeonCyan)),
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
                text = mode.localizedLabel(LocalAppLang.current),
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
                contentDescription = accent.localizedLabel(LocalAppLang.current),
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
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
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

/** Opção com rádio circular (pastas iniciais e estilos de FAB). */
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