// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.dialogs

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dfdx047.liquidfiles.data.cloud.CloudAccount
import com.dfdx047.liquidfiles.data.cloud.CloudAccountStore
import com.dfdx047.liquidfiles.data.cloud.CloudConnectionResult
import com.dfdx047.liquidfiles.data.cloud.CloudOAuthManager
import com.dfdx047.liquidfiles.data.cloud.CloudProvider
import com.dfdx047.liquidfiles.data.cloud.GoogleDriveNativeAuth
import com.dfdx047.liquidfiles.data.cloud.OAuthOutcome
import com.dfdx047.liquidfiles.data.cloud.S3Client
import com.dfdx047.liquidfiles.data.cloud.WebDavClient
import com.dfdx047.liquidfiles.data.cloud.WebDavPreset
import com.dfdx047.liquidfiles.ui.components.GlassButton
import com.dfdx047.liquidfiles.ui.components.GlassChip
import com.dfdx047.liquidfiles.ui.components.GlassIconButton
import com.dfdx047.liquidfiles.ui.components.liquidGlass
import com.dfdx047.liquidfiles.ui.i18n.s
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.theme.TextPrimary
import com.dfdx047.liquidfiles.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private enum class AddCloudStep {
    PICKER,
    OAUTH_SETUP,
    WEBDAV,
    S3,
}

