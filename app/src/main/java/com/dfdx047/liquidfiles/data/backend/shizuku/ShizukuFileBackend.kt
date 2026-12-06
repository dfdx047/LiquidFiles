package com.dfdx047.liquidfiles.data.backend.shizuku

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
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/**
 * Backend "Modo ADB / Shizuku": executa comandos através do User Service
 * (uid 2000 shell ou uid 0 root) para navegar e operar em
 * /storage/emulated/0/Android/data e /Android/obb sem root clássico.
 */
class ShizukuFileBackend : FileBackend {

    override val mode = BackendMode.SHIZUKU
    override val displayName = "Shizuku"

    override fun supportsMetadata(): Boolean = true

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        val target = path.ifBlank { "/" }
        val res = runFind(target) ?: return@withContext emptyList()
        res.out.mapNotNull { parseFindLine(it, target) }
    }

    private suspend fun runFind(target: String): ShellResult? {
        val full = ShizukuManager.exec(
            "find ${shq(target)} -mindepth 1 -maxdepth 1 -printf '$FIND_PRINTF_FMT' 2>/dev/null"
        )
        if (full != null && full.isSuccess && (full.out.isNotEmpty() || isEmptyDir(target))) {
            return full
        }
        return ShizukuManager.exec(
            "find ${shq(target)} -mindepth 1 -maxdepth 1 -printf '$FIND_PRINTF_FMT_NO_MTIME' 2>/dev/null"
        )
    }

    private suspend fun isEmptyDir(target: String): Boolean {
        val res = ShizukuManager.exec(
            "[ -d ${shq(target)} ] && [ -z \"\$(ls -A ${shq(target)} 2>/dev/null)\" ] && echo empty"
        )
        return res?.outText?.contains("empty") == true
    }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        val res = ShizukuManager.exec(
            "find ${shq(path)} -maxdepth 0 -printf '$FIND_PRINTF_FMT' 2>/dev/null"
        ) ?: return@withContext null
        if (!res.isSuccess) return@withContext null
        val line = res.out.firstOrNull() ?: return@withContext null
        parseFindLine(line, path.substringBeforeLast('/', ""))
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
        withContext(Dispatchers.IO) {
            val proc = ShizukuManager.openRemoteProcess(
                arrayOf("sh", "-c", "cat -- ${shq(path)}")
            ) ?: return@withContext null
            val stream = proc.inputStream
            object : FilterInputStream(stream) {
                override fun close() {
                    runCatching { stream.close() }
                    runCatching { proc.waitFor(2, TimeUnit.SECONDS) }
                    runCatching { proc.destroy() }
                }
            }
        }

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? =
        withContext(Dispatchers.IO) {
            val redirect = if (append) ">>" else ">"
            val proc = ShizukuManager.openRemoteProcess(
                arrayOf("sh", "-c", "cat $redirect ${shq(path)}")
            ) ?: return@withContext null
            val stream = proc.outputStream
            object : FilterOutputStream(stream) {
                override fun close() {
                    runCatching { stream.close() }
                    runCatching { proc.waitFor(5, TimeUnit.SECONDS) }
                    if (proc.isAlive) runCatching { proc.destroy() }
                }
            }
        }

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
        // Só funciona se o Shizuku estiver com privilégio root (uid 0)
        if (!ShizukuManager.currentState().isRootPrivilege) return@withContext false
        listOf(
            "remount",
            "mount -o rw,remount /data",
        ).any { ShizukuManager.exec(it, 10000)?.isSuccess == true }
    }

    override suspend fun resolveSymlink(path: String): String? = withContext(Dispatchers.IO) {
        val isLink = ShizukuManager.exec("[ -L ${shq(path)} ] && echo link")
        if (isLink?.outText?.contains("link") != true) return@withContext null
        ShizukuManager.exec("readlink -f -- ${shq(path)}")?.outText?.trim()?.ifBlank { null }
    }
}