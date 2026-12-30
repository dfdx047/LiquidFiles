// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes

/**
 * Backend padrão usando java.io.File — cobre /storage/emulated/0 e volumes
 * externos visíveis ao app (com MANAGE_EXTERNAL_STORAGE).
 */
class LocalFileBackend : FileBackend {

    override val mode = BackendMode.LOCAL
    override val displayName = "Interno"

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        val dir = File(path)
        dir.listFiles()?.map {
            BackendEntry(
                name = it.name,
                path = it.absolutePath,
                isDirectory = it.isDirectory,
                isSymlink = Files.isSymbolicLink(it.toPath()),
                size = if (it.isDirectory) -1 else it.length(),
                lastModified = it.lastModified(),
                createdAt = createdAtOf(it),
            )
        } ?: emptyList()
    }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        val f = File(path)
        if (!f.exists()) return@withContext null
        BackendEntry(
            name = f.name,
            path = f.absolutePath,
            isDirectory = f.isDirectory,
            isSymlink = Files.isSymbolicLink(f.toPath()),
            size = if (f.isDirectory) -1 else f.length(),
            lastModified = f.lastModified(),
            createdAt = createdAtOf(f),
        )
    }

    override suspend fun countChildren(path: String, includeHidden: Boolean): Int? =
        withContext(Dispatchers.IO) {
            val dir = File(path)
            if (!dir.isDirectory) return@withContext null
            val children = dir.list() ?: return@withContext null
            if (includeHidden) children.size else children.count { !it.startsWith(".") }
        }

    /**
     * Birth time nativo (minSdk 29): `BasicFileAttributes.creationTime()`;
     * fallback seguro para `lastModified` quando o sistema de arquivos
     * devolve 0 (comum em sdcardfs/FUSE).
     */
    private fun createdAtOf(f: File): Long? = runCatching {
        val created = Files.readAttributes(f.toPath(), BasicFileAttributes::class.java)
            .creationTime().toMillis()
        if (created > 0) created else f.lastModified().takeIf { it > 0 }
    }.getOrNull()

    override suspend fun mkdir(path: String): Boolean = withContext(Dispatchers.IO) {
        File(path).mkdirs() || File(path).isDirectory
    }

    override suspend fun rename(path: String, newPath: String): Boolean = withContext(Dispatchers.IO) {
        File(path).renameTo(File(newPath))
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        File(path).deleteRecursivelyIo()
    }

    override suspend fun copy(src: String, dst: String): Boolean = withContext(Dispatchers.IO) {
        copyInternal(src, dst)
    }

    private fun copyInternal(src: String, dst: String): Boolean {
        val s = File(src)
        val d = File(dst)
        if (!s.exists() && !Files.isSymbolicLink(s.toPath())) return false
        return runCatching {
            val sCanon = s.canonicalFile
            val dCanon = d.canonicalFile
            if (sCanon == dCanon) return false
            if (s.isDirectory && !Files.isSymbolicLink(s.toPath())) {
                val prefix = sCanon.path + File.separator
                if (dCanon.path.startsWith(prefix)) return false
                if (!d.mkdirs() && !d.isDirectory) return false
                val children = s.listFiles() ?: return false
                children.all { child ->
                    copyInternal(child.absolutePath, File(d, child.name).absolutePath)
                }
            } else {
                d.parentFile?.let { parent ->
                    if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) return false
                }
                s.copyTo(d, overwrite = true)
                true
            }
        }.getOrDefault(false)
    }

    override suspend fun move(src: String, dst: String): Boolean = withContext(Dispatchers.IO) {
        val s = File(src)
        val d = File(dst)
        if (!s.exists() && !Files.isSymbolicLink(s.toPath())) return@withContext false
        val sameTarget = runCatching { s.canonicalFile == d.canonicalFile }.getOrDefault(false)
        if (sameTarget) return@withContext true
        if (s.isDirectory && !Files.isSymbolicLink(s.toPath())) {
            val isSub = runCatching {
                d.canonicalFile.path.startsWith(s.canonicalFile.path + File.separator)
            }.getOrDefault(false)
            if (isSub) return@withContext false
        }
        if (s.renameTo(d)) return@withContext true
        // fallback cross-volume: copia tudo com sucesso antes de apagar a origem
        if (copyInternal(src, dst)) s.deleteRecursivelyIo() else false
    }

    override suspend fun openInputStream(path: String): InputStream? =
        withContext(Dispatchers.IO) {
            runCatching { File(path).inputStream() }.getOrNull()
        }

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? =
        withContext(Dispatchers.IO) {
            runCatching {
                val f = File(path)
                f.parentFile?.mkdirs()
                FileOutputStream(f, append)
            }.getOrNull()
        }

    override suspend fun createFile(path: String, mime: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val f = File(path)
                f.parentFile?.mkdirs()
                f.createNewFile()
            }.getOrDefault(false)
        }

    override suspend fun chmod(path: String, octal: String, recursive: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = File(path)
                val mode = octal.trim().removePrefix("0").toIntOrNull(8) ?: return@runCatching false
                if (recursive && target.isDirectory) {
                    target.walkBottomUp().all {
                        runCatching {
                            android.system.Os.chmod(it.absolutePath, mode)
                            true
                        }.getOrDefault(false)
                    }
                } else {
                    android.system.Os.chmod(target.absolutePath, mode)
                    true
                }
            }.getOrDefault(false)
        }

    override suspend fun chown(path: String, owner: String, group: String, recursive: Boolean): Boolean =
        // Sem root o app não consegue alterar dono/grupo de arquivos
        false

    override suspend fun remountRw(): Boolean = false

    private fun File.deleteRecursivelyIo(): Boolean {
        if (!Files.isSymbolicLink(toPath()) && isDirectory) {
            val children = listFiles() ?: return false
            if (!children.all { it.deleteRecursivelyIo() }) return false
        }
        return delete()
    }
}