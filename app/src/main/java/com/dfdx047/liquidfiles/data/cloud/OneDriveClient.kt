// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import android.content.Context
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Cliente Microsoft Graph API para OneDrive com download streaming, upload simples
 * (<= 4 MB) e upload session em chunks de 320 KiB × 12 para arquivos maiores,
 * além de refresh automático de token OAuth.
 */
class OneDriveClient(
    private val context: Context,
    override val account: CloudAccount,
) : CloudProviderClient {

    private val graphBase = "https://graph.microsoft.com/v1.0"
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val octetsMedia = "application/octet-stream".toMediaType()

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
            executeAuthorized { token ->
                Request.Builder()
                    .url("$graphBase/me/drive")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }.use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext CloudConnectionResult(false, "HTTP ${resp.code}: ${raw.take(120)}")
                }
                val obj = JSONObject(raw)
                val owner = obj.optJSONObject("owner")?.optJSONObject("user")
                val name = owner?.optString("displayName").orEmpty().ifBlank { "OneDrive" }
                val quotaObj = obj.optJSONObject("quota")
                val used = quotaObj?.optLong("used", -1L) ?: -1L
                val total = quotaObj?.optLong("total", -1L) ?: -1L
                val quota = if (used >= 0L || total >= 0L) CloudQuota(used, total) else null
                CloudConnectionResult(true, tr("Conectado", "Connected", "Conectado"), name, quota)
            }
        } catch (t: Throwable) {
            CloudConnectionResult(false, t.message ?: "OneDrive error")
        }
    }

    override suspend fun getQuota(): CloudQuota? = testConnection().quota

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        var nextUrl: String? = "${itemUrl(norm)}/children?\$top=200"
        val entries = mutableListOf<BackendEntry>()
        while (nextUrl != null) {
            val url = nextUrl
            executeAuthorized { token ->
                Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
            }.use { resp ->
                if (resp.code == 404) return@withContext emptyList()
                if (!resp.isSuccessful) throw IOException("OneDrive list HTTP ${resp.code}")
                val obj = JSONObject(resp.body?.string().orEmpty())
                val arr = obj.optJSONArray("value") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val name = item.optString("name")
                    if (name.isBlank()) continue
                    val isDir = item.has("folder")
                    val size = if (isDir) -1L else item.optLong("size", -1L)
                    val mtime = parseIsoTime(item.optString("lastModifiedDateTime"))
                    entries += BackendEntry(
                        name = name,
                        path = CloudPaths.join(norm, name),
                        isDirectory = isDir,
                        size = size,
                        lastModified = mtime,
                    )
                }
                nextUrl = obj.optString("@odata.nextLink").takeIf { it.isNotBlank() }
            }
        }
        entries
    }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext BackendEntry(name = "/", path = "/", isDirectory = true)
        executeAuthorized { token ->
            Request.Builder().url(itemUrl(norm)).header("Authorization", "Bearer $token").get().build()
        }.use { resp ->
            if (!resp.isSuccessful) return@use null
            val item = JSONObject(resp.body?.string().orEmpty())
            val isDir = item.has("folder")
            BackendEntry(
                name = item.optString("name", CloudPaths.nameOf(norm)),
                path = norm,
                isDirectory = isDir,
                size = if (isDir) -1L else item.optLong("size", -1L),
                lastModified = parseIsoTime(item.optString("lastModifiedDateTime")),
            )
        }
    }

    override suspend fun mkdir(path: String): Boolean = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext true
        val segments = norm.trim('/').split('/').filter { it.isNotBlank() }
        var cur = "/"
        for (seg in segments) {
            val childPath = CloudPaths.join(cur, seg)
            if (stat(childPath) != null) {
                cur = childPath
                continue
            }
            val body = JSONObject().apply {
                put("name", seg)
                put("folder", JSONObject())
                put("@microsoft.graph.conflictBehavior", "fail")
            }.toString()
            val ok = executeAuthorized { token ->
                Request.Builder()
                    .url("${itemUrl(cur)}/children")
                    .header("Authorization", "Bearer $token")
                    .post(body.toRequestBody(jsonMedia))
                    .build()
            }.use { it.isSuccessful || it.code == 409 }
            if (!ok) return@withContext false
            cur = childPath
        }
        true
    }

    override suspend fun rename(path: String, newPath: String): Boolean = move(path, newPath)

    override suspend fun move(srcPath: String, dstPath: String): Boolean = withContext(Dispatchers.IO) {
        val normSrc = CloudPaths.normalize(srcPath)
        val normDst = CloudPaths.normalize(dstPath)
        if (normSrc == "/") return@withContext false
        val dstParent = CloudPaths.parentOf(normDst)
        val dstName = CloudPaths.nameOf(normDst)
        val parentRefPath = if (dstParent == "/") "/drive/root:" else "/drive/root:$dstParent"
        val body = JSONObject().apply {
            put("name", dstName)
            put("parentReference", JSONObject().put("path", parentRefPath))
        }.toString()
        executeAuthorized { token ->
            Request.Builder()
                .url(itemUrl(normSrc))
                .header("Authorization", "Bearer $token")
                .patch(body.toRequestBody(jsonMedia))
                .build()
        }.use { it.isSuccessful }
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext false
        executeAuthorized { token ->
            Request.Builder()
                .url(itemUrl(norm))
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
        }.use { it.isSuccessful || it.code == 404 }
    }

    override suspend fun openInputStream(path: String): InputStream? = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        val resp = executeAuthorized { token ->
            Request.Builder()
                .url("${itemUrl(norm)}/content")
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
        if (norm == "/") return@withContext null
        val parent = CloudPaths.parentOf(norm)
        if (parent != "/" && !mkdir(parent)) return@withContext null

        TempSpillUploadOutputStream(
            cacheDir = context.cacheDir,
            smallThreshold = 4 * 1024 * 1024,
            onSmallUpload = { data, len ->
                kotlinx.coroutines.runBlocking { uploadSmall(norm, data, len) }
            },
            onLargeUpload = { tempFile ->
                kotlinx.coroutines.runBlocking { uploadWithSession(norm, tempFile) }
            },
        )
    }

    private suspend fun uploadSmall(norm: String, data: ByteArray, len: Int) {
        executeAuthorized { token ->
            Request.Builder()
                .url("${itemUrl(norm)}/content")
                .header("Authorization", "Bearer $token")
                .put(data.toRequestBody(octetsMedia, 0, len))
                .build()
        }.use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("OneDrive upload HTTP ${resp.code}")
            }
        }
    }

    private suspend fun uploadWithSession(norm: String, file: File) {
        val sessionBody = JSONObject().apply {
            put(
                "item",
                JSONObject().apply {
                    put("@microsoft.graph.conflictBehavior", "replace")
                    put("name", CloudPaths.nameOf(norm))
                },
            )
        }.toString()

        val uploadUrl = executeAuthorized { token ->
            Request.Builder()
                .url("${itemUrl(norm)}/createUploadSession")
                .header("Authorization", "Bearer $token")
                .post(sessionBody.toRequestBody(jsonMedia))
                .build()
        }.use { resp ->
            if (!resp.isSuccessful) throw IOException("OneDrive session HTTP ${resp.code}")
            JSONObject(resp.body?.string().orEmpty()).optString("uploadUrl")
                .takeIf { it.isNotBlank() } ?: throw IOException("Missing uploadUrl")
        }

        // Microsoft Graph exige chunks múltiplos de 320 KiB (320 * 1024 * 12 = 3.75 MiB)
        val total = file.length()
        val chunkSize = 320 * 1024 * 12
        val buf = ByteArray(chunkSize)
        FileInputStream(file).use { fis ->
            var offset = 0L
            while (offset < total) {
                var readTotal = 0
                while (readTotal < chunkSize) {
                    val r = fis.read(buf, readTotal, chunkSize - readTotal)
                    if (r < 0) break
                    readTotal += r
                }
                if (readTotal <= 0) break
                val end = offset + readTotal - 1
                // IMPORTANTE: não enviar Authorization header para uploadUrl pré-autenticada
                val req = Request.Builder()
                    .url(uploadUrl)
                    .header("Content-Range", "bytes $offset-$end/$total")
                    .put(buf.toRequestBody(octetsMedia, 0, readTotal))
                    .build()
                CloudHttp.client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 202) {
                        throw IOException("OneDrive chunk HTTP ${resp.code}")
                    }
                }
                offset += readTotal
            }
        }
    }

    private fun itemUrl(normPath: String): String {
        val norm = CloudPaths.normalize(normPath)
        if (norm == "/") return "$graphBase/me/drive/root"
        val encoded = norm.trim('/').split('/').joinToString("/") { seg ->
            URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
        }
        return "$graphBase/me/drive/root:/$encoded:"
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
