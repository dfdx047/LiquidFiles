package com.dfdx047.liquidfiles.data.backend

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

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
                isSymlink = false,
                size = if (it.isDirectory) -1 else it.length(),
                lastModified = it.lastModified(),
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
            size = if (f.isDirectory) -1 else f.length(),
            lastModified = f.lastModified(),
        )
    }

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
        val s = File(src)
        val d = File(dst)
        if (!s.exists()) return@withContext false
        runCatching {
            if (s.isDirectory) {
                d.mkdirs()
                s.listFiles()?.forEach { copy(it.absolutePath, File(d, it.name).absolutePath) }
            } else {
                s.copyTo(d, overwrite = true)
            }
            true
        }.getOrDefault(false)
    }

    override suspend fun move(src: String, dst: String): Boolean = withContext(Dispatchers.IO) {
        val s = File(src)
        val d = File(dst)
        if (!s.exists()) return@withContext false
        if (s.renameTo(d)) return@withContext true
        // fallback cross-volume: copia e apaga
        return@withContext copy(src, dst) && s.deleteRecursivelyIo()
    }

    override suspend fun openInputStream(path: String): InputStream? =
        withContext(Dispatchers.IO) {
            runCatching { File(path).inputStream() }.getOrNull()
        }

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? =
        withContext(Dispatchers.IO) {
            runCatching { File(path).outputStream() }.getOrNull()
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
        if (isDirectory) listFiles()?.forEach { it.deleteRecursivelyIo() }
        return delete()
    }
}