// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Provedores de armazenamento em nuvem suportados pelo LiquidFiles. */
@Serializable
enum class CloudProvider {
    GOOGLE_DRIVE,
    ONEDRIVE,
    DROPBOX,
    WEBDAV,
    S3,
}

/** Atalhos pré-configurados de servidores WebDAV populares. */
enum class WebDavPreset(
    val label: String,
    val defaultUrl: String,
    val hint: String,
) {
    NEXTCLOUD(
        label = "Nextcloud / ownCloud",
        defaultUrl = "https://seu-servidor/remote.php/dav/files/usuario/",
        hint = "https://cloud.exemplo.com/remote.php/dav/files/usuario/",
    ),
    KOOFR(
        label = "Koofr",
        defaultUrl = "https://app.koofr.net/dav/Koofr/",
        hint = "https://app.koofr.net/dav/Koofr/",
    ),
    PCLOUD(
        label = "pCloud",
        defaultUrl = "https://webdav.pcloud.com/",
        hint = "https://webdav.pcloud.com/ (ou ewebdav.pcloud.com na UE)",
    ),
    CUSTOM(
        label = "WebDAV Custom",
        defaultUrl = "https://",
        hint = "https://nas.local:5006/",
    ),
}

/** Modelo persistido (criptografado via Android Keystore) de uma conta na nuvem. */
@Serializable
data class CloudAccount(
    val id: String = UUID.randomUUID().toString(),
    val provider: CloudProvider,
    val displayName: String,
    val emailOrUser: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val tokenExpiresAt: Long = 0L,
    val endpointUrl: String = "",
    val username: String = "",
    val password: String = "",
    val bucket: String = "",
    val region: String = "us-east-1",
    val accessKeyId: String = "",
    val secretAccessKey: String = "",
    val s3PathStyle: Boolean = true,
    val usedBytes: Long = -1L,
    val totalBytes: Long = -1L,
    val addedAt: Long = System.currentTimeMillis(),
)

/** Informações de cota retornadas pelo provedor. */
data class CloudQuota(
    val usedBytes: Long,
    val totalBytes: Long,
)

/** Resultado do teste de conexão / autenticação na nuvem. */
data class CloudConnectionResult(
    val ok: Boolean,
    val message: String,
    val accountName: String = "",
    val quota: CloudQuota? = null,
)

/** Cliente HTTP OkHttp compartilhado entre todos os provedores em nuvem. */
object CloudHttp {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
