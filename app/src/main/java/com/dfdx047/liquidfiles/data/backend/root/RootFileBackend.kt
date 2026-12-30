// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.root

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
 * Backend root: navega e opera em `/`, `/data`, `/system`, `/vendor`,
 * `/storage/...` etc. com uid 0 via shell `su` persistente ([RootShell]).
 */
class RootFileBackend : FileBackend {

    override val mode = BackendMode.ROOT
    override val displayName = "Root"

    override fun supportsMetadata(): Boolean = true

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        ShellFileOps.list(path) { cmd -> RootShell.execDetached(cmd) }
    }

    override suspend fun countChildren(path: String, includeHidden: Boolean): Int? =
        withContext(Dispatchers.IO) {
            ShellFileOps.countChildren(path, includeHidden) { cmd -> RootShell.execDetached(cmd) }
        }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        ShellFileOps.stat(path) { cmd -> RootShell.execDetached(cmd) }
    }

    override suspend fun mkdir(path: String): Boolean = withContext(Dispatchers.IO) {
        RootShell.exec("mkdir -p -- ${shq(path)}")?.isSuccess == true
    }

    override suspend fun rename(path: String, newPath: String): Boolean = withContext(Dispatchers.IO) {
        RootShell.exec("mv -- ${shq(path)} ${shq(newPath)}")?.isSuccess == true
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        RootShell.exec("rm -rf -- ${shq(path)}")?.isSuccess == true
    }

    override suspend fun copy(src: String, dst: String): Boolean = withContext(Dispatchers.IO) {
        val res = RootShell.exec("cp -a -- ${shq(src)} ${shq(dst)}")
        if (res != null && res.isSuccess) return@withContext true
        RootShell.exec("cp -r -p -- ${shq(src)} ${shq(dst)}")?.isSuccess == true
    }

    override suspend fun move(src: String, dst: String): Boolean = withContext(Dispatchers.IO) {
        RootShell.exec("mv -- ${shq(src)} ${shq(dst)}")?.isSuccess == true
    }

    override suspend fun openInputStream(path: String): InputStream? =
        withContext(Dispatchers.IO) { RootShell.openReadProcessStream(path) }

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? =
        withContext(Dispatchers.IO) { RootShell.openWriteProcessStream(path, append) }

    override suspend fun chmod(path: String, octal: String, recursive: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            val digits = octal.trim().removePrefix("0")
            if (digits.length !in 3..4 || digits.any { it !in '0'..'7' }) return@withContext false
            val flag = if (recursive) "-R" else ""
            RootShell.exec("chmod $flag $digits -- ${shq(path)}")?.isSuccess == true
        }

    override suspend fun chown(path: String, owner: String, group: String, recursive: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            val spec = if (group.isBlank()) owner else "$owner:$group"
            val flag = if (recursive) "-R" else ""
            RootShell.exec("chown $flag ${shq(spec)} -- ${shq(path)}")?.isSuccess == true
        }

    override suspend fun remountRw(): Boolean = withContext(Dispatchers.IO) {
        val attempts = listOf(
            "remount",
            "mount -o rw,remount /system",
            "mount -o rw,remount /vendor",
            "mount -o rw,remount /",
        )
        attempts.any { RootShell.exec(it, 10000)?.isSuccess == true }
    }

    override suspend fun resolveSymlink(path: String): String? = withContext(Dispatchers.IO) {
        ShellFileOps.resolveSymlink(path) { cmd -> RootShell.execDetached(cmd) }
    }

    override fun close() {
        // Mantém o shell persistente vivo entre navegações (barato reabrir)
    }
}
