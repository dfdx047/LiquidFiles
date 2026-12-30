// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.dfdx047.liquidfiles.data.mimeCategoryFor
import com.dfdx047.liquidfiles.data.mimeForName
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/** Candidato resolvido para abrir um arquivo via "Abrir com". */
data class OpenWithCandidate(
    val packageName: String,
    val activityName: String,
    val label: String,
)

/** Alvo pronto para abertura: URI compartilhável, MIME, categoria e candidatos. */
data class ResolvedOpenTarget(
    val displayName: String,
    val uri: Uri,
    val mime: String,
    val categoryKey: String,
    val candidates: List<OpenWithCandidate>,
    val savedDefault: SavedDefaultApp?,
)

/**
 * Abre arquivos de qualquer backend com abertura instantânea e segura:
 *  - LOCAL: `FileProvider` direto no arquivo real (sem cópias temporárias);
 *  - SAF: URI `content://` direta do documento (zero cópias, mesmo para vídeos GB);
 *  - ROOT/SHIZUKU/REDE/NUVEM: cópia deduplicada no cache com teto LRU de 100 MB.
 *
 * Aplica apps padrão salvos pelo usuário ("Sempre") com `setDataAndType`,
 * `ClipData`, `FLAG_GRANT_READ_URI_PERMISSION`, `grantUriPermission` explícito
 * para o pacote alvo e fallback automático de MIME (específico para amplo).
 */
object FileOpener {

    private const val CACHE_DIR = "open_cache"
    private const val MAX_AGE_MS = 24 * 60 * 60 * 1000L
    private const val MAX_CACHE_BYTES = 100L * 1024 * 1024 // 100 MB teto LRU

