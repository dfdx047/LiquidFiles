// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.browser.customtabs.CustomTabsIntent
import com.dfdx047.liquidfiles.BuildConfig
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

sealed interface OAuthOutcome {
    data class Success(val account: CloudAccount) : OAuthOutcome
    data class Error(val message: String) : OAuthOutcome
}

private data class PendingPkceSession(
    val provider: CloudProvider,
    val codeVerifier: String,
    val state: String,
    val redirectUri: String,
)

/**
 * Gerenciador OAuth 2.0 + PKCE (RFC 7636) via Chrome Custom Tabs e deep link
 * `com.dfdx047.liquidfiles://oauth2callback`, além de refresh automático de tokens.
 */
object CloudOAuthManager {

    const val REDIRECT_URI = "com.dfdx047.liquidfiles://oauth2callback"
    /** Google OAuth Android exige formato reverse-DNS com barra simples (`:/`). */
    const val GOOGLE_REDIRECT_URI = "com.dfdx047.liquidfiles:/oauth2callback"
    private const val PREFS_PENDING = "liquidfiles_cloud_oauth_pending"
    private const val PREFS_CONFIG = "liquidfiles_cloud_oauth_config"

    fun redirectUriFor(provider: CloudProvider): String =
        if (provider == CloudProvider.GOOGLE_DRIVE) GOOGLE_REDIRECT_URI else REDIRECT_URI

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val rng = SecureRandom()

    private val _oauthEvents = MutableSharedFlow<OAuthOutcome>(extraBufferCapacity = 8)
    val oauthEvents: SharedFlow<OAuthOutcome> = _oauthEvents.asSharedFlow()

    @Volatile
    private var pendingSession: PendingPkceSession? = null

    @Volatile
    private var activeLoopbackSocket: ServerSocket? = null

    @Volatile
    private var loopbackJob: Job? = null

    fun clientIdFor(context: Context, provider: CloudProvider): String {
        val buildId = when (provider) {
            CloudProvider.GOOGLE_DRIVE -> BuildConfig.CLOUD_GOOGLE_CLIENT_ID
            CloudProvider.ONEDRIVE -> BuildConfig.CLOUD_ONEDRIVE_CLIENT_ID
            CloudProvider.DROPBOX -> BuildConfig.CLOUD_DROPBOX_CLIENT_ID
            else -> ""
        }.trim()
        return buildId.ifBlank { CloudAccountStore.getCustomClientId(context, provider) }
    }

    fun clientSecretFor(context: Context, provider: CloudProvider): String =
        CloudAccountStore.getCustomClientSecret(context, provider)

    fun isGoogleLoopbackEnabled(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_CONFIG, Context.MODE_PRIVATE)
            .getBoolean("google_loopback", false)

