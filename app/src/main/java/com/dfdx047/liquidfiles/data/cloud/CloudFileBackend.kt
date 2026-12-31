// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import android.content.Context
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.FileBackend
import java.io.InputStream
import java.io.OutputStream

/**
 * Adaptador [FileBackend] para contas em nuvem (Google Drive, OneDrive, Dropbox,
 * WebDAV e S3), delegando todas as operações para o [CloudProviderClient] ativo.
 */
class CloudFileBackend(
    private val context: Context,
    val account: CloudAccount,
) : FileBackend {

    override val mode: BackendMode = BackendMode.CLOUD

    override val displayName: String
        get() = account.displayName

    val client: CloudProviderClient = CloudClientFactory.create(context, account)

    override suspend fun list(path: String): List<BackendEntry> = client.list(path)

    override suspend fun countChildren(path: String, includeHidden: Boolean): Int? = null

    override suspend fun stat(path: String): BackendEntry? = client.stat(path)

    override suspend fun mkdir(path: String): Boolean = client.mkdir(path)

    override suspend fun rename(path: String, newPath: String): Boolean =
        client.rename(path, newPath)

    override suspend fun delete(path: String): Boolean = client.delete(path)

    override suspend fun copy(src: String, dst: String): Boolean {
        val entry = stat(src) ?: return false
        if (entry.isDirectory) {
            if (!mkdir(dst)) return false
            return list(src).all { child ->
                copy(child.path, CloudPaths.join(dst, child.name))
            }
        }
        val input = openInputStream(src) ?: return false
        val output = openOutputStream(dst) ?: run {
            runCatching { input.close() }
            return false
        }
        return runCatching {
            input.use { i -> output.use { o -> i.copyTo(o, 64 * 1024) } }
            true
        }.getOrDefault(false)
    }

    override suspend fun move(src: String, dst: String): Boolean = client.move(src, dst)

    override suspend fun openInputStream(path: String): InputStream? = client.openInputStream(path)

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? =
        client.openOutputStream(path)

    override suspend fun chmod(path: String, octal: String, recursive: Boolean): Boolean = false

    override suspend fun chown(path: String, owner: String, group: String, recursive: Boolean): Boolean = false

    override suspend fun remountRw(): Boolean = false
}
