// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.installer

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.dfdx047.liquidfiles.data.backend.FileBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import java.io.File

/**
 * Ícones reais de APK/XAPK na listagem de arquivos: carrega em background,
 * com cache em memória (LruCache) e cache atômico em disco para backends remotos.
 */
object ApkIconLoader {

    private const val ICON_CACHE_MAX_BYTES = 400L * 1024 * 1024
    private const val MAX_REMOTE_APK_BYTES = 40L * 1024 * 1024

    private val memoryCache = LruCache<String, Drawable>(96)

    /** Ícone de um APK ou bundle XAPK já em [File] local. */
    suspend fun iconForFile(context: Context, file: File): Drawable? =
        withContext(Dispatchers.IO) {
            if (!file.isFile) return@withContext null
            val key = "${file.absolutePath}|${file.length()}|${file.lastModified()}"
            memoryCache.get(key)?.let { return@withContext it }
            val drawable = if (file.name.endsWith(".apk", ignoreCase = true)) {
                loadFromApk(context, file)
            } else {
                loadFromBundleIcon(context, file)
            }
            if (drawable != null) memoryCache.put(key, drawable)
            drawable
        }

    /**
     * Ícone de um pacote em qualquer backend. Arquivos diretamente legíveis são
     * lidos sem cópia; remotos usam escrita atômica em cache e nunca copiam
     * bundles gigantes.
     */
    suspend fun iconForEntry(context: Context, backend: FileBackend, path: String): Drawable? =
        withContext(Dispatchers.IO) {
            val direct = File(path)
            if (direct.isFile && direct.canRead()) {
                return@withContext iconForFile(context, direct)
            }
            if (!path.endsWith(".apk", ignoreCase = true)) {
                // Evita baixar XAPKs/APKS/APKM inteiros só pela miniatura na listagem.
                return@withContext null
            }
            val copied = persistentCopy(context, backend, path) ?: return@withContext null
            iconForFile(context, copied)
        }

    private suspend fun persistentCopy(
        context: Context,
        backend: FileBackend,
        path: String,
    ): File? = withContext(Dispatchers.IO) {
        val stat = runCatching { backend.stat(path) }.getOrNull() ?: return@withContext null
        if (stat.isDirectory || stat.size < 0 || stat.size > MAX_REMOTE_APK_BYTES) return@withContext null
        val dir = File(context.cacheDir, "apk_icons").apply { mkdirs() }
        val key = "${path.hashCode().toUInt().toString(16)}_${stat.size}_${stat.lastModified}"
        val cached = File(dir, key)
        if (cached.isFile && cached.length() == stat.size) return@withContext cached
        evictIfNeeded(dir)
        val tmp = File(dir, "$key.${System.nanoTime()}.tmp")
        try {
            val input = backend.openInputStream(path) ?: return@withContext null
            input.use { i ->
                tmp.outputStream().use { o -> i.copyTo(o, 1 shl 16) }
            }
            if (tmp.renameTo(cached)) cached else if (cached.isFile) cached else null
        } catch (_: Exception) {
            null
        } finally {
            if (tmp.exists()) runCatching { tmp.delete() }
        }
    }

    private fun loadFromBundleIcon(context: Context, file: File): Drawable? = runCatching {
        ZipFile(file).use { zip ->
            val iconHeader = zip.fileHeaders.firstOrNull { header ->
                !header.isDirectory &&
                    header.fileName.substringAfterLast('/').equals("icon.png", ignoreCase = true)
            } ?: return null
            val bytes = zip.getInputStream(iconHeader).use { it.readBytes() }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            BitmapDrawable(context.resources, bmp)
        }
    }.getOrNull()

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