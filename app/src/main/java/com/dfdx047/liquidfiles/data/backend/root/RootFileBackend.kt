package com.dfdx047.liquidfiles.data.backend.root

import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.FileBackend
import com.dfdx047.liquidfiles.data.backend.FIND_PRINTF_FMT
import com.dfdx047.liquidfiles.data.backend.FIND_PRINTF_FMT_NO_MTIME
import com.dfdx047.liquidfiles.data.backend.ShellResult
import com.dfdx047.liquidfiles.data.backend.parseFindLine
import com.dfdx047.liquidfiles.data.backend.shq
import com.dfdx047.liquidfiles.data.backend.withBirthTimes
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
        // v0.1.1: find -printf (GNU/toybox novo) → find sem mtime → laço stat
        val entries = runFind(target) ?: runStatList(target) ?: emptyList()
        // v0.1.1.3: birth time via `stat -c %W` em lote (fallback interno %Y)
        withBirthTimes(entries) { cmd -> RootShell.execDetached(cmd) }
    }

    override suspend fun countChildren(path: String, includeHidden: Boolean): Int? =
        withContext(Dispatchers.IO) {
            val target = path.ifBlank { "/" }
            // `ls -A` lista todos exceto "." e ".."; sem permissão/pasta
            // inexistente → exit ≠ 0 → null (a UI então omite a contagem)
            val res = RootShell.execDetached(
                "[ -d ${shq(target)} ] && ls -A -- ${shq(target)} 2>/dev/null"
            ) ?: return@withContext null
            if (!res.isSuccess) return@withContext null
            val names = res.out.map { it.trim() }
                .filter { it.isNotEmpty() && it != "." && it != ".." }
            if (includeHidden) names.size else names.count { !it.startsWith(".") }
        }

    private fun runFind(target: String): List<BackendEntry>? {
        // Formato completo com mtime; fallback sem %T@ para toybox antigo
        val full = RootShell.execDetached(
            "find ${shq(target)} -mindepth 1 -maxdepth 1 -printf '$FIND_PRINTF_FMT' 2>/dev/null"
        )
        if (full != null && full.isSuccess && (full.out.isNotEmpty() || isEmptyDir(target))) {
            return full.out.mapNotNull { parseFindLine(it, target) }
        }
        val noMtime = RootShell.execDetached(
            "find ${shq(target)} -mindepth 1 -maxdepth 1 -printf '$FIND_PRINTF_FMT_NO_MTIME' 2>/dev/null"
        )
        if (noMtime != null && noMtime.isSuccess && (noMtime.out.isNotEmpty() || isEmptyDir(target))) {
            return noMtime.out.mapNotNull { parseFindLine(it, target) }
        }
        return null
    }

    /**
     * Fallback p/ toybox padrão sem `-printf` (Magisk/KernelSU/APatch, Android
     * 10–16): laço `for` + `stat -c`. Caminhos citados com aspas (espaços,
     * parênteses e acentos seguros); `.`/`..` e globs sem match são ignorados;
     * symlink é lido com lstat (%F = "symbolic link").
     */
    private fun runStatList(target: String): List<BackendEntry>? {
        val clean = target.trimEnd('/').ifEmpty { "/" }
        val script = "for f in ${shq(clean)}/* ${shq(clean)}/.*; do " +
            "[ -e \"\$f\" ] || [ -L \"\$f\" ] || continue; " +
            "n=\${f##*/}; " +
            "case \"\$n\" in .|..) continue;; esac; " +
            "t=\$(stat -c '%F' -- \"\$f\" 2>/dev/null); " +
            "s=\$(stat -c '%s' -- \"\$f\" 2>/dev/null); " +
            "m=\$(stat -c '%Y' -- \"\$f\" 2>/dev/null); " +
            "echo \"\$t|\$s|\$m|\$f\"; done"
        val res = RootShell.execDetached(script) ?: return null
        if (res.out.isEmpty()) return if (isEmptyDir(target)) emptyList() else null
        return res.out.mapNotNull { line ->
            val parts = line.split('|')
            if (parts.size < 4) return@mapNotNull null
            val type = parts[0]
            val size = parts[1].toLongOrNull() ?: -1
            val mtime = parts[2].toLongOrNull() ?: -1
            val full = parts[3]
            BackendEntry(
                name = full.substringAfterLast('/'),
                path = full,
                isDirectory = type.contains("directory"),
                isSymlink = type.contains("link"),
                size = if (size > 0) size else -1,
                lastModified = if (mtime > 0) mtime * 1000 else -1,
            )
        }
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