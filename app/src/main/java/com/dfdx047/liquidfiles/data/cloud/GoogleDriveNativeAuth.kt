// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.util.Log
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Autenticação nativa do Google Drive via Google Play Services (`AuthorizationClient`):
 * exibe o seletor nativo de contas Google do Android sem abrir navegador externo
 * nem exigir Client Secret. A validação é feita por assinatura SHA-1 + applicationId.
 */
object GoogleDriveNativeAuth {

    const val GMS_AUTH_MARKER = "__GMS_PLAY_SERVICES__"
    private const val TAG = "LiquidFilesDrive"

    private val driveScopes = listOf(
        Scope("https://www.googleapis.com/auth/drive"),
        Scope("https://www.googleapis.com/auth/userinfo.email"),
    )

    sealed interface NativeAuthStep {
        data class NeedsConsent(val intentSender: IntentSender) : NativeAuthStep
        data class Authorized(val accessToken: String) : NativeAuthStep
        data class Failed(val message: String, val isDeveloperError: Boolean = false) : NativeAuthStep
    }

    fun isAvailable(context: Context): Boolean = runCatching {
        GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }.getOrDefault(false)

    private fun buildRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(driveScopes)
            .build()

    suspend fun requestAuthorization(context: Context): NativeAuthStep = withContext(Dispatchers.IO) {
        try {
            val res = Tasks.await(
                Identity.getAuthorizationClient(context).authorize(buildRequest()),
                15,
                TimeUnit.SECONDS,
            )
            when {
                res.hasResolution() && res.pendingIntent != null ->
                    NativeAuthStep.NeedsConsent(res.pendingIntent!!.intentSender)
                !res.accessToken.isNullOrBlank() ->
                    NativeAuthStep.Authorized(res.accessToken!!)
                else -> {
                    Log.w(TAG, "NativeAuth.requestAuthorization -> Failed (no resolution, no token)")
                    NativeAuthStep.Failed(
                        tr(
                            "Token do Google Drive não retornado.",
                            "Google Drive token was not returned.",
                            "No se devolvió el token de Google Drive.",
                        ),
                    )
                }
            }
        } catch (t: Throwable) {
            val mapped = mapNativeException(t)
            Log.e(TAG, "NativeAuth.requestAuthorization -> Failed: ${mapped.message}")
            mapped
        }
    }

    fun parseConsentResult(
        context: Context,
        resultCode: Int,
        data: Intent?,
    ): NativeAuthStep {
        if (data != null) {
            try {
                val res = Identity.getAuthorizationClient(context)
                    .getAuthorizationResultFromIntent(data)
                val token = res.accessToken
                if (!token.isNullOrBlank()) {
                    return NativeAuthStep.Authorized(token)
                }
            } catch (t: Throwable) {
                val mapped = mapNativeException(t, resultCode)
                Log.e(TAG, "NativeAuth.parseConsentResult -> Failed: ${mapped.message}")
                return mapped
            }
        }
        return if (resultCode != Activity.RESULT_OK) {
            Log.w(TAG, "NativeAuth.parseConsentResult -> Failed resultCode=$resultCode (no token)")
            NativeAuthStep.Failed(
                message = tr(
                    "Login nativo do Google falhou ou foi rejeitado (código $resultCode). Verifique se o pacote + SHA-1 estão cadastrados no Google Cloud Console ou configure um Client ID OAuth abaixo.",
                    "Google native sign-in failed or was rejected (code $resultCode). Make sure package + SHA-1 are registered in Google Cloud Console or configure an OAuth Client ID below.",
                    "El acceso nativo de Google falló o fue rechazado (código $resultCode). Verifica paquete + SHA-1 en Google Cloud Console o configura un Client ID OAuth abajo.",
                ),
                isDeveloperError = true,
            )
        } else {
            Log.w(TAG, "NativeAuth.parseConsentResult -> Failed (RESULT_OK with missing token)")
            NativeAuthStep.Failed(
                tr("Autorização cancelada ou sem token.", "Authorization cancelled or missing token.", "Autorización cancelada o sin token."),
            )
        }
    }

