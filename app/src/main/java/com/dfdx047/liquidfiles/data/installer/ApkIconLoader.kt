package com.dfdx047.liquidfiles.data.installer

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.FileBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Ícones reais de APK/XAPK na listagem de arquivos: carrega via
 * [PackageManager.getPackageArchiveInfo] em background, com cache em memória
 * (LruCache) e cache de cópias em disco para backends remotos (Root/Shizuku/SAF).
 */
object ApkIconLoader {

    private const val ICON_CACHE_MAX_BYTES = 400L * 1024 * 1024

    private val memoryCache = LruCache<String, Drawable>(96)

    /** Ícone de um APK já em [File] local. */
    suspend fun iconForFile(context: Context, file: File): Drawable? =
        withContext(Dispatchers.IO) {
            if (!file.isFile) return@withContext null
            val key = "${file.absolutePath}|${file.length()}|${file.lastModified()}"
            memoryCache.get(key)?.let { return@withContext it }
            val drawable = loadFromApk(context, file)
            if (drawable != null) memoryCache.put(key, drawable)
            drawable
        }

    /**
     * Ícone de um pacote em qualquer backend. Backends remotos usam uma cópia
     * persistente em cache (reaproveitada entre recargas da lista).
     */
    suspend fun iconForEntry(context: Context, backend: FileBackend, path: String): Drawable? =
        withContext(Dispatchers.IO) {
            val file = if (backend.mode == com.dfdx047.liquidfiles.data.backend.BackendMode.LOCAL) {
                File(path)
            } else {
                persistentCopy(context, backend, path) ?: return@withContext null
            }
            iconForFile(context, file)
        }

    private suspend fun persistentCopy(
        context: Context,
        backend: FileBackend,
        path: String,
    ): File? = withContext(Dispatchers.IO) {
        val stat = runCatching { backend.stat(path) }.getOrNull() ?: return@withContext null
        if (stat.isDirectory || stat.size < 0) return@withContext null
        val dir = File(context.cacheDir, "apk_icons").apply { mkdirs() }
        val key = "${path.hashCode().toUInt().toString(16)}_${stat.size}_${stat.lastModified}"
        val cached = File(dir, key)
        if (cached.isFile && cached.length() == stat.size) return@withContext cached
        evictIfNeeded(dir)
        try {
            // ROOT/SHIZUKU em /storage lê direto via File (mesma semântica do
            // antigo resolveToLocal); demais backends passam pelo stream.
            val direct = File(path)
            val canReadDirect = direct.isFile && direct.canRead() &&
                (backend.mode == BackendMode.ROOT || backend.mode == BackendMode.SHIZUKU) &&
                path.startsWith("/storage/")
            if (canReadDirect) {
                direct.inputStream().use { i ->
                    cached.outputStream().use { o -> i.copyTo(o, 1 shl 16) }
                }
            } else {
                val input = backend.openInputStream(path) ?: return@withContext null
                input.use { i ->
                    cached.outputStream().use { o -> i.copyTo(o, 1 shl 16) }
                }
            }
            cached
        } catch (_: Exception) {
            runCatching { cached.delete() }
            null
        }
    }

    private fun evictIfNeeded(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total < ICON_CACHE_MAX_BYTES) return
        files.sortedBy { it.lastModified() }.forEach { f ->
            if (total < ICON_CACHE_MAX_BYTES / 2) return
            total -= f.length()
            runCatching { f.delete() }
        }
    }

    private fun loadFromApk(context: Context, file: File): Drawable? = runCatching {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(file.absolutePath, 0) ?: return null
        info.applicationInfo?.let { ai ->
            ai.sourceDir = file.absolutePath
            ai.publicSourceDir = file.absolutePath
            pm.getApplicationIcon(ai)
        }
    }.getOrNull()
}