// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.cloud

import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * Envolve o [InputStream] de um [Response] OkHttp garantindo que o [Response]
 * seja fechado quando o consumidor chamar `close()`.
 */
internal class ResponseBodyInputStream(
    private val response: Response,
    raw: InputStream,
) : FilterInputStream(raw) {
    private val closed = AtomicBoolean(false)
    override fun close() {
        if (closed.compareAndSet(false, true)) {
            try {
                super.close()
            } finally {
                runCatching { response.close() }
            }
        }
    }
}

/**
 * OutputStream em streaming via [PipedOutputStream] + thread leitora dedicada
 * (usado por WebDAV `PUT` para arquivos grandes sem estourar memória).
 * Qualquer exceção na thread de upload é propagada em `write()` / `close()`.
 */
internal class PipedUploadOutputStream(
    threadName: String,
    uploadAction: (InputStream) -> Unit,
) : OutputStream() {

    private val pipedIn = PipedInputStream(256 * 1024)
    private val pipedOut = PipedOutputStream(pipedIn)
    private val failure = AtomicReference<Throwable?>(null)
    private val closed = AtomicBoolean(false)

    private val worker: Thread = thread(start = true, isDaemon = true, name = threadName) {
        try {
            pipedIn.use { input -> uploadAction(input) }
        } catch (t: Throwable) {
            failure.compareAndSet(null, t)
            runCatching { pipedIn.close() }
        }
    }

    override fun write(b: Int) {
        checkError()
        try {
            pipedOut.write(b)
        } catch (e: IOException) {
            checkError()
            throw e
        }
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        checkError()
        try {
            pipedOut.write(b, off, len)
        } catch (e: IOException) {
            checkError()
            throw e
        }
    }

    override fun flush() {
        checkError()
        pipedOut.flush()
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            pipedOut.close()
        } finally {
            worker.join()
        }
        checkError()
    }

    private fun checkError() {
        failure.get()?.let { t ->
            if (t is IOException) throw t else throw IOException(t.message ?: "Upload failed", t)
        }
    }
}

/**
 * OutputStream em chunks fixos sem manter o arquivo inteiro em RAM:
 *  - Se o total enviado couber em `chunkSize`, executa `onSingleUpload` em `close()`.
 *  - Se passar de `chunkSize`, inicia uma sessão de upload e envia chunk por chunk
 *    com `isLast = false` durante `write()`, e o chunk final `isLast = true` em `close()`.
 */
internal class ChunkedUploadOutputStream(
    private val chunkSize: Int,
    private val onSingleUpload: (data: ByteArray, length: Int) -> Unit,
    private val onStartSession: () -> String,
    private val onUploadChunk: (sessionId: String, data: ByteArray, length: Int, offset: Long, isLast: Boolean) -> Unit,
    private val onFinishSession: ((sessionId: String, totalBytes: Long) -> Unit)? = null,
    private val onAbortSession: ((sessionId: String) -> Unit)? = null,
) : OutputStream() {

    private var buffer = ByteArray(chunkSize)
    private var filled = 0
    private var uploadedBytes = 0L
    private var sessionId: String? = null
    private var closed = false
    private var failed = false

    override fun write(b: Int) {
        write(byteArrayOf(b.toByte()), 0, 1)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        if (closed) throw IOException("Stream closed")
        if (len <= 0) return
        var pos = off
        var remaining = len
        while (remaining > 0) {
            // Descarrega um chunk completo apenas quando ainda há mais bytes vindo
            if (filled == chunkSize) {
                flushChunk(isLast = false)
            }
            val copy = minOf(remaining, chunkSize - filled)
            System.arraycopy(b, pos, buffer, filled, copy)
            filled += copy
            pos += copy
            remaining -= copy
        }
    }

    private fun flushChunk(isLast: Boolean) {
        val sid = sessionId ?: onStartSession().also { sessionId = it }
        try {
            onUploadChunk(sid, buffer, filled, uploadedBytes, isLast)
            uploadedBytes += filled
            filled = 0
        } catch (t: Throwable) {
            failed = true
            runCatching { onAbortSession?.invoke(sid) }
            if (t is IOException) throw t else throw IOException(t.message ?: "Chunk upload failed", t)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        if (failed) return
        try {
            val sid = sessionId
            if (sid == null) {
                onSingleUpload(buffer, filled)
            } else {
                if (filled > 0) {
                    onUploadChunk(sid, buffer, filled, uploadedBytes, true)
                    uploadedBytes += filled
                    filled = 0
                }
                onFinishSession?.invoke(sid, uploadedBytes)
            }
        } catch (t: Throwable) {
            sessionId?.let { runCatching { onAbortSession?.invoke(it) } }
            if (t is IOException) throw t else throw IOException(t.message ?: "Upload failed", t)
        } finally {
            buffer = ByteArray(0)
        }
    }
}

/**
 * Mantém arquivos pequenos em RAM (<= [smallThreshold]) e só faz spill para arquivo
 * temporário interno em `cacheDir` para arquivos grandes que exigem tamanho total
 * conhecido no handshake da API (ex.: OneDrive upload session).
 */
internal class TempSpillUploadOutputStream(
    private val cacheDir: File,
    private val smallThreshold: Int = 4 * 1024 * 1024,
    private val onSmallUpload: (data: ByteArray, length: Int) -> Unit,
    private val onLargeUpload: (tempFile: File) -> Unit,
) : OutputStream() {

    private var ramBuffer = ByteArray(minOf(smallThreshold, 64 * 1024))
    private var ramLen = 0
    private var tempFile: File? = null
    private var fileOut: FileOutputStream? = null
    private var closed = false

    override fun write(b: Int) {
        write(byteArrayOf(b.toByte()), 0, 1)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        if (closed) throw IOException("Stream closed")
        if (len <= 0) return
        val existingOut = fileOut
        if (existingOut != null) {
            existingOut.write(b, off, len)
            return
        }
        if (ramLen + len > smallThreshold) {
            spillToFile()
            fileOut!!.write(b, off, len)
            return
        }
        if (ramLen + len > ramBuffer.size) {
            val nextCap = maxOf(ramBuffer.size * 2, ramLen + len).coerceAtMost(smallThreshold)
            ramBuffer = ramBuffer.copyOf(nextCap)
        }
        System.arraycopy(b, off, ramBuffer, ramLen, len)
        ramLen += len
    }

    private fun spillToFile() {
        val dir = File(cacheDir, "cloud_upload_tmp").apply { mkdirs() }
        val f = File(dir, "up_${UUID.randomUUID()}.bin")
        val out = FileOutputStream(f)
        if (ramLen > 0) out.write(ramBuffer, 0, ramLen)
        ramBuffer = ByteArray(0)
        ramLen = 0
        tempFile = f
        fileOut = out
    }

    override fun close() {
        if (closed) return
        closed = true
        val tmp = tempFile
        val fOut = fileOut
        try {
            if (fOut != null && tmp != null) {
                fOut.flush()
                fOut.close()
                onLargeUpload(tmp)
            } else {
                onSmallUpload(ramBuffer, ramLen)
            }
        } catch (t: Throwable) {
            if (t is IOException) throw t else throw IOException(t.message ?: "Upload failed", t)
        } finally {
            runCatching { fOut?.close() }
            runCatching { tmp?.delete() }
            ramBuffer = ByteArray(0)
        }
    }
}
