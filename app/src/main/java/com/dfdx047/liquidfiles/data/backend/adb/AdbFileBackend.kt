// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.adb

import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.FileBackend
import com.dfdx047.liquidfiles.data.backend.ShellFileOps
import com.dfdx047.liquidfiles.data.backend.shq
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * Backend unificado de arquivos sobre qualquer [PrivilegedShellProvider] ADB ativo
 * (Shizuku, Sui, forks ou `DirectAdbTcpProvider`), reutilizando o parser
 * `toybox`-safe de [ShellFileOps].
 */
class AdbFileBackend(
    private val provider: PrivilegedShellProvider,
) : FileBackend {

    override val mode = BackendMode.SHIZUKU
    override val displayName: String = provider.displayName

    override fun supportsMetadata(): Boolean = true

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        ShellFileOps.list(path) { cmd -> provider.exec(cmd) }
    }

    override suspend fun countChildren(path: String, includeHidden: Boolean): Int? =
        withContext(Dispatchers.IO) {
            ShellFileOps.countChildren(path, includeHidden) { cmd -> provider.exec(cmd) }
        }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        ShellFileOps.stat(path) { cmd -> provider.exec(cmd) }
    }

    override suspend fun mkdir(path: String): Boolean =
        provider.exec("mkdir -p -- ${shq(path)}")?.isSuccess == true

    override suspend fun rename(path: String, newPath: String): Boolean =
        provider.exec("mv -- ${shq(path)} ${shq(newPath)}")?.isSuccess == true

    override suspend fun delete(path: String): Boolean =
        provider.exec("rm -rf -- ${shq(path)}")?.isSuccess == true

    override suspend fun copy(src: String, dst: String): Boolean {
        val res = provider.exec("cp -a -- ${shq(src)} ${shq(dst)}")
        if (res != null && res.isSuccess) return true
        return provider.exec("cp -r -p -- ${shq(src)} ${shq(dst)}")?.isSuccess == true
    }

    override suspend fun move(src: String, dst: String): Boolean =
        provider.exec("mv -- ${shq(src)} ${shq(dst)}")?.isSuccess == true

    override suspend fun openInputStream(path: String): InputStream? =
        provider.openInputStream(path)

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? =
        provider.openOutputStream(path, append)

    override suspend fun chmod(path: String, octal: String, recursive: Boolean): Boolean {
        val digits = octal.trim().removePrefix("0")
        if (digits.length !in 3..4 || digits.any { it !in '0'..'7' }) return false
        val flag = if (recursive) "-R" else ""
        return provider.exec("chmod $flag $digits -- ${shq(path)}")?.isSuccess == true
    }

    override suspend fun chown(path: String, owner: String, group: String, recursive: Boolean): Boolean {
        val spec = if (group.isBlank()) owner else "$owner:$group"
        val flag = if (recursive) "-R" else ""
        return provider.exec("chown $flag ${shq(spec)} -- ${shq(path)}")?.isSuccess == true
    }

    override suspend fun remountRw(): Boolean = withContext(Dispatchers.IO) {
        if (provider.uid() != 0) return@withContext false
        listOf(
            "remount",
            "mount -o rw,remount /data",
        ).any { provider.exec(it, 10_000)?.isSuccess == true }
    }

    override suspend fun resolveSymlink(path: String): String? = withContext(Dispatchers.IO) {
        ShellFileOps.resolveSymlink(path) { cmd -> provider.exec(cmd) }
    }
}