    private fun mapNativeException(
        t: Throwable,
        resultCode: Int = Activity.RESULT_OK,
    ): NativeAuthStep.Failed {
        val apiEx = (t as? ApiException) ?: (t.cause as? ApiException)
        val code = apiEx?.statusCode
        val rawMsg = apiEx?.localizedMessage ?: t.message.orEmpty()
        val isUnregistered = rawMsg.contains("UNREGISTERED_ON_API_CONSOLE", ignoreCase = true)
        // 10 = DEVELOPER_ERROR; 28444 = Play Services config; status=8 + UNREGISTERED_ON_API_CONSOLE = SHA-1/pacote não cadastrado
        val isDevErr = isUnregistered ||
            code == CommonStatusCodes.DEVELOPER_ERROR ||
            code == 28444 ||
            resultCode != Activity.RESULT_OK
        val msg = when {
            isUnregistered -> tr(
                "App ainda não registrado no Google Cloud Console (UNREGISTERED_ON_API_CONSOLE). Cadastre o pacote + SHA-1 abaixo ou informe um Client ID OAuth.",
                "App is not registered in Google Cloud Console yet (UNREGISTERED_ON_API_CONSOLE). Register the package + SHA-1 below or provide an OAuth Client ID.",
                "La app aún no está registrada en Google Cloud Console (UNREGISTERED_ON_API_CONSOLE). Registra el paquete + SHA-1 abajo o ingresa un Client ID OAuth.",
            )
            apiEx != null -> "Play Services (${apiEx.statusCode}): $rawMsg"
            else -> rawMsg.ifBlank { "Google Play Services error" }
        }
        return NativeAuthStep.Failed(message = msg, isDeveloperError = isDevErr)
    }

    suspend fun completeSignIn(context: Context, accessToken: String): OAuthOutcome = withContext(Dispatchers.IO) {
        try {
            val appCtx = context.applicationContext
            val draft = CloudAccount(
                id = UUID.randomUUID().toString(),
                provider = CloudProvider.GOOGLE_DRIVE,
                displayName = "Google Drive",
                accessToken = accessToken,
                refreshToken = GMS_AUTH_MARKER,
                tokenExpiresAt = System.currentTimeMillis() + 50 * 60_000L,
            )
            val info = runCatching { GoogleDriveClient(appCtx, draft).testConnection() }.getOrNull()
            val finalAccount = draft.copy(
                displayName = info?.accountName?.takeIf { it.isNotBlank() } ?: "Google Drive",
                emailOrUser = info?.accountName.orEmpty(),
                usedBytes = info?.quota?.usedBytes ?: -1L,
                totalBytes = info?.quota?.totalBytes ?: -1L,
            )
            CloudAccountStore.save(appCtx, finalAccount)
            OAuthOutcome.Success(finalAccount)
        } catch (t: Throwable) {
            OAuthOutcome.Error(t.message ?: "Google Drive sign-in error")
        }
    }

    suspend fun silentRefreshToken(context: Context): String? = withContext(Dispatchers.IO) {
        runCatching {
            val res = Tasks.await(
                Identity.getAuthorizationClient(context).authorize(buildRequest()),
                15,
                TimeUnit.SECONDS,
            )
            if (!res.hasResolution()) res.accessToken?.takeIf { it.isNotBlank() } else null
        }.getOrNull()
    }

    /** Lê o SHA-1 da assinatura ativa do APK em execução (para registro rápido no Cloud Console). */
    @Suppress("DEPRECATION")
    fun appSigningSha1(context: Context): String = runCatching {
        val pkgInfo = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
        } else {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNATURES,
            )
        }
        val sig = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            pkgInfo.signatures?.firstOrNull()
        } ?: return@runCatching ""
        val digest = MessageDigest.getInstance("SHA-1").digest(sig.toByteArray())
        digest.joinToString(":") { "%02X".format(it) }
    }.getOrDefault("")
}
