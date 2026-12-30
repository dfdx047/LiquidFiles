// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import android.util.Xml
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Cliente WebDAV universal sobre OkHttp compatível com Nextcloud, ownCloud,
 * Koofr, pCloud, InfiniCLOUD e NAS (Synology/TrueNAS).
 */
class WebDavClient(
    override val account: CloudAccount,
) : CloudProviderClient {

    private val xmlMedia = "application/xml; charset=utf-8".toMediaType()
    private val octetsMedia = "application/octet-stream".toMediaType()
    private val propfindBody = """
        <?xml version="1.0" encoding="utf-8"?>
        <d:propfind xmlns:d="DAV:">
          <d:prop>
            <d:resourcetype/>
            <d:getcontentlength/>
            <d:getlastmodified/>
            <d:displayname/>
          </d:prop>
        </d:propfind>
    """.trimIndent()

    private val quotaPropfindBody = """
        <?xml version="1.0" encoding="utf-8"?>
        <d:propfind xmlns:d="DAV:">
          <d:prop>
            <d:quota-used-bytes/>
            <d:quota-available-bytes/>
          </d:prop>
        </d:propfind>
    """.trimIndent()

    private val baseUrlNormalized: String = account.endpointUrl.trim().trimEnd('/')

    private val authHeader: String? =
        if (account.username.isNotBlank() || account.password.isNotBlank()) {
            Credentials.basic(account.username, account.password)
        } else {
            null
        }

    private fun Request.Builder.withAuth(): Request.Builder = apply {
        authHeader?.let { header("Authorization", it) }
    }

    override suspend fun testConnection(): CloudConnectionResult = withContext(Dispatchers.IO) {
        try {
            if (baseUrlNormalized.isBlank()) {
                return@withContext CloudConnectionResult(false, tr("URL WebDAV inválida", "Invalid WebDAV URL", "URL WebDAV inválida"))
            }
            val req = Request.Builder()
                .url("$baseUrlNormalized/")
                .withAuth()
                .header("Depth", "0")
                .method("PROPFIND", propfindBody.toRequestBody(xmlMedia))
                .build()
            CloudHttp.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 207) {
                    return@withContext CloudConnectionResult(false, "HTTP ${resp.code}")
                }
            }
            val quota = getQuota()
            val label = account.displayName.ifBlank { account.username.ifBlank { URI(baseUrlNormalized).host ?: "WebDAV" } }
            CloudConnectionResult(true, tr("Conectado", "Connected", "Conectado"), label, quota)
        } catch (t: Throwable) {
            CloudConnectionResult(false, t.message ?: "WebDAV error")
        }
    }

    override suspend fun getQuota(): CloudQuota? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$baseUrlNormalized/")
                .withAuth()
                .header("Depth", "0")
                .method("PROPFIND", quotaPropfindBody.toRequestBody(xmlMedia))
                .build()
            CloudHttp.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 207) return@use null
                parseQuotaXml(resp.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        val reqUrl = buildUrl(norm, trailingSlash = true)
        val req = Request.Builder()
            .url(reqUrl)
            .withAuth()
            .header("Depth", "1")
            .method("PROPFIND", propfindBody.toRequestBody(xmlMedia))
            .build()
        CloudHttp.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 207) {
                throw IOException("WebDAV PROPFIND HTTP ${resp.code}")
            }
            val xml = resp.body?.string().orEmpty()
            val reqUriPath = runCatching { URI(reqUrl).path.trimEnd('/') }.getOrDefault("")
            parseMultiStatus(xml, norm, reqUriPath)
        }
    }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext BackendEntry(name = "/", path = "/", isDirectory = true)
        val reqUrl = buildUrl(norm, trailingSlash = false)
        val req = Request.Builder()
            .url(reqUrl)
            .withAuth()
            .header("Depth", "0")
            .method("PROPFIND", propfindBody.toRequestBody(xmlMedia))
            .build()
        CloudHttp.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 207) return@use null
            val xml = resp.body?.string().orEmpty()
            parseMultiStatus(xml, CloudPaths.parentOf(norm), skipSelfPath = null)
                .firstOrNull()
                ?.copy(path = norm, name = CloudPaths.nameOf(norm))
        }
    }

    override suspend fun mkdir(path: String): Boolean = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext true
        val segments = norm.trim('/').split('/').filter { it.isNotBlank() }
        var cur = "/"
        for (seg in segments) {
            cur = CloudPaths.join(cur, seg)
            val url = buildUrl(cur, trailingSlash = true)
            val req = Request.Builder()
                .url(url)
                .withAuth()
                .method("MKCOL", ByteArray(0).toRequestBody(null))
                .build()
            val ok = CloudHttp.client.newCall(req).execute().use { resp ->
                resp.isSuccessful || resp.code == 405 // 405 = coleção já existe
            }
            if (!ok) return@withContext false
        }
        true
    }

    override suspend fun rename(path: String, newPath: String): Boolean = move(path, newPath)

    override suspend fun move(srcPath: String, dstPath: String): Boolean = withContext(Dispatchers.IO) {
        val normSrc = CloudPaths.normalize(srcPath)
        val normDst = CloudPaths.normalize(dstPath)
        if (normSrc == "/" || normDst == "/") return@withContext false
        val srcUrl = buildUrl(normSrc, trailingSlash = false)
        val dstUrl = buildUrl(normDst, trailingSlash = false)
        val req = Request.Builder()
            .url(srcUrl)
            .withAuth()
            .header("Destination", dstUrl)
            .header("Overwrite", "T")
            .method("MOVE", ByteArray(0).toRequestBody(null))
            .build()
        CloudHttp.client.newCall(req).execute().use { it.isSuccessful }
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext false
        val req = Request.Builder()
            .url(buildUrl(norm, trailingSlash = false))
            .withAuth()
            .delete()
            .build()
        CloudHttp.client.newCall(req).execute().use { it.isSuccessful || it.code == 404 }
    }

    override suspend fun openInputStream(path: String): InputStream? = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext null
        val req = Request.Builder()
            .url(buildUrl(norm, trailingSlash = false))
            .withAuth()
            .get()
            .build()
        val resp = CloudHttp.client.newCall(req).execute()
        if (!resp.isSuccessful) {
            resp.close()
            return@withContext null
        }
        val stream = resp.body?.byteStream() ?: run {
            resp.close()
            return@withContext null
        }
        ResponseBodyInputStream(resp, stream)
    }

    override suspend fun openOutputStream(path: String): OutputStream? = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext null
        val parent = CloudPaths.parentOf(norm)
        if (parent != "/" && !mkdir(parent)) return@withContext null
        val targetUrl = buildUrl(norm, trailingSlash = false)

        PipedUploadOutputStream(threadName = "webdav-put") { input ->
            val body = object : RequestBody() {
                override fun contentType() = octetsMedia
                override fun contentLength() = -1L
                override fun writeTo(sink: BufferedSink) {
                    input.source().use { src -> sink.writeAll(src) }
                }
            }
            val req = Request.Builder()
                .url(targetUrl)
                .withAuth()
                .put(body)
                .build()
            CloudHttp.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("WebDAV PUT HTTP ${resp.code}")
            }
        }
    }

    private fun buildUrl(normPath: String, trailingSlash: Boolean): String {
        val norm = CloudPaths.normalize(normPath)
        if (norm == "/") return "$baseUrlNormalized/"
        val encoded = norm.trim('/').split('/').joinToString("/") { seg ->
            URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
        }
        return if (trailingSlash) "$baseUrlNormalized/$encoded/" else "$baseUrlNormalized/$encoded"
    }

    private fun parseQuotaXml(xml: String): CloudQuota? {
        if (xml.isBlank()) return null
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))
        var used = -1L
        var available = -1L
        var curTag = ""
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> curTag = parser.name.lowercase(Locale.US)
                XmlPullParser.TEXT -> {
                    val txt = parser.text.trim()
                    if (txt.isNotEmpty()) {
                        when (curTag) {
                            "quota-used-bytes" -> used = txt.toLongOrNull() ?: used
                            "quota-available-bytes" -> available = txt.toLongOrNull() ?: available
                        }
                    }
                }
                XmlPullParser.END_TAG -> curTag = ""
            }
            ev = parser.next()
        }
        if (used < 0L && available < 0L) return null
        val total = if (used >= 0L && available >= 0L) used + available else -1L
        return CloudQuota(usedBytes = used.coerceAtLeast(0L), totalBytes = total)
    }

    private fun parseMultiStatus(
        xml: String,
        parentDirNorm: String,
        skipSelfPath: String?,
    ): List<BackendEntry> {
        if (xml.isBlank()) return emptyList()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))

        val out = mutableListOf<BackendEntry>()
        var inResponse = false
        var href = ""
        var displayName = ""
        var isDir = false
        var size = -1L
        var lastModified = -1L
        var currentTag = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.lowercase(Locale.US)
                    currentTag = name
                    if (name == "response") {
                        inResponse = true
                        href = ""
                        displayName = ""
                        isDir = false
                        size = -1L
                        lastModified = -1L
                    } else if (inResponse && name == "collection") {
                        isDir = true
                    }
                }
                XmlPullParser.TEXT -> if (inResponse && currentTag.isNotEmpty()) {
                    val txt = parser.text.trim()
                    if (txt.isNotEmpty()) {
                        when (currentTag) {
                            "href" -> href += txt
                            "displayname" -> if (displayName.isEmpty()) displayName = txt
                            "getcontentlength" -> size = txt.toLongOrNull() ?: size
                            "getlastmodified" -> lastModified = parseHttpDate(txt)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name.lowercase(Locale.US)
                    if (name == "response" && inResponse) {
                        inResponse = false
                        val rawPath = runCatching { URI(href.trim()).path }.getOrElse { href.trim() }
                        val trimmed = rawPath.trimEnd('/')
                        val decodedSelf = skipSelfPath?.let { decodeUrl(it).trimEnd('/') }
                        val decodedTrimmed = decodeUrl(trimmed)
                        val isSelf = decodedSelf != null && (
                            decodedTrimmed.equals(decodedSelf, ignoreCase = false) ||
                                trimmed.equals(skipSelfPath, ignoreCase = false)
                            )
                        if (!isSelf && trimmed.isNotEmpty()) {
                            val decodedSeg = decodeUrl(trimmed.substringAfterLast('/'))
                            val entryName = decodedSeg.ifBlank { displayName }
                            if (entryName.isNotBlank()) {
                                out += BackendEntry(
                                    name = entryName,
                                    path = CloudPaths.join(parentDirNorm, entryName),
                                    isDirectory = isDir,
                                    size = if (isDir) -1L else size,
                                    lastModified = lastModified,
                                )
                            }
                        }
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        return out
    }

    private fun decodeUrl(raw: String): String =
        runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)

    private fun parseHttpDate(raw: String): Long {
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
        )
        for (p in patterns) {
            val fmt = SimpleDateFormat(p, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT")
            }
            val parsed = runCatching { fmt.parse(raw)?.time }.getOrNull()
            if (parsed != null) return parsed
        }
        return -1L
    }
}