/**
 * Diálogo Liquid Glass para conectar uma nova conta na nuvem:
 *  - OAuth 2.0 PKCE em 1 toque (Google Drive, OneDrive, Dropbox)
 *  - Formulário compacto WebDAV com presets (Nextcloud, Koofr, pCloud, Custom) + Testar Conexão
 *  - Formulário S3 Compatível (R2, Backblaze B2, MinIO, Wasabi, AWS S3) + Testar Conexão
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddCloudDialog(
    onDismiss: () -> Unit,
    onConnected: (CloudAccount) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var step by remember { mutableStateOf(AddCloudStep.PICKER) }
    var feedback by remember { mutableStateOf<CloudConnectionResult?>(null) }
    var waitingOAuth by remember { mutableStateOf<CloudProvider?>(null) }
    var testing by remember { mutableStateOf(false) }

    // Configuração rápida in-app para OAuth quando Client ID não está embutido
    var setupProvider by remember { mutableStateOf(CloudProvider.GOOGLE_DRIVE) }
    var setupClientIdDraft by remember { mutableStateOf("") }
    var setupClientSecretDraft by remember { mutableStateOf("") }
    var showSetupSecret by remember { mutableStateOf(false) }
    var setupUseLoopback by remember { mutableStateOf(CloudOAuthManager.isGoogleLoopbackEnabled(context)) }
    var setupNativeHint by remember { mutableStateOf<String?>(null) }
    val appSha1 = remember { GoogleDriveNativeAuth.appSigningSha1(context) }

    fun openOAuthSetup(
        provider: CloudProvider,
        nativeHint: String? = null,
        initialError: String? = null,
    ) {
        setupProvider = provider
        setupClientIdDraft = CloudAccountStore.getCustomClientId(context, provider)
        setupClientSecretDraft = CloudAccountStore.getCustomClientSecret(context, provider)
        showSetupSecret = false
        if (provider == CloudProvider.GOOGLE_DRIVE) {
            setupUseLoopback = CloudOAuthManager.isGoogleLoopbackEnabled(context)
        }
        setupNativeHint = nativeHint
        feedback = initialError?.takeIf { it.isNotBlank() }?.let { CloudConnectionResult(false, it) }
        step = AddCloudStep.OAUTH_SETUP
    }

    val googleConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        when (val parsed = GoogleDriveNativeAuth.parseConsentResult(context, result.resultCode, result.data)) {
            is GoogleDriveNativeAuth.NativeAuthStep.Authorized -> {
                scope.launch {
                    when (val outcome = GoogleDriveNativeAuth.completeSignIn(context, parsed.accessToken)) {
                        is OAuthOutcome.Success -> {
                            waitingOAuth = null
                            onConnected(outcome.account)
                        }
                        is OAuthOutcome.Error -> {
                            waitingOAuth = null
                            feedback = CloudConnectionResult(false, outcome.message)
                        }
                    }
                }
            }
            is GoogleDriveNativeAuth.NativeAuthStep.Failed -> {
                waitingOAuth = null
                val hasFallbackClientId = CloudOAuthManager.clientIdFor(context, CloudProvider.GOOGLE_DRIVE).isNotBlank()
                if (parsed.isDeveloperError && !hasFallbackClientId) {
                    openOAuthSetup(
                        CloudProvider.GOOGLE_DRIVE,
                        nativeHint = tr(
                            "O login nativo exige que o pacote + SHA-1 abaixo estejam cadastrados em um Client ID Android no Google Cloud Console. Ou cole um Client ID OAuth (Android :/oauth2callback ou Desktop 127.0.0.1) abaixo.",
                            "Native sign-in requires the package + SHA-1 below to be registered in a Google Cloud Console Android Client ID. Or paste an OAuth Client ID (Android :/oauth2callback or Desktop 127.0.0.1) below.",
                            "El acceso nativo requiere registrar el paquete + SHA-1 en Google Cloud Console. O pega un Client ID OAuth abajo.",
                        ),
                        initialError = parsed.message,
                    )
                } else {
                    feedback = CloudConnectionResult(false, parsed.message)
                }
            }
            else -> waitingOAuth = null
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        feedback = CloudConnectionResult(
            true,
            tr("Copiado: $text", "Copied: $text", "Copiado: $text"),
        )
    }

    fun launchOAuthOrSetup(provider: CloudProvider) {
        feedback = null
        val clientId = CloudOAuthManager.clientIdFor(context, provider)
        if (clientId.isNotBlank()) {
            waitingOAuth = provider
            val useLoopback = provider == CloudProvider.GOOGLE_DRIVE &&
                CloudOAuthManager.isGoogleLoopbackEnabled(context)
            val err = CloudOAuthManager.startOAuth(context, provider, useLoopback = useLoopback)
            if (err != null) {
                waitingOAuth = null
                feedback = CloudConnectionResult(false, err)
            }
        } else {
            openOAuthSetup(provider)
        }
    }

    fun tryGoogleDriveNativeSignIn() {
        feedback = null
        if (!GoogleDriveNativeAuth.isAvailable(context)) {
            feedback = CloudConnectionResult(
                false,
                tr(
                    "Google Play Services indisponível neste aparelho. Use OAuth PKCE com Client ID.",
                    "Google Play Services unavailable on this device. Use OAuth PKCE with a Client ID.",
                    "Google Play Services no está disponible. Usa OAuth PKCE con un Client ID.",
                ),
            )
            return
        }
        waitingOAuth = CloudProvider.GOOGLE_DRIVE
        scope.launch {
            when (val res = GoogleDriveNativeAuth.requestAuthorization(context)) {
                is GoogleDriveNativeAuth.NativeAuthStep.NeedsConsent -> {
                    googleConsentLauncher.launch(IntentSenderRequest.Builder(res.intentSender).build())
                }
                is GoogleDriveNativeAuth.NativeAuthStep.Authorized -> {
                    when (val outcome = GoogleDriveNativeAuth.completeSignIn(context, res.accessToken)) {
                        is OAuthOutcome.Success -> {
                            waitingOAuth = null
                            onConnected(outcome.account)
                        }
                        is OAuthOutcome.Error -> {
                            waitingOAuth = null
                            feedback = CloudConnectionResult(false, outcome.message)
                        }
                    }
                }
                is GoogleDriveNativeAuth.NativeAuthStep.Failed -> {
                    waitingOAuth = null
                    val hasFallbackClientId = CloudOAuthManager.clientIdFor(context, CloudProvider.GOOGLE_DRIVE).isNotBlank()
                    if (res.isDeveloperError && !hasFallbackClientId) {
                        openOAuthSetup(
                            CloudProvider.GOOGLE_DRIVE,
                            nativeHint = tr(
                                "O Android Google Drive não oferece seletor SAF de pastas e o login nativo exige SHA-1 cadastrado. Configure abaixo um Client ID (Android :/oauth2callback ou Desktop 127.0.0.1).",
                                "Android Google Drive does not support SAF folder trees, and native sign-in requires SHA-1 registration. Configure a Client ID below (Android :/oauth2callback or Desktop 127.0.0.1).",
                                "Google Drive en Android no admite carpetas SAF y el acceso nativo requiere registrar SHA-1. Configura un Client ID abajo.",
                            ),
                            initialError = res.message,
                        )
                    } else {
                        feedback = CloudConnectionResult(false, res.message)
                    }
                }
            }
        }
    }

    fun launchGoogleDriveAuto() {
        feedback = null
        val configuredClientId = CloudOAuthManager.clientIdFor(context, CloudProvider.GOOGLE_DRIVE)
        if (configuredClientId.isNotBlank()) {
            waitingOAuth = CloudProvider.GOOGLE_DRIVE
            val useLoopback = CloudOAuthManager.isGoogleLoopbackEnabled(context)
            val err = CloudOAuthManager.startOAuth(
                context,
                CloudProvider.GOOGLE_DRIVE,
                useLoopback = useLoopback,
            )
            if (err != null) {
                waitingOAuth = null
                feedback = CloudConnectionResult(false, err)
            }
            return
        }
        if (GoogleDriveNativeAuth.isAvailable(context)) {
            tryGoogleDriveNativeSignIn()
        } else {
            openOAuthSetup(CloudProvider.GOOGLE_DRIVE)
        }
    }

    // Campos WebDAV
    var selectedPreset by remember { mutableStateOf(WebDavPreset.NEXTCLOUD) }
    var webdavName by remember { mutableStateOf("Nextcloud") }
    var webdavUrl by remember { mutableStateOf("") }
    var webdavUser by remember { mutableStateOf("") }
    var webdavPass by remember { mutableStateOf("") }
    var showWebdavPass by remember { mutableStateOf(false) }

    // Campos S3
    var s3Name by remember { mutableStateOf("") }
    var s3Endpoint by remember { mutableStateOf("https://s3.us-east-1.amazonaws.com") }
    var s3Bucket by remember { mutableStateOf("") }
    var s3Region by remember { mutableStateOf("us-east-1") }
    var s3AccessKey by remember { mutableStateOf("") }
    var s3SecretKey by remember { mutableStateOf("") }
    var s3PathStyle by remember { mutableStateOf(true) }
    var showS3Secret by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        CloudOAuthManager.oauthEvents.collect { outcome ->
            waitingOAuth = null
            when (outcome) {
                is OAuthOutcome.Success -> onConnected(outcome.account)
                is OAuthOutcome.Error -> feedback = CloudConnectionResult(false, outcome.message)
            }
        }
    }

    fun buildWebDavAccount(): CloudAccount = CloudAccount(
        provider = CloudProvider.WEBDAV,
        displayName = webdavName.trim().ifBlank { selectedPreset.label },
        emailOrUser = webdavUser.trim(),
        endpointUrl = webdavUrl.trim(),
        username = webdavUser.trim(),
        password = webdavPass,
    )

    fun buildS3Account(): CloudAccount = CloudAccount(
        provider = CloudProvider.S3,
        displayName = s3Name.trim().ifBlank { s3Bucket.trim().ifBlank { "S3" } },
        emailOrUser = s3Bucket.trim(),
        endpointUrl = s3Endpoint.trim(),
        bucket = s3Bucket.trim(),
        region = s3Region.trim().ifBlank { "us-east-1" },
        accessKeyId = s3AccessKey.trim(),
        secretAccessKey = s3SecretKey.trim(),
        s3PathStyle = s3PathStyle,
    )

    val title = when (step) {
        AddCloudStep.PICKER -> s("Conectar Nuvem", "Connect Cloud", "Conectar Nube")
        AddCloudStep.OAUTH_SETUP -> when (setupProvider) {
            CloudProvider.GOOGLE_DRIVE -> "Google Drive"
            CloudProvider.ONEDRIVE -> "OneDrive"
            CloudProvider.DROPBOX -> "Dropbox"
            else -> s("Configurar OAuth", "Configure OAuth", "Configurar OAuth")
        }
        AddCloudStep.WEBDAV -> "WebDAV"
        AddCloudStep.S3 -> s("S3 Compatível", "S3 Compatible", "S3 Compatible")
    }

    val canSaveForm = when (step) {
        AddCloudStep.PICKER -> false
        AddCloudStep.OAUTH_SETUP -> setupClientIdDraft.isNotBlank()
        AddCloudStep.WEBDAV -> webdavUrl.isNotBlank()
        AddCloudStep.S3 -> s3Bucket.isNotBlank() && s3AccessKey.isNotBlank() && s3SecretKey.isNotBlank()
    }

    GlassDialog(
        onDismiss = onDismiss,
        title = title,
        confirmText = when (step) {
            AddCloudStep.PICKER -> s("Fechar", "Close", "Cerrar")
            AddCloudStep.OAUTH_SETUP -> s("Salvar e Conectar", "Save & Connect", "Guardar y Conectar")
            AddCloudStep.WEBDAV, AddCloudStep.S3 -> s("Salvar", "Save", "Guardar")
        },
        confirmEnabled = if (step == AddCloudStep.PICKER) true else canSaveForm && !testing,
        dismissText = if (step == AddCloudStep.PICKER) "" else null,
        onConfirm = {
            when (step) {
                AddCloudStep.PICKER -> onDismiss()
                AddCloudStep.OAUTH_SETUP -> {
                    CloudAccountStore.saveCustomClientId(context, setupProvider, setupClientIdDraft)
                    val useLoopback = setupProvider == CloudProvider.GOOGLE_DRIVE && setupUseLoopback
                    if (setupProvider == CloudProvider.GOOGLE_DRIVE) {
                        CloudAccountStore.saveCustomClientSecret(
                            context,
                            setupProvider,
                            if (useLoopback) setupClientSecretDraft else "",
                        )
                        CloudOAuthManager.setGoogleLoopbackEnabled(context, useLoopback)
                    }
                    step = AddCloudStep.PICKER
                    waitingOAuth = setupProvider
                    val err = CloudOAuthManager.startOAuth(context, setupProvider, useLoopback = useLoopback)
                    if (err != null) {
                        waitingOAuth = null
                        feedback = CloudConnectionResult(false, err)
                    }
                }
                AddCloudStep.WEBDAV -> {
                    val acc = buildWebDavAccount().let { base ->
                        val quota = feedback?.quota
                        if (quota != null) base.copy(usedBytes = quota.usedBytes, totalBytes = quota.totalBytes) else base
                    }
                    CloudAccountStore.save(context, acc)
                    onConnected(acc)
                }
                AddCloudStep.S3 -> {
                    val acc = buildS3Account()
                    CloudAccountStore.save(context, acc)
                    onConnected(acc)
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(),  // rolagem fornecida pelo GlassDialog
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (step != AddCloudStep.PICKER) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = s("Voltar", "Back", "Volver"),
                        onClick = {
                            feedback = null
                            step = AddCloudStep.PICKER
                        },
                        size = 34.dp,
                    )
                    Text(
                        text = s("Escolher outro provedor", "Choose another provider", "Elegir otro proveedor"),
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            when (step) {
                AddCloudStep.PICKER -> {
                    Text(
                        text = s(
                            "Selecione um serviço em nuvem para acessar e enviar arquivos.",
                            "Select a cloud service to browse and upload files.",
                            "Selecciona un servicio en la nube para explorar y subir archivos.",
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )

                    FlowRow(
                        maxItemsInEachRow = 2,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        ProviderCard(
                            title = "Google Drive",
                            subtitle = if (CloudOAuthManager.clientIdFor(context, CloudProvider.GOOGLE_DRIVE).isNotBlank()) {
                                "OAuth 2.0 PKCE"
                            } else if (GoogleDriveNativeAuth.isAvailable(context)) {
                                s("Google / OAuth PKCE", "Google / OAuth PKCE", "Google / OAuth PKCE")
                            } else {
                                "OAuth 2.0"
                            },
                            icon = Icons.Rounded.CloudQueue,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.weight(1f),
                            onClick = { launchGoogleDriveAuto() },
                        )
                        ProviderCard(
                            title = "OneDrive",
                            subtitle = "Microsoft Graph",
                            icon = Icons.Rounded.Cloud,
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.weight(1f),
                            onClick = { launchOAuthOrSetup(CloudProvider.ONEDRIVE) },
                        )
                        ProviderCard(
                            title = "Dropbox",
                            subtitle = "API v2",
                            icon = Icons.Rounded.FolderShared,
                            tint = Color(0xFF60A5FA),
                            modifier = Modifier.weight(1f),
                            onClick = { launchOAuthOrSetup(CloudProvider.DROPBOX) },
                        )
                        ProviderCard(
                            title = "WebDAV",
                            subtitle = "Nextcloud · Koofr · NAS",
                            icon = Icons.Rounded.Dns,
                            tint = Color(0xFFA78BFA),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                feedback = null
                                step = AddCloudStep.WEBDAV
                            },
                        )
                    }

                    ProviderCard(
                        title = s("S3 Compatível", "S3 Compatible", "S3 Compatible"),
                        subtitle = "Cloudflare R2 · Backblaze B2 · MinIO · AWS S3",
                        icon = Icons.Rounded.Storage,
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            feedback = null
                            step = AddCloudStep.S3
                        },
                    )

                    if (waitingOAuth != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidGlass(RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = s(
                                    "Conclua a autorização e retorne ao LiquidFiles…",
                                    "Complete sign-in and return to LiquidFiles…",
                                    "Completa el inicio de sesión y vuelve…",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                            )
                        }
                    }
                }

                AddCloudStep.OAUTH_SETUP -> {
                    Text(
                        text = setupNativeHint ?: s(
                            "Cole seu Client ID / App Key abaixo (salvo criptografado no aparelho, sem recompilar).",
                            "Paste your Client ID / App Key below (stored encrypted on device, no recompile needed).",
                            "Pega tu Client ID / App Key abajo (guardado cifrado en el dispositivo).",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )

                    if (setupProvider == CloudProvider.GOOGLE_DRIVE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GlassChip(
                                text = "Android :/oauth2callback",
                                selected = !setupUseLoopback,
                                modifier = Modifier.weight(1f),
                                onClick = { setupUseLoopback = false },
                            )
                            GlassChip(
                                text = "Desktop 127.0.0.1",
                                selected = setupUseLoopback,
                                modifier = Modifier.weight(1f),
                                onClick = { setupUseLoopback = true },
                            )
                        }
                        if (appSha1.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidGlass(RoundedCornerShape(14.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "Package: ${context.packageName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "SHA-1: $appSha1",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    GlassChip(
                                        text = s("Copiar SHA-1", "Copy SHA-1", "Copiar SHA-1"),
                                        icon = Icons.Rounded.ContentCopy,
                                        modifier = Modifier.weight(1f),
                                        onClick = { copyToClipboard("SHA-1", appSha1) },
                                    )
                                    GlassChip(
                                        text = s("Login Play Services", "Play Services Sign-In", "Acceso Play Services"),
                                        modifier = Modifier.weight(1f),
                                        onClick = { tryGoogleDriveNativeSignIn() },
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val uriToCopy = if (setupProvider == CloudProvider.GOOGLE_DRIVE && setupUseLoopback) {
                            "http://127.0.0.1"
                        } else {
                            CloudOAuthManager.redirectUriFor(setupProvider)
                        }
                        GlassChip(
                            text = s("Copiar URI", "Copy URI", "Copiar URI"),
                            icon = Icons.Rounded.ContentCopy,
                            modifier = Modifier.weight(1f),
                            onClick = { copyToClipboard("Redirect URI", uriToCopy) },
                        )
                        GlassChip(
                            text = s("Abrir Console", "Open Console", "Abrir Consola"),
                            icon = Icons.AutoMirrored.Rounded.OpenInNew,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val url = CloudOAuthManager.consoleUrlFor(setupProvider)
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            },
                        )
                    }

                    GlassTextField(
                        value = setupClientIdDraft,
                        onValueChange = { setupClientIdDraft = it; feedback = null },
                        placeholder = if (setupProvider == CloudProvider.DROPBOX) {
                            "App Key (Dropbox)"
                        } else {
                            "Client ID (OAuth PKCE)"
                        },
                    )
                    if (setupProvider == CloudProvider.GOOGLE_DRIVE && setupUseLoopback) {
                        MaskedGlassField(
                            value = setupClientSecretDraft,
                            onValueChange = { setupClientSecretDraft = it; feedback = null },
                            placeholder = s(
                                "Client Secret (Desktop OAuth)",
                                "Client Secret (Desktop OAuth)",
                                "Client Secret (Desktop OAuth)",
                            ),
                            revealed = showSetupSecret,
                            onToggleReveal = { showSetupSecret = !showSetupSecret },
                        )
                    }
                }

                AddCloudStep.WEBDAV -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        WebDavPreset.entries.forEach { preset ->
                            GlassChip(
                                text = preset.label,
                                selected = selectedPreset == preset,
                                onClick = {
                                    selectedPreset = preset
                                    webdavName = preset.label
                                    if (preset == WebDavPreset.KOOFR || preset == WebDavPreset.PCLOUD) {
                                        webdavUrl = preset.defaultUrl
                                    }
                                    feedback = null
                                },
                            )
                        }
                    }
                    GlassTextField(
                        value = webdavName,
                        onValueChange = { webdavName = it },
                        placeholder = s("Nome de exibição", "Display name", "Nombre visible"),
                    )
                    GlassTextField(
                        value = webdavUrl,
                        onValueChange = { webdavUrl = it; feedback = null },
                        placeholder = selectedPreset.hint,
                        keyboardType = KeyboardType.Uri,
                    )
                    GlassTextField(
                        value = webdavUser,
                        onValueChange = { webdavUser = it; feedback = null },
                        placeholder = s("Usuário / E-mail", "Username / Email", "Usuario / Correo"),
                    )
                    MaskedGlassField(
                        value = webdavPass,
                        onValueChange = { webdavPass = it; feedback = null },
                        placeholder = s("Senha / App Password", "Password / App Password", "Contraseña / App Password"),
                        revealed = showWebdavPass,
                        onToggleReveal = { showWebdavPass = !showWebdavPass },
                    )
                    GlassButton(
                        text = if (testing) {
                            s("Testando…", "Testing…", "Probando…")
                        } else {
                            s("Testar Conexão", "Test Connection", "Probar Conexión")
                        },
                        enabled = webdavUrl.isNotBlank() && !testing,
                        onClick = {
                            testing = true
                            feedback = null
                            scope.launch {
                                feedback = WebDavClient(buildWebDavAccount()).testConnection()
                                testing = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                AddCloudStep.S3 -> {
                    GlassTextField(
                        value = s3Name,
                        onValueChange = { s3Name = it },
                        placeholder = s("Nome da conta (ex: Meu R2)", "Account name (e.g. My R2)", "Nombre de cuenta (ej: Mi R2)"),
                    )
                    GlassTextField(
                        value = s3Endpoint,
                        onValueChange = { s3Endpoint = it; feedback = null },
                        placeholder = "Endpoint (https://...)",
                        keyboardType = KeyboardType.Uri,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassTextField(
                            value = s3Bucket,
                            onValueChange = { s3Bucket = it; feedback = null },
                            placeholder = "Bucket",
                            modifier = Modifier.weight(1.3f),
                        )
                        GlassTextField(
                            value = s3Region,
                            onValueChange = { s3Region = it; feedback = null },
                            placeholder = "Region",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    GlassTextField(
                        value = s3AccessKey,
                        onValueChange = { s3AccessKey = it; feedback = null },
                        placeholder = "Access Key ID",
                    )
                    MaskedGlassField(
                        value = s3SecretKey,
                        onValueChange = { s3SecretKey = it; feedback = null },
                        placeholder = "Secret Access Key",
                        revealed = showS3Secret,
                        onToggleReveal = { showS3Secret = !showS3Secret },
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { s3PathStyle = !s3PathStyle },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = s("Usar Path-Style (R2 / MinIO / B2)", "Use Path-Style (R2 / MinIO / B2)", "Usar Path-Style (R2 / MinIO / B2)"),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(checked = s3PathStyle, onCheckedChange = { s3PathStyle = it })
                    }
                    GlassButton(
                        text = if (testing) {
                            s("Testando…", "Testing…", "Probando…")
                        } else {
                            s("Testar Conexão", "Test Connection", "Probar Conexión")
                        },
                        enabled = canSaveForm && !testing,
                        onClick = {
                            testing = true
                            feedback = null
                            scope.launch {
                                feedback = S3Client(buildS3Account()).testConnection()
                                testing = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            feedback?.let { res ->
                val color = if (res.ok) Color(0xFF4ADE80) else Color(0xFFFF8A96)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(color.copy(alpha = 0.12f))
                        .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (res.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (res.ok && res.accountName.isNotBlank()) {
                            "${tr("Conexão bem-sucedida", "Connection successful", "Conexión exitosa")}: ${res.accountName}"
                        } else {
                            res.message
                        },
                        color = color,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .liquidGlass(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(tint.copy(alpha = 0.16f), CircleShape)
                .border(1.dp, tint.copy(alpha = 0.38f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Text(
            text = title,
            color = TextPrimary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Text(
            text = subtitle,
            color = TextSecondary,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

@Composable
private fun MaskedGlassField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = TextSecondary.copy(alpha = 0.6f),
                    style = TextStyle(fontSize = 15.sp),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggleReveal),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}
