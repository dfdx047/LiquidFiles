// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.adb

import com.dfdx047.liquidfiles.data.backend.ShellResult
import com.dfdx047.liquidfiles.data.backend.shq
import com.dfdx047.liquidfiles.ui.i18n.tr
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket

/**
 * Cliente puro Kotlin do protocolo ADB v1/v2 sobre TCP ou TLS 1.3 (`adbd`).
 * Suporta comandos síncronos (`execCommand`) e streams dedicados (`openReadStream` / `openWriteStream`).
 */
class AdbProtocolClient private constructor(
    private val socket: Socket,
    private val input: DataInputStream,
    private val output: OutputStream,
    private val maxData: Int,
) : Closeable {

    private val lock = Any()
    private val nextLocalId = AtomicInteger(1)
    @Volatile
    private var closed = false

    val isConnected: Boolean get() = !closed && socket.isConnected && !socket.isClosed

    fun execCommand(cmd: String, timeoutMs: Long = 25_000): ShellResult? = synchronized(lock) {
        if (!isConnected) return null
        val marker = "__LF_ADB_RC:"
        val wrapped = "$cmd; printf '\\n${marker}%d\\n' \$?"
        val execService = "exec:sh -c ${shq(wrapped)}\u0000"
        val res = runSingleStream(execService, timeoutMs, stripCr = false)
        if (res != null) return res

        // Fallback legado caso o daemon rejeite `exec:` (ex.: dispositivos muito antigos)
        val shellService = "shell:sh -c ${shq(wrapped)}\u0000"
        return runSingleStream(shellService, timeoutMs, stripCr = true)
    }

    private fun runSingleStream(service: String, timeoutMs: Long, stripCr: Boolean): ShellResult? {
        socket.soTimeout = timeoutMs.coerceIn(2_000L, 120_000L).toInt()
        val localId = nextLocalId.getAndIncrement()
        writePacket(output, A_OPEN, localId, 0, service.toByteArray(StandardCharsets.UTF_8))

        val sb = StringBuilder()
        var remoteId = 0
        var gotOkay = false

        while (true) {
            val pkt = readPacket(input) ?: throw IOException(
                tr("Conexão ADB encerrada", "ADB connection closed", "Conexión ADB cerrada"),
            )
            when (pkt.command) {
                A_OKAY -> {
                    if (pkt.arg1 == localId) {
                        remoteId = pkt.arg0
                        gotOkay = true
                    }
                }
                A_WRTE -> {
                    if (pkt.arg1 == localId) {
                        val ackRemote = if (remoteId != 0) remoteId else pkt.arg0
                        remoteId = ackRemote
                        writePacket(output, A_OKAY, localId, ackRemote, EMPTY)
                        val chunk = String(pkt.payload, StandardCharsets.UTF_8)
                        sb.append(if (stripCr) chunk.replace("\r", "") else chunk)
                    }
                }
                A_CLSE -> {
                    if (pkt.arg1 == localId || pkt.arg0 == remoteId) {
                        if (remoteId != 0) {
                            runCatching { writePacket(output, A_CLSE, localId, remoteId, EMPTY) }
                        }
                        if (!gotOkay && sb.isEmpty()) return null
                        break
                    }
                }
            }
        }

        val allLines = sb.toString().split('\n')
        var exitCode = 0
        val outLines = ArrayList<String>(allLines.size)
        for (line in allLines) {
            val idx = line.indexOf("__LF_ADB_RC:")
            if (idx >= 0) {
                val parsed = line.substring(idx + "__LF_ADB_RC:".length).trim().toIntOrNull()
                if (parsed != null) exitCode = parsed
                val prefix = line.substring(0, idx)
                if (prefix.isNotEmpty()) outLines += prefix
            } else {
                outLines += line
            }
        }
        while (outLines.isNotEmpty() && outLines.last().isEmpty()) {
            outLines.removeAt(outLines.lastIndex)
        }
        return ShellResult(code = exitCode, out = outLines, err = "")
    }

    override fun close() {
        closed = true
        runCatching { socket.close() }
    }

    private data class AdbPacket(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray,
    )

    companion object {
        private const val A_CNXN = 0x4e584e43
        private const val A_AUTH = 0x48545541
        private const val A_OPEN = 0x4e45504f
        private const val A_OKAY = 0x59414b4f
        private const val A_CLSE = 0x45534c43
        private const val A_WRTE = 0x45545257

        private const val AUTH_TOKEN = 1
        private const val AUTH_SIGNATURE = 2
        private const val AUTH_RSAPUBLICKEY = 3

        private const val ADB_VERSION = 0x01000001
        private const val DEFAULT_MAX_DATA = 256 * 1024
        private val EMPTY = ByteArray(0)

        fun connect(
            host: String,
            port: Int,
            useTls: Boolean,
            keys: AdbCryptoKeys,
            timeoutMs: Long = 15_000,
        ): AdbProtocolClient {
            val rawSocket = Socket()
            rawSocket.connect(InetSocketAddress(host, port), 5_000)
            rawSocket.soTimeout = timeoutMs.toInt()
            val socket: Socket = if (useTls) {
                val ssl = keys.createSslSocketFactory().createSocket(rawSocket, host, port, true) as SSLSocket
                ssl.useClientMode = true
                ssl.startHandshake()
                ssl
            } else {
                rawSocket
            }

            val input = DataInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val banner = "host::features=shell_v2,cmd,stat_v2\u0000".toByteArray(StandardCharsets.UTF_8)
            writePacket(output, A_CNXN, ADB_VERSION, DEFAULT_MAX_DATA, banner)

            var triedSignature = false
            var sentPubKey = false
            // Aguarda mais tempo caso o diálogo "Permitir depuração" apareça para o usuário
            while (true) {
                val pkt = readPacket(input) ?: throw IOException(
                    tr("Handshake ADB encerrado pelo daemon", "ADB handshake closed by daemon", "Handshake ADB cerrado por el daemon"),
                )
                when (pkt.command) {
                    A_CNXN -> {
                        val negotiated = minOf(pkt.arg1.coerceAtLeast(4096), DEFAULT_MAX_DATA)
                        return AdbProtocolClient(socket, input, output, negotiated)
                    }
                    A_AUTH -> {
                        if (pkt.arg0 == AUTH_TOKEN) {
                            if (!triedSignature) {
                                triedSignature = true
                                val sig = keys.signToken(pkt.payload)
                                writePacket(output, A_AUTH, AUTH_SIGNATURE, 0, sig)
                            } else if (!sentPubKey) {
                                sentPubKey = true
                                socket.soTimeout = 30_000
                                writePacket(output, A_AUTH, AUTH_RSAPUBLICKEY, 0, keys.adbPublicKeyBytes())
                            } else {
                                socket.close()
                                throw IOException(
                                    tr(
                                        "Autorização ADB recusada pelo dispositivo",
                                        "ADB authorization denied by device",
                                        "Autorización ADB rechazada por el dispositivo",
                                    ),
                                )
                            }
                        }
                    }
                    else -> {
                        // Ignora outros pacotes até concluir CNXN
                    }
                }
            }
        }

        /** Abre stream dedicado de leitura de arquivo via `exec:cat -- <path>`. */
        fun openReadStream(
            host: String,
            port: Int,
            useTls: Boolean,
            keys: AdbCryptoKeys,
            path: String,
        ): InputStream? {
            val client = runCatching { connect(host, port, useTls, keys, 12_000) }.getOrNull() ?: return null
            val pipeOut = PipedOutputStream()
            val pipeIn = PipedInputStream(pipeOut, 64 * 1024)
            val localId = client.nextLocalId.getAndIncrement()
            val readerThread = Thread {
                try {
                    client.socket.soTimeout = 30_000
                    val svc = "exec:cat -- ${shq(path)}\u0000".toByteArray(StandardCharsets.UTF_8)
                    writePacket(client.output, A_OPEN, localId, 0, svc)
                    var remoteId = 0
                    while (true) {
                        val pkt = readPacket(client.input) ?: break
                        when (pkt.command) {
                            A_OKAY -> if (pkt.arg1 == localId) remoteId = pkt.arg0
                            A_WRTE -> if (pkt.arg1 == localId) {
                                val rId = if (remoteId != 0) remoteId else pkt.arg0
                                remoteId = rId
                                writePacket(client.output, A_OKAY, localId, rId, EMPTY)
                                if (pkt.payload.isNotEmpty()) {
                                    pipeOut.write(pkt.payload)
                                }
                            }
                            A_CLSE -> if (pkt.arg1 == localId || pkt.arg0 == remoteId) {
                                if (remoteId != 0) {
                                    runCatching { writePacket(client.output, A_CLSE, localId, remoteId, EMPTY) }
                                }
                                break
                            }
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    runCatching { pipeOut.close() }
                    client.close()
                }
            }
            readerThread.isDaemon = true
            readerThread.start()

            return object : java.io.FilterInputStream(pipeIn) {
                override fun close() {
                    runCatching { super.close() }
                    client.close()
                }
            }
        }

        /** Abre stream dedicado de escrita de arquivo via `exec:sh -c cat > <path>`. */
        fun openWriteStream(
            host: String,
            port: Int,
            useTls: Boolean,
            keys: AdbCryptoKeys,
            path: String,
            append: Boolean,
        ): OutputStream? {
            val client = runCatching { connect(host, port, useTls, keys, 12_000) }.getOrNull() ?: return null
            return try {
                client.socket.soTimeout = 30_000
                val localId = client.nextLocalId.getAndIncrement()
                val redirect = if (append) ">>" else ">"
                val svc = "exec:sh -c ${shq("cat $redirect ${shq(path)}")}\u0000".toByteArray(StandardCharsets.UTF_8)
                writePacket(client.output, A_OPEN, localId, 0, svc)
                var remoteId = 0
                while (true) {
                    val pkt = readPacket(client.input) ?: throw IOException(
                        tr("Stream de escrita ADB falhou", "ADB write stream failed", "Error en el flujo de escritura ADB"),
                    )
                    if (pkt.command == A_OKAY && pkt.arg1 == localId) {
                        remoteId = pkt.arg0
                        break
                    } else if (pkt.command == A_CLSE && pkt.arg1 == localId) {
                        throw IOException(
                            tr(
                                "Daemon ADB recusou escrita em $path",
                                "ADB daemon refused writing to $path",
                                "El daemon ADB rechazó la escritura en $path",
                            ),
                        )
                    }
                }
                val chunkMax = client.maxData.coerceAtLeast(4096)
                object : OutputStream() {
                    private val singleByte = ByteArray(1)
                    private var streamClosed = false

                    override fun write(b: Int) {
                        singleByte[0] = b.toByte()
                        write(singleByte, 0, 1)
                    }

                    override fun write(b: ByteArray, off: Int, len: Int) {
                        if (streamClosed) throw IOException(tr("Stream fechado", "Stream closed", "Flujo cerrado"))
                        var pos = off
                        var rem = len
                        while (rem > 0) {
                            val step = minOf(rem, chunkMax)
                            val chunk = b.copyOfRange(pos, pos + step)
                            writePacket(client.output, A_WRTE, localId, remoteId, chunk)
                            while (true) {
                                val ack = readPacket(client.input) ?: throw IOException(
                                    tr("Conexão ADB perdida", "ADB connection lost", "Conexión ADB perdida"),
                                )
                                if (ack.command == A_OKAY && ack.arg1 == localId) break
                                if (ack.command == A_CLSE && ack.arg1 == localId) {
                                    throw IOException(
                                        tr(
                                            "Stream de escrita fechado remotamente",
                                            "Write stream closed remotely",
                                            "Flujo de escritura cerrado remotamente",
                                        ),
                                    )
                                }
                            }
                            pos += step
                            rem -= step
                        }
                    }

                    override fun close() {
                        if (streamClosed) return
                        streamClosed = true
                        runCatching { writePacket(client.output, A_CLSE, localId, remoteId, EMPTY) }
                        client.close()
                    }
                }
            } catch (_: Exception) {
                client.close()
                null
            }
        }

        private fun writePacket(out: OutputStream, command: Int, arg0: Int, arg1: Int, payload: ByteArray) {
            var sum = 0
            for (b in payload) sum += b.toInt() and 0xFF
            val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            header.putInt(command)
            header.putInt(arg0)
            header.putInt(arg1)
            header.putInt(payload.size)
            header.putInt(sum)
            header.putInt(command xor -1)
            synchronized(out) {
                out.write(header.array())
                if (payload.isNotEmpty()) out.write(payload)
                out.flush()
            }
        }

        private fun readPacket(input: DataInputStream): AdbPacket? {
            val headerBytes = ByteArray(24)
            try {
                input.readFully(headerBytes)
            } catch (_: Exception) {
                return null
            }
            val bb = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
            val cmd = bb.int
            val arg0 = bb.int
            val arg1 = bb.int
            val len = bb.int
            bb.int // check
            val magic = bb.int
            if (cmd xor -1 != magic || len < 0 || len > 16 * 1024 * 1024) return null
            val payload = ByteArray(len)
            if (len > 0) {
                try {
                    input.readFully(payload)
                } catch (_: Exception) {
                    return null
                }
            }
            return AdbPacket(cmd, arg0, arg1, payload)
        }
    }
}
