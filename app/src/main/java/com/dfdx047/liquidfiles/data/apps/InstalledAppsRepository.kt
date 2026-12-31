// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import com.dfdx047.liquidfiles.data.packages.XapkInstaller
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile as Zip4jFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.CompressionMethod
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class AppFilter(val label: String) { USER("Usuário"), SYSTEM("Sistema"), ALL("Todos") }

data class InstalledApp(
    val packageName: String,
    val label: String,
    val versionName: String,
    val isSystem: Boolean,
    val sizeBytes: Long,
    val splitCount: Int,
)

/**
 * Repositório de apps instalados: listagem com filtro/busca, backup de APK
 * (ou .apks completo para apps split) em /storage/emulated/0/LiquidFiles/Backups/,
 * desinstalação e limpeza de cache.
 */
object InstalledAppsRepository {

    val BACKUP_DIR = "/storage/emulated/0/LiquidFiles/Backups"

    private val iconCache = LruCache<String, Drawable>(128)

    // ------------------------------------------------------------ listagem

    suspend fun listApps(context: Context, filter: AppFilter, query: String): List<InstalledApp> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val q = query.trim().lowercase()
            pm.getInstalledApplications(0)
                .map { ai ->
                    val app = InstalledApp(
                        packageName = ai.packageName,
                        label = pm.getApplicationLabel(ai).toString(),
                        versionName = runCatching {
                            pm.getPackageInfo(ai.packageName, 0).versionName ?: "?"
                        }.getOrDefault("?"),
                        isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                        sizeBytes = apkSize(ai),
                        splitCount = splitDirs(ai).size,
                    )
                    app
                }
                .filter { app ->
                    when (filter) {
                        AppFilter.USER -> !app.isSystem
                        AppFilter.SYSTEM -> app.isSystem
                        AppFilter.ALL -> true
                    } && (q.isEmpty() ||
                        app.label.lowercase().contains(q) ||
                        app.packageName.lowercase().contains(q))
                }
                .sortedBy { it.label.lowercase() }
        }

    @Suppress("DEPRECATION")
    private fun splitDirs(ai: ApplicationInfo): List<String> =
        ai.splitSourceDirs?.toList() ?: emptyList()

    @Suppress("DEPRECATION")
    private fun apkSize(ai: ApplicationInfo): Long {
        var total = runCatching { File(ai.sourceDir).length() }.getOrDefault(0L)
        for (split in splitDirs(ai)) total += runCatching { File(split).length() }.getOrDefault(0L)
        return total
    }

    fun iconFor(context: Context, packageName: String): Drawable? {
        iconCache.get(packageName)?.let { return it }
        val d = runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
        if (d != null) iconCache.put(packageName, d)
        return d
    }

    // ------------------------------------------------------------ backup de APK

    /**
     * Salva o APK (ou um .apks completo com todos os splits + manifest.json)
     * em [BACKUP_DIR]. Retorna o caminho final ou null em falha.
     */
    suspend fun backupApk(context: Context, packageName: String, onItem: (String) -> Unit = {}): String? =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val ai = runCatching {
                pm.getApplicationInfo(packageName, 0)
            }.getOrNull() ?: return@withContext null

            val sourceDir = ai.sourceDir ?: return@withContext null
            val dir = File(BACKUP_DIR).apply { mkdirs() }
            val version = runCatching { pm.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "1"
            val safeVersion = version.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val splits = splitDirs(ai).toMutableList()
            if (File(sourceDir).isFile) splits.add(0, sourceDir)

            if (splits.size <= 1) {
                // APK único: cópia direta
                val src = File(splits.firstOrNull() ?: sourceDir)
                val dest = uniqueFile(dir, "${ai.packageName}_v${safeVersion}.apk")
                onItem(tr("Copiando ${src.name}…", "Copying ${src.name}…", "Copiando ${src.name}…"))
                return@withContext runCatching {
                    src.inputStream().use { i -> dest.outputStream().use { o -> i.copyTo(o, 1 shl 16) } }
                    dest.absolutePath
                }.onFailure {
                    runCatching { dest.delete() }
                }.getOrNull()
            }

            // App split: gera .apks completo (splits + manifest.json)
            val dest = uniqueFile(dir, "${ai.packageName}_v${safeVersion}.apks")
            onItem(
                tr(
                    "Gerando .apks com ${splits.size} splits…",
                    "Generating .apks with ${splits.size} splits…",
                    "Generando .apks con ${splits.size} splits…",
                ),
            )
            return@withContext runCatching {
                val splitNames = splits.mapIndexed { index, path ->
                    val f = File(path)
                    if (index == 0) "base.apk" else f.name
                }
                val splitArray = JSONArray().apply {
                    splits.forEachIndexed { index, _ ->
                        val entryName = splitNames[index]
                        val id = if (index == 0) "base" else entryName.substringBeforeLast('.')
                        put(
                            JSONObject().apply {
                                put("id", id)
                                put("file", entryName)
                            }
                        )
                    }
                }
                val manifest = JSONObject().apply {
                    put("package_name", ai.packageName)
                    put("name", pm.getApplicationLabel(ai).toString())
                    put("version_name", version)
                    put("split_apks", splitArray)
                    put("installed", 1)
                }

                Zip4jFile(dest).use { zf ->
                    val tmpManifest = File(context.cacheDir, "apks_manifest_${System.currentTimeMillis()}.json")
                    tmpManifest.writeText(manifest.toString())
                    try {
                        zf.addFile(
                            tmpManifest,
                            ZipParameters().apply {
                                compressionMethod = CompressionMethod.DEFLATE
                                fileNameInZip = "manifest.json"
                            },
                        )
                    } finally {
                        runCatching { tmpManifest.delete() }
                    }
                    splits.forEachIndexed { index, path ->
                        val f = File(path)
                        if (!f.isFile) return@forEachIndexed
                        onItem(tr("Adicionando ${f.name}…", "Adding ${f.name}…", "Agregando ${f.name}…"))
                        val entryName = splitNames[index]
                        zf.addFile(
                            f,
                            ZipParameters().apply {
                                compressionMethod = CompressionMethod.STORE
                                fileNameInZip = entryName
                            },
                        )
                    }
                }
                dest.absolutePath
            }.onFailure {
                runCatching { dest.delete() }
            }.getOrNull()
        }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        var i = 1
        while (f.exists()) {
            val dot = name.lastIndexOf('.')
            f = File(dir, if (dot > 0) "${name.substring(0, dot)} ($i)${name.substring(dot)}" else "$name ($i)")
            i++
        }
        return f
    }

    // ------------------------------------------------------------ desinstalar / cache

    /**
     * Desinstala: silencioso via Root/Shizuku quando disponível; senão abre a
     * UI padrão de desinstalação do sistema.
     */
    suspend fun uninstall(context: Context, packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (XapkInstaller.uninstallSilent(packageName)) return@withContext true
        // Fallback: Intent padrão (abre confirmação do sistema)
        runCatching {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = android.net.Uri.parse("package:$packageName")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /** Limpa cache via Root/Shizuku/ADB; false se nenhum privilégio ativo. */
    suspend fun clearCache(packageName: String): Boolean =
        XapkInstaller.clearCacheSilent(packageName)

    /** Abre os detalhes do app na tela de Info do sistema. */
    fun openAppDetails(context: Context, packageName: String) {
        val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = android.net.Uri.parse("package:$packageName")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(intent) }
    }
}