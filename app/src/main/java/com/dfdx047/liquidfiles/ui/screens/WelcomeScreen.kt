// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.dfdx047.liquidfiles.data.StoragePermission
import com.dfdx047.liquidfiles.data.settings.AccentColor
import com.dfdx047.liquidfiles.data.settings.AppSettings
import com.dfdx047.liquidfiles.data.settings.AppThemeMode
import com.dfdx047.liquidfiles.data.settings.DetailLevel
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.settings.ViewMode
import com.dfdx047.liquidfiles.data.settings.ViewModeContext
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.i18n.LocalAppLang
import com.dfdx047.liquidfiles.ui.i18n.localizedLabel
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.theme.DeepBackground
import com.dfdx047.liquidfiles.ui.theme.DeepSurface
import com.dfdx047.liquidfiles.ui.theme.LocalLiquidPalette
import com.dfdx047.liquidfiles.ui.theme.PureBlack
import com.dfdx047.liquidfiles.ui.theme.SynthMagenta
import com.dfdx047.liquidfiles.ui.theme.SynthNeonCyan
import com.dfdx047.liquidfiles.ui.theme.SynthNight
import com.dfdx047.liquidfiles.ui.theme.SynthNightSurface
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

private const val TOTAL_STEPS = 4

@Composable
fun WelcomeScreen(
    isReplay: Boolean = false,
    initialStep: Int = 0,
    onComplete: () -> Unit,
) {
    val context = LocalContext.current
    val settings by SettingsRepository.settings.collectAsState()
    val palette = LocalLiquidPalette.current

    var step by remember(initialStep) { mutableIntStateOf(initialStep.coerceIn(0, TOTAL_STEPS - 1)) }
    var hasStorageAccess by remember { mutableStateOf(StoragePermission.hasAccess(context)) }
    var permissionWarning by remember { mutableStateOf(false) }

    // Detecta automaticamente ao voltar da tela de permissão do sistema
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val accessNow = StoragePermission.hasAccess(context)
        hasStorageAccess = accessNow
        if (accessNow) permissionWarning = false
        if (accessNow && settings.onboardingCompleted && !isReplay) {
            onComplete()
        }
    }

    val legacyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val accessNow = StoragePermission.hasAccess(context)
        hasStorageAccess = accessNow
        if (accessNow) permissionWarning = false
        if (accessNow && settings.onboardingCompleted && !isReplay) {
            onComplete()
        }
    }

    BackHandler(enabled = step > 0 || isReplay) {
        if (step > 0) {
            step--
        } else if (isReplay) {
            onComplete()
        }
    }

    fun finishOnboarding() {
        if (!isReplay && !StoragePermission.hasAccess(context)) {
            hasStorageAccess = false
            permissionWarning = true
            step = 0
            return
        }
        SettingsRepository.setOnboardingCompleted(true)
        onComplete()
    }

    fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { context.startActivity(StoragePermission.manageSettingsIntent(context)) }
                .onFailure {
                    runCatching { context.startActivity(StoragePermission.manageAllFilesIntent()) }
                }
        } else {
            legacyLauncher.launch(StoragePermission.legacyPermissions)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // ------------------------------------------------ Topo: etapa + Pular
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = s(
                        "Etapa ${step + 1} de $TOTAL_STEPS",
                        "Step ${step + 1} of $TOTAL_STEPS",
                        "Paso ${step + 1} de $TOTAL_STEPS",
                    ),
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                GlassButton(
                    text = if (isReplay) s("Fechar", "Close", "Cerrar") else s("Pular", "Skip", "Omitir"),
                    onClick = {
                        if (isReplay) {
                            onComplete()
                        } else {
                            finishOnboarding()
                        }
                    },
                )
            }

            Spacer(Modifier.height(10.dp))

            // Indicador segmentado de 4 etapas
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(TOTAL_STEPS) { index ->
                    val active = index <= step
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (active) palette.accent else Color.White.copy(alpha = 0.14f),
                            ),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // ------------------------------------------------ Conteúdo animado da etapa
            AnimatedContent(
                targetState = step,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "onboardingStep",
                transitionSpec = {
                    val forward = targetState >= initialState
                    (
                        fadeIn(tween(220)) +
                            slideInHorizontally(tween(260)) { if (forward) it / 8 else -it / 8 }
                        ) togetherWith (
                        fadeOut(tween(160)) +
                            slideOutHorizontally(tween(220)) { if (forward) -it / 8 else it / 8 }
                        )
                },
            ) { currentStep ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    when (currentStep) {
                        0 -> StepLanguageAndPermissions(
                            settings = settings,
                            hasStorageAccess = hasStorageAccess,
                            permissionWarning = permissionWarning,
                            onRequestPermission = { requestStorageAccess() },
                        )
                        1 -> StepThemeAndStyle(settings = settings)
                        2 -> StepLayoutAndView(settings = settings)
                        else -> StepProductivityAndGestures(settings = settings)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // ------------------------------------------------ Barra inferior: Voltar + Continuar / Começar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step > 0) {
                    GlassButton(
                        text = s("Voltar", "Back", "Atrás"),
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        onClick = { step-- },
                    )
                }
                Spacer(Modifier.weight(1f))
                if (step < TOTAL_STEPS - 1) {
                    GlassButton(
                        text = s("Continuar", "Continue", "Continuar"),
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        fill = true,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        onClick = { step++ },
                    )
                } else {
                    GlassButton(
                        text = if (isReplay) {
                            s("Concluir", "Done", "Listo")
                        } else {
                            s("Começar", "Get started", "Comenzar")
                        },
                        icon = Icons.Rounded.Check,
                        fill = true,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        onClick = { finishOnboarding() },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------- Etapa 1: Idioma & Permissões

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepLanguageAndPermissions(
    settings: AppSettings,
    hasStorageAccess: Boolean,
    permissionWarning: Boolean,
    onRequestPermission: () -> Unit,
) {
    val palette = LocalLiquidPalette.current
    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
        label = "glow",
    )

    Spacer(Modifier.height(4.dp))
    Box(
        modifier = Modifier
            .size(76.dp)
            .graphicsLayer {
                scaleX = glow
                scaleY = glow
            },
        contentAlignment = Alignment.Center,
    ) {
        LiquidGlassCard(
            modifier = Modifier.fillMaxSize(),
            shape = CircleShape,
            contentPadding = PaddingValues(18.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WaterDrop,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(40.dp),
            )
        }
    }

    Text(
        text = s(
            "Bem-vindo ao LiquidFiles",
            "Welcome to LiquidFiles",
            "Bienvenido a LiquidFiles",
        ),
        style = MaterialTheme.typography.headlineMedium,
        color = TextPrimary,
        textAlign = TextAlign.Center,
    )

    Text(
        text = s(
            "Configure idioma, aparência e layout do seu jeito em poucos segundos.",
            "Set up language, appearance, and layout your way in seconds.",
            "Configura idioma, apariencia y diseño a tu manera en segundos.",
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = TextSecondary,
        textAlign = TextAlign.Center,
    )

    // Seletor rápido de idioma (PT / EN / ES + Auto)
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

    // Acesso ao armazenamento
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (permissionWarning && !hasStorageAccess) {
                    Modifier.border(1.5.dp, Color(0xFFFF8A96), RoundedCornerShape(22.dp))
                } else {
                    Modifier
                },
            ),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (hasStorageAccess) Icons.Rounded.CheckCircle else Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = if (hasStorageAccess) Color(0xFF4ADE80) else palette.accent,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = s("Acesso aos arquivos", "File access", "Acceso a archivos"),
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.weight(1f))
                if (hasStorageAccess) {
                    Text(
                        text = s("Concedido", "Granted", "Concedido"),
                        color = Color(0xFF4ADE80),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Text(
                text = if (hasStorageAccess) {
                    s(
                        "Permissão de armazenamento ativa. Você já pode continuar configurando ou pular direto.",
                        "Storage permission is active. You can continue customizing or skip straight in.",
                        "El permiso de almacenamiento está activo. Puedes seguir configurando o saltar directo.",
                    )
                } else {
                    s(
                        "Necessário para listar, copiar, extrair e organizar suas pastas localmente. Nada sai do aparelho.",
                        "Required to list, copy, extract, and organize your local folders. Nothing leaves your device.",
                        "Necesario para listar, copiar, extraer y organizar tus carpetas locales. Nada sale del dispositivo.",
                    )
                },
                color = if (permissionWarning && !hasStorageAccess) Color(0xFFFF8A96) else TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )

            if (!hasStorageAccess) {
                GlassButton(
                    text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        s("Conceder acesso a todos os arquivos", "Grant all files access", "Conceder acceso a todos los archivos")
                    } else {
                        s("Conceder permissão de armazenamento", "Grant storage permission", "Conceder permiso de almacenamiento")
                    },
                    icon = Icons.Rounded.FolderOpen,
                    fill = true,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------- Etapa 2: Estilo Visual & Tema

@Composable
private fun StepThemeAndStyle(settings: AppSettings) {
    val palette = LocalLiquidPalette.current
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val lang = LocalAppLang.current

    StepHeader(
        title = s("Estilo visual e tema", "Visual style & theme", "Estilo visual y tema"),
        subtitle = s(
            "Veja a prévia ao vivo enquanto escolhe o tema e a cor de destaque.",
            "Watch the live preview as you choose your theme and accent color.",
            "Mira la vista previa en vivo mientras eliges el tema y el color de acento.",
        ),
    )

    // Prévia visual interativa em tempo real
    ThemeLivePreview(settings = settings, accent = palette.accent)

    // 3 cards de tema
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AppThemeMode.entries.forEach { mode ->
            OnboardingThemeCard(
                mode = mode,
                label = mode.localizedLabel(lang),
                selected = settings.themeMode == mode,
                pureBlack = settings.pureBlack,
                accent = palette.accent,
                accentHex = settings.accent.corHex,
                onClick = { SettingsRepository.setThemeMode(mode) },
                modifier = Modifier.weight(1f),
            )
        }
    }

    // Preto Puro OLED
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { SettingsRepository.setPureBlack(!settings.pureBlack) },
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = s("Preto Puro (OLED)", "Pure Black (OLED)", "Negro puro (OLED)"),
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = s(
                        "Fundo #000000 com efeitos de vidro e brilho preservados.",
                        "#000000 background with glass and highlight effects preserved.",
                        "Fondo #000000 con efectos de vidrio y brillo preservados.",
                    ),
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Switch(
                checked = settings.pureBlack,
                onCheckedChange = { SettingsRepository.setPureBlack(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.accent,
                    checkedTrackColor = palette.accent.copy(alpha = 0.40f),
                    checkedBorderColor = palette.accent,
                ),
            )
        }
    }

    // Cor de destaque (quando não está em Synthwave)
    if (settings.themeMode != AppThemeMode.SYNTHWAVE) {
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = s("Cor de destaque", "Accent color", "Color de acento"),
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.weight(1f))
                    if (supportsDynamic) {
                        GlassChip(
                            text = "Material You",
                            selected = settings.materialYou,
                            onClick = { SettingsRepository.setMaterialYou(!settings.materialYou) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AccentColor.entries.forEach { accentColor ->
                        val color = Color(accentColor.corHex)
                        val selected = !settings.materialYou && settings.accent == accentColor
                        val onColor = if (color.luminance() > 0.5f) Color.Black.copy(alpha = 0.78f) else Color.White
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) TextPrimary else Color.White.copy(alpha = 0.22f),
                                    shape = CircleShape,
                                )
                                .clickable {
                                    SettingsRepository.setMaterialYou(false)
                                    SettingsRepository.setAccent(accentColor)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = accentColor.localizedLabel(lang),
                                    tint = onColor,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeLivePreview(settings: AppSettings, accent: Color) {
    val bgBrush = when {
        settings.pureBlack -> Brush.verticalGradient(listOf(PureBlack, PureBlack))
        settings.themeMode == AppThemeMode.LIQUID_GLASS -> Brush.verticalGradient(listOf(DeepBackground, DeepSurface))
        settings.themeMode == AppThemeMode.SOLID -> Brush.verticalGradient(listOf(Color(0xFF0A0A0E), Color(0xFF101014)))
        else -> Brush.verticalGradient(listOf(SynthNight, SynthNightSurface))
    }
    val borderBrush = when (settings.themeMode) {
        AppThemeMode.SYNTHWAVE -> Brush.horizontalGradient(listOf(SynthMagenta, SynthNeonCyan))
        else -> Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.25f), accent.copy(alpha = 0.45f)))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(bgBrush)
            .border(1.2.dp, borderBrush, RoundedCornerShape(22.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Mini top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.Folder, null, tint = accent, modifier = Modifier.size(16.dp))
            Text(
                text = s("Armazenamento Interno", "Internal Storage", "Almacenamiento Interno"),
                color = TextPrimary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.18f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = settings.themeMode.localizedLabel(LocalAppLang.current),
                    color = accent,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        // Mini item selecionado + normal
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PreviewMiniItem(
                icon = Icons.Rounded.Folder,
                title = "Downloads",
                subtitle = "18 itens",
                tint = accent,
                selected = true,
                modifier = Modifier.weight(1f),
            )
            PreviewMiniItem(
                icon = Icons.Rounded.FolderZip,
                title = "Backup.zip",
                subtitle = "420 MB",
                tint = Color(0xFFFBBF24),
                selected = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PreviewMiniItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .liquidGlass(RoundedCornerShape(14.dp))
            .background(if (selected) tint.copy(alpha = 0.14f) else Color.Transparent, RoundedCornerShape(14.dp))
            .border(
                width = if (selected) 1.2.dp else 0.dp,
                color = if (selected) tint.copy(alpha = 0.6f) else Color.Transparent,
                shape = RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
private fun OnboardingThemeCard(
    mode: AppThemeMode,
    label: String,
    selected: Boolean,
    pureBlack: Boolean,
    accent: Color,
    accentHex: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                when {
                    pureBlack -> Brush.verticalGradient(listOf(PureBlack, PureBlack))
                    mode == AppThemeMode.LIQUID_GLASS -> Brush.verticalGradient(listOf(DeepBackground, DeepSurface))
                    mode == AppThemeMode.SOLID -> Brush.verticalGradient(listOf(Color(0xFF0A0A0E), Color(0xFF101014)))
                    else -> Brush.verticalGradient(listOf(SynthNight, SynthNightSurface))
                },
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) accent else Color.White.copy(alpha = 0.12f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(
                    when (mode) {
                        AppThemeMode.SYNTHWAVE -> Brush.linearGradient(listOf(SynthMagenta, SynthNeonCyan))
                        else -> Brush.linearGradient(listOf(Color(accentHex), Color(accentHex).copy(alpha = 0.6f)))
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(16.dp))
            }
        }
        Text(
            text = label,
            color = if (selected) accent else TextSecondary,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------- Etapa 3: Layout & Visualização

private data class SamplePreviewFile(
    val name: String,
    val size: String,
    val date: String,
    val extra: String,
    val icon: ImageVector,
    val tint: Color,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepLayoutAndView(settings: AppSettings) {
    val palette = LocalLiquidPalette.current
    val lang = LocalAppLang.current
    val isGrid = settings.isGridFor(ViewModeContext.STORAGE)
    val compact = settings.topBarCompact
    val detail = settings.detailLevel

    StepHeader(
        title = s("Layout e visualização", "Layout & view", "Diseño y vista"),
        subtitle = s(
            "Alterne entre Lista e Grade, modo compacto e nível de detalhes com prévia imediata.",
            "Switch between List and Grid, compact mode, and detail level with live preview.",
            "Cambia entre Lista y Cuadrícula, modo compacto y nivel de detalles con vista previa.",
        ),
    )

    // Prévia ao vivo de Lista vs Grade + Compacto + Detalhes
    val samples = remember {
        listOf(
            SamplePreviewFile("Projetos", "12 itens", "Hoje 10:15", "DIR · rwxr-xr-x", Icons.Rounded.Folder, Color(0xFF38BDF8)),
            SamplePreviewFile("Foto_Praia.jpg", "4.2 MB", "Ontem 18:40", "JPG · rw-r--r--", Icons.Rounded.Image, Color(0xFF4ADE80)),
            SamplePreviewFile("Backup.zip", "850 MB", "05 Dez", "ZIP · rw-r--r--", Icons.Rounded.FolderZip, Color(0xFFFBBF24)),
            SamplePreviewFile("Notas.md", "12 KB", "03 Dez", "MD · rw-r--r--", Icons.Rounded.Description, Color(0xFFA78BFA)),
        )
    }

    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(if (compact) 10.dp else 14.dp),
    ) {
        if (isGrid) {
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)) {
                samples.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                    ) {
                        pair.forEach { item ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .liquidGlass(RoundedCornerShape(if (compact) 14.dp else 18.dp))
                                    .padding(if (compact) 7.dp else 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(
                                    item.icon,
                                    null,
                                    tint = item.tint,
                                    modifier = Modifier.size(if (compact) 22.dp else 28.dp),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = item.name,
                                    color = TextPrimary,
                                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (detail != DetailLevel.MINIMAL) {
                                    Text(
                                        text = if (detail == DetailLevel.FULL) "${item.size} · ${item.date}" else item.size,
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 7.dp)) {
                samples.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(RoundedCornerShape(if (compact) 12.dp else 16.dp))
                            .padding(
                                horizontal = if (compact) 10.dp else 12.dp,
                                vertical = if (compact) 5.dp else 8.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            item.icon,
                            null,
                            tint = item.tint,
                            modifier = Modifier.size(if (compact) 18.dp else 22.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                color = TextPrimary,
                                style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (detail != DetailLevel.MINIMAL) {
                                val meta = if (detail == DetailLevel.FULL) {
                                    "${item.size} · ${item.date} · ${item.extra}"
                                } else {
                                    "${item.size} · ${item.date}"
                                }
                                Text(
                                    text = meta,
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Lista vs Grade
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LayoutModeCard(
            icon = Icons.Rounded.ViewList,
            title = s("Lista", "List", "Lista"),
            selected = !isGrid,
            accent = palette.accent,
            onClick = { SettingsRepository.setViewMode(ViewModeContext.STORAGE, ViewMode.LIST) },
            modifier = Modifier.weight(1f),
        )
        LayoutModeCard(
            icon = Icons.Rounded.GridView,
            title = s("Grade", "Grid", "Cuadrícula"),
            selected = isGrid,
            accent = palette.accent,
            onClick = { SettingsRepository.setViewMode(ViewModeContext.STORAGE, ViewMode.GRID) },
            modifier = Modifier.weight(1f),
        )
    }

    // Modo compacto
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { SettingsRepository.setTopBarCompact(!compact) },
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = s("Modo compacto", "Compact mode", "Modo compacto"),
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = s(
                        "Linhas menores para mostrar mais arquivos na tela.",
                        "Smaller rows and spacing to fit more files on screen.",
                        "Filas más pequeñas para mostrar más archivos en pantalla.",
                    ),
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Switch(
                checked = compact,
                onCheckedChange = { SettingsRepository.setTopBarCompact(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.accent,
                    checkedTrackColor = palette.accent.copy(alpha = 0.40f),
                    checkedBorderColor = palette.accent,
                ),
            )
        }
    }

    // Nível de detalhes
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = s("Nível de detalhes", "Detail level", "Nivel de detalles"),
                color = TextPrimary,
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DetailLevel.entries.forEach { level ->
                    GlassChip(
                        text = level.localizedLabel(lang),
                        selected = detail == level,
                        onClick = { SettingsRepository.setDetailLevel(level) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LayoutModeCard(
    icon: ImageVector,
    title: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .liquidGlass(RoundedCornerShape(18.dp))
            .background(if (selected) accent.copy(alpha = 0.14f) else Color.Transparent, RoundedCornerShape(18.dp))
            .border(
                width = if (selected) 1.6.dp else 0.dp,
                color = if (selected) accent else Color.Transparent,
                shape = RoundedCornerShape(18.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = if (selected) accent else TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            color = if (selected) accent else TextPrimary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

// ---------------------------------------------------------------------- Etapa 4: Produtividade & Gestos

@Composable
private fun StepProductivityAndGestures(settings: AppSettings) {
    val palette = LocalLiquidPalette.current

    StepHeader(
        title = s("Produtividade e gestos", "Productivity & gestures", "Productividad y gestos"),
        subtitle = s(
            "Ative recursos avançados de navegação e seleção rápida.",
            "Enable advanced navigation and fast multi-selection features.",
            "Activa funciones avanzadas de navegación y selección rápida.",
        ),
    )

    OnboardingFeatureCard(
        icon = Icons.Rounded.Tab,
        title = s("Modo Multi-Abas", "Multi-Tab Mode", "Modo Multipestaña"),
        description = s(
            "Abre 2 abas lado a lado na barra superior para deslizar entre pastas instantaneamente.",
            "Opens 2 tabs in the top strip so you can swipe between folders instantly.",
            "Abre 2 pestañas en la barra superior para deslizar entre carpetas al instante.",
        ),
        checked = settings.multiTabEnabled,
        accent = palette.accent,
        onCheckedChange = { SettingsRepository.setMultiTabEnabled(it) },
        preview = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Interno", "Downloads", "+").forEachIndexed { idx, label ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (idx == 0 && settings.multiTabEnabled) palette.accent.copy(alpha = 0.25f)
                                else Color.White.copy(alpha = 0.08f),
                            )
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(label, color = if (idx == 0 && settings.multiTabEnabled) palette.accent else TextSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
    )

    OnboardingFeatureCard(
        icon = Icons.Rounded.ViewSidebar,
        title = s("Painel Duplo", "Dual Panel", "Panel Doble"),
        description = s(
            "Exibe duas pastas simultaneamente na tela para comparar e transferir arquivos com facilidade.",
            "Shows two folders side by side to compare and transfer files effortlessly.",
            "Muestra dos carpetas simultáneamente para comparar y transferir archivos fácilmente.",
        ),
        checked = settings.dualPanelEnabled,
        accent = palette.accent,
        onCheckedChange = { SettingsRepository.setDualPanelEnabled(it) },
        preview = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(2) { idx ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(22.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (settings.dualPanelEnabled) palette.accent.copy(alpha = if (idx == 0) 0.22f else 0.12f)
                                else Color.White.copy(alpha = 0.07f),
                            )
                            .border(
                                1.dp,
                                if (settings.dualPanelEnabled && idx == 0) palette.accent.copy(alpha = 0.6f)
                                else Color.White.copy(alpha = 0.12f),
                                RoundedCornerShape(8.dp),
                            ),
                    )
                }
            }
        },
    )

    OnboardingFeatureCard(
        icon = Icons.Rounded.Swipe,
        title = s("Deslizar para selecionar", "Drag to select", "Deslizar para seleccionar"),
        description = s(
            "Pressione e segure um item, depois arraste o dedo pela lista ou grade para marcar um intervalo.",
            "Long-press an item and slide your finger across the list or grid to select a range.",
            "Mantén pulsado un elemento y desliza el dedo por la lista o cuadrícula para marcar un rango.",
        ),
        checked = settings.dragToSelectEnabled,
        accent = palette.accent,
        onCheckedChange = { SettingsRepository.setDragToSelectEnabled(it) },
        preview = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                repeat(4) { idx ->
                    val highlighted = settings.dragToSelectEnabled && idx in 0..2
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(18.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (highlighted) palette.accent.copy(alpha = 0.30f)
                                else Color.White.copy(alpha = 0.07f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (highlighted) {
                            Icon(Icons.Rounded.Check, null, tint = palette.accent, modifier = Modifier.size(12.dp))
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun OnboardingFeatureCard(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit,
    preview: @Composable () -> Unit,
) {
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = if (checked) accent else TextSecondary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(title, color = TextPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(description, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accent,
                        checkedTrackColor = accent.copy(alpha = 0.40f),
                        checkedBorderColor = accent,
                    ),
                )
            }
            preview()
        }
    }
}

@Composable
private fun StepHeader(title: String, subtitle: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}
