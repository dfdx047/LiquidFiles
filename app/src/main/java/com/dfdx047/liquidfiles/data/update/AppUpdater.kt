// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.update

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.dfdx047.liquidfiles.BuildConfig
import com.dfdx047.liquidfiles.R
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.ui.i18n.xmlString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.coroutineContext

/** Informações consolidadas de uma nova atualização disponível no GitHub Releases. */
data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val downloadUrl: String,
    val apkSizeBytes: Long,
    val releaseUrl: String,
    val changelogs: Map<String, String>,
    val isPrerelease: Boolean = false,
) {
    /** Retorna `(texto, langUsado)` com fallback garantido para Inglês (`en`) ou primeiro bloco não-vazio. */
    fun changelogFor(langCode: String): Pair<String, String> {
        val clean = langCode.lowercase(Locale.ROOT)
        changelogs[clean]?.takeIf { it.isNotBlank() }?.let { return it to clean }
        changelogs["en"]?.takeIf { it.isNotBlank() }?.let { return it to "en" }
        changelogs.entries.firstOrNull { it.value.isNotBlank() }?.let { return it.value to it.key }
        return "" to clean
    }
}

sealed interface UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val progress: Float,
    ) : UpdateDownloadState

    data class ReadyToInstall(val apkFile: File) : UpdateDownloadState
    data class Error(val message: String) : UpdateDownloadState
}

enum class InstallLaunchResult {
    LAUNCHED,
    NEED_UNKNOWN_SOURCES_PERMISSION,
    FAILED,
}

@Serializable
private data class UpdateJsonPayload(
    val versionName: String? = null,
    val versionCode: Int? = null,
    val downloadUrl: String? = null,
    val apkSizeBytes: Long? = null,
    val changelog_pt: String? = null,
    val changelog_en: String? = null,
    val changelog_es: String? = null,
)

/**
 * Motor de Auto-Update via GitHub Releases API + comparador SemVer (com suporte
 * a pre-releases) + parser trilíngue + download e instalação via FileProvider.
 *
 * Consulta diretamente `/releases?per_page=10` (evitando HTTP 404 do endpoint
 * `/releases/latest` quando o repositório possui apenas pre-releases `-beta`).
 */
object AppUpdater {

    const val REPO_OWNER = "dfdx047"
    const val REPO_NAME = "LiquidFiles"
    const val REPO_URL = "https://github.com/$REPO_OWNER/$REPO_NAME"
    const val RELEASES_LIST_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=10"
    const val AUTO_CHECK_COOLDOWN_MS = 24L * 60 * 60 * 1000L

    private val json = Json {
        ignoreUnknownKeys = true
    }

    private val _downloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val downloadState: StateFlow<UpdateDownloadState> = _downloadState.asStateFlow()

    /** Última atualização válida detectada (reaproveitada ao tocar na notificação). */
    private val _lastAvailableUpdate = MutableStateFlow<UpdateInfo?>(null)
    val lastAvailableUpdate: StateFlow<UpdateInfo?> = _lastAvailableUpdate.asStateFlow()

    @Volatile
    private var activeDownloadJob: Job? = null

