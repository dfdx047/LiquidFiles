// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.network

import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.FileBackend
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPFile
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import org.apache.commons.net.util.TrustManagerUtils
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Backend FTP / FTPS baseado em Apache Commons Net com modo passivo,
 * codificação UTF-8, transferência binária e reconexão automática.
 */
class FtpFileBackend(val server: NetworkServer) : FileBackend {

    override val mode: BackendMode = BackendMode.FTP
    override val displayName: String
        get() = server.name.ifBlank { server.host }

    private val lock = Any()
    private var ftpClient: FTPClient? = null

    private fun normalizeFtpPath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        return "/" + trimmed.trim('/')
    }

    private fun joinChild(parent: String, name: String): String {
        val p = normalizeFtpPath(parent)
        return if (p == "/") "/$name" else "$p/$name"
    }

    private fun ensureConnected(): FTPClient = synchronized(lock) {
        val existing = ftpClient
        if (existing != null && existing.isConnected && runCatching { existing.sendNoOp() }.getOrDefault(false)) {
            return existing
        }
        closeLocked()
        val client: FTPClient = if (server.protocol == NetworkProtocol.FTPS) {
            FTPSClient("TLS", false).apply {
                trustManager = TrustManagerUtils.getAcceptAllTrustManager()
            }
        } else {
            FTPClient()
        }
        client.controlEncoding = "UTF-8"
        client.connectTimeout = 10_000
        client.defaultTimeout = 15_000
        client.setDataTimeout(Duration.ofSeconds(20))
        try {
            client.connect(server.host.trim(), server.port)
            if (!FTPReply.isPositiveCompletion(client.replyCode)) {
                throw IOException(
                    tr(
                        "FTP recusou conexão (código ${client.replyCode})",
                        "FTP refused connection (code ${client.replyCode})",
                        "FTP rechazó la conexión (código ${client.replyCode})",
                    ),
                )
            }
            val user = if (server.anonymous || server.username.isBlank()) "anonymous" else server.username
            val pass = if (server.anonymous || server.username.isBlank()) "anonymous@liquidfiles" else server.password
            if (!client.login(user, pass)) {
                throw IOException(
                    tr(
                        "Falha na autenticação FTP para $user",
                        "FTP authentication failed for $user",
                        "Error de autenticación FTP para $user",
                    ),
                )
            }
            if (client is FTPSClient) {
                runCatching {
                    client.execPBSZ(0)
                    client.execPROT("P")
                }
            }
            client.enterLocalPassiveMode()
            client.setFileType(FTP.BINARY_FILE_TYPE)
            ftpClient = client
            client
        } catch (t: Throwable) {
            runCatching {
                if (client.isConnected) client.disconnect()
            }
            closeLocked()
            throw t
        }
    }

    suspend fun testConnection(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val client = ensureConnected()
            val base = normalizeFtpPath(server.basePath)
            client.listFiles(base)
            Unit
        }
    }

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val client = ensureConnected()
            val dir = normalizeFtpPath(path)
            val entries = runCatching { client.listFiles(dir) }.getOrElse { emptyArray() }
            entries.mapNotNull { f ->
                val name = f.name ?: return@mapNotNull null
                if (name == "." || name == "..") return@mapNotNull null
                ftpFileToEntry(f, joinChild(dir, name))
            }
        }
    }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val client = ensureConnected()
            val norm = normalizeFtpPath(path)
            if (norm == "/") {
                return@withContext BackendEntry(name = "/", path = "/", isDirectory = true)
            }
            val parent = norm.substringBeforeLast('/').ifEmpty { "/" }
            val name = norm.substringAfterLast('/')
            val match = runCatching { client.listFiles(parent) }.getOrNull()
                ?.firstOrNull { it.name == name }
            if (match != null) {
                return@withContext ftpFileToEntry(match, norm)
            }
            // Fallback: mlistFile ou mudança de diretório
            val mlist = runCatching { client.mlistFile(norm) }.getOrNull()
            if (mlist != null) {
                return@withContext ftpFileToEntry(mlist, norm)
            }
            val isDir = runCatching {
                val prev = client.printWorkingDirectory()
                val ok = client.changeWorkingDirectory(norm)
                if (ok && prev != null) client.changeWorkingDirectory(prev)
                ok
            }.getOrDefault(false)
            if (isDir) BackendEntry(name = name, path = norm, isDirectory = true) else null
        }
    }

    override suspend fun exists(path: String): Boolean = stat(path) != null

    override suspend fun mkdir(path: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val client = ensureConnected()
            val norm = normalizeFtpPath(path)
            if (norm == "/") return@withContext true
            runCatching {
                val parts = norm.trim('/').split('/').filter { it.isNotBlank() }
                var acc = ""
                for (part in parts) {
                    acc = "$acc/$part"
                    client.makeDirectory(acc)
                }
                true
            }.getOrDefault(false)
        }
    }

    override suspend fun createFile(path: String, mime: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val client = ensureConnected()
            val norm = normalizeFtpPath(path)
            runCatching {
                client.storeFile(norm, ByteArrayInputStream(ByteArray(0)))
            }.getOrDefault(false)
        }
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val client = ensureConnected()
            deleteRecursive(client, normalizeFtpPath(path))
        }
    }

    private fun deleteRecursive(client: FTPClient, norm: String): Boolean {
        if (norm == "/") return false
        if (runCatching { client.deleteFile(norm) }.getOrDefault(false)) return true
        val children = runCatching { client.listFiles(norm) }.getOrDefault(emptyArray())
        for (child in children) {
            val name = child.name ?: continue
            if (name == "." || name == "..") continue
            val childPath = joinChild(norm, name)
            if (child.isDirectory) {
                deleteRecursive(client, childPath)
            } else {
                runCatching { client.deleteFile(childPath) }
            }
        }
        return runCatching { client.removeDirectory(norm) }.getOrDefault(false)
    }

    override suspend fun rename(path: String, newPath: String): Boolean = move(path, newPath)

    override suspend fun copy(src: String, dst: String): Boolean = withContext(Dispatchers.IO) {
        val entry = stat(src) ?: return@withContext false
        if (entry.isDirectory) {
            if (!mkdir(dst)) return@withContext false
            list(src).all { child ->
                val dstChild = joinChild(dst, child.name)
                copy(child.path, dstChild)
            }
        } else {
            val inp = openInputStream(src) ?: return@withContext false
            val out = openOutputStream(dst, append = false) ?: run {
                runCatching { inp.close() }
                return@withContext false
            }
            runCatching {
                inp.use { i -> out.use { o -> i.copyTo(o, 64 * 1024) } }
                true
            }.getOrDefault(false)
        }
    }

    override suspend fun move(srcPath: String, dstPath: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val client = ensureConnected()
            val src = normalizeFtpPath(srcPath)
            val dst = normalizeFtpPath(dstPath)
            runCatching { client.rename(src, dst) }.getOrDefault(false)
        }
    }

    override suspend fun openInputStream(path: String): InputStream? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val client = ensureConnected()
            val norm = normalizeFtpPath(path)
            val raw = runCatching { client.retrieveFileStream(norm) }.getOrNull()
                ?: return@withContext null
            val closed = AtomicBoolean(false)
            object : FilterInputStream(raw) {
                override fun close() {
                    if (closed.compareAndSet(false, true)) {
                        try {
                            super.close()
                        } finally {
                            synchronized(lock) {
                                runCatching { client.completePendingCommand() }
                            }
                        }
                    }
                }
            }
        }
    }

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val client = ensureConnected()
            val norm = normalizeFtpPath(path)
            val raw = runCatching {
                if (append) client.appendFileStream(norm) else client.storeFileStream(norm)
            }.getOrNull() ?: return@withContext null
            val closed = AtomicBoolean(false)
            object : FilterOutputStream(raw) {
                override fun write(b: ByteArray, off: Int, len: Int) {
                    out.write(b, off, len)
                }

                override fun close() {
                    if (closed.compareAndSet(false, true)) {
                        try {
                            super.close()
                        } finally {
                            synchronized(lock) {
                                runCatching { client.completePendingCommand() }
                            }
                        }
                    }
                }
            }
        }
    }

    override suspend fun chmod(path: String, octal: String, recursive: Boolean): Boolean = false

    override suspend fun chown(path: String, owner: String, group: String, recursive: Boolean): Boolean = false

    override suspend fun remountRw(): Boolean = false

    override fun close() {
        synchronized(lock) {
            closeLocked()
        }
    }

    private fun closeLocked() {
        val c = ftpClient
        ftpClient = null
        if (c != null) {
            runCatching {
                if (c.isConnected) {
                    c.logout()
                    c.disconnect()
                }
            }
        }
    }

    private fun ftpFileToEntry(f: FTPFile, fullPath: String): BackendEntry = BackendEntry(
        name = f.name,
        path = fullPath,
        isDirectory = f.isDirectory,
        isSymlink = f.isSymbolicLink,
        symlinkTarget = if (f.isSymbolicLink) f.link else null,
        size = if (f.isDirectory) -1L else f.size,
        lastModified = f.timestamp?.timeInMillis ?: -1L,
    )
}
