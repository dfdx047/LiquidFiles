// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.archive

import com.dfdx047.liquidfiles.data.backend.BackendEntry
import java.util.LinkedHashMap

/**
 * Motor puro JVM de navegação virtual dentro de arquivos compactados
 * (`.zip`, `.7z`, `.rar`, `.tar.*`).
 *
 * Normaliza caminhos de qualquer biblioteca (Zip4j, Commons Compress,
 * libarchive), eliminando barras iniciais/finais, separadores `\`, segmentos
 * `./` ou `.`, e barras duplicadas `//`.
 */
object ArchiveBrowser {

    /**
     * Normaliza um caminho interno de arquivo compactado para forma canônica
     * relativa sem barra inicial/final (ex.: `"./plain-ub-main\\src//a.kt"` →
     * `"plain-ub-main/src/a.kt"`, `"/"` ou `"."` → `""`).
     */
    fun normalizeInternalPath(raw: String): String {
        if (raw.isBlank()) return ""
        val unified = raw.replace('\\', '/')
        val parts = unified.split('/')
        val out = ArrayList<String>(parts.size)
        for (part in parts) {
            if (part.isEmpty() || part == ".") continue
            if (part == "..") {
                if (out.isNotEmpty()) out.removeAt(out.lastIndex)
                continue
            }
            out += part
        }
        return out.joinToString("/")
    }

    /** Diretório pai dentro do arquivo compactado (`"a/b"` → `"a"`, `"a"` → `""`, `""` → `""`). */
    fun parentInternalDir(internalDir: String): String {
        val norm = normalizeInternalPath(internalDir)
        if (norm.isEmpty()) return ""
        val idx = norm.lastIndexOf('/')
        return if (idx < 0) "" else norm.substring(0, idx)
    }

    /** Segmentos do caminho interno (`"plain-ub-main/src"` → `["plain-ub-main", "src"]`). */
    fun internalSegments(internalDir: String): List<String> {
        val norm = normalizeInternalPath(internalDir)
        return if (norm.isEmpty()) emptyList() else norm.split('/')
    }

    /**
     * Filtra [infos] para os filhos diretos de [internalDir]:
     * cria pastas implícitas quando o arquivo só declara entradas profundas,
     * deduplica pastas explícitas/implícitas e arquivos repetidos, e garante
     * que o [BackendEntry.path] de cada pasta seja sempre o caminho interno
     * normalizado (ex.: `"plain-ub-main/src"`).
     */
    fun virtualChildren(
        infos: List<ArchiveEntryInfo>,
        internalDir: String,
    ): List<BackendEntry> {
        val normDir = normalizeInternalPath(internalDir)
        val prefix = if (normDir.isEmpty()) "" else "$normDir/"
        val dirs = sortedSetOf<String>()
        val filesByPath = LinkedHashMap<String, BackendEntry>()

        for (info in infos) {
            val path = normalizeInternalPath(info.path)
            if (path.isEmpty()) continue
            if (prefix.isNotEmpty() && !path.startsWith(prefix)) continue
            val rel = if (prefix.isEmpty()) path else path.removePrefix(prefix)
            if (rel.isEmpty()) continue

            val slash = rel.indexOf('/')
            when {
                slash > 0 -> {
                    // Pasta implícita (há segmentos mais profundos abaixo dela).
                    dirs += rel.substring(0, slash)
                }
                info.isDirectory -> {
                    dirs += rel
                }
                else -> {
                    val fileName = rel.substringAfterLast('/')
                    filesByPath[path] = BackendEntry(
                        name = fileName.ifBlank { info.name },
                        path = path,
                        isDirectory = false,
                        size = info.sizeBytes,
                        lastModified = info.lastModified,
                    )
                }
            }
        }

        // Se uma entrada apareceu tanto como pasta quanto arquivo (raro), pasta vence.
        val dirEntries = dirs.map { d ->
            val fullDirPath = if (prefix.isEmpty()) d else "$prefix$d"
            filesByPath.remove(fullDirPath)
            BackendEntry(
                name = d,
                path = fullDirPath,
                isDirectory = true,
                size = -1L,
                lastModified = -1L,
            )
        }
        return dirEntries + filesByPath.values
    }

    /** Conta os filhos diretos visíveis de cada pasta em [dirEntries]. */
    fun folderItemCounts(
        infos: List<ArchiveEntryInfo>,
        dirEntries: List<BackendEntry>,
        showHidden: Boolean,
    ): Map<String, Int> = dirEntries
        .filter { it.isDirectory }
        .associate { dir ->
            val count = virtualChildren(infos, dir.path)
                .count { showHidden || !it.name.startsWith(".") }
            dir.path to count
        }
}
