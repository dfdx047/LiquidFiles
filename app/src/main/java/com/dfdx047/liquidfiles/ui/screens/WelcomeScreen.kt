package com.dfdx047.liquidfiles.ui.screens

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleEventEffect
import com.dfdx047.liquidfiles.data.StoragePermission
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.LiquidGlassCard
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary

@Composable
fun WelcomeScreen(onGranted: () -> Unit) {
    val context = LocalContext.current

    // Detecta automaticamente ao voltar da tela de configuração (ON_RESUME)
    LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        if (StoragePermission.hasAccess(context)) onGranted()
    }

    val legacyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (StoragePermission.hasAccess(context)) onGranted()
    }

    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
        label = "glow",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Ícone da gota com brilho pulsante (tamanho fixo evita jitter de layout)
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .graphicsLayer {
                        scaleX = glow
                        scaleY = glow
                    },
                contentAlignment = Alignment.Center,
            ) {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxSize(),
                    shape = CircleShape,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(24.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WaterDrop,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp),
                    )
                }
            }

            Spacer(Modifier.height(28.dp))

            Text(
                text = s(
                    "Bem-vindo ao LiquidFiles",
                    "Welcome to LiquidFiles",
                    "Bienvenido a LiquidFiles",
                ),
                style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(12.dp))

            Text(
                text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    s(
                        "O LiquidFiles precisa do acesso a todos os arquivos para listar, organizar e abrir as pastas do seu armazenamento interno. Seus arquivos nunca saem do aparelho.",
                        "LiquidFiles needs all files access to list, organize, and open folders on your internal storage. Your files never leave your device.",
                        "LiquidFiles necesita acceso a todos los archivos para listar, organizar y abrir las carpetas de tu almacenamiento interno. Tus archivos nunca salen del dispositivo.",
                    )
                } else {
                    s(
                        "O LiquidFiles precisa da permissão de armazenamento para listar, organizar e abrir as pastas do seu armazenamento interno.",
                        "LiquidFiles needs storage permission to list, organize, and open folders on your internal storage.",
                        "LiquidFiles necesita permiso de almacenamiento para listar, organizar y abrir las carpetas de tu almacenamiento interno.",
                    )
                },
                style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(32.dp))

            GlassButton(
                text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    s("Conceder acesso a arquivos", "Grant file access", "Conceder acceso a archivos")
                } else {
                    s("Conceder permissão", "Grant permission", "Conceder permiso")
                },
                onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        runCatching { context.startActivity(StoragePermission.manageSettingsIntent(context)) }
                            .onFailure {
                                runCatching { context.startActivity(StoragePermission.manageAllFilesIntent()) }
                            }
                    } else {
                        legacyLauncher.launch(StoragePermission.legacyPermissions)
                    }
                },
                icon = Icons.Rounded.FolderOpen,
                fill = true,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = s(
                    "Ao voltar para o app, o acesso é detectado automaticamente.",
                    "When you return to the app, access is detected automatically.",
                    "Al volver a la app, el acceso se detecta automáticamente.",
                ),
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = TextSecondary.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
        }
    }
}