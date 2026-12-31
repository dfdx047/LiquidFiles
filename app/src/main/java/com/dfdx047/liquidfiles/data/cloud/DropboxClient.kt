// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import android.content.Context
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Cliente Dropbox API v2 com download streaming, upload simples e em sessão
 * (`upload_session/start|append_v2|finish`) em chunks de 4 MiB e refresh OAuth automático.
 */
class DropboxClient(
    private val context: Context,
    override val account: CloudAccount,
) : CloudProviderClient {

    private val rpcBase = "https://api.dropboxapi.com/2"
    private val contentBase = "https://content.dropboxapi.com/2"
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
            val emptyJson = "null".toRequestBody(jsonMedia)
            val name = executeAuthorized { token ->
                Request.Builder()
                    .url("$rpcBase/users/get_current_account")
                    .header("Authorization", "Bearer $token")
                    .post(emptyJson)
                    .build()
            }.use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext CloudConnectionResult(false, "HTTP ${resp.code}: ${raw.take(120)}")
                }
                val obj = JSONObject(raw)
                obj.optString("email").ifBlank {
                    obj.optJSONObject("name")?.optString("display_name").orEmpty()
                }.ifBlank { "Dropbox" }
            }
            val quota = getQuota()
            CloudConnectionResult(true, tr("Conectado", "Connected", "Conectado"), name, quota)
        } catch (t: Throwable) {
            CloudConnectionResult(false, t.message ?: "Dropbox error")
        }
    }

    override suspend fun getQuota(): CloudQuota? = withContext(Dispatchers.IO) {
        val emptyJson = "null".toRequestBody(jsonMedia)
        runCatching {
            executeAuthorized { token ->
                Request.Builder()
                    .url("$rpcBase/users/get_space_usage")
                    .header("Authorization", "Bearer $token")
                    .post(emptyJson)
                    .build()
            }.use { resp ->
                if (!resp.isSuccessful) return@use null
                val obj = JSONObject(resp.body?.string().orEmpty())
                val used = obj.optLong("used", -1L)
                val total = obj.optJSONObject("allocation")?.optLong("allocated", -1L) ?: -1L
                if (used >= 0L || total >= 0L) CloudQuota(used, total) else null
            }
        }.getOrNull()
    }

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        val dbxPath = toDbxPath(norm)
        val entries = mutableListOf<BackendEntry>()
        var cursor: String? = null
        var first = true

        while (first || cursor != null) {
            val url = if (first) "$rpcBase/files/list_folder" else "$rpcBase/files/list_folder/continue"
            val body = if (first) {
                JSONObject().apply {
                    put("path", dbxPath)
                    put("limit", 500)
                }.toString()
            } else {
                JSONObject().apply { put("cursor", cursor) }.toString()
            }
            first = false
            executeAuthorized { token ->
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .post(body.toRequestBody(jsonMedia))
                    .build()
            }.use { resp ->
                if (!resp.isSuccessful) throw IOException("Dropbox list HTTP ${resp.code}")
                val obj = JSONObject(resp.body?.string().orEmpty())
                val arr = obj.optJSONArray("entries") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val e = arr.getJSONObject(i)
                    val tag = e.optString(".tag")
                    val name = e.optString("name")
                    if (name.isBlank()) continue
                    val isDir = tag == "folder"
                    val size = if (isDir) -1L else e.optLong("size", -1L)
                    val mtime = parseIsoTime(e.optString("server_modified"))
                    entries += BackendEntry(
                        name = name,
                        path = CloudPaths.join(norm, name),
                        isDirectory = isDir,
                        size = size,
                        lastModified = mtime,
                    )
                }
                cursor = if (obj.optBoolean("has_more", false)) {
                    obj.optString("cursor").takeIf { it.isNotBlank() }
                } else {
                    null
                }
            }
        }
        entries
    }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext BackendEntry(name = "/", path = "/", isDirectory = true)
        val body = JSONObject().put("path", toDbxPath(norm)).toString()
        executeAuthorized { token ->
            Request.Builder()
                .url("$rpcBase/files/get_metadata")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
        }.use { resp ->
            if (!resp.isSuccessful) return@use null
            val e = JSONObject(resp.body?.string().orEmpty())
            val isDir = e.optString(".tag") == "folder"
            BackendEntry(
                name = e.optString("name", CloudPaths.nameOf(norm)),
                path = norm,
                isDirectory = isDir,
                size = if (isDir) -1L else e.optLong("size", -1L),
                lastModified = parseIsoTime(e.optString("server_modified")),
            )
        }
    }

    override suspend fun mkdir(path: String): Boolean = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext true
        val body = JSONObject().apply {
            put("path", toDbxPath(norm))
            put("autorename", false)
        }.toString()
        executeAuthorized { token ->
            Request.Builder()
                .url("$rpcBase/files/create_folder_v2")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
        }.use { it.isSuccessful || it.code == 409 }
    }

    override suspend fun rename(path: String, newPath: String): Boolean = move(path, newPath)

    override suspend fun move(srcPath: String, dstPath: String): Boolean = withContext(Dispatchers.IO) {
        val normSrc = CloudPaths.normalize(srcPath)
        val normDst = CloudPaths.normalize(dstPath)
        if (normSrc == "/" || normDst == "/") return@withContext false
        val body = JSONObject().apply {
            put("from_path", toDbxPath(normSrc))
            put("to_path", toDbxPath(normDst))
            put("autorename", false)
        }.toString()
        executeAuthorized { token ->
            Request.Builder()
                .url("$rpcBase/files/move_v2")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
        }.use { it.isSuccessful }
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext false
        val body = JSONObject().put("path", toDbxPath(norm)).toString()
        executeAuthorized { token ->
            Request.Builder()
                .url("$rpcBase/files/delete_v2")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
        }.use { it.isSuccessful }
    }

    override suspend fun openInputStream(path: String): InputStream? = withContext(Dispatchers.IO) {
        val norm = CloudPaths.normalize(path)
        if (norm == "/") return@withContext null
        val argHeader = escapeHeaderJson(JSONObject().put("path", toDbxPath(norm)).toString())
        val resp = executeAuthorized { token ->
            Request.Builder()
                .url("$contentBase/files/download")
                .header("Authorization", "Bearer $token")
                .header("Dropbox-API-Arg", argHeader)
                .post(ByteArray(0).toRequestBody(null))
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
        val dbxPath = toDbxPath(norm)

        ChunkedUploadOutputStream(
            chunkSize = 4 * 1024 * 1024,
            onSingleUpload = { data, len ->
                runBlocking {
                    val arg = escapeHeaderJson(
                        JSONObject().apply {
                            put("path", dbxPath)
                            put("mode", "overwrite")
                        }.toString(),
                    )
                    executeAuthorized { token ->
                        Request.Builder()
                            .url("$contentBase/files/upload")
                            .header("Authorization", "Bearer $token")
                            .header("Dropbox-API-Arg", arg)
                            .post(data.toRequestBody(octetsMedia, 0, len))
                            .build()
                    }.use { resp ->
                        if (!resp.isSuccessful) throw IOException("Dropbox upload HTTP ${resp.code}")
                    }
                }
            },
            onStartSession = {
                runBlocking {
                    val arg = escapeHeaderJson(JSONObject().put("close", false).toString())
                    executeAuthorized { token ->
                        Request.Builder()
                            .url("$contentBase/files/upload_session/start")
                            .header("Authorization", "Bearer $token")
                            .header("Dropbox-API-Arg", arg)
                            .post(ByteArray(0).toRequestBody(octetsMedia))
                            .build()
                    }.use { resp ->
                        if (!resp.isSuccessful) throw IOException("Dropbox session start HTTP ${resp.code}")
                        JSONObject(resp.body?.string().orEmpty()).optString("session_id")
                            .takeIf { it.isNotBlank() } ?: throw IOException("Missing Dropbox session_id")
                    }
                }
            },
            onUploadChunk = { sessionId, data, len, offset, isLast ->
                runBlocking {
                    val cursor = JSONObject().apply {
                        put("session_id", sessionId)
                        put("offset", offset)
                    }
                    if (!isLast) {
                        val arg = escapeHeaderJson(
                            JSONObject().apply {
                                put("cursor", cursor)
                                put("close", false)
                            }.toString(),
                        )
                        executeAuthorized { token ->
                            Request.Builder()
                                .url("$contentBase/files/upload_session/append_v2")
                                .header("Authorization", "Bearer $token")
                                .header("Dropbox-API-Arg", arg)
                                .post(data.toRequestBody(octetsMedia, 0, len))
                                .build()
                        }.use { resp ->
                            if (!resp.isSuccessful) throw IOException("Dropbox append HTTP ${resp.code}")
                        }
                    } else {
                        val commit = JSONObject().apply {
                            put("path", dbxPath)
                            put("mode", "overwrite")
                        }
                        val arg = escapeHeaderJson(
                            JSONObject().apply {
                                put("cursor", cursor)
                                put("commit", commit)
                            }.toString(),
                        )
                        executeAuthorized { token ->
                            Request.Builder()
                                .url("$contentBase/files/upload_session/finish")
                                .header("Authorization", "Bearer $token")
                                .header("Dropbox-API-Arg", arg)
                                .post(data.toRequestBody(octetsMedia, 0, len))
                                .build()
                        }.use { resp ->
                            if (!resp.isSuccessful) throw IOException("Dropbox finish HTTP ${resp.code}")
                        }
                    }
                }
            },
        )
    }

    private fun toDbxPath(norm: String): String = if (norm == "/") "" else norm

    /** O header Dropbox-API-Arg exige caracteres não-ASCII escapados em `\uXXXX`. */
    private fun escapeHeaderJson(raw: String): String = buildString(raw.length + 16) {
        for (ch in raw) {
            if (ch.code < 0x7F) {
                append(ch)
            } else {
                append(String.format(Locale.US, "\\u%04x", ch.code))
            }
        }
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
