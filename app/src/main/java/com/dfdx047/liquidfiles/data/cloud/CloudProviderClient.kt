// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import android.content.Context
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import java.io.InputStream
import java.io.OutputStream

/**
 * Interface comum para todos os clientes de armazenamento em nuvem.
 * Todos os caminhos seguem a convenção POSIX relativa à raiz da conta ("/", "/Pasta", "/Pasta/arquivo.txt").
 */
interface CloudProviderClient {
    val account: CloudAccount

    suspend fun testConnection(): CloudConnectionResult

    suspend fun getQuota(): CloudQuota? = null

    suspend fun list(path: String): List<BackendEntry>

    suspend fun stat(path: String): BackendEntry?

    suspend fun mkdir(path: String): Boolean

    suspend fun rename(path: String, newPath: String): Boolean

    suspend fun move(srcPath: String, dstPath: String): Boolean

    suspend fun delete(path: String): Boolean

    suspend fun openInputStream(path: String): InputStream?

    suspend fun openOutputStream(path: String): OutputStream?
}

/** Instancia o [CloudProviderClient] apropriado para a [CloudAccount]. */
object CloudClientFactory {
    fun create(context: Context, account: CloudAccount): CloudProviderClient = when (account.provider) {
        CloudProvider.GOOGLE_DRIVE -> GoogleDriveClient(context.applicationContext, account)
        CloudProvider.ONEDRIVE -> OneDriveClient(context.applicationContext, account)
        CloudProvider.DROPBOX -> DropboxClient(context.applicationContext, account)
        CloudProvider.WEBDAV -> WebDavClient(account)
        CloudProvider.S3 -> S3Client(account)
    }
}

/** Utilitários compartilhados de normalização de caminhos na nuvem. */
internal object CloudPaths {
    fun normalize(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        return "/" + trimmed.trim('/')
    }

    fun parentOf(path: String): String {
        val norm = normalize(path)
        if (norm == "/") return "/"
        val idx = norm.lastIndexOf('/')
        return if (idx <= 0) "/" else norm.substring(0, idx)
    }

    fun nameOf(path: String): String {
        val norm = normalize(path)
        return if (norm == "/") "/" else norm.substringAfterLast('/')
    }

    fun join(parent: String, name: String): String {
        val cleanParent = normalize(parent)
        val cleanName = name.trim('/')
        return if (cleanParent == "/") "/$cleanName" else "$cleanParent/$cleanName"
    }
}
