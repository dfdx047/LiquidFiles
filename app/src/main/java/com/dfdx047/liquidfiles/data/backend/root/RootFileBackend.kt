package com.dfdx047.liquidfiles.data.backend.root

import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.FileBackend
import com.dfdx047.liquidfiles.data.backend.FIND_PRINTF_FMT
import com.dfdx047.liquidfiles.data.backend.FIND_PRINTF_FMT_NO_MTIME
import com.dfdx047.liquidfiles.data.backend.ShellResult
import com.dfdx047.liquidfiles.data.backend.parseFindLine
import com.dfdx047.liquidfiles.data.backend.shq
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * Backend root: navega e opera em `/`, `/data`, `/system`, `/vendor`,
 * `/storage/...` etc. com uid 0 via shell `su` persistente (RootShell).
 */
class RootFileBackend : FileBackend {

    override val mode = BackendMode.ROOT
    override val displayName = "Root"

    override fun supportsMetadata(): Boolean = true

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        val target = path.ifBlank { "/" }
        val res = runFind(target) ?: return@withContext emptyList()
        res.out.mapNotNull { parseFindLine(it, target) }
    }

    private fun runFind(target: String): ShellResult? {
        // Formato completo com mtime; fallback sem %T@ para toybox antigo
        val full = RootShell.execDetached(
            "find ${shq(target)} -mindepth 1 -maxdepth 1 -printf '$FIND_PRINTF_FMT' 2>/dev/null"
        )
        if (full != null && full.isSuccess && (full.out.isNotEmpty() || isEmptyDir(target))) {
            return full
        }
        return RootShell.execDetached(
            "find ${shq(target)} -mindepth 1 -maxdepth 1 -printf '$FIND_PRINTF_FMT_NO_MTIME' 2>/dev/null"
        )
    }

    private fun isEmptyDir(target: String): Boolean {
        val res = RootShell.execDetached("[ -d ${shq(target)} ] && [ -z \"\$(ls -A ${shq(target)} 2>/dev/null)\" ] && echo empty")
        return res?.outText?.contains("empty") == true
    }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        val res = RootShell.execDetached(
            "find ${shq(path)} -maxdepth 0 -printf '$FIND_PRINTF_FMT' 2>/dev/null"
        ) ?: return@withContext null
        if (!res.isSuccess) return@withContext null
        val line = res.out.firstOrNull() ?: return@withContext null
        parseFindLine(line, path.substringBeforeLast('/', ""))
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
        // root enxerga o filesystem inteiro: cp -a preserva donos/permissões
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
        // Best-effort: remount (Magisk) ou mount -o rw,remount em /system e /vendor
        val attempts = listOf(
            "remount",
            "mount -o rw,remount /system",
            "mount -o rw,remount /vendor",
            "mount -o rw,remount /",
        )
        attempts.any { RootShell.exec(it, 10000)?.isSuccess == true }
    }

    override suspend fun resolveSymlink(path: String): String? = withContext(Dispatchers.IO) {
        val isLink = RootShell.execDetached("[ -L ${shq(path)} ] && echo link")
        if (isLink?.outText?.contains("link") != true) return@withContext null
        val res = RootShell.execDetached("readlink -f -- ${shq(path)}")
        res?.outText?.trim()?.ifBlank { null }
    }

    override fun close() {
        // Mantém o shell persistente vivo entre navegações (barato reabrir)
    }
}