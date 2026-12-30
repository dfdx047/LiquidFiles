// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.packages

import android.content.Context
import android.graphics.Bitmap
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/**
 * Empacotador de um ou mais `.apk` e eventuais `.obb` em um arquivo `.xapk`
 * compatível com o padrão XAPK v2 (contendo `manifest.json` gerado automaticamente).
 */
object XapkPacker {

    /**
     * Recebe caminhos de `.apk` e/ou `.obb` (ou pastas contendo esses arquivos),
     * gera `manifest.json` com `package_name`, `name`, `version_code`, `version_name`,
     * `split_apks` e `expansions`, e empacota tudo em [outputPath] via Zip4j.
     */
    suspend fun packAsXapk(
        context: Context,
        sourcePaths: List<String>,
        outputPath: String,
        onProgress: ((currentEntry: String, bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
    ): File = withContext(Dispatchers.IO) {
        if (sourcePaths.isEmpty()) {
            throw IllegalArgumentException(
                tr(
                    "Nenhum arquivo de origem informado para empacotar.",
                    "No source files provided for packing.",
                    "No se especificaron archivos de origen para empaquetar.",
                ),
            )
        }

        val apkFiles = mutableListOf<File>()
        val obbFiles = mutableListOf<File>()
        collectSourceFiles(sourcePaths, apkFiles, obbFiles)

        if (apkFiles.isEmpty()) {
            throw IllegalArgumentException(
                tr(
                    "É necessário informar pelo menos um arquivo .apk para gerar um .xapk.",
                    "At least one .apk file is required to generate an .xapk.",
                    "Se requiere al menos un archivo .apk para generar un .xapk.",
                ),
            )
        }

        val baseApk = selectBaseApk(apkFiles)
        val meta = PackageInspector.readApkMetadata(context, baseApk)
            ?: throw IOException(
                tr(
                    "Não foi possível ler os metadados do APK base: ${baseApk.name}",
                    "Could not read base APK metadata: ${baseApk.name}",
                    "No se pudieron leer los metadatos del APK base: ${baseApk.name}",
                ),
            )

        val packageName = meta.packageName.ifBlank {
            throw IOException(
                tr(
                    "O APK base não possui packageName válido: ${baseApk.name}",
                    "Base APK has no valid packageName: ${baseApk.name}",
                    "El APK base no tiene un packageName válido: ${baseApk.name}",
                ),
            )
        }
        val appName = meta.appName.ifBlank { packageName }
        val versionName = meta.versionName.ifBlank { "1.0" }
        val versionCode = meta.versionCode

        val apkEntries = buildApkEntrySpecs(apkFiles, baseApk)
        val totalSize = apkFiles.sumOf { it.length().coerceAtLeast(0L) } +
            obbFiles.sumOf { it.length().coerceAtLeast(0L) }

        val manifestJson = buildManifestJson(
            packageName = packageName,
            appName = appName,
            versionName = versionName,
            versionCode = versionCode,
            minSdk = meta.minSdk,
            targetSdk = meta.targetSdk,
            totalSize = totalSize,
            apkEntries = apkEntries,
            obbFiles = obbFiles,
        )

        val outputFile = File(outputPath).absoluteFile
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists() && !outputFile.delete()) {
            throw IOException(
                tr(
                    "Não foi possível substituir o arquivo de saída: ${outputFile.absolutePath}",
                    "Could not replace output file: ${outputFile.absolutePath}",
                    "No se pudo reemplazar el archivo de salida: ${outputFile.absolutePath}",
                ),
            )
        }

        var processedBytes = 0L
        try {
            ZipFile(outputFile).use { zip ->
                val deflateParams = ZipParameters().apply {
                    compressionMethod = CompressionMethod.DEFLATE
                    compressionLevel = CompressionLevel.NORMAL
                }

                // 1. manifest.json
                val manifestBytes = manifestJson.toString(2).toByteArray(Charsets.UTF_8)
                val manifestParams = ZipParameters(deflateParams).apply {
                    fileNameInZip = "manifest.json"
                }
                zip.addStream(ByteArrayInputStream(manifestBytes), manifestParams)

                // 2. icon.png (opcional, extraído do APK base)
                meta.iconBitmap?.let { bitmap ->
                    val iconOut = ByteArrayOutputStream()
                    if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, iconOut)) {
                        val iconParams = ZipParameters(deflateParams).apply {
                            fileNameInZip = "icon.png"
                        }
                        zip.addStream(ByteArrayInputStream(iconOut.toByteArray()), iconParams)
                    }
                }

                // 3. APKs (STORE: APKs já são compactados internamente e preservam alinhamento rápido)
                for ((apkFile, entryName, _) in apkEntries) {
                    onProgress?.invoke(entryName, processedBytes, totalSize)
                    val params = ZipParameters().apply {
                        compressionMethod = CompressionMethod.STORE
                        compressionLevel = CompressionLevel.NO_COMPRESSION
                        fileNameInZip = entryName
                    }
                    zip.addFile(apkFile, params)
                    processedBytes += apkFile.length().coerceAtLeast(0L)
                }

                // 4. OBBs (STORE: arquivos grandes de mídia/expansão)
                for (obbFile in obbFiles) {
                    val entryName = "Android/obb/$packageName/${obbFile.name}"
                    onProgress?.invoke(entryName, processedBytes, totalSize)
                    val params = ZipParameters().apply {
                        compressionMethod = CompressionMethod.STORE
                        compressionLevel = CompressionLevel.NO_COMPRESSION
                        fileNameInZip = entryName
                    }
                    zip.addFile(obbFile, params)
                    processedBytes += obbFile.length().coerceAtLeast(0L)
                }
            }
            onProgress?.invoke(outputFile.name, totalSize, totalSize)
            outputFile
        } catch (e: Exception) {
            outputFile.delete()
            throw e
        }
    }

    private data class ApkEntrySpec(
        val file: File,
        val entryName: String,
        val splitId: String,
    )

    private fun collectSourceFiles(
        sourcePaths: List<String>,
        apkOut: MutableList<File>,
        obbOut: MutableList<File>,
    ) {
        val seenPaths = mutableSetOf<String>()
        for (rawPath in sourcePaths) {
            val file = File(rawPath).absoluteFile
            if (!file.exists()) {
                throw IOException(
                    tr(
                        "Arquivo ou pasta de origem não encontrado: $rawPath",
                        "Source file or folder not found: $rawPath",
                        "Archivo o carpeta de origen no encontrado: $rawPath",
                    ),
                )
            }
            val candidates = if (file.isDirectory) {
                file.walkTopDown().filter { it.isFile }.toList()
            } else {
                listOf(file)
            }
            for (candidate in candidates) {
                val canonical = candidate.canonicalPath
                if (!seenPaths.add(canonical)) continue
                val lower = candidate.name.lowercase()
                when {
                    lower.endsWith(".apk") -> apkOut += candidate
                    lower.endsWith(".obb") -> obbOut += candidate
                }
            }
        }
    }

    private fun selectBaseApk(apkFiles: List<File>): File {
        apkFiles.firstOrNull {
            val lower = it.name.lowercase()
            lower == "base.apk" || lower == "base-master.apk"
        }?.let { return it }

        apkFiles.firstOrNull {
            val lower = it.name.lowercase()
            !lower.startsWith("config.") &&
                !lower.startsWith("split_config.") &&
                !lower.contains("split_") &&
                !lower.startsWith("base-")
        }?.let { return it }

        return apkFiles.maxByOrNull { it.length() } ?: apkFiles.first()
    }

    private fun buildApkEntrySpecs(
        apkFiles: List<File>,
        baseApk: File,
    ): List<ApkEntrySpec> {
        val usedNames = mutableSetOf<String>()
        val ordered = listOf(baseApk) + apkFiles.filter { it != baseApk }

        return ordered.mapIndexed { index, file ->
            val rawName = file.name
            var entryName = rawName
            var suffix = 1
            while (!usedNames.add(entryName.lowercase())) {
                val stem = rawName.substringBeforeLast('.')
                entryName = "${stem}_$suffix.apk"
                suffix++
            }

            val splitId = if (file == baseApk) {
                "base"
            } else {
                // Id real do split (<manifest split="config.xxhdpi">), padrão XAPK v2.
                readSplitNameFromApk(file) ?: deriveSplitId(file.nameWithoutExtension, index)
            }

            ApkEntrySpec(
                file = file,
                entryName = entryName,
                splitId = splitId,
            )
        }
    }

    private fun readSplitNameFromApk(file: File): String? = runCatching {
        java.util.zip.ZipFile(file).use { zf ->
            val entry = zf.getEntry("AndroidManifest.xml") ?: return@use null
            com.dfdx047.liquidfiles.data.apk.AxmlEditor.readSplitName(zf.getInputStream(entry).use { it.readBytes() })
        }
    }.getOrNull()

    /**
     * Nome sugerido para o `.xapk` a partir do APK base: "Rótulo_versão"
     * (ex.: "Nekogram_13.4.4"), sem caracteres inválidos. Null se ilegível.
     */
    fun suggestOutputBaseName(context: Context, sourcePaths: List<String>): String? = runCatching {
        val apkFiles = mutableListOf<File>()
        collectSourceFiles(sourcePaths, apkFiles, mutableListOf())
        if (apkFiles.isEmpty()) return@runCatching null
        val meta = PackageInspector.readApkMetadata(context, selectBaseApk(apkFiles)) ?: return@runCatching null
        val label = meta.appName.ifBlank { meta.packageName }.ifBlank { return@runCatching null }
        val raw = if (meta.versionName.isNotBlank()) "${label}_${meta.versionName}" else label
        raw.replace(Regex("""[\\/:*?"<>|\s]+"""), "_").trim('_').take(100).ifBlank { null }
    }.getOrNull()

    private fun deriveSplitId(stem: String, index: Int): String {
        val normalized = stem
            .removePrefix("split_config.")
            .removePrefix("config.")
            .trim()
        return normalized.ifBlank { "split_$index" }
    }

    private fun buildManifestJson(
        packageName: String,
        appName: String,
        versionName: String,
        versionCode: Long,
        minSdk: Int?,
        targetSdk: Int?,
        totalSize: Long,
        apkEntries: List<ApkEntrySpec>,
        obbFiles: List<File>,
    ): JSONObject {
        val splitApksArray = JSONArray()
        for ((_, entryName, splitId) in apkEntries) {
            splitApksArray.put(
                JSONObject().apply {
                    put("file", entryName)
                    put("id", splitId)
                }
            )
        }

        val expansionsArray = JSONArray()
        for (obb in obbFiles) {
            val relativePath = "Android/obb/$packageName/${obb.name}"
            expansionsArray.put(
                JSONObject().apply {
                    put("file", relativePath)
                    put("install_location", "EXTERNAL_STORAGE")
                    put("install_path", relativePath)
                }
            )
        }

        return JSONObject().apply {
            put("xapk_version", 2)
            put("package_name", packageName)
            put("name", appName)
            put("version_code", versionCode.toString())
            put("version_name", versionName)
            if (minSdk != null) put("min_sdk_version", minSdk.toString())
            if (targetSdk != null) put("target_sdk_version", targetSdk.toString())
            put("total_size", totalSize)
            put("split_apks", splitApksArray)
            if (expansionsArray.length() > 0) {
                put("expansions", expansionsArray)
            }
        }
    }
}
