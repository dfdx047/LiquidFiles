// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import android.util.Xml
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Cliente S3 compatível com AWS Signature v4 leve sobre OkHttp:
 * suporta Cloudflare R2, Backblaze B2, MinIO, Wasabi e AWS S3, com ListObjectsV2,
 * upload direto (<= 5 MiB) e Multipart Upload (> 5 MiB).
 */
class S3Client(
    override val account: CloudAccount,
) : CloudProviderClient {

    private val octetsMedia = "application/octet-stream".toMediaType()
    private val xmlMedia = "application/xml; charset=utf-8".toMediaType()
    private val emptyHash = sha256Hex(ByteArray(0))

    private val multipartParts = ConcurrentHashMap<String, MutableList<Pair<Int, String>>>()

    private val region: String = account.region.trim().ifBlank { "us-east-1" }
    private val bucket: String = account.bucket.trim()
    private val rawEndpoint: String = account.endpointUrl.trim().trimEnd('/')
        .ifBlank { "https://s3.$region.amazonaws.com" }

    override suspend fun testConnection(): CloudConnectionResult = withContext(Dispatchers.IO) {
        try {
            if (bucket.isBlank() || account.accessKeyId.isBlank() || account.secretAccessKey.isBlank()) {
                return@withContext CloudConnectionResult(
                    false,
                    tr(
                        "Preencha Bucket, Access Key e Secret Key.",
                        "Fill in Bucket, Access Key and Secret Key.",
                        "Completa Bucket, Access Key y Secret Key.",
                    ),
                )
            }
            val query = mapOf("list-type" to "2", "max-keys" to "1")
            signedCall(method = "GET", key = "", query = query).use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext CloudConnectionResult(false, "S3 HTTP ${resp.code}: ${body.take(120)}")
                }
            }
            val label = account.displayName.ifBlank { bucket }
            CloudConnectionResult(true, tr("Conectado", "Connected", "Conectado"), label, null)
        } catch (t: Throwable) {
            CloudConnectionResult(false, t.message ?: "S3 error")
        }
    }

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        val prefix = keyPrefixForDir(norm)
        val entries = linkedMapOf<String, BackendEntry>()
        var continuation: String? = null

        do {
            val query = linkedMapOf(
                "delimiter" to "/",
                "list-type" to "2",
            )
            if (prefix.isNotEmpty()) query["prefix"] = prefix
            if (!continuation.isNullOrBlank()) query["continuation-token"] = continuation

            signedCall(method = "GET", key = "", query = query).use { resp ->
                if (!resp.isSuccessful) throw IOException("S3 list HTTP ${resp.code}")
                val xml = resp.body?.string().orEmpty()
                continuation = parseListXml(xml, prefix, norm, entries)
            }
        } while (!continuation.isNullOrBlank())

        entries.values.toList()
    }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext BackendEntry(name = "/", path = "/", isDirectory = true)
        val key = norm.trimStart('/')
        signedCall(method = "HEAD", key = key).use { resp ->
            if (resp.isSuccessful) {
                val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                return@withContext BackendEntry(
                    name = CloudPaths.nameOf(norm),
                    path = norm,
                    isDirectory = false,
                    size = len,
                )
            }
        }
        // Verifica se é um prefixo de pasta virtual
        val prefix = "$key/"
        val query = mapOf("list-type" to "2", "prefix" to prefix, "max-keys" to "1")
        signedCall(method = "GET", key = "", query = query).use { resp ->
            if (!resp.isSuccessful) return@use null
            val xml = resp.body?.string().orEmpty()
            val hasChildren = xml.contains("<Contents>") || xml.contains("<CommonPrefixes>")
            if (hasChildren) BackendEntry(name = CloudPaths.nameOf(norm), path = norm, isDirectory = true) else null
        }
    }

    override suspend fun mkdir(path: String): Boolean = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext true
        val folderKey = norm.trim('/') + "/"
        signedCall(
            method = "PUT",
            key = folderKey,
            bodyBytes = ByteArray(0),
            bodyOffset = 0,
            bodyLen = 0,
            contentType = octetsMedia,
        ).use { it.isSuccessful }
    }

    override suspend fun rename(path: String, newPath: String): Boolean = move(path, newPath)

    override suspend fun move(srcPath: String, dstPath: String): Boolean = withContext(Dispatchers.IO) {
        val normSrc = CloudPaths.normalize(srcPath)
        val normDst = CloudPaths.normalize(dstPath)
        if (normSrc == "/" || normDst == "/") return@withContext false

        val srcKey = normSrc.trimStart('/')
        val dstKey = normDst.trimStart('/')
        val entry = stat(normSrc) ?: return@withContext false

        if (!entry.isDirectory) {
            return@withContext copyObject(srcKey, dstKey) && deleteObject(srcKey)
        }

        val srcPrefix = "$srcKey/"
        val dstPrefix = "$dstKey/"
        val allKeys = listAllKeysUnder(srcPrefix)
        if (allKeys.isEmpty()) {
            // Pasta vazia representada só pelo marcador
            val ok = mkdir(normDst)
            deleteObject(srcPrefix)
            return@withContext ok
        }
        for (k in allKeys) {
            val suffix = k.removePrefix(srcPrefix)
            if (!copyObject(k, dstPrefix + suffix)) return@withContext false
        }
        for (k in allKeys) {
            deleteObject(k)
        }
        true
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext false
        val key = norm.trimStart('/')
        val entry = stat(norm)
        if (entry != null && !entry.isDirectory) {
            return@withContext deleteObject(key)
        }
        val prefix = "$key/"
        val keys = listAllKeysUnder(prefix)
        var allOk = true
        for (k in keys) {
            if (!deleteObject(k)) allOk = false
        }
        deleteObject(prefix)
        allOk
    }

    override suspend fun openInputStream(path: String): InputStream? = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext null
        val resp = signedCall(method = "GET", key = norm.trimStart('/'))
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
        val key = norm.trimStart('/')
        val partIndex = intArrayOf(0)

        // S3 Multipart Upload exige partes >= 5 MiB (exceto a última)
        ChunkedUploadOutputStream(
            chunkSize = 5 * 1024 * 1024,
            onSingleUpload = { data, len ->
                runBlocking {
                    signedCall(
                        method = "PUT",
                        key = key,
                        bodyBytes = data,
                        bodyOffset = 0,
                        bodyLen = len,
                        contentType = octetsMedia,
                    ).use { resp ->
                        if (!resp.isSuccessful) throw IOException("S3 PUT HTTP ${resp.code}")
                    }
                }
            },
            onStartSession = {
                runBlocking {
                    val query = mapOf("uploads" to "")
                    signedCall(
                        method = "POST",
                        key = key,
                        query = query,
                        bodyBytes = ByteArray(0),
                        bodyOffset = 0,
                        bodyLen = 0,
                        contentType = octetsMedia,
                    ).use { resp ->
                        val xml = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) throw IOException("S3 InitiateMultipart HTTP ${resp.code}")
                        val uploadId = extractXmlTag(xml, "UploadId")
                            ?: throw IOException("Missing S3 UploadId")
                        multipartParts[uploadId] = mutableListOf()
                        uploadId
                    }
                }
            },
            onUploadChunk = { uploadId, data, len, _, _ ->
                runBlocking {
                    partIndex[0] += 1
                    val partNumber = partIndex[0]
                    val query = mapOf(
                        "partNumber" to partNumber.toString(),
                        "uploadId" to uploadId,
                    )
                    signedCall(
                        method = "PUT",
                        key = key,
                        query = query,
                        bodyBytes = data,
                        bodyOffset = 0,
                        bodyLen = len,
                        contentType = octetsMedia,
                    ).use { resp ->
                        if (!resp.isSuccessful) throw IOException("S3 UploadPart #$partNumber HTTP ${resp.code}")
                        val etag = resp.header("ETag") ?: "\"\""
                        multipartParts[uploadId]?.add(partNumber to etag)
                    }
                }
            },
            onFinishSession = { uploadId, _ ->
                runBlocking {
                    val parts = multipartParts.remove(uploadId).orEmpty().sortedBy { it.first }
                    val xmlBody = buildString {
                        append("<CompleteMultipartUpload>")
                        for ((num, etag) in parts) {
                            append("<Part><PartNumber>").append(num).append("</PartNumber>")
                            append("<ETag>").append(etag).append("</ETag></Part>")
                        }
                        append("</CompleteMultipartUpload>")
                    }.toByteArray(StandardCharsets.UTF_8)
                    val query = mapOf("uploadId" to uploadId)
                    signedCall(
                        method = "POST",
                        key = key,
                        query = query,
                        bodyBytes = xmlBody,
                        bodyOffset = 0,
                        bodyLen = xmlBody.size,
                        contentType = xmlMedia,
                    ).use { resp ->
                        if (!resp.isSuccessful) throw IOException("S3 CompleteMultipart HTTP ${resp.code}")
                    }
                }
            },
            onAbortSession = { uploadId ->
                multipartParts.remove(uploadId)
                runBlocking {
                    signedCall(method = "DELETE", key = key, query = mapOf("uploadId" to uploadId)).close()
                }
            },
        )
    }

    private fun copyObject(srcKey: String, dstKey: String): Boolean {
        val encodedSource = "/" + bucket + "/" + encodePathSegments(srcKey)
        return signedCall(
            method = "PUT",
            key = dstKey,
            extraHeaders = mapOf("x-amz-copy-source" to encodedSource),
            bodyBytes = ByteArray(0),
            bodyOffset = 0,
            bodyLen = 0,
            contentType = octetsMedia,
        ).use { it.isSuccessful }
    }

    private fun deleteObject(key: String): Boolean {
        return signedCall(method = "DELETE", key = key).use { it.isSuccessful || it.code == 404 }
    }

    private fun listAllKeysUnder(prefix: String): List<String> {
        val result = mutableListOf<String>()
        var continuation: String? = null
        do {
            val query = linkedMapOf("list-type" to "2", "prefix" to prefix)
            if (!continuation.isNullOrBlank()) query["continuation-token"] = continuation
            signedCall(method = "GET", key = "", query = query).use { resp ->
                if (!resp.isSuccessful) return result
                val xml = resp.body?.string().orEmpty()
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
                parser.setInput(StringReader(xml))
                var tag = ""
                var nextCont: String? = null
                var isTruncated = false
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    when (ev) {
                        XmlPullParser.START_TAG -> tag = parser.name
                        XmlPullParser.TEXT -> {
                            val txt = parser.text.trim()
                            if (txt.isNotEmpty()) {
                                when (tag) {
                                    "Key" -> result += txt
                                    "IsTruncated" -> isTruncated = txt.equals("true", ignoreCase = true)
                                    "NextContinuationToken" -> nextCont = txt
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> tag = ""
                    }
                    ev = parser.next()
                }
                continuation = if (isTruncated) nextCont else null
            }
        } while (!continuation.isNullOrBlank())
        return result
    }

    private fun signedCall(
        method: String,
        key: String,
        query: Map<String, String> = emptyMap(),
        extraHeaders: Map<String, String> = emptyMap(),
        bodyBytes: ByteArray? = null,
        bodyOffset: Int = 0,
        bodyLen: Int = 0,
        contentType: okhttp3.MediaType? = null,
    ): Response {
        val endpointHttp = rawEndpoint.toHttpUrlOrNull()
            ?: throw IOException("Invalid S3 endpoint URL")
        val scheme = endpointHttp.scheme
        val basePath = endpointHttp.encodedPath.trimEnd('/')
        val portSuffix = if ((scheme == "https" && endpointHttp.port == 443) ||
            (scheme == "http" && endpointHttp.port == 80)
        ) "" else ":${endpointHttp.port}"

        val encodedKey = if (key.isBlank()) "" else encodePathSegments(key)
        val hostHeader: String
        val canonicalPath: String

        if (account.s3PathStyle) {
            hostHeader = endpointHttp.host + portSuffix
            val pathJoined = buildString {
                if (basePath.isNotEmpty()) append(basePath)
                append('/').append(awsUriEncode(bucket, encodeSlash = true))
                if (encodedKey.isNotEmpty()) append('/').append(encodedKey)
                else if (key.isEmpty()) append('/')
            }
            canonicalPath = pathJoined
        } else {
            hostHeader = "$bucket.${endpointHttp.host}$portSuffix"
            canonicalPath = buildString {
                if (basePath.isNotEmpty()) append(basePath)
                append('/')
                if (encodedKey.isNotEmpty()) append(encodedKey)
            }
        }

        val canonicalQuery = query.entries
            .sortedBy { it.key }
            .joinToString("&") { (k, v) ->
                "${awsUriEncode(k, true)}=${awsUriEncode(v, true)}"
            }

        val url = buildString {
            append(scheme).append("://").append(hostHeader).append(canonicalPath)
            if (canonicalQuery.isNotEmpty()) append('?').append(canonicalQuery)
        }

        val payloadHash = if (bodyBytes != null) {
            sha256Hex(bodyBytes, bodyOffset, bodyLen)
        } else {
            emptyHash
        }

        val now = Date()
        val amzDate = utcFormat("yyyyMMdd'T'HHmmss'Z'").format(now)
        val dateStamp = utcFormat("yyyyMMdd").format(now)

        val headersMap = sortedMapOf<String, String>(String.CASE_INSENSITIVE_ORDER)
        headersMap["host"] = hostHeader
        headersMap["x-amz-content-sha256"] = payloadHash
        headersMap["x-amz-date"] = amzDate
        extraHeaders.forEach { (k, v) -> headersMap[k.lowercase(Locale.US)] = v.trim() }

        val canonicalHeaders = headersMap.entries.joinToString("") { "${it.key}:${it.value}\n" }
        val signedHeaders = headersMap.keys.joinToString(";")
        val canonicalRequest = listOf(
            method.uppercase(Locale.US),
            canonicalPath,
            canonicalQuery,
            canonicalHeaders,
            signedHeaders,
            payloadHash,
        ).joinToString("\n")

        val credentialScope = "$dateStamp/$region/s3/aws4_request"
        val stringToSign = listOf(
            "AWS4-HMAC-SHA256",
            amzDate,
            credentialScope,
            sha256Hex(canonicalRequest.toByteArray(StandardCharsets.UTF_8)),
        ).joinToString("\n")

        val signingKey = deriveSigningKey(account.secretAccessKey, dateStamp, region, "s3")
        val signature = hmacSha256(signingKey, stringToSign).toHex()
        val authorization = "AWS4-HMAC-SHA256 Credential=${account.accessKeyId}/$credentialScope, SignedHeaders=$signedHeaders, Signature=$signature"

        val reqBody: RequestBody? = when {
            bodyBytes != null -> bodyBytes.toRequestBody(contentType ?: octetsMedia, bodyOffset, bodyLen)
            method == "PUT" || method == "POST" -> ByteArray(0).toRequestBody(contentType ?: octetsMedia)
            else -> null
        }

        val builder = Request.Builder()
            .url(url)
            .header("Host", hostHeader)
            .header("x-amz-date", amzDate)
            .header("x-amz-content-sha256", payloadHash)
            .header("Authorization", authorization)
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        builder.method(method.uppercase(Locale.US), reqBody)

        return CloudHttp.client.newCall(builder.build()).execute()
    }

    private fun keyPrefixForDir(normPath: String): String {
        val norm = CloudPaths.normalize(normPath)
        return if (norm == "/") "" else norm.trim('/') + "/"
    }

    private fun parseListXml(
        xml: String,
        prefix: String,
        parentNorm: String,
        out: MutableMap<String, BackendEntry>,
    ): String? {
        if (xml.isBlank()) return null
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))

        var tag = ""
        var inContents = false
        var inCommonPrefix = false
        var key = ""
        var size = -1L
        var lastMod = -1L
        var isTruncated = false
        var nextCont: String? = null

        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    tag = parser.name
                    when (tag) {
                        "Contents" -> {
                            inContents = true
                            key = ""
                            size = -1L
                            lastMod = -1L
                        }
                        "CommonPrefixes" -> {
                            inCommonPrefix = true
                            key = ""
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val txt = parser.text
                    if (txt.isNotEmpty()) {
                        when {
                            inContents && tag == "Key" -> key += txt
                            inContents && tag == "Size" -> size = txt.trim().toLongOrNull() ?: size
                            inContents && tag == "LastModified" -> lastMod = parseIsoTime(txt.trim())
                            inCommonPrefix && tag == "Prefix" -> key += txt
                            tag == "IsTruncated" -> isTruncated = txt.trim().equals("true", ignoreCase = true)
                            tag == "NextContinuationToken" -> nextCont = txt.trim()
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "CommonPrefixes" -> {
                            inCommonPrefix = false
                            val name = key.removePrefix(prefix).trimEnd('/')
                            if (name.isNotBlank() && '/' !in name) {
                                val full = CloudPaths.join(parentNorm, name)
                                out[full] = BackendEntry(name = name, path = full, isDirectory = true)
                            }
                        }
                        "Contents" -> {
                            inContents = false
                            val rel = key.removePrefix(prefix)
                            if (rel.isNotEmpty()) {
                                val isMarker = rel.endsWith("/")
                                val cleanName = rel.trimEnd('/')
                                if (cleanName.isNotEmpty() && '/' !in cleanName) {
                                    val full = CloudPaths.join(parentNorm, cleanName)
                                    if (!out.containsKey(full)) {
                                        out[full] = BackendEntry(
                                            name = cleanName,
                                            path = full,
                                            isDirectory = isMarker,
                                            size = if (isMarker) -1L else size,
                                            lastModified = lastMod,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    tag = ""
                }
            }
            ev = parser.next()
        }
        return if (isTruncated) nextCont else null
    }

    private fun extractXmlTag(xml: String, targetTag: String): String? {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))
        var cur = ""
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> cur = parser.name
                XmlPullParser.TEXT -> if (cur == targetTag && parser.text.isNotBlank()) return parser.text.trim()
                XmlPullParser.END_TAG -> cur = ""
            }
            ev = parser.next()
        }
        return null
    }

    private fun encodePathSegments(key: String): String =
        key.split('/').joinToString("/") { awsUriEncode(it, encodeSlash = true) }

    private fun awsUriEncode(input: String, encodeSlash: Boolean): String {
        val encoded = URLEncoder.encode(input, "UTF-8")
            .replace("+", "%20")
            .replace("*", "%2A")
            .replace("%7E", "~")
        return if (encodeSlash) encoded else encoded.replace("%2F", "/")
    }

    private fun deriveSigningKey(secretKey: String, dateStamp: String, region: String, service: String): ByteArray {
        val kDate = hmacSha256(("AWS4$secretKey").toByteArray(StandardCharsets.UTF_8), dateStamp)
        val kRegion = hmacSha256(kDate, region)
        val kService = hmacSha256(kRegion, service)
        return hmacSha256(kService, "aws4_request")
    }

    private fun hmacSha256(key: ByteArray, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data.toByteArray(StandardCharsets.UTF_8))
    }

    private fun sha256Hex(bytes: ByteArray, offset: Int = 0, len: Int = bytes.size): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(bytes, offset, len)
        return md.digest().toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun utcFormat(pattern: String): SimpleDateFormat =
        SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

    private fun parseIsoTime(value: String): Long {
        if (value.isBlank()) return -1L
        val fmt = utcFormat("yyyy-MM-dd'T'HH:mm:ss")
        val clean = value.substringBefore('.').removeSuffix("Z")
        return runCatching { fmt.parse(clean)?.time ?: -1L }.getOrDefault(-1L)
    }
}