    /** Resolve um [Uri] compartilhável para [entry] sem cópias desnecessárias. */
    suspend fun resolveContentUri(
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
                    val cacheFile = cacheCopy(context, file.inputStream(), entry)
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
                }
            } else {
                // SAF já possui URI content:// compartilhável — evita copiar vídeos de GB.
                backend.resolveContentUri(entry.path)?.let { return@withContext it }
                val stream = backend.openInputStream(entry.path) ?: return@withContext null
                val cacheFile = cacheCopy(context, stream, entry)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Resolve URI + MIME + lista de apps compatíveis + app padrão salvo. */
    suspend fun resolveOpenTarget(
        context: Context,
        backend: FileBackend,
        entry: BackendEntry,
    ): ResolvedOpenTarget? = withContext(Dispatchers.IO) {
        val uri = resolveContentUri(context, backend, entry) ?: return@withContext null
        val mime = mimeForName(entry.name)
        val categoryKey = mimeCategoryFor(entry.name, mime)
        val candidates = queryHandlers(context, uri, mime, categoryKey)
        val savedDefault = DefaultAppStore.getDefault(categoryKey)
        ResolvedOpenTarget(
            displayName = entry.name,
            uri = uri,
            mime = mime,
            categoryKey = categoryKey,
            candidates = candidates,
            savedDefault = savedDefault,
        )
    }

    /** Resolve um alvo para um [File] local direto (ex.: item extraído de compactado). */
    suspend fun resolveLocalFileTarget(
        context: Context,
        file: File,
        displayName: String = file.name,
    ): ResolvedOpenTarget? = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext null
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return@withContext null
        val mime = mimeForName(displayName)
        val categoryKey = mimeCategoryFor(displayName, mime)
        val candidates = queryHandlers(context, uri, mime, categoryKey)
        val savedDefault = DefaultAppStore.getDefault(categoryKey)
        ResolvedOpenTarget(
            displayName = displayName,
            uri = uri,
            mime = mime,
            categoryKey = categoryKey,
            candidates = candidates,
            savedDefault = savedDefault,
        )
    }

    /**
     * Consulta apps compatíveis com o MIME específico e com o MIME amplo da categoria
     * (ex.: `video/x-matroska` e categoria geral de vídeo), deduplicando por pacote.
     */
    fun queryHandlers(
        context: Context,
        uri: Uri,
        mime: String,
        categoryKey: String,
    ): List<OpenWithCandidate> {
        val pm = context.packageManager
        val mimesToQuery = buildList {
            add(mime)
            if (categoryKey.endsWith("/*") && categoryKey != mime) add(categoryKey)
        }
        val byPackage = LinkedHashMap<String, OpenWithCandidate>()
        for (qMime in mimesToQuery) {
            val probe = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, qMime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val resolved: List<ResolveInfo> = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(
                        probe,
                        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
                }
            }.getOrDefault(emptyList())

            for (ri in resolved) {
                val ai = ri.activityInfo ?: continue
                if (!ai.exported) continue
                val pkg = ai.packageName ?: continue
                if (pkg == context.packageName) continue
                if (pkg in byPackage) continue
                val label = runCatching { ri.loadLabel(pm).toString() }
                    .getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
                byPackage[pkg] = OpenWithCandidate(
                    packageName = pkg,
                    activityName = ai.name.orEmpty(),
                    label = label,
                )
            }
        }
        return byPackage.values.sortedBy { it.label.lowercase() }
    }

    /**
     * Constrói um `Intent(Intent.ACTION_VIEW)` robusto com `setDataAndType`,
     * `ClipData`, `FLAG_GRANT_READ_URI_PERMISSION` e `grantUriPermission`
     * explícito para o pacote destino.
     */
    fun buildViewIntent(
        context: Context,
        uri: Uri,
        mime: String,
        displayName: String,
        targetPackage: String? = null,
    ): Intent {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .apply { clipData = ClipData.newRawUri(displayName, uri) }
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!targetPackage.isNullOrBlank()) {
            intent.setPackage(targetPackage)
            runCatching {
                context.grantUriPermission(targetPackage, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return intent
    }

    /**
     * Tenta abrir [target] no pacote [packageName] tentando primeiro o MIME
     * específico (ex.: `video/mp4`) e, em caso de incompatibilidade, o MIME
     * amplo da categoria.
     *
     * Usa `setPackage` em vez de `setComponent` fixo para sobreviver a
     * atividades roteadoras/aliases (como Mi Video `LocalJumperActivity`,
     * Galeria MIUI e atualizações de apps).
     */
    fun launchInPackage(
        context: Context,
        target: ResolvedOpenTarget,
        packageName: String,
    ): Boolean {
        val mimesToTry = buildList {
            add(target.mime)
            if (target.categoryKey.endsWith("/*") && target.categoryKey != target.mime) {
                add(target.categoryKey)
            }
        }
        val pm = context.packageManager
        for (mimeAttempt in mimesToTry) {
            val intent = buildViewIntent(
                context = context,
                uri = target.uri,
                mime = mimeAttempt,
                displayName = target.displayName,
                targetPackage = packageName,
            )
            // Garante que existe atividade compatível para este MIME antes de disparar.
            val canHandle = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.resolveActivity(
                        intent,
                        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                    ) != null
                } else {
                    @Suppress("DEPRECATION")
                    pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
                }
            }.getOrDefault(false)
            if (!canHandle) continue

            // Concede permissão explícita para o URI antes de iniciar a Activity.
            runCatching {
                context.grantUriPermission(packageName, target.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }

    /**
     * Tenta abrir [target] diretamente com o app padrão salvo em [DefaultAppStore].
     * Se o app salvo falhar ou foi desinstalado, limpa o padrão inválido e
     * retorna `false` para que a UI apresente o diálogo "Abrir com".
     */
    fun tryLaunchSavedDefault(context: Context, target: ResolvedOpenTarget): Boolean {
        val saved = target.savedDefault ?: return false
        if (launchInPackage(context, target, saved.packageName)) return true
        // App padrão salvo foi desinstalado ou recusou o arquivo: limpa para não travar o usuário.
        DefaultAppStore.clearDefault(target.categoryKey)
        return false
    }

    /** Lança usando o resolvedor do sistema (fallback quando não há candidatos filtrados). */
    fun launchSystemFallback(context: Context, target: ResolvedOpenTarget): Boolean {
        val mimesToTry = buildList {
            add(target.mime)
            if (target.categoryKey.endsWith("/*") && target.categoryKey != target.mime) {
                add(target.categoryKey)
            }
        }
        for (m in mimesToTry) {
            val intent = buildViewIntent(context, target.uri, m, target.displayName)
            // Concede permissão explícita para todos os pacotes capazes de abrir o URI.
            for (cand in target.candidates) {
                runCatching {
                    context.grantUriPermission(cand.packageName, target.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) return true
        }
        return false
    }

    /** Retorna o Intent de visualização direto (compatibilidade com chamadores existentes). */
    suspend fun viewIntentFor(context: Context, backend: FileBackend, entry: BackendEntry): Intent? {
        val uri = resolveContentUri(context, backend, entry) ?: return null
        val mime = mimeForName(entry.name)
        return buildViewIntent(context, uri, mime, entry.name)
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

    /**
     * Cópia deduplicada no cache: reutiliza o arquivo se já foi copiado com o
     * mesmo caminho/tamanho/data e aplica limite LRU de 100 MB para nunca
     * esgotar o armazenamento interno nem travar o aparelho.
     */
    private fun cacheCopy(context: Context, input: InputStream, entry: BackendEntry): File {
        val dir = File(context.cacheDir, CACHE_DIR).apply { mkdirs() }
        val safeName = entry.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(100)
        val key = "${entry.path}|${entry.size}|${entry.lastModified}".hashCode().toUInt().toString(16)
        val file = File(dir, "${key}_$safeName")
        if (file.isFile && (entry.size <= 0L || file.length() == entry.size)) {
            input.close()
            file.setLastModified(System.currentTimeMillis())
            return file
        }
        val tmp = File(dir, ".tmp_${System.nanoTime()}_$safeName")
        try {
            input.use { i ->
                tmp.outputStream().use { o -> i.copyTo(o, 256 * 1024) }
            }
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
        trimCacheLocked(dir, keep = file)
        return file
    }

    private fun trimCacheLocked(dir: File, keep: File? = null) {
        val files = dir.listFiles()?.filter { it.isFile && it != keep } ?: return
        var total = (keep?.length() ?: 0L) + files.sumOf { it.length() }
        if (total <= MAX_CACHE_BYTES) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= MAX_CACHE_BYTES) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    /** Limpa cópias de cache antigas (> 24h) e aplica teto de tamanho. Chamar fora da Main Thread. */
    fun cleanOldCache(context: Context) {
        val dir = File(context.cacheDir, CACHE_DIR)
        if (!dir.isDirectory) return
        val cutoff = System.currentTimeMillis() - MAX_AGE_MS
        dir.listFiles()?.forEach { f ->
            if (f.lastModified() < cutoff || f.name.startsWith(".tmp_")) f.delete()
        }
        trimCacheLocked(dir)
    }
}
