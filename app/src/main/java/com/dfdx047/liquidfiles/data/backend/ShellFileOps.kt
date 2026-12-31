// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend

/**
 * Operações compartilhadas de listagem, stat, contagem e symlinks sobre shell
 * privilegiado (Root ou ADB/Shizuku/Sui), com fallback compatível com `toybox`
 * padrão (que não possui `find -printf`).
 */
object ShellFileOps {

    suspend fun list(
        path: String,
        exec: suspend (String) -> ShellResult?,
    ): List<BackendEntry> {
        val target = path.ifBlank { "/" }
        return runFind(target, exec) ?: runStatList(target, exec) ?: emptyList()
    }

    suspend fun stat(
        path: String,
        exec: suspend (String) -> ShellResult?,
    ): BackendEntry? {
        val target = path.ifBlank { "/" }
        val findRes = exec(
            "find ${shq(target)} -maxdepth 0 -printf '$FIND_PRINTF_FMT' 2>/dev/null"
        )
        if (findRes != null && findRes.isSuccess) {
            val line = findRes.out.firstOrNull()
            if (line != null) {
                parseFindLine(line, target.substringBeforeLast('/', ""))?.let { return it }
            }
        }
        val statRes = exec("stat -c '%F|%s|%Y|%u|%g|%a|%n' -- ${shq(target)} 2>/dev/null")
            ?: return null
        if (!statRes.isSuccess) return null
        val line = statRes.out.firstOrNull() ?: return null
        return parseStatLine(line)
    }

    suspend fun countChildren(
        path: String,
        includeHidden: Boolean,
        exec: suspend (String) -> ShellResult?,
    ): Int? {
        val target = path.ifBlank { "/" }
        val res = exec("[ -d ${shq(target)} ] && ls -A -- ${shq(target)} 2>/dev/null")
            ?: return null
        if (!res.isSuccess) return null
        val names = res.out.map { it.trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
        return if (includeHidden) names.size else names.count { !it.startsWith(".") }
    }

    suspend fun resolveSymlink(
        path: String,
        exec: suspend (String) -> ShellResult?,
    ): String? {
        val isLink = exec("[ -L ${shq(path)} ] && echo link")
        if (isLink?.outText?.contains("link") != true) return null
        val res = exec("readlink -f -- ${shq(path)}")
        return res?.outText?.trim()?.ifBlank { null }
    }

    private suspend fun runFind(
        target: String,
        exec: suspend (String) -> ShellResult?,
    ): List<BackendEntry>? {
        val full = exec(
            "find ${shq(target)} -mindepth 1 -maxdepth 1 -printf '$FIND_PRINTF_FMT' 2>/dev/null"
        )
        if (full != null && full.isSuccess && (full.out.isNotEmpty() || isEmptyDir(target, exec))) {
            return full.out.mapNotNull { parseFindLine(it, target) }
        }
        val noMtime = exec(
            "find ${shq(target)} -mindepth 1 -maxdepth 1 -printf '$FIND_PRINTF_FMT_NO_MTIME' 2>/dev/null"
        )
        if (noMtime != null && noMtime.isSuccess && (noMtime.out.isNotEmpty() || isEmptyDir(target, exec))) {
            return noMtime.out.mapNotNull { parseFindLine(it, target) }
        }
        return null
    }

    /**
     * Fallback para `toybox` sem `-printf`: um único `stat -c '%F|%s|%Y|%u|%g|%a|%n'`
     * por entrada, usando `limit = 7` (preserva nomes com `|`), preservando arquivos
     * de 0 byte (`size >= 0`) e evitando barras duplas (`//`) quando [target] é `/`.
     */
    private suspend fun runStatList(
        target: String,
        exec: suspend (String) -> ShellResult?,
    ): List<BackendEntry>? {
        val clean = target.trimEnd('/')
        val globBase = if (clean.isEmpty()) "" else shq(clean)
        val script = "for f in $globBase/* $globBase/.*; do " +
            "[ -e \"\$f\" ] || [ -L \"\$f\" ] || continue; " +
            "n=\${f##*/}; " +
            "case \"\$n\" in .|..) continue;; esac; " +
            "stat -c '%F|%s|%Y|%u|%g|%a|%n' -- \"\$f\" 2>/dev/null; " +
            "done"
        val res = exec(script) ?: return null
        if (res.out.isEmpty()) return if (isEmptyDir(target, exec)) emptyList() else null
        return res.out.mapNotNull { parseStatLine(it) }
    }

    private suspend fun isEmptyDir(
        target: String,
        exec: suspend (String) -> ShellResult?,
    ): Boolean {
        val res = exec("[ -d ${shq(target)} ] && [ -z \"\$(ls -A ${shq(target)} 2>/dev/null)\" ] && echo empty")
        return res?.outText?.contains("empty") == true
    }

    private fun parseStatLine(line: String): BackendEntry? {
        if (line.isBlank()) return null
        val parts = line.split('|', limit = 7)
        if (parts.size < 7) return null
        val type = parts[0]
        val size = parts[1].toLongOrNull() ?: -1L
        val mtime = parts[2].toLongOrNull() ?: -1L
        val owner = parts[3].ifBlank { null }
        val group = parts[4].ifBlank { null }
        val octal = parts[5].trimStart('0').ifBlank { null }
        val rawPath = parts[6]
        val normalizedPath = if (rawPath == "/") "/" else "/" + rawPath.trimStart('/')
        val isDir = type.contains("directory")
        val isLink = type.contains("link")
        return BackendEntry(
            name = normalizedPath.substringAfterLast('/'),
            path = normalizedPath,
            isDirectory = isDir,
            isSymlink = isLink,
            size = if (isDir) -1L else size.coerceAtLeast(0L),
            lastModified = if (mtime > 0L) mtime * 1000L else -1L,
            owner = owner,
            group = group,
            modeOctal = octal,
        )
    }
}
