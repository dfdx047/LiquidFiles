// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import android.content.Context
import android.util.Log
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.mimeForName
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/**
 * Cliente REST API v3 do Google Drive com cache path <-> fileId, upload resumable em chunks
 * de 4 MiB, lixeira nativa (`trashed=true`) e renovação automática de token OAuth.
 */
class GoogleDriveClient(
    private val context: Context,
    override val account: CloudAccount,
) : CloudProviderClient {

    private val apiBase = "https://www.googleapis.com/drive/v3"
    private val uploadBase = "https://www.googleapis.com/upload/drive/v3"
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val folderMime = "application/vnd.google-apps.folder"
    private val pathIdCache = ConcurrentHashMap<String, String>().apply {
        put("/", "root")
    }

    @Volatile
    private var currentAccount: CloudAccount = account

    private suspend fun authorizedAccount(forceRefresh: Boolean = false): CloudAccount {
        currentAccount = CloudOAuthManager.refreshTokenIfNeeded(context, currentAccount, forceRefresh)
        return currentAccount
    }

    private suspend fun executeAuthorized(buildRequest: (token: String) -> Request): Response {
        val acc = authorizedAccount(forceRefresh = false)
        val firstResp = CloudHttp.client.newCall(buildRequest(acc.accessToken)).execute()
        if (firstResp.code != 401) return firstResp
        firstResp.close()
        val refreshed = authorizedAccount(forceRefresh = true)
        return CloudHttp.client.newCall(buildRequest(refreshed.accessToken)).execute()
    }

    override suspend fun testConnection(): CloudConnectionResult = withContext(Dispatchers.IO) {
        try {
            val reqUrl = "$apiBase/about?fields=user(displayName,emailAddress),storageQuota(limit,usage)"
            executeAuthorized { token ->
                Request.Builder()
                    .url(reqUrl)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }.use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    Log.e("LiquidFilesDrive", "Drive.testConnection failed http=${resp.code} body=${raw.take(200)}")
                    return@withContext CloudConnectionResult(false, "HTTP ${resp.code}: ${raw.take(120)}")
                }
                val root = JSONObject(raw)
                val user = root.optJSONObject("user")
                val email = user?.optString("emailAddress").orEmpty()
                val name = email.ifBlank { user?.optString("displayName").orEmpty() }.ifBlank { "Google Drive" }
                val quotaObj = root.optJSONObject("storageQuota")
                val used = quotaObj?.optString("usage")?.toLongOrNull() ?: -1L
                val total = quotaObj?.optString("limit")?.toLongOrNull() ?: -1L
                val quota = if (used >= 0L || total >= 0L) CloudQuota(used, total) else null
                CloudConnectionResult(true, tr("Conectado", "Connected", "Conectado"), name, quota)
            }
        } catch (t: Throwable) {
            CloudConnectionResult(false, t.message ?: "Google Drive error")
        }
    }

    override suspend fun getQuota(): CloudQuota? = testConnection().quota

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        val parentId = resolveId(norm) ?: return@withContext emptyList()
        val entries = mutableListOf<BackendEntry>()
        var pageToken: String? = null
        do {
            val q = URLEncoder.encode("'$parentId' in parents and trashed = false", "UTF-8")
            val fields = URLEncoder.encode("nextPageToken,files(id,name,mimeType,size,modifiedTime)", "UTF-8")
            val tokenPart = pageToken?.let { "&pageToken=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
            val url = "$apiBase/files?q=$q&fields=$fields&pageSize=200&supportsAllDrives=true&includeItemsFromAllDrives=true$tokenPart"
            executeAuthorized { token ->
                Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
            }.use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    Log.e("LiquidFilesDrive", "Drive.list path=$norm parentId=$parentId http=${resp.code} body=${raw.take(200)}")
                    throw IOException("Drive list HTTP ${resp.code}")
                }
                val obj = JSONObject(raw)
                val arr = obj.optJSONArray("files") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val f = arr.getJSONObject(i)
                    val id = f.optString("id")
                    val name = f.optString("name")
                    if (id.isBlank() || name.isBlank()) continue
                    val childPath = CloudPaths.join(norm, name)
                    pathIdCache[childPath] = id
                    val isDir = f.optString("mimeType") == folderMime
                    val size = if (isDir) -1L else f.optString("size").toLongOrNull() ?: -1L
                    val mtime = parseIsoTime(f.optString("modifiedTime"))
                    entries += BackendEntry(
                        name = name,
                        path = childPath,
                        isDirectory = isDir,
                        size = size,
                        lastModified = mtime,
                    )
                }
                pageToken = obj.optString("nextPageToken").takeIf { it.isNotBlank() }
            }
        } while (pageToken != null)
        entries
    }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext BackendEntry(name = "/", path = "/", isDirectory = true)
        val id = resolveId(norm) ?: return@withContext null
        val fields = URLEncoder.encode("id,name,mimeType,size,modifiedTime,trashed", "UTF-8")
        val url = "$apiBase/files/$id?fields=$fields&supportsAllDrives=true"
        executeAuthorized { token ->
            Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
        }.use { resp ->
            if (!resp.isSuccessful) return@use null
            val f = JSONObject(resp.body?.string().orEmpty())
            if (f.optBoolean("trashed", false)) return@use null
            val isDir = f.optString("mimeType") == folderMime
            BackendEntry(
                name = f.optString("name", CloudPaths.nameOf(norm)),
                path = norm,
                isDirectory = isDir,
                size = if (isDir) -1L else f.optString("size").toLongOrNull() ?: -1L,
                lastModified = parseIsoTime(f.optString("modifiedTime")),
            )
        }
    }

    override suspend fun mkdir(path: String): Boolean = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext true
        if (resolveId(norm) != null) return@withContext true
        val segments = norm.trim('/').split('/').filter { it.isNotBlank() }
        var curPath = "/"
        var parentId = "root"
        for (seg in segments) {
            curPath = CloudPaths.join(curPath, seg)
            val existing = resolveId(curPath)
            if (existing != null) {
                parentId = existing
                continue
            }
            val body = JSONObject().apply {
                put("name", seg)
                put("mimeType", folderMime)
                put("parents", JSONArray().put(parentId))
            }
            val createdId = executeAuthorized { token ->
                Request.Builder()
                    .url("$apiBase/files?supportsAllDrives=true")
                    .header("Authorization", "Bearer $token")
                    .post(body.toString().toRequestBody(jsonMedia))
                    .build()
            }.use { resp ->
                if (!resp.isSuccessful) return@withContext false
                JSONObject(resp.body?.string().orEmpty()).optString("id")
            }
            if (createdId.isBlank()) return@withContext false
            pathIdCache[curPath] = createdId
            parentId = createdId
        }
        true
    }

    override suspend fun rename(path: String, newPath: String): Boolean = move(path, newPath)

    override suspend fun move(srcPath: String, dstPath: String): Boolean = withContext(Dispatchers.IO) {
        val normSrc = CloudPaths.normalize(srcPath)
        val normDst = CloudPaths.normalize(dstPath)
        if (normSrc == "/") return@withContext false
        val id = resolveId(normSrc) ?: return@withContext false
        val oldParentPath = CloudPaths.parentOf(normSrc)
        val newParentPath = CloudPaths.parentOf(normDst)
        val newName = CloudPaths.nameOf(normDst)
        val newParentId = resolveId(newParentPath) ?: return@withContext false
        val oldParentId = resolveId(oldParentPath)

        val queryParams = buildString {
            append("supportsAllDrives=true")
            if (oldParentId != null && oldParentId != newParentId) {
                append("&addParents=").append(URLEncoder.encode(newParentId, "UTF-8"))
                append("&removeParents=").append(URLEncoder.encode(oldParentId, "UTF-8"))
            }
        }
        val body = JSONObject().apply {
            put("name", newName)
        }
        val ok = executeAuthorized { token ->
            Request.Builder()
                .url("$apiBase/files/$id?$queryParams")
                .header("Authorization", "Bearer $token")
                .patch(body.toString().toRequestBody(jsonMedia))
                .build()
        }.use { it.isSuccessful }
        if (ok) {
            invalidatePrefix(normSrc)
            pathIdCache[normDst] = id
        }
        ok
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext false
        val id = resolveId(norm) ?: return@withContext false
        val body = JSONObject().apply { put("trashed", true) }
        val ok = executeAuthorized { token ->
            Request.Builder()
                .url("$apiBase/files/$id?supportsAllDrives=true")
                .header("Authorization", "Bearer $token")
                .patch(body.toString().toRequestBody(jsonMedia))
                .build()
        }.use { it.isSuccessful }
        if (ok) invalidatePrefix(norm)
        ok
    }

    override suspend fun openInputStream(path: String): InputStream? = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        val id = resolveId(norm) ?: return@withContext null
        val resp = executeAuthorized { token ->
            Request.Builder()
                .url("$apiBase/files/$id?alt=media&supportsAllDrives=true")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
        }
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
        val parentPath = CloudPaths.parentOf(norm)
        val fileName = CloudPaths.nameOf(norm)
        if (fileName.isBlank() || fileName == "/") return@withContext null
        if (resolveId(parentPath) == null && !mkdir(parentPath)) return@withContext null
        val parentId = resolveId(parentPath) ?: return@withContext null
        val existingId = resolveId(norm)
        val mime = mimeForName(fileName)
        val chunkSize = 4 * 1024 * 1024 // 4 MiB (múltiplo de 256 KiB exigido pelo Drive)

        ChunkedUploadOutputStream(
            chunkSize = chunkSize,
            onSingleUpload = { data, len ->
                runBlocking { uploadSingle(norm, parentId, existingId, fileName, mime, data, len) }
            },
            onStartSession = {
                runBlocking { startResumableSession(parentId, existingId, fileName, mime) }
            },
            onUploadChunk = { sessionUri, data, len, offset, isLast ->
                runBlocking { uploadResumableChunk(norm, sessionUri, mime, data, len, offset, isLast) }
            },
        )
    }

    private suspend fun uploadSingle(
        fullPath: String,
        parentId: String,
        existingId: String?,
        name: String,
        mime: String,
        data: ByteArray,
        len: Int,
    ) {
        val reqResp = if (existingId != null) {
            val mediaType = mime.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()
            executeAuthorized { token ->
                Request.Builder()
                    .url("$uploadBase/files/$existingId?uploadType=media&supportsAllDrives=true")
                    .header("Authorization", "Bearer $token")
                    .patch(data.toRequestBody(mediaType, 0, len))
                    .build()
            }
        } else {
            val boundary = "liquidfiles_${System.currentTimeMillis()}"
            val meta = JSONObject().apply {
                put("name", name)
                put("parents", JSONArray().put(parentId))
            }.toString()
            val body = object : RequestBody() {
                override fun contentType() = "multipart/related; boundary=$boundary".toMediaType()
                override fun writeTo(sink: BufferedSink) {
                    sink.writeUtf8("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n")
                    sink.writeUtf8(meta)
                    sink.writeUtf8("\r\n--$boundary\r\nContent-Type: $mime\r\n\r\n")
                    sink.write(data, 0, len)
                    sink.writeUtf8("\r\n--$boundary--\r\n")
                }
            }
            executeAuthorized { token ->
                Request.Builder()
                    .url("$uploadBase/files?uploadType=multipart&supportsAllDrives=true")
                    .header("Authorization", "Bearer $token")
                    .post(body)
                    .build()
            }
        }
        reqResp.use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("Drive upload HTTP ${resp.code}: ${raw.take(120)}")
            val createdId = JSONObject(raw).optString("id")
            if (createdId.isNotBlank()) pathIdCache[fullPath] = createdId
        }
    }

    private suspend fun startResumableSession(
        parentId: String,
        existingId: String?,
        name: String,
        mime: String,
    ): String {
        val meta = JSONObject().apply {
            if (existingId == null) {
                put("name", name)
                put("parents", JSONArray().put(parentId))
            }
        }.toString()
        val url = if (existingId != null) {
            "$uploadBase/files/$existingId?uploadType=resumable&supportsAllDrives=true"
        } else {
            "$uploadBase/files?uploadType=resumable&supportsAllDrives=true"
        }
        executeAuthorized { token ->
            val builder = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("X-Upload-Content-Type", mime)
            if (existingId != null) {
                builder.patch(meta.toRequestBody(jsonMedia))
            } else {
                builder.post(meta.toRequestBody(jsonMedia))
            }
            builder.build()
        }.use { resp ->
            if (!resp.isSuccessful) throw IOException("Drive resumable init HTTP ${resp.code}")
            return resp.header("Location")
                ?: throw IOException("Drive resumable missing Location header")
        }
    }

    private suspend fun uploadResumableChunk(
        fullPath: String,
        sessionUri: String,
        mime: String,
        data: ByteArray,
        len: Int,
        offset: Long,
        isLast: Boolean,
    ) {
        val end = offset + len - 1
        val totalPart = if (isLast) (offset + len).toString() else "*"
        val mediaType = mime.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()
        val req = Request.Builder()
            .url(sessionUri)
            .header("Content-Range", "bytes $offset-$end/$totalPart")
            .put(data.toRequestBody(mediaType, 0, len))
            .build()
        CloudHttp.client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            // HTTP 308 Resume Incomplete é sucesso intermediário esperado pelo Google Drive
            if (resp.code == 308 && !isLast) return
            if (!resp.isSuccessful) {
                throw IOException("Drive chunk HTTP ${resp.code}: ${raw.take(120)}")
            }
            if (raw.isNotBlank()) {
                val id = runCatching { JSONObject(raw).optString("id") }.getOrDefault("")
                if (id.isNotBlank()) pathIdCache[fullPath] = id
            }
        }
    }

    private suspend fun resolveId(rawPath: String): String? {
        val norm = CloudPaths.normalize(rawPath)
        pathIdCache[norm]?.let { return it }
        if (norm == "/") return "root"

        val segments = norm.trim('/').split('/').filter { it.isNotBlank() }
        var curPath = "/"
        var parentId = "root"
        for (seg in segments) {
            curPath = CloudPaths.join(curPath, seg)
            val cached = pathIdCache[curPath]
            if (cached != null) {
                parentId = cached
                continue
            }
            val found = findChildId(parentId, seg) ?: return null
            pathIdCache[curPath] = found
            parentId = found
        }
        return parentId
    }

    private suspend fun findChildId(parentId: String, name: String): String? {
        val escaped = name.replace("\\", "\\\\").replace("'", "\\'")
        val q = URLEncoder.encode("'$parentId' in parents and name = '$escaped' and trashed = false", "UTF-8")
        val url = "$apiBase/files?q=$q&fields=files(id)&pageSize=1&supportsAllDrives=true&includeItemsFromAllDrives=true"
        return executeAuthorized { token ->
            Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
        }.use { resp ->
            if (!resp.isSuccessful) return@use null
            val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("files") ?: return@use null
            if (arr.length() == 0) null else arr.getJSONObject(0).optString("id").takeIf { it.isNotBlank() }
        }
    }

    private fun invalidatePrefix(normPrefix: String) {
        pathIdCache.keys.removeIf { k -> k == normPrefix || k.startsWith("$normPrefix/") }
    }

    private fun parseIsoTime(value: String): Long {
        if (value.isBlank()) return -1L
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val clean = value.substringBefore('.').removeSuffix("Z")
        return runCatching { fmt.parse(clean)?.time ?: -1L }.getOrDefault(-1L)
    }
}
