// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.liquidfiles.data.apk.ApkPatchResult
import com.dfdx047.liquidfiles.data.apk.ApkPatcher
import com.dfdx047.liquidfiles.data.apk.KeystoreConfig
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.io.File

enum class ApkToolMode {
    CLONE,
    SIGN,
    INJECT_DOC_PROVIDER,
}

/**
 * Diálogo Liquid Glass para executar ferramentas de APK no dispositivo:
 *  - Clonar APK (novo package + label + authorities + assinatura v1/v2/v3)
 *  - Assinar APK (chave embutida LiquidFiles ou keystore .p12/.jks própria)
 *  - Injetar DocumentsProvider (expõe /data/data/<pkg> e Android/data/<pkg> via SAF)
 */
@Composable
fun ApkToolsDialog(
    sourceApkFile: File,
    displayName: String,
    mode: ApkToolMode,
    outputDir: String,
    onDismiss: () -> Unit,
    onCompleted: (ApkPatchResult) -> Unit,
    onInstallOutput: (File) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentPkg by remember { mutableStateOf("") }
    var newPackageName by remember { mutableStateOf("") }
    var newLabel by remember { mutableStateOf("") }

    var useBuiltinKey by remember { mutableStateOf(true) }
    var customKeystorePath by remember { mutableStateOf("") }
    var customStorePass by remember { mutableStateOf("") }
    var customAlias by remember { mutableStateOf("") }
    var customKeyPass by remember { mutableStateOf("") }

    var running by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<ApkPatchResult?>(null) }

    LaunchedEffect(sourceApkFile.absolutePath) {
        val (pkg, label) = ApkPatcher.readManifestPackage(sourceApkFile)
        currentPkg = pkg.orEmpty()
        if (newPackageName.isBlank()) {
            newPackageName = if (currentPkg.isNotBlank()) "$currentPkg.clone" else "com.liquidfiles.clone"
        }
        if (newLabel.isBlank() && !label.isNullOrBlank()) {
            newLabel = "$label Clone"
        }
    }

    val suffix = when (mode) {
        ApkToolMode.CLONE -> "_clone"
        ApkToolMode.SIGN -> "_signed"
        ApkToolMode.INJECT_DOC_PROVIDER -> "_docprovider"
    }
    val baseName = displayName.substringBeforeLast('.').ifBlank { sourceApkFile.nameWithoutExtension }
    val outFile = remember(outputDir, baseName, suffix) {
        File(outputDir, "${baseName}${suffix}.apk")
    }

    val title = when (mode) {
        ApkToolMode.CLONE -> s("Clonar APK", "Clone APK", "Clonar APK")
        ApkToolMode.SIGN -> s("Assinar APK", "Sign APK", "Firmar APK")
        ApkToolMode.INJECT_DOC_PROVIDER -> s("Injetar DocumentsProvider", "Inject DocumentsProvider", "Inyectar DocumentsProvider")
    }

    fun executeAction() {
        running = true
        errorMsg = null
        scope.launch {
            val ksCfg = if (!useBuiltinKey && customKeystorePath.isNotBlank()) {
                KeystoreConfig(
                    keystoreFile = File(customKeystorePath.trim()),
                    storePassword = customStorePass,
                    keyAlias = customAlias.trim(),
                    keyPassword = customKeyPass,
                )
            } else {
                null
            }
            val outcome = runCatching {
                when (mode) {
                    ApkToolMode.CLONE -> ApkPatcher.cloneApk(
                        context = context,
                        inputApk = sourceApkFile,
                        outputApk = outFile,
                        newPackageName = newPackageName.trim(),
                        newLabel = newLabel.trim().takeIf { it.isNotBlank() },
                        customKeystore = ksCfg,
                    )
                    ApkToolMode.SIGN -> ApkPatcher.signApk(
                        context = context,
                        inputApk = sourceApkFile,
                        outputApk = outFile,
                        customKeystore = ksCfg,
                    )
                    ApkToolMode.INJECT_DOC_PROVIDER -> ApkPatcher.injectDocumentsProvider(
                        context = context,
                        inputApk = sourceApkFile,
                        outputApk = outFile,
                        customKeystore = ksCfg,
                    )
                }
            }
            running = false
            outcome.onSuccess { res ->
                result = res
                onCompleted(res)
            }.onFailure { err ->
                errorMsg = err.message ?: "APK operation failed"
            }
        }
    }

    val canRun = !running && result == null && when (mode) {
        ApkToolMode.CLONE -> newPackageName.trim().let { it.contains('.') && !it.contains(' ') }
        ApkToolMode.SIGN, ApkToolMode.INJECT_DOC_PROVIDER ->
            useBuiltinKey || customKeystorePath.isNotBlank()
    }

    GlassDialog(
        onDismiss = onDismiss,
        title = title,
        confirmText = if (result != null) {
            s("Concluir", "Done", "Listo")
        } else if (running) {
            s("Processando…", "Processing…", "Procesando…")
        } else {
            s("Executar", "Run", "Ejecutar")
        },
        confirmEnabled = if (result != null) true else canRun,
        onConfirm = {
            if (result != null) onDismiss() else executeAction()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(),  // rolagem fornecida pelo GlassDialog
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (currentPkg.isNotBlank()) {
                    "$displayName ($currentPkg)"
                } else {
                    displayName
                },
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            when (mode) {
                ApkToolMode.CLONE -> {
                    Text(
                        text = s("Novo nome do pacote", "New package name", "Nuevo nombre de paquete"),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                    GlassTextField(
                        value = newPackageName,
                        onValueChange = { newPackageName = it; errorMsg = null },
                        placeholder = "com.exemplo.clone",
                    )
                    Text(
                        text = s("Nome do app (opcional)", "App label (optional)", "Nombre de la app (opcional)"),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                    GlassTextField(
                        value = newLabel,
                        onValueChange = { newLabel = it },
                        placeholder = s("Ex: App Clone", "e.g. App Clone", "Ej: App Clon"),
                    )
                }

                ApkToolMode.SIGN -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassChip(
                            text = s("Chave LiquidFiles (v1+v2+v3)", "LiquidFiles Key (v1+v2+v3)", "Clave LiquidFiles"),
                            selected = useBuiltinKey,
                            onClick = { useBuiltinKey = true },
                        )
                        GlassChip(
                            text = s("Keystore própria", "Custom Keystore", "Keystore propia"),
                            selected = !useBuiltinKey,
                            onClick = { useBuiltinKey = false },
                        )
                    }
                    if (!useBuiltinKey) {
                        GlassTextField(
                            value = customKeystorePath,
                            onValueChange = { customKeystorePath = it },
                            placeholder = "/storage/emulated/0/.../release.p12",
                        )
                        GlassTextField(
                            value = customAlias,
                            onValueChange = { customAlias = it },
                            placeholder = s("Alias da chave", "Key alias", "Alias de clave"),
                        )
                        GlassTextField(
                            value = customStorePass,
                            onValueChange = { customStorePass = it },
                            placeholder = s("Senha da keystore", "Store password", "Contraseña keystore"),
                        )
                        GlassTextField(
                            value = customKeyPass,
                            onValueChange = { customKeyPass = it },
                            placeholder = s("Senha da chave (se diferente)", "Key password (if different)", "Contraseña de clave"),
                        )
                    }
                }

                ApkToolMode.INJECT_DOC_PROVIDER -> {
                    val authorityPreview = if (currentPkg.isNotBlank()) {
                        "$currentPkg.liquidfiles.documents"
                    } else {
                        "<pacote>.liquidfiles.documents"
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = s(
                                "Injeta o DocumentsProvider do LiquidFiles no APK e assina v1/v2/v3.",
                                "Injects LiquidFiles DocumentsProvider into the APK and signs v1/v2/v3.",
                                "Inyecta el DocumentsProvider de LiquidFiles en el APK y lo firma v1/v2/v3.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Authority: $authorityPreview",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = s(
                                "Depois de instalar o APK gerado, abra \"Adicionar Armazenamento → DocumentsProvider / SAF\" para acessar /data/data e Android/data dele sem root.",
                                "After installing the output APK, open \"Add Storage → DocumentsProvider / SAF\" to access its /data/data and Android/data without root.",
                                "Tras instalar el APK generado, abre \"Añadir Almacenamiento → DocumentsProvider / SAF\" para acceder a /data/data y Android/data sin root.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                        )
                    }
                }
            }

            Text(
                text = s("Saída: ${outFile.name}", "Output: ${outFile.name}", "Salida: ${outFile.name}"),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (running) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = s("Reempacotando e assinando APK…", "Repacking & signing APK…", "Reempaquetando y firmando APK…"),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                    )
                }
            }

            errorMsg?.let { msg ->
                val color = Color(0xFFFF8A96)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(color.copy(alpha = 0.12f))
                        .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                    Text(msg, color = color, style = MaterialTheme.typography.labelSmall)
                }
            }

            result?.let { res ->
                val okColor = Color(0xFF4ADE80)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(okColor.copy(alpha = 0.12f))
                        .border(1.dp, okColor.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = okColor, modifier = Modifier.size(18.dp))
                        Text(
                            text = s("APK pronto e assinado!", "APK ready & signed!", "¡APK listo y firmado!"),
                            color = okColor,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = res.outputFile.absolutePath,
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    GlassButton(
                        text = s("Instalar APK gerado", "Install generated APK", "Instalar APK generado"),
                        icon = Icons.Rounded.InstallMobile,
                        fill = true,
                        onClick = { onInstallOutput(res.outputFile) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}