    fun setGoogleLoopbackEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_CONFIG, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("google_loopback", enabled)
            .apply()
    }

    fun propKeyFor(provider: CloudProvider): String = when (provider) {
        CloudProvider.GOOGLE_DRIVE -> "CLOUD_GOOGLE_CLIENT_ID"
        CloudProvider.ONEDRIVE -> "CLOUD_ONEDRIVE_CLIENT_ID"
        CloudProvider.DROPBOX -> "CLOUD_DROPBOX_CLIENT_ID"
        else -> ""
    }

    fun consoleUrlFor(provider: CloudProvider): String = when (provider) {
        CloudProvider.GOOGLE_DRIVE -> "https://console.cloud.google.com/apis/credentials"
        CloudProvider.ONEDRIVE -> "https://portal.azure.com/#view/Microsoft_AAD_RegisteredApps/ApplicationsListBlade"
        CloudProvider.DROPBOX -> "https://www.dropbox.com/developers/apps"
        else -> ""
    }

    /**
     * Inicia o fluxo OAuth 2.0 PKCE em Chrome Custom Tabs.
     * Quando [useLoopback] é true (ideal para Client ID "Aplicativo para computador / Desktop"
     * do Google Cloud), abre um servidor local temporário em `http://127.0.0.1:<porta>/oauth2callback`.
     * Retorna null quando a tela de autorização foi aberta com sucesso,
     * ou uma mensagem amigável caso o Client ID não esteja configurado ou o navegador falhe.
     */
    private const val TAG = "LiquidFilesDrive"

    fun startOAuth(
        context: Context,
        provider: CloudProvider,
        useLoopback: Boolean = false,
    ): String? {
        val clientId = clientIdFor(context, provider)
        if (clientId.isBlank()) {
            Log.w(TAG, "startOAuth aborted: blank clientId for provider=$provider")
            val key = propKeyFor(provider)
            return tr(
                "Configure o Client ID ($key) antes de conectar.",
                "Configure the Client ID ($key) before connecting.",
                "Configura el Client ID ($key) antes de conectar.",
            )
        }

        stopLoopback()
        val verifier = randomUrlSafe(48)
        val challenge = sha256UrlSafe(verifier)
        val state = randomUrlSafe(24)

        val loopbackSocket: ServerSocket? = if (useLoopback && provider == CloudProvider.GOOGLE_DRIVE) {
            runCatching {
                ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply {
                    soTimeout = 180_000
                }
            }.getOrElse { err ->
                Log.e(TAG, "startOAuth loopback bind failed: ${err.message}", err)
                return tr(
                    "Não foi possível iniciar o listener local OAuth: ${err.message}",
                    "Could not start local OAuth listener: ${err.message}",
                    "No se pudo iniciar el listener local OAuth: ${err.message}",
                )
            }
        } else {
            null
        }

        val redirectUri = if (loopbackSocket != null) {
            "http://127.0.0.1:${loopbackSocket.localPort}/oauth2callback"
        } else {
            redirectUriFor(provider)
        }
        savePending(context, PendingPkceSession(provider, verifier, state, redirectUri))

        if (loopbackSocket != null) {
            activeLoopbackSocket = loopbackSocket
            val appCtx = context.applicationContext
            loopbackJob = scope.launch {
                listenForLoopbackCallback(appCtx, loopbackSocket)
            }
        }

        val authUri = when (provider) {
            CloudProvider.GOOGLE_DRIVE -> Uri.parse("https://accounts.google.com/o/oauth2/v2/auth")
                .buildUpon()
                .appendQueryParameter("client_id", clientId)
                .appendQueryParameter("redirect_uri", redirectUri)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter(
                    "scope",
                    "https://www.googleapis.com/auth/drive https://www.googleapis.com/auth/userinfo.email https://www.googleapis.com/auth/userinfo.profile",
                )
                .appendQueryParameter("access_type", "offline")
                .appendQueryParameter("prompt", "consent")
                .appendQueryParameter("code_challenge", challenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("state", state)
                .build()

            CloudProvider.ONEDRIVE -> Uri.parse("https://login.microsoftonline.com/common/oauth2/v2.0/authorize")
                .buildUpon()
                .appendQueryParameter("client_id", clientId)
                .appendQueryParameter("redirect_uri", redirectUri)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("scope", "Files.ReadWrite.All User.Read offline_access")
                .appendQueryParameter("code_challenge", challenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("state", state)
                .build()

            CloudProvider.DROPBOX -> Uri.parse("https://www.dropbox.com/oauth2/authorize")
                .buildUpon()
                .appendQueryParameter("client_id", clientId)
                .appendQueryParameter("redirect_uri", redirectUri)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("token_access_type", "offline")
                .appendQueryParameter("code_challenge", challenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("state", state)
                .build()

            else -> {
                stopLoopback()
                return tr("Provedor sem suporte a OAuth.", "Provider does not support OAuth.", "El proveedor no admite OAuth.")
            }
        }

        return runCatching {
            val customTabs = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            customTabs.intent.addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
            customTabs.launchUrl(context, authUri)
            null
        }.getOrElse {
            runCatching {
                val fallback = Intent(Intent.ACTION_VIEW, authUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
                null
            }.getOrElse { err ->
                stopLoopback()
                clearPending(context.applicationContext)
                err.message ?: tr("Nenhum navegador disponível para OAuth.", "No browser available for OAuth.", "No hay navegador disponible para OAuth.")
            }
        }
    }

    /** Processa o deep link retornado pelo provedor OAuth (`:/oauth2callback` ou `://oauth2callback`). */
    fun handleRedirectUri(context: Context, uri: Uri?) {
        if (uri == null) return
        val isCallback = uri.scheme == "com.dfdx047.liquidfiles" &&
            (uri.host == "oauth2callback" || uri.path == "/oauth2callback")
        if (!isCallback) return
        processCallbackUri(context.applicationContext, uri)
    }

    private fun listenForLoopbackCallback(appCtx: Context, serverSocket: ServerSocket) {
        try {
            serverSocket.accept().use { client ->
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val requestLine = reader.readLine().orEmpty()
                val target = requestLine.split(' ').getOrNull(1) ?: "/oauth2callback"
                val html = """
                    <!DOCTYPE html>
                    <html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                    <title>LiquidFiles</title>
                    <style>body{font-family:sans-serif;background:#0D1117;color:#F0F6FC;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;text-align:center;padding:24px;}
                    .card{background:#161B22;border:1px solid #30363D;border-radius:18px;padding:24px;max-width:340px;}
                    h2{margin:0 0 8px;font-size:18px;}p{margin:0;color:#8B949E;font-size:14px;}</style></head>
                    <body><div class="card"><h2>LiquidFiles</h2><p>Autenticação recebida. Você já pode voltar para o aplicativo.</p></div></body></html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
                val headers = (
                    "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: text/html; charset=utf-8\r\n" +
                        "Content-Length: ${html.size}\r\n" +
                        "Connection: close\r\n\r\n"
                    ).toByteArray(Charsets.US_ASCII)
                client.getOutputStream().use { out ->
                    out.write(headers)
                    out.write(html)
                    out.flush()
                }
                val callbackUri = Uri.parse("http://127.0.0.1$target")
                processCallbackUri(appCtx, callbackUri)
                runCatching {
                    appCtx.packageManager.getLaunchIntentForPackage(appCtx.packageName)?.apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP,
                        )
                    }?.let { appCtx.startActivity(it) }
                }
            }
        } catch (_: SocketTimeoutException) {
            clearPending(appCtx)
            scope.launch {
                _oauthEvents.emit(
                    OAuthOutcome.Error(
                        tr(
                            "Tempo limite aguardando retorno do login Google (127.0.0.1).",
                            "Timed out waiting for Google sign-in loopback callback.",
                            "Tiempo de espera agotado esperando la respuesta de Google.",
                        ),
                    ),
                )
            }
        } catch (_: Throwable) {
            // Socket fechado manualmente ao iniciar nova tentativa ou cancelar
        } finally {
            if (activeLoopbackSocket === serverSocket) {
                activeLoopbackSocket = null
            }
            runCatching { serverSocket.close() }
        }
    }

    private fun stopLoopback() {
        loopbackJob?.cancel()
        loopbackJob = null
        runCatching { activeLoopbackSocket?.close() }
        activeLoopbackSocket = null
    }

    private fun processCallbackUri(appCtx: Context, uri: Uri) {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val desc = uri.getQueryParameter("error_description") ?: error
            Log.e(TAG, "processCallbackUri OAuth error=$error desc=$desc")
            clearPending(appCtx)
            scope.launch { _oauthEvents.emit(OAuthOutcome.Error(desc)) }
            return
        }

        val code = uri.getQueryParameter("code")
        val state = uri.getQueryParameter("state")
        val session = loadPending(appCtx)
        clearPending(appCtx)

        if (code.isNullOrBlank() || session == null || session.state != state) {
            scope.launch {
                _oauthEvents.emit(
                    OAuthOutcome.Error(
                        tr(
                            "Sessão OAuth inválida ou expirada.",
                            "Invalid or expired OAuth session.",
                            "Sesión OAuth inválida o expirada.",
                        ),
                    ),
                )
            }
            return
        }

        scope.launch {
            val outcome = exchangeCodeForAccount(appCtx, session, code)
            _oauthEvents.emit(outcome)
        }
    }

    private suspend fun exchangeCodeForAccount(
        context: Context,
        session: PendingPkceSession,
        code: String,
    ): OAuthOutcome {
        val provider = session.provider
        val clientId = clientIdFor(context, provider)
        val clientSecret = clientSecretFor(context, provider)
        val tokenEndpoint = tokenUrlFor(provider)
        val bodyBuilder = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", session.redirectUri)
            .add("code_verifier", session.codeVerifier)
        if (clientSecret.isNotBlank()) {
            bodyBuilder.add("client_secret", clientSecret)
        }
        if (provider == CloudProvider.ONEDRIVE) {
            bodyBuilder.add("scope", "Files.ReadWrite.All User.Read offline_access")
        }

        return try {
            val req = Request.Builder()
                .url(tokenEndpoint)
                .post(bodyBuilder.build())
                .build()
            val json = CloudHttp.client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errText = extractOAuthError(raw)
                    Log.e(TAG, "exchangeCodeForAccount failed http=${resp.code} err=$errText")
                    return OAuthOutcome.Error("OAuth HTTP ${resp.code}: $errText")
                }
                JSONObject(raw)
            }

            val accessToken = json.optString("access_token")
            if (accessToken.isBlank()) {
                Log.e(TAG, "exchangeCodeForAccount missing access_token")
                return OAuthOutcome.Error(tr("Token de acesso ausente na resposta.", "Missing access token.", "Falta el token de acceso."))
            }
            val refreshToken = json.optString("refresh_token")
            val expiresInSec = json.optLong("expires_in", 3600L)
            val expiresAt = System.currentTimeMillis() + expiresInSec * 1000L

            val draft = CloudAccount(
                id = UUID.randomUUID().toString(),
                provider = provider,
                displayName = defaultProviderName(provider),
                accessToken = accessToken,
                refreshToken = refreshToken,
                tokenExpiresAt = expiresAt,
            )

            // Consulta perfil + cota inicial antes de persistir
            val client = CloudClientFactory.create(context, draft)
            val info = runCatching { client.testConnection() }.getOrNull()
            val finalAccount = draft.copy(
                displayName = info?.accountName?.takeIf { it.isNotBlank() }
                    ?: defaultProviderName(provider),
                emailOrUser = info?.accountName.orEmpty(),
                usedBytes = info?.quota?.usedBytes ?: -1L,
                totalBytes = info?.quota?.totalBytes ?: -1L,
            )
            CloudAccountStore.save(context, finalAccount)
            OAuthOutcome.Success(finalAccount)
        } catch (t: Throwable) {
            OAuthOutcome.Error(t.message ?: "OAuth error")
        }
    }

    /** Renova o access_token caso esteja expirado (ou se [force] = true após 401). */
    suspend fun refreshTokenIfNeeded(
        context: Context,
        account: CloudAccount,
        force: Boolean = false,
    ): CloudAccount = refreshMutex.withLock {
        val latest = CloudAccountStore.find(context, account.id) ?: account
        if (latest.refreshToken.isBlank()) return@withLock latest
        val now = System.currentTimeMillis()
        if (!force && latest.tokenExpiresAt > now + 60_000L) return@withLock latest

        // Google Drive conectado via Google Play Services nativo
        if (latest.provider == CloudProvider.GOOGLE_DRIVE &&
            latest.refreshToken == GoogleDriveNativeAuth.GMS_AUTH_MARKER
        ) {
            val newToken = GoogleDriveNativeAuth.silentRefreshToken(context)
            if (!newToken.isNullOrBlank()) {
                return@withLock CloudAccountStore.updateTokens(
                    context = context,
                    id = latest.id,
                    accessToken = newToken,
                    refreshToken = GoogleDriveNativeAuth.GMS_AUTH_MARKER,
                    expiresAt = System.currentTimeMillis() + 50 * 60_000L,
                ) ?: latest
            }
            return@withLock latest
        }

        val clientId = clientIdFor(context, latest.provider)
        if (clientId.isBlank()) return@withLock latest
        val clientSecret = clientSecretFor(context, latest.provider)

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "refresh_token")
            .add("refresh_token", latest.refreshToken)
        if (clientSecret.isNotBlank()) {
            form.add("client_secret", clientSecret)
        }
        if (latest.provider == CloudProvider.ONEDRIVE) {
            form.add("scope", "Files.ReadWrite.All User.Read offline_access")
        }

        val req = Request.Builder()
            .url(tokenUrlFor(latest.provider))
            .post(form.build())
            .build()

        return@withLock runCatching {
            CloudHttp.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use latest
                val obj = JSONObject(resp.body?.string().orEmpty())
                val newAccess = obj.optString("access_token")
                if (newAccess.isBlank()) return@use latest
                val newRefresh = obj.optString("refresh_token").takeIf { it.isNotBlank() }
                val expiresIn = obj.optLong("expires_in", 3600L)
                CloudAccountStore.updateTokens(
                    context = context,
                    id = latest.id,
                    accessToken = newAccess,
                    refreshToken = newRefresh,
                    expiresAt = System.currentTimeMillis() + expiresIn * 1000L,
                ) ?: latest
            }
        }.getOrDefault(latest)
    }

    private fun tokenUrlFor(provider: CloudProvider): String = when (provider) {
        CloudProvider.GOOGLE_DRIVE -> "https://oauth2.googleapis.com/token"
        CloudProvider.ONEDRIVE -> "https://login.microsoftonline.com/common/oauth2/v2.0/token"
        CloudProvider.DROPBOX -> "https://api.dropboxapi.com/oauth2/token"
        else -> ""
    }

    private fun defaultProviderName(provider: CloudProvider): String = when (provider) {
        CloudProvider.GOOGLE_DRIVE -> "Google Drive"
        CloudProvider.ONEDRIVE -> "OneDrive"
        CloudProvider.DROPBOX -> "Dropbox"
        CloudProvider.WEBDAV -> "WebDAV"
        CloudProvider.S3 -> "S3 Storage"
    }

    private fun extractOAuthError(raw: String): String {
        return runCatching {
            val obj = JSONObject(raw)
            obj.optString("error_description").ifBlank { obj.optString("error") }
        }.getOrDefault("").ifBlank { raw.take(120) }
    }

    private fun randomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        rng.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun sha256UrlSafe(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun savePending(context: Context, session: PendingPkceSession) {
        pendingSession = session
        context.applicationContext.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE)
            .edit()
            .putString("provider", session.provider.name)
            .putString("verifier", session.codeVerifier)
            .putString("state", session.state)
            .putString("redirect_uri", session.redirectUri)
            .apply()
    }

    private fun loadPending(context: Context): PendingPkceSession? {
        pendingSession?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE)
        val pName = prefs.getString("provider", null) ?: return null
        val verifier = prefs.getString("verifier", null) ?: return null
        val state = prefs.getString("state", null) ?: return null
        val provider = runCatching { CloudProvider.valueOf(pName) }.getOrNull() ?: return null
        val redirectUri = prefs.getString("redirect_uri", null) ?: redirectUriFor(provider)
        return PendingPkceSession(provider, verifier, state, redirectUri)
    }

    private fun clearPending(context: Context) {
        pendingSession = null
        context.applicationContext.getSharedPreferences(PREFS_PENDING, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }
}
