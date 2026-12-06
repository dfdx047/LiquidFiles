package com.dfdx047.liquidfiles.data

import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import androidx.core.content.FileProvider
import com.dfdx047.liquidfiles.ui.SortBy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class StorageInfo(val total: Long, val available: Long) {
    val used: Long get() = (total - available).coerceAtLeast(0)
    val fractionUsed: Float
        get() = if (total <= 0) 0f else used.toFloat() / total.toFloat()
}

class FileRepository {

    /** /storage/emulated/0 */
    val root: File = Environment.getExternalStorageDirectory()

    suspend fun listDirectory(
        dir: File,
        showHidden: Boolean,
        sortBy: SortBy,
        ascending: Boolean,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val children = dir.listFiles()?.filter { showHidden || !it.name.startsWith(".") }
            ?: emptyList()
        children
            .map {
                FileItem(
                    file = it,
                    name = it.name,
                    isDirectory = it.isDirectory,
                    size = if (it.isDirectory) -1 else it.length(),
                    lastModified = it.lastModified(),
                    kind = it.kind(),
                )
            }
            .sortedWith(
                compareByDescending<FileItem> { it.isDirectory }
                    .thenComparator { a, b ->
                        val cmp = when (sortBy) {
                            SortBy.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                            SortBy.DATE -> b.lastModified.compareTo(a.lastModified)
                            SortBy.SIZE -> b.size.compareTo(a.size)
                        }
                        if (ascending) cmp else -cmp
                    }
            )
    }

    suspend fun storageInfo(): StorageInfo = withContext(Dispatchers.IO) {
        val stat = StatFs(Environment.getDataDirectory().path)
        StorageInfo(total = stat.totalBytes, available = stat.availableBytes)
    }

    suspend fun createFolder(parent: File, name: String): File? = withContext(Dispatchers.IO) {
        val target = File(parent, name.trim())
        when {
            target.exists() -> null
            target.mkdirs() || target.isDirectory -> target
            else -> null
        }
    }

    suspend fun rename(file: File, newName: String): File? = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        val target = File(file.parentFile ?: return@withContext null, clean)
        when {
            clean.isEmpty() -> null
            target.absolutePath == file.absolutePath -> file
            target.exists() -> null
            file.renameTo(target) -> target
            else -> null
        }
    }

    suspend fun delete(files: List<File>): Boolean = withContext(Dispatchers.IO) {
        files.all { it.deleteRecursivelyIo() }
    }

    /** Copia (move = false) ou move (move = true) os itens para [destDir]. Retorna quantos foram transferidos. */
    suspend fun transfer(sources: List<File>, destDir: File, move: Boolean): Int =
        withContext(Dispatchers.IO) {
            var done = 0
            for (src in sources) {
                if (!src.exists()) continue
                if (src.absolutePath == destDir.absolutePath) continue
                val target = uniqueFile(destDir, src.name)
                val ok = if (move) {
                    if (src.renameTo(target)) {
                        true
                    } else {
                        // Falha (ex.: entre dispositivos) → copia e apaga o original
                        runCatching { copyRecursively(src, target) }.isSuccess &&
                            src.deleteRecursivelyIo()
                    }
                } else {
                    runCatching { copyRecursively(src, target) }.isSuccess
                }
                if (ok) done++
            }
            done
        }

    fun viewIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeFor(file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun copyRecursively(src: File, dst: File) {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { copyRecursively(it, File(dst, it.name)) }
        } else {
            src.copyTo(dst, overwrite = true)
        }
    }

    private fun File.deleteRecursivelyIo(): Boolean {
        if (isDirectory) listFiles()?.forEach { it.deleteRecursivelyIo() }
        return delete()
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = if (candidate.isDirectory) name else name.substringBeforeLast('.', name)
        val ext = if (candidate.isDirectory) "" else {
            val dot = name.lastIndexOf('.')
            if (dot > 0) name.substring(dot) else ""
        }
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($i)$ext")
            i++
        }
        return candidate
    }
}