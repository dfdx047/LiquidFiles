// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.packages

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.DisplayMetrics
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.FileHeader
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.abs

/**
 * Inspetor de pacotes Android (`.apk`, `.xapk`, `.apks`, `.apkm`).
 *
 * Lê metadados via `PackageManager.getPackageArchiveInfo`, `manifest.json` (XAPK),
 * `info.json` (APKM) e classifica splits de `BASE`, `ABI`, `DPI`, `LANG` e `OTHER`,
 * verificando compatibilidade com o dispositivo atual.
 */
object PackageInspector {

    internal data class ApkMetadata(
        val appName: String,
        val packageName: String,
        val versionName: String,
        val versionCode: Long,
        val minSdk: Int?,
        val targetSdk: Int?,
        val iconBitmap: Bitmap?,
    )

    private data class ContainerManifest(
        val packageName: String? = null,
        val appName: String? = null,
        val versionName: String? = null,
        val versionCode: Long? = null,
        val minSdk: Int? = null,
        val targetSdk: Int? = null,
        val splitIdsByEntry: Map<String, String> = emptyMap(),
        val splitIdsByName: Map<String, String> = emptyMap(),
        val expansionsByEntry: Map<String, String> = emptyMap(),
        val expansionsByName: Map<String, String> = emptyMap(),
    )

    private data class ClassificationDraft(
        val header: FileHeader,
        val entryPath: String,
        val fileName: String,
        val category: String,
        val value: String,
        val exactMatch: Boolean,
        val numericDpi: Int? = null,
    )

    private val KNOWN_ABIS = listOf(
        "arm64-v8a",
        "armeabi-v7a",
        "x86_64",
        "x86",
        "armeabi",
        "mips64",
        "mips",
    )

    private val DPI_BUCKETS: LinkedHashMap<String, Int> = linkedMapOf(
        "ldpi" to DisplayMetrics.DENSITY_LOW,
        "mdpi" to DisplayMetrics.DENSITY_MEDIUM,
        "tvdpi" to DisplayMetrics.DENSITY_TV,
        "hdpi" to DisplayMetrics.DENSITY_HIGH,
        "xhdpi" to DisplayMetrics.DENSITY_XHIGH,
        "xxhdpi" to DisplayMetrics.DENSITY_XXHIGH,
        "xxxhdpi" to DisplayMetrics.DENSITY_XXXHIGH,
    )

    private val LEGACY_ISO_MAP = mapOf(
        "in" to "id",
        "iw" to "he",
        "ji" to "yi",
    )

    private val EXTRA_VALID_LANGS = setOf("in", "iw", "ji", "fil", "he", "id", "yi", "nb")

    /**
     * Inspeciona um arquivo `.apk`, `.xapk`, `.apks` ou `.apkm` em [Dispatchers.IO].
     */
    suspend fun inspect(context: Context, archivePath: String): InspectedPackage =
        withContext(Dispatchers.IO) {
            val file = File(archivePath).absoluteFile
            if (!file.isFile) {
                throw IOException(
                    tr(
                        "Arquivo de pacote não encontrado: $archivePath",
                        "Package file not found: $archivePath",
                        "Archivo de paquete no encontrado: $archivePath",
                    ),
                )
            }
            val kind = PackageKind.fromPath(file.name)
                ?: throw IllegalArgumentException(
                    tr(
                        "Formato de pacote não suportado: ${file.name}",
                        "Unsupported package format: ${file.name}",
                        "Formato de paquete no compatible: ${file.name}",
                    ),
                )

            if (kind == PackageKind.APK) {
                inspectSingleApk(context, file)
            } else {
                inspectContainer(context, file, kind)
            }
        }

    // ------------------------------------------------------------------
    // APK único
    // ------------------------------------------------------------------