    fun resetDownloadState() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        _downloadState.value = UpdateDownloadState.Idle
    }

    fun cancelActiveDownload() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
    }

    suspend fun checkForUpdates(
        context: Context,
        respectIgnored: Boolean = false,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val rawReleasesJson = fetchReleasesListJson()
            val candidate = parseBestRelease(
                rawJson = rawReleasesJson,
                fetchUpdateJson = { url -> runCatching { httpGetText(url) }.getOrNull() },
            ) ?: return@withContext UpdateCheckResult.UpToDate

            val isNewer = isRemoteVersionNewer(
                remoteName = candidate.versionName,
                remoteCode = candidate.versionCode,
                localName = currentVersionName,
                localCode = currentVersionCode,
            )
            if (!isNewer) {
                _lastAvailableUpdate.value = null
                UpdateNotifier.cancel(context)
                return@withContext UpdateCheckResult.UpToDate
            }

            val ignored = SettingsRepository.settings.value.ignoredUpdateVersion
            if (respectIgnored &&
                !ignored.isNullOrBlank() &&
                normalizeVersionString(ignored) == normalizeVersionString(candidate.versionName)
            ) {
                return@withContext UpdateCheckResult.UpToDate
            }

            _lastAvailableUpdate.value = candidate
            UpdateCheckResult.Available(candidate)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: HttpStatusException) {
            val msg = when (e.statusCode) {
                403, 429 -> context.xmlString(R.string.update_error_rate_limit)
                else -> "${context.xmlString(R.string.update_error_generic)} (HTTP ${e.statusCode})"
            }
            UpdateCheckResult.Error(msg)
        } catch (t: Throwable) {
            val msg = t.message?.takeIf { it.isNotBlank() }
                ?: context.xmlString(R.string.update_error_generic)
            UpdateCheckResult.Error(msg)
        }
    }

    /**
     * Faz parsing puro JVM do JSON de `/releases?per_page=10` (ou objeto único),
     * filtra `draft == false`, exige asset `.apk` (ou `downloadUrl` via `update.json`)
     * e seleciona a versão mais alta via comparador SemVer com suporte a pre-release.
     */
    fun parseBestRelease(
        rawJson: String,
        fetchUpdateJson: (String) -> String? = { null },
    ): UpdateInfo? {
        val element = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return null
        val releaseObjects: List<JsonObject> = when (element) {
            is JsonArray -> element.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            is JsonObject -> listOf(element)
            else -> emptyList()
        }

        val candidates = releaseObjects.mapNotNull { obj ->
            val isDraft = obj["draft"]?.jsonPrimitive?.booleanOrNull == true ||
                obj["draft"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            if (isDraft) return@mapNotNull null

            val isPrerelease = obj["prerelease"]?.jsonPrimitive?.booleanOrNull == true ||
                obj["prerelease"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val rawTag = obj["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank { "$REPO_URL/releases" }
            val body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val assets = obj["assets"] as? JsonArray ?: JsonArray(emptyList())

            var apkUrl = ""
            var apkSize = 0L
            var updateJsonUrl = ""

            for (el in assets) {
                val assetObj = runCatching { el.jsonObject }.getOrNull() ?: continue
                val assetName = assetObj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val dlUrl = assetObj["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val size = assetObj["size"]?.jsonPrimitive?.longOrNull ?: 0L
                when {
                    assetName.equals("update.json", ignoreCase = true) -> updateJsonUrl = dlUrl
                    assetName.lowercase(Locale.ROOT).endsWith(".apk") && apkUrl.isEmpty() -> {
                        apkUrl = dlUrl
                        apkSize = size
                    }
                }
            }

            val jsonPayload = if (updateJsonUrl.isNotBlank()) {
                fetchUpdateJson(updateJsonUrl)?.let { raw ->
                    runCatching { json.decodeFromString<UpdateJsonPayload>(raw) }.getOrNull()
                }
            } else {
                null
            }

            val versionName = jsonPayload?.versionName?.takeIf { it.isNotBlank() }
                ?: rawTag.removePrefix("v").removePrefix("V")
            if (versionName.isBlank()) return@mapNotNull null

            val downloadUrl = jsonPayload?.downloadUrl?.takeIf { it.isNotBlank() } ?: apkUrl
            if (downloadUrl.isBlank()) return@mapNotNull null

            val apkSizeBytes = jsonPayload?.apkSizeBytes?.takeIf { it > 0L } ?: apkSize
            val versionCode = jsonPayload?.versionCode ?: 0
            val changelogs = buildMap {
                putAll(parseTrilingualChangelog(body))
                jsonPayload?.changelog_pt?.takeIf { it.isNotBlank() }?.let { put("pt", it.trim()) }
                jsonPayload?.changelog_en?.takeIf { it.isNotBlank() }?.let { put("en", it.trim()) }
                jsonPayload?.changelog_es?.takeIf { it.isNotBlank() }?.let { put("es", it.trim()) }
            }

            UpdateInfo(
                versionName = versionName,
                versionCode = versionCode,
                downloadUrl = downloadUrl,
                apkSizeBytes = apkSizeBytes,
                releaseUrl = htmlUrl,
                changelogs = changelogs,
                isPrerelease = isPrerelease,
            )
        }

        return candidates.maxWithOrNull { a, b -> compareVersions(a.versionName, a.versionCode, b.versionName, b.versionCode) }
    }

    suspend fun downloadUpdate(context: Context, info: UpdateInfo) = withContext(Dispatchers.IO) {
        val job = coroutineContext[Job]
        activeDownloadJob = job
        UpdateNotifier.cancel(context)
        _downloadState.value = UpdateDownloadState.Downloading(0L, info.apkSizeBytes, 0f)

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { old -> runCatching { old.delete() } }

        val safeVer = info.versionName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val partFile = File(updatesDir, "LiquidFiles-$safeVer.apk.part")
        val finalFile = File(updatesDir, "LiquidFiles-$safeVer.apk")

        var connection: HttpURLConnection? = null
        try {
            connection = openFollowingRedirects(info.downloadUrl)
            val total = connection.contentLengthLong.takeIf { it > 0L } ?: info.apkSizeBytes
            var downloaded = 0L
            var lastEmit = 0L

            BufferedInputStream(connection.inputStream, 32 * 1024).use { input ->
                BufferedOutputStream(FileOutputStream(partFile), 32 * 1024).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 90L || (total > 0L && downloaded >= total)) {
                            lastEmit = now
                            val progress = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            _downloadState.value = UpdateDownloadState.Downloading(downloaded, total, progress)
                        }
                    }
                    output.flush()
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            _downloadState.value = UpdateDownloadState.ReadyToInstall(finalFile)
        } catch (ce: CancellationException) {
            runCatching { partFile.delete() }
            if (_downloadState.value is UpdateDownloadState.Downloading) {
                _downloadState.value = UpdateDownloadState.Idle
            }
            throw ce
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            val msg = t.message?.takeIf { it.isNotBlank() }
                ?: context.xmlString(R.string.update_download_failed)
            _downloadState.value = UpdateDownloadState.Error(msg)
        } finally {
            runCatching { connection?.disconnect() }
            if (activeDownloadJob === job) activeDownloadJob = null
        }
    }

    fun installApk(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.isFile) return InstallLaunchResult.FAILED
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri(),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(permIntent) }
            return InstallLaunchResult.NEED_UNKNOWN_SOURCES_PERMISSION
        }
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        }.getOrNull() ?: return InstallLaunchResult.FAILED

        val viewIntent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

        return if (runCatching { context.startActivity(viewIntent) }.isSuccess) {
            InstallLaunchResult.LAUNCHED
        } else {
            InstallLaunchResult.FAILED
        }
    }

    // ------------------------------------------------------------------ parser

    /**
     * Extrai blocos de changelog em PT, EN e ES do corpo Markdown da Release.
     * Suporta `[pt]`/`[en]`/`[es]`, `## PT`/`### Português (Brasil)`/`### English`/`### Español`
     * e `<!-- pt -->`/`<!-- en -->`/`<!-- es -->`. Se não houver marcadores,
     * retorna o texto completo em `"en"` como fallback seguro.
     */
    fun parseTrilingualChangelog(body: String): Map<String, String> {
        val raw = body.replace("\r\n", "\n").trim()
        if (raw.isEmpty()) return emptyMap()

        val sections = linkedMapOf<String, StringBuilder>()
        var activeLang: String? = null
        var sawMarker = false

        for (line in raw.lines()) {
            val marker = detectLangMarker(line)
            if (marker != null) {
                sawMarker = true
                activeLang = marker
                sections.getOrPut(marker) { StringBuilder() }
                continue
            }
            if (isClosingHtmlComment(line)) {
                activeLang = null
                continue
            }
            val current = activeLang
            if (current != null) {
                val trimmed = line.trim()
                if (trimmed == "---" && sections.size >= 2) {
                    activeLang = null
                } else {
                    sections[current]?.appendLine(line)
                }
            }
        }

        val parsed = sections.mapValues { (_, sb) -> sb.toString().trim().trim('-').trim() }
            .filterValues { it.isNotEmpty() }

        return if (sawMarker && parsed.isNotEmpty()) {
            parsed
        } else {
            mapOf("en" to raw)
        }
    }

    private fun detectLangMarker(line: String): String? {
        val clean = line.trim()
        val lower = clean.lowercase(Locale.ROOT)
        return when {
            lower == "[pt]" || lower == "[pt-br]" -> "pt"
            lower == "[en]" || lower == "[en-us]" -> "en"
            lower == "[es]" -> "es"
            lower == "<!-- pt -->" || lower == "<!-- pt-br -->" -> "pt"
            lower == "<!-- en -->" -> "en"
            lower == "<!-- es -->" -> "es"
            HEADING_PT_RE.matches(clean) -> "pt"
            HEADING_EN_RE.matches(clean) -> "en"
            HEADING_ES_RE.matches(clean) -> "es"
            else -> null
        }
    }

    private fun isClosingHtmlComment(line: String): Boolean {
        val lower = line.trim().lowercase(Locale.ROOT)
        return lower == "<!-- /pt -->" || lower == "<!-- /pt-br -->" ||
            lower == "<!-- /en -->" || lower == "<!-- /es -->"
    }

    // ------------------------------------------------------------------ versão SemVer

    private fun normalizeVersionString(version: String): String =
        version.trim().removePrefix("v").removePrefix("V").lowercase(Locale.ROOT)

    fun isRemoteVersionNewer(
        remoteName: String,
        remoteCode: Int,
        localName: String,
        localCode: Int,
    ): Boolean = compareVersions(remoteName, remoteCode, localName, localCode) > 0

    /** Comparador SemVer com suporte a pre-release (`alpha < beta < rc < estável`). */
    fun compareVersions(
        nameA: String,
        codeA: Int = 0,
        nameB: String,
        codeB: Int = 0,
    ): Int {
        if (codeA > 0 && codeB > 0 && codeA != codeB) {
            return codeA.compareTo(codeB)
        }
        val a = parseSemVer(nameA)
        val b = parseSemVer(nameB)
        val maxLen = maxOf(a.numbers.size, b.numbers.size)
        for (i in 0 until maxLen) {
            val na = a.numbers.getOrElse(i) { 0 }
            val nb = b.numbers.getOrElse(i) { 0 }
            if (na != nb) return na.compareTo(nb)
        }
        if (a.preRank != b.preRank) return a.preRank.compareTo(b.preRank)
        return a.preNumber.compareTo(b.preNumber)
    }

    private data class ParsedSemVer(
        val numbers: List<Int>,
        val preRank: Int,
        val preNumber: Int,
    )

    private fun parseSemVer(raw: String): ParsedSemVer {
        val clean = normalizeVersionString(raw)
        val dashParts = clean.split('-', limit = 2)
        val coreNums = dashParts[0].split('.').mapNotNull { it.toIntOrNull() }
        val suffix = dashParts.getOrNull(1).orEmpty()
        val preRank = when {
            suffix.isBlank() -> 4
            suffix.contains("alpha") -> 1
            suffix.contains("beta") -> 2
            suffix.contains("rc") -> 3
            else -> 2
        }
        val preNum = Regex("\\d+").find(suffix)?.value?.toIntOrNull() ?: 0
        return ParsedSemVer(coreNums, preRank, preNum)
    }

    // ------------------------------------------------------------------ HTTP

    private class HttpStatusException(val statusCode: Int) : IllegalStateException("GitHub API HTTP $statusCode")

    /**
     * Consulta diretamente `/releases?per_page=10` (suporta pre-releases e releases
     * estáveis sem nunca gerar HTTP 404 do endpoint `/releases/latest`).
     */
    private fun fetchReleasesListJson(): String {
        val conn = openFollowingRedirects(RELEASES_LIST_API)
        try {
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGetText(url: String): String {
        val conn = openFollowingRedirects(url)
        try {
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnection(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.instanceFollowRedirects = false
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        conn.setRequestProperty("User-Agent", "LiquidFiles/${BuildConfig.VERSION_NAME}")
        return conn
    }

    private fun openFollowingRedirects(startUrl: String): HttpURLConnection {
        var current = startUrl
        repeat(6) {
            val conn = openConnection(current)
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) error("Redirect without Location header")
                current = URL(URL(current), loc).toString()
            } else {
                if (code !in 200..299) {
                    conn.disconnect()
                    throw HttpStatusException(code)
                }
                return conn
            }
        }
        error("Too many HTTP redirects")
    }

    private val HEADING_PT_RE = Regex("^#{1,6}\\s*(pt|pt-br|portugu[eê]s.*)\\s*$", RegexOption.IGNORE_CASE)
    private val HEADING_EN_RE = Regex("^#{1,6}\\s*(en|en-us|english.*)\\s*$", RegexOption.IGNORE_CASE)
    private val HEADING_ES_RE = Regex("^#{1,6}\\s*(es|espa[nñ]ol.*)\\s*$", RegexOption.IGNORE_CASE)
}
