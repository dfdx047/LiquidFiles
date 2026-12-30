// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.shizuku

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
 * Backend "Modo ADB / Shizuku / Sui": executa comandos e E/S através do
 * [ShizukuManager] (uid 2000 shell ou uid 0 root) para navegar e operar em
 * `/storage/emulated/0/Android/data` e `/Android/obb`.
 */
class ShizukuFileBackend : FileBackend {

    override val mode = BackendMode.SHIZUKU
    override val displayName = "Shizuku"

    override fun supportsMetadata(): Boolean = true

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        ShellFileOps.list(path) { cmd -> ShizukuManager.exec(cmd) }
    }

    override suspend fun countChildren(path: String, includeHidden: Boolean): Int? =
        withContext(Dispatchers.IO) {
            ShellFileOps.countChildren(path, includeHidden) { cmd -> ShizukuManager.exec(cmd) }
        }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        ShellFileOps.stat(path) { cmd -> ShizukuManager.exec(cmd) }
    }

    override suspend fun mkdir(path: String): Boolean =
        ShizukuManager.exec("mkdir -p -- ${shq(path)}")?.isSuccess == true

    override suspend fun rename(path: String, newPath: String): Boolean =
        ShizukuManager.exec("mv -- ${shq(path)} ${shq(newPath)}")?.isSuccess == true

    override suspend fun delete(path: String): Boolean =
        ShizukuManager.exec("rm -rf -- ${shq(path)}")?.isSuccess == true

    override suspend fun copy(src: String, dst: String): Boolean {
        val res = ShizukuManager.exec("cp -a -- ${shq(src)} ${shq(dst)}")
        if (res != null && res.isSuccess) return true
        return ShizukuManager.exec("cp -r -p -- ${shq(src)} ${shq(dst)}")?.isSuccess == true
    }

    override suspend fun move(src: String, dst: String): Boolean =
        ShizukuManager.exec("mv -- ${shq(src)} ${shq(dst)}")?.isSuccess == true

    override suspend fun openInputStream(path: String): InputStream? =
        ShizukuManager.openInputStream(path)

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? =
        ShizukuManager.openOutputStream(path, append)

    override suspend fun chmod(path: String, octal: String, recursive: Boolean): Boolean {
        val digits = octal.trim().removePrefix("0")
        if (digits.length !in 3..4 || digits.any { it !in '0'..'7' }) return false
        val flag = if (recursive) "-R" else ""
        return ShizukuManager.exec("chmod $flag $digits -- ${shq(path)}")?.isSuccess == true
    }

    override suspend fun chown(path: String, owner: String, group: String, recursive: Boolean): Boolean {
        val spec = if (group.isBlank()) owner else "$owner:$group"
        val flag = if (recursive) "-R" else ""
        return ShizukuManager.exec("chown $flag ${shq(spec)} -- ${shq(path)}")?.isSuccess == true
    }

    override suspend fun remountRw(): Boolean = withContext(Dispatchers.IO) {
        // Só funciona se o Shizuku/Sui estiver com privilégio root (uid 0)
        if (!ShizukuManager.currentState().isRootPrivilege) return@withContext false
        listOf(
            "remount",
            "mount -o rw,remount /data",
        ).any { ShizukuManager.exec(it, 10000)?.isSuccess == true }
    }

    override suspend fun resolveSymlink(path: String): String? = withContext(Dispatchers.IO) {
        ShellFileOps.resolveSymlink(path) { cmd -> ShizukuManager.exec(cmd) }
    }
}