    private fun inspectSingleApk(context: Context, apkFile: File): InspectedPackage {
        val meta = readApkMetadata(context, apkFile)
            ?: throw IOException(
                tr(
                    "Não foi possível ler os metadados do APK: ${apkFile.name}",
                    "Could not read APK metadata: ${apkFile.name}",
                    "No se pudieron leer los metadatos del APK: ${apkFile.name}",
                ),
            )

        val foundAbis = readNativeAbisFromApk(apkFile)
        val supportedAbis = Build.SUPPORTED_ABIS.toSet()
        val unsupportedAbis = foundAbis.filterNot { it in supportedAbis }
        val hasAbiConflict = foundAbis.isNotEmpty() && foundAbis.none { it in supportedAbis }

        return InspectedPackage(
            sourcePath = apkFile.absolutePath,
            kind = PackageKind.APK,
            appName = meta.appName,
            packageName = meta.packageName,
            versionName = meta.versionName,
            versionCode = meta.versionCode,
            minSdk = meta.minSdk,
            targetSdk = meta.targetSdk,
            iconBitmap = meta.iconBitmap,
            splits = listOf(
                SplitInfo(
                    fileName = apkFile.name,
                    sizeBytes = apkFile.length().coerceAtLeast(0L),
                    category = SplitCategory.BASE,
                    value = "base",
                    isCompatible = true,
                    entryPath = apkFile.name,
                )
            ),
            obbs = emptyList(),
            unsupportedAbis = unsupportedAbis,
            hasAbiConflict = hasAbiConflict,
        )
    }

    private fun readNativeAbisFromApk(apkFile: File): List<String> = runCatching {
        ZipFile(apkFile).use { zip ->
            zip.fileHeaders
                .asSequence()
                .filter { !it.isDirectory }
                .map { normalizePath(it.fileName) }
                .mapNotNull { entry ->
                    if (!entry.startsWith("lib/")) return@mapNotNull null
                    val parts = entry.split('/')
                    parts.getOrNull(1)?.takeIf { it.isNotBlank() }
                }
                .distinct()
                .toList()
        }
    }.getOrDefault(emptyList())

    // ------------------------------------------------------------------
    // Contêineres XAPK / APKS / APKM
    // ------------------------------------------------------------------

