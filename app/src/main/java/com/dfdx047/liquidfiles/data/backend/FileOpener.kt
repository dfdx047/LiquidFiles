package com.dfdx047.liquidfiles.data.backend

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.dfdx047.liquidfiles.data.mimeForName
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Abre arquivos de qualquer backend:
 *  - LOCAL: FileProvider direto no arquivo real;
 *  - ROOT/SHIZUKU/SAF: copia o stream para o cache e compartilha via FileProvider.
 */
object FileOpener {

    private const val CACHE_DIR = "open_cache"
    private const val MAX_AGE_MS = 24 * 60 * 60 * 1000L

    /** Resolve um [Uri] compartilhável via [FileProvider] para [entry]. */
    private suspend fun resolveContentUri(
        context: Context,
        backend: FileBackend,
        entry: BackendEntry,
    ): Uri? = withContext(Dispatchers.IO) {
        if (entry.isDirectory) return@withContext null
        try {
            if (backend.mode == BackendMode.LOCAL) {
                val file = File(entry.path)
                if (!file.exists()) return@withContext null
                try {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                } catch (_: IllegalArgumentException) {
                    val cacheFile = cacheCopy(context, file.inputStream(), entry.name)
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
                }
            } else {
                val stream = backend.openInputStream(entry.path) ?: return@withContext null
                val cacheFile = cacheCopy(context, stream, entry.name)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Retorna o Intent de visualização ou null se falhar. Quem chama faz startActivity. */
    suspend fun viewIntentFor(context: Context, backend: FileBackend, entry: BackendEntry): Intent? {
        val uri = resolveContentUri(context, backend, entry) ?: return null
        val mime = mimeForName(entry.name)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Retorna um chooser de compartilhamento para [entry] (suporta LOCAL/ROOT/SHIZUKU/SAF). */
    suspend fun shareIntentFor(context: Context, backend: FileBackend, entry: BackendEntry): Intent? {
        val uri = resolveContentUri(context, backend, entry) ?: return null
        val mime = mimeForName(entry.name)
        val send = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .apply { clipData = ClipData.newRawUri(entry.name, uri) }
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, tr("Compartilhar ${entry.name}", "Share ${entry.name}", "Compartir ${entry.name}"))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun cacheCopy(context: Context, input: java.io.InputStream, name: String): File {
        val dir = File(context.cacheDir, CACHE_DIR).apply { mkdirs() }
        val safeName = name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(120)
        var file = File(dir, "${System.currentTimeMillis()}_$safeName")
        input.use { i ->
            file.outputStream().use { o -> i.copyTo(o, 64 * 1024) }
        }
        return file
    }

    /** Limpa cópias de cache antigas (> 24h). */
    fun cleanOldCache(context: Context) {
        val dir = File(context.cacheDir, CACHE_DIR)
        if (!dir.isDirectory) return
        val cutoff = System.currentTimeMillis() - MAX_AGE_MS
        dir.listFiles()?.forEach { f ->
            if (f.lastModified() < cutoff) f.delete()
        }
    }
}