    private fun inspectContainer(
        context: Context,
        archiveFile: File,
        kind: PackageKind,
    ): InspectedPackage {
        ZipFile(archiveFile).use { zip ->
            val headers = zip.fileHeaders.filter { !it.isDirectory }
            val normalizedPairs = headers.map { it to normalizePath(it.fileName) }

            val xapkManifest = findManifestHeader(normalizedPairs, "manifest.json")
                ?.let { parseXapkManifest(readHeaderUtf8(zip, it)) }
            val apkmInfo = findManifestHeader(normalizedPairs, "info.json")
                ?.let { parseApkmInfo(readHeaderUtf8(zip, it)) }

            val manifest = mergeManifests(xapkManifest, apkmInfo)

            val apkHeaders = normalizedPairs.filter { (_, path) ->
                path.lowercase().endsWith(".apk")
            }
            if (apkHeaders.isEmpty()) {
                throw IOException("Nenhum APK encontrado dentro do pacote: ${archiveFile.name}")
            }

            val obbHeaders = normalizedPairs.filter { (_, path) ->
                path.lowercase().endsWith(".obb")
            }

            var iconBitmap = findIconHeader(normalizedPairs)?.let { iconHeader ->
                runCatching {
                    zip.getInputStream(iconHeader).use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
            }

            var packageName = manifest.packageName.orEmpty()
            var appName = manifest.appName.orEmpty()
            var versionName = manifest.versionName.orEmpty()
            var versionCode = manifest.versionCode ?: 0L
            var minSdk = manifest.minSdk
            var targetSdk = manifest.targetSdk

            val baseApkHeader = findBaseApkHeader(
                apkHeaders = apkHeaders,
                manifest = manifest,
                packageNameHint = packageName,
            )

            val needsBaseExtraction = baseApkHeader != null && (
                packageName.isBlank() ||
                    appName.isBlank() ||
                    versionCode <= 0L ||
                    minSdk == null ||
                    targetSdk == null ||
                    iconBitmap == null
                )

            if (needsBaseExtraction && baseApkHeader != null) {
                val baseMeta = extractAndReadApkMetadata(context, zip, baseApkHeader)
                if (baseMeta != null) {
                    if (packageName.isBlank()) packageName = baseMeta.packageName
                    if (appName.isBlank()) appName = baseMeta.appName
                    if (versionName.isBlank()) versionName = baseMeta.versionName
                    if (versionCode <= 0L) versionCode = baseMeta.versionCode
                    if (minSdk == null) minSdk = baseMeta.minSdk
                    if (targetSdk == null) targetSdk = baseMeta.targetSdk
                    if (iconBitmap == null) iconBitmap = baseMeta.iconBitmap
                }
            }

            if (appName.isBlank()) {
                appName = packageName.ifBlank { archiveFile.nameWithoutExtension }
            }

            val splits = classifySplits(
                context = context,
                apkHeaders = apkHeaders,
                baseApkHeader = baseApkHeader,
                manifest = manifest,
            )

            val abiSplits = splits.filter { it.category == SplitCategory.ABI }
            val unsupportedAbis = abiSplits
                .filterNot { it.isCompatible }
                .map { it.value }
                .distinct()
            val hasAbiConflict = abiSplits.isNotEmpty() && abiSplits.none { it.isCompatible }

            val obbs = obbHeaders.map { (header, entryPath) ->
                val fileName = entryPath.substringAfterLast('/')
                val explicitPath = manifest.expansionsByEntry[entryPath.lowercase()]
                    ?: manifest.expansionsByName[fileName.lowercase()]
                val targetRelativePath = when {
                    !explicitPath.isNullOrBlank() -> explicitPath.trimStart('/')
                    entryPath.lowercase().startsWith("android/obb/") -> entryPath
                    packageName.isNotBlank() -> "Android/obb/$packageName/$fileName"
                    else -> "Android/obb/$fileName"
                }
                ObbInfo(
                    entryPath = entryPath,
                    targetRelativePath = targetRelativePath,
                    sizeBytes = header.uncompressedSize.coerceAtLeast(0L),
                )
            }

            return InspectedPackage(
                sourcePath = archiveFile.absolutePath,
                kind = kind,
                appName = appName,
                packageName = packageName,
                versionName = versionName,
                versionCode = versionCode,
                minSdk = minSdk,
                targetSdk = targetSdk,
                iconBitmap = iconBitmap,
                splits = splits,
                obbs = obbs,
                unsupportedAbis = unsupportedAbis,
                hasAbiConflict = hasAbiConflict,
            )
        }
    }

    private fun extractAndReadApkMetadata(
        context: Context,
        zip: ZipFile,
        header: FileHeader,
    ): ApkMetadata? {
        val tempDir = File(context.cacheDir, "pkg_inspect_${System.nanoTime()}")
        if (!tempDir.mkdirs() && !tempDir.isDirectory) return null
        return try {
            val tempApk = File(tempDir, "base.apk")
            zip.getInputStream(header).use { input ->
                tempApk.outputStream().use { output ->
                    input.copyTo(output, 64 * 1024)
                }
            }
            readApkMetadata(context, tempApk)
        } catch (_: Exception) {
            null
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // ------------------------------------------------------------------
    // Leitura de metadados via PackageManager
    // ------------------------------------------------------------------

    internal fun readApkMetadata(context: Context, apkFile: File): ApkMetadata? {
        val pm = context.packageManager
        val info: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
        } ?: return null

        val appInfo = info.applicationInfo
        // Obrigatório em APKs não instalados para loadLabel/loadIcon resolverem recursos do arquivo.
        if (appInfo != null) {
            appInfo.sourceDir = apkFile.absolutePath
            appInfo.publicSourceDir = apkFile.absolutePath
        }

        val appName = appInfo
            ?.let { runCatching { it.loadLabel(pm).toString() }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: info.packageName
            ?: apkFile.nameWithoutExtension

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }

        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            appInfo?.minSdkVersion?.takeIf { it > 0 }
        } else {
            null
        }
        val targetSdk = appInfo?.targetSdkVersion?.takeIf { it > 0 }

        val iconBitmap = appInfo
            ?.let { runCatching { it.loadIcon(pm) }.getOrNull() }
            ?.let { drawableToBitmap(it) }

        return ApkMetadata(
            appName = appName,
            packageName = info.packageName.orEmpty(),
            versionName = info.versionName.orEmpty(),
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            iconBitmap = iconBitmap,
        )
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 96
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 96
        return runCatching {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap
        }.getOrNull()
    }

    // ------------------------------------------------------------------
    // Parsing de manifest.json / info.json
    // ------------------------------------------------------------------

    private fun findManifestHeader(
        pairs: List<Pair<FileHeader, String>>,
        targetFileName: String,
    ): FileHeader? {
        val targetLower = targetFileName.lowercase()
        return pairs.firstOrNull { (_, path) -> path.lowercase() == targetLower }?.first
            ?: pairs.firstOrNull { (_, path) ->
                path.substringAfterLast('/').lowercase() == targetLower
            }?.first
    }

    private fun findIconHeader(pairs: List<Pair<FileHeader, String>>): FileHeader? {
        val preferredNames = listOf("icon.png", "icon.webp", "icon.jpg", "icon.jpeg")
        for (name in preferredNames) {
            val exact = pairs.firstOrNull { (_, path) -> path.lowercase() == name }?.first
            if (exact != null) return exact
        }
        return pairs.firstOrNull { (_, path) ->
            path.substringAfterLast('/').lowercase() in preferredNames
        }?.first
    }

    private fun readHeaderUtf8(zip: ZipFile, header: FileHeader): String =
        zip.getInputStream(header).use { it.bufferedReader(Charsets.UTF_8).readText() }

    private fun parseXapkManifest(jsonText: String): ContainerManifest? = runCatching {
        val root = JSONObject(jsonText)
        val splitIdsByEntry = mutableMapOf<String, String>()
        val splitIdsByName = mutableMapOf<String, String>()
        val splitsArray = root.optJSONArray("split_apks")
        if (splitsArray != null) {
            for (i in 0 until splitsArray.length()) {
                val obj = splitsArray.optJSONObject(i) ?: continue
                val file = normalizePath(obj.optString("file", ""))
                val id = obj.optString("id", "")
                if (file.isNotBlank() && id.isNotBlank()) {
                    splitIdsByEntry[file.lowercase()] = id
                    splitIdsByName[file.substringAfterLast('/').lowercase()] = id
                }
            }
        }

        val expansionsByEntry = mutableMapOf<String, String>()
        val expansionsByName = mutableMapOf<String, String>()
        val expansionsArray = root.optJSONArray("expansions")
        if (expansionsArray != null) {
            for (i in 0 until expansionsArray.length()) {
                val obj = expansionsArray.optJSONObject(i) ?: continue
                val file = normalizePath(obj.optString("file", ""))
                val installPath = normalizePath(obj.optString("install_path", ""))
                if (file.isNotBlank() && installPath.isNotBlank()) {
                    expansionsByEntry[file.lowercase()] = installPath
                    expansionsByName[file.substringAfterLast('/').lowercase()] = installPath
                }
            }
        }

        ContainerManifest(
            packageName = root.optString("package_name", "").takeIf { it.isNotBlank() },
            appName = root.optString("name", "").takeIf { it.isNotBlank() },
            versionName = root.optString("version_name", "").takeIf { it.isNotBlank() },
            versionCode = parseLongFlexible(root.opt("version_code")),
            minSdk = parseIntFlexible(root.opt("min_sdk_version")),
            targetSdk = parseIntFlexible(root.opt("target_sdk_version")),
            splitIdsByEntry = splitIdsByEntry,
            splitIdsByName = splitIdsByName,
            expansionsByEntry = expansionsByEntry,
            expansionsByName = expansionsByName,
        )
    }.getOrNull()

    private fun parseApkmInfo(jsonText: String): ContainerManifest? = runCatching {
        val root = JSONObject(jsonText)
        ContainerManifest(
            packageName = root.optString("pname", "").takeIf { it.isNotBlank() },
            appName = root.optString("app_name", "").takeIf { it.isNotBlank() },
            versionName = root.optString("release_version", "").takeIf { it.isNotBlank() },
            versionCode = parseLongFlexible(root.opt("release_version_code")),
            minSdk = parseIntFlexible(root.opt("min_api")),
            targetSdk = parseIntFlexible(root.opt("target_api")),
        )
    }.getOrNull()

    private fun mergeManifests(primary: ContainerManifest?, secondary: ContainerManifest?): ContainerManifest {
        if (primary == null) return secondary ?: ContainerManifest()
        if (secondary == null) return primary
        return ContainerManifest(
            packageName = primary.packageName ?: secondary.packageName,
            appName = primary.appName ?: secondary.appName,
            versionName = primary.versionName ?: secondary.versionName,
            versionCode = primary.versionCode ?: secondary.versionCode,
            minSdk = primary.minSdk ?: secondary.minSdk,
            targetSdk = primary.targetSdk ?: secondary.targetSdk,
            splitIdsByEntry = primary.splitIdsByEntry.ifEmpty { secondary.splitIdsByEntry },
            splitIdsByName = primary.splitIdsByName.ifEmpty { secondary.splitIdsByName },
            expansionsByEntry = primary.expansionsByEntry.ifEmpty { secondary.expansionsByEntry },
            expansionsByName = primary.expansionsByName.ifEmpty { secondary.expansionsByName },
        )
    }

    private fun parseLongFlexible(raw: Any?): Long? = when (raw) {
        is Number -> raw.toLong()
        is String -> raw.trim().toLongOrNull()
        else -> null
    }

    private fun parseIntFlexible(raw: Any?): Int? = when (raw) {
        is Number -> raw.toInt()
        is String -> raw.trim().toIntOrNull()
        else -> null
    }

    // ------------------------------------------------------------------
    // Descoberta do base.apk e classificação de splits
    // ------------------------------------------------------------------

    private fun findBaseApkHeader(
        apkHeaders: List<Pair<FileHeader, String>>,
        manifest: ContainerManifest,
        packageNameHint: String,
    ): FileHeader? {
        // 1. Entrada explicitamente marcada como "base" no manifest.json
        apkHeaders.firstOrNull { (_, path) ->
            val name = path.substringAfterLast('/').lowercase()
            val id = manifest.splitIdsByEntry[path.lowercase()] ?: manifest.splitIdsByName[name]
            id.equals("base", ignoreCase = true)
        }?.let { return it.first }

        // 2. Convenção de nome base.apk / base-master.apk / <packageName>.apk
        val pkgApkName = packageNameHint.takeIf { it.isNotBlank() }?.let { "${it.lowercase()}.apk" }
        apkHeaders.firstOrNull { (_, path) ->
            val name = path.substringAfterLast('/').lowercase()
            name == "base.apk" ||
                name == "base-master.apk" ||
                name == "base-master_2.apk" ||
                (pkgApkName != null && name == pkgApkName)
        }?.let { return it.first }

        // 3. APK que não aparenta ser um split de configuração
        apkHeaders.firstOrNull { (_, path) ->
            val name = path.substringAfterLast('/').lowercase()
            !name.startsWith("config.") &&
                !name.startsWith("split_config.") &&
                !name.contains("split_") &&
                !name.startsWith("base-")
        }?.let { return it.first }

        // 4. Fallback: maior APK do pacote
        return apkHeaders.maxByOrNull { (header, _) -> header.uncompressedSize }?.first
    }

    private fun classifySplits(
        context: Context,
        apkHeaders: List<Pair<FileHeader, String>>,
        baseApkHeader: FileHeader?,
        manifest: ContainerManifest,
    ): List<SplitInfo> {
        val supportedAbis = Build.SUPPORTED_ABIS.toSet()
        val deviceDpi = context.resources.displayMetrics.densityDpi
        val deviceBucketDpi = closestBucketDpi(deviceDpi)
        val deviceLangs = extractDeviceLanguageCodes(context)

        val drafts = apkHeaders.map { (header, entryPath) ->
            val fileName = entryPath.substringAfterLast('/')
            val manifestId = manifest.splitIdsByEntry[entryPath.lowercase()]
                ?: manifest.splitIdsByName[fileName.lowercase()]

            if (header == baseApkHeader || manifestId.equals("base", ignoreCase = true)) {
                return@map ClassificationDraft(
                    header = header,
                    entryPath = entryPath,
                    fileName = fileName,
                    category = SplitCategory.BASE,
                    value = "base",
                    exactMatch = true,
                )
            }

            val stem = fileName.removeSuffix(".apk").removeSuffix(".APK")
            val candidateStrings = listOfNotNull(manifestId, stem)

            // 1. ABI
            val abi = candidateStrings.firstNotNullOfOrNull { detectAbi(it) }
            if (abi != null) {
                return@map ClassificationDraft(
                    header = header,
                    entryPath = entryPath,
                    fileName = fileName,
                    category = SplitCategory.ABI,
                    value = abi,
                    exactMatch = abi in supportedAbis,
                )
            }

            // 2. DPI
            val dpiMatch = candidateStrings.firstNotNullOfOrNull { detectDpi(it) }
            if (dpiMatch != null) {
                val (dpiLabel, numericDpi) = dpiMatch
                val exact = dpiLabel == "nodpi" ||
                    dpiLabel == "anydpi" ||
                    (numericDpi != null && numericDpi == deviceBucketDpi)
                return@map ClassificationDraft(
                    header = header,
                    entryPath = entryPath,
                    fileName = fileName,
                    category = SplitCategory.DPI,
                    value = dpiLabel,
                    exactMatch = exact,
                    numericDpi = numericDpi,
                )
            }

            // 3. LANG
            val lang = candidateStrings.firstNotNullOfOrNull { detectLanguage(it) }
            if (lang != null) {
                val baseLang = normalizeIsoLang(lang.substringBefore('-').substringBefore('_'))
                return@map ClassificationDraft(
                    header = header,
                    entryPath = entryPath,
                    fileName = fileName,
                    category = SplitCategory.LANG,
                    value = lang,
                    exactMatch = baseLang in deviceLangs,
                )
            }

            // 4. OTHER (feature modules / asset packs)
            val fallbackValue = manifestId?.takeIf { it.isNotBlank() } ?: stem
            ClassificationDraft(
                header = header,
                entryPath = entryPath,
                fileName = fileName,
                category = SplitCategory.OTHER,
                value = fallbackValue,
                exactMatch = true,
            )
        }

        // Fallback para DPI: se nenhum split DPI deu match exato, elege a densidade mais próxima.
        val dpiDrafts = drafts.filter { it.category == SplitCategory.DPI }
        val hasExactDpi = dpiDrafts.any { it.exactMatch }
        val fallbackDpiValue: String? = if (!hasExactDpi && dpiDrafts.isNotEmpty()) {
            dpiDrafts
                .filter { it.numericDpi != null }
                .minByOrNull { abs((it.numericDpi ?: 0) - deviceDpi) }
                ?.value
        } else {
            null
        }

        // Fallback para LANG: se nenhum split de idioma bateu com o dispositivo, aceita "en".
        val langDrafts = drafts.filter { it.category == SplitCategory.LANG }
        val hasExactLang = langDrafts.any { it.exactMatch }

        return drafts.map { draft ->
            val compatible = when {
                draft.exactMatch -> true
                draft.category == SplitCategory.DPI && fallbackDpiValue != null ->
                    draft.value == fallbackDpiValue
                draft.category == SplitCategory.LANG && !hasExactLang ->
                    normalizeIsoLang(draft.value.substringBefore('-').substringBefore('_')) == "en"
                else -> false
            }
            SplitInfo(
                fileName = draft.fileName,
                sizeBytes = draft.header.uncompressedSize.coerceAtLeast(0L),
                category = draft.category,
                value = draft.value,
                isCompatible = compatible,
                entryPath = draft.entryPath,
            )
        }
    }

    private fun detectAbi(raw: String): String? {
        val lower = raw.lowercase()
        return when {
            Regex("(^|[^a-z0-9])arm64[-_.]?v8a([^a-z0-9]|$)").containsMatchIn(lower) -> "arm64-v8a"
            Regex("(^|[^a-z0-9])armeabi[-_.]?v7a([^a-z0-9]|$)").containsMatchIn(lower) -> "armeabi-v7a"
            Regex("(^|[^a-z0-9])x86[-_.]?64([^a-z0-9]|$)").containsMatchIn(lower) -> "x86_64"
            Regex("(^|[^a-z0-9])x86([^a-z0-9]|$)").containsMatchIn(lower) -> "x86"
            Regex("(^|[^a-z0-9])armeabi([^a-z0-9]|$)").containsMatchIn(lower) -> "armeabi"
            Regex("(^|[^a-z0-9])mips64([^a-z0-9]|$)").containsMatchIn(lower) -> "mips64"
            Regex("(^|[^a-z0-9])mips([^a-z0-9]|$)").containsMatchIn(lower) -> "mips"
            else -> KNOWN_ABIS.firstOrNull { lower == it }
        }
    }

    private fun detectDpi(raw: String): Pair<String, Int?>? {
        val lower = raw.lowercase()
        for ((bucket, density) in DPI_BUCKETS) {
            if (Regex("(^|[^a-z0-9])$bucket([^a-z0-9]|$)").containsMatchIn(lower)) {
                return bucket to density
            }
        }
        if (Regex("(^|[^a-z0-9])nodpi([^a-z0-9]|$)").containsMatchIn(lower)) {
            return "nodpi" to null
        }
        if (Regex("(^|[^a-z0-9])anydpi([^a-z0-9]|$)").containsMatchIn(lower)) {
            return "anydpi" to null
        }
        val numericMatch = Regex("(^|[^a-z0-9])(\\d{3})dpi([^a-z0-9]|$)").find(lower)
        if (numericMatch != null) {
            val num = numericMatch.groupValues[2].toIntOrNull()
            return "${numericMatch.groupValues[2]}dpi" to num
        }
        return null
    }

    private fun detectLanguage(raw: String): String? {
        val lower = raw.trim().lowercase()
        val langPart = when {
            lower.startsWith("split_config.") -> lower.removePrefix("split_config.")
            lower.startsWith("config.") -> lower.removePrefix("config.")
            lower.startsWith("base-") -> lower.removePrefix("base-")
            ".config." in lower -> lower.substringAfterLast(".config.")
            else -> return null
        }.trim()
        if (langPart.isBlank()) return null

        val isoLanguages = Locale.getISOLanguages().toSet()

        // Padrões como pt_br, pt-rBR, zh_cn, zh-rTW
        val regionalMatch = Regex("^([a-z]{2})[-_]r?([a-z]{2})$").matchEntire(langPart)
        if (regionalMatch != null) {
            val lang = regionalMatch.groupValues[1]
            val region = regionalMatch.groupValues[2].uppercase(Locale.ROOT)
            if (lang in isoLanguages || lang in EXTRA_VALID_LANGS) {
                return "$lang-$region"
            }
        }

        // Token explícito após prefixo config (ex: config.pt.apk -> pt, feature.config.pt -> pt)
        if ((langPart.length == 2 || langPart.length == 3) &&
            (langPart in isoLanguages || langPart in EXTRA_VALID_LANGS)
        ) {
            return langPart
        }

        return null
    }

    private fun closestBucketDpi(densityDpi: Int): Int {
        return DPI_BUCKETS.values.minByOrNull { abs(it - densityDpi) } ?: DisplayMetrics.DENSITY_XHIGH
    }

    private fun extractDeviceLanguageCodes(context: Context): Set<String> {
        val result = mutableSetOf<String>()
        val config = context.resources.configuration
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val locales = config.locales
            for (i in 0 until locales.size()) {
                val lang = locales[i]?.language?.lowercase()
                if (!lang.isNullOrBlank()) {
                    result += normalizeIsoLang(lang)
                }
            }
        } else {
            @Suppress("DEPRECATION")
            val lang = config.locale?.language?.lowercase()
            if (!lang.isNullOrBlank()) {
                result += normalizeIsoLang(lang)
            }
        }
        return result
    }

    private fun normalizeIsoLang(lang: String): String {
        val lower = lang.lowercase(Locale.ROOT)
        return LEGACY_ISO_MAP[lower] ?: lower
    }

    private fun normalizePath(raw: String): String = raw.replace('\\', '/')
}
