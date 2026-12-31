// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.network

import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.FileBackend
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.protocol.commons.EnumWithValue
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.EnumSet
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Backend SMB2/SMB3 via SMBJ para pastas compartilhadas na rede local
 * (Windows, macOS, Linux Samba, NAS).
 */
class SmbFileBackend(val server: NetworkServer) : FileBackend {

    override val mode: BackendMode = BackendMode.SMB
    override val displayName: String
        get() = server.name.ifBlank { server.host }

    private val lock = Any()
    private var client: SMBClient? = null
    private var connection: Connection? = null
    private var session: Session? = null
    private var diskShare: DiskShare? = null

    private fun toSmbPath(path: String): String =
        path.trim().trim('/').replace('/', '\\')

    private fun toLogicalPath(parent: String, name: String): String {
        val cleanParent = parent.trim().trim('/')
        return if (cleanParent.isEmpty()) name else "$cleanParent/$name"
    }

    private fun ensureShare(): DiskShare = synchronized(lock) {
        val existing = diskShare
        if (existing != null && existing.isConnected && connection?.isConnected == true) {
            return existing
        }
        closeLocked()
        val shareName = server.shareName.trim().trim('/', '\\')
        if (shareName.isEmpty()) {
            error(
                tr(
                    "Informe o nome do compartilhamento SMB (ex.: Users ou Public)",
                    "Enter the SMB share name (e.g. Users or Public)",
                    "Ingresa el nombre del recurso compartido SMB (ej.: Users o Public)",
                ),
            )
        }
        val config = SmbConfig.builder()
            .withTimeout(15, TimeUnit.SECONDS)
            .withSoTimeout(20, TimeUnit.SECONDS)
            .build()
        val c = SMBClient(config)
        try {
            val conn = c.connect(server.host.trim(), server.port)
            val auth = if (server.anonymous || server.username.isBlank()) {
                AuthenticationContext.anonymous()
            } else {
                AuthenticationContext(server.username, server.password.toCharArray(), null)
            }
            val sess = conn.authenticate(auth)
            val share = sess.connectShare(shareName) as? DiskShare
                ?: error(
                    tr(
                        "Compartilhamento \"$shareName\" não é um diretório SMB válido",
                        "Share \"$shareName\" is not a valid SMB directory",
                        "El recurso compartido \"$shareName\" no es un directorio SMB válido",
                    ),
                )
            client = c
            connection = conn
            session = sess
            diskShare = share
            share
        } catch (t: Throwable) {
            runCatching { c.close() }
            closeLocked()
            throw t
        }
    }

    suspend fun testConnection(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val share = ensureShare()
            share.list(toSmbPath(server.basePath))
            Unit
        }
    }

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val share = ensureShare()
            val smbPath = toSmbPath(path)
            share.list(smbPath).mapNotNull { info ->
                val name = info.fileName ?: return@mapNotNull null
                if (name == "." || name == "..") return@mapNotNull null
                val isDir = EnumWithValue.EnumUtils.isSet(
                    info.fileAttributes,
                    FileAttributes.FILE_ATTRIBUTE_DIRECTORY,
                )
                BackendEntry(
                    name = name,
                    path = toLogicalPath(path, name),
                    isDirectory = isDir,
                    size = if (isDir) -1L else info.endOfFile,
                    lastModified = info.lastWriteTime.toEpochMillis(),
                    createdAt = info.creationTime.toEpochMillis(),
                )
            }
        }
    }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val share = ensureShare()
            val smbPath = toSmbPath(path)
            if (smbPath.isEmpty()) {
                return@withContext BackendEntry(
                    name = server.shareName.ifBlank { displayName },
                    path = "",
                    isDirectory = true,
                )
            }
            val existsFile = runCatching { share.fileExists(smbPath) }.getOrDefault(false)
            val existsDir = runCatching { share.folderExists(smbPath) }.getOrDefault(false)
            if (!existsFile && !existsDir) return@withContext null
            val info = runCatching { share.getFileInformation(smbPath) }.getOrNull()
            val isDir = info?.standardInformation?.isDirectory ?: existsDir
            val name = smbPath.substringAfterLast('\\')
            BackendEntry(
                name = name,
                path = path.trim().trim('/'),
                isDirectory = isDir,
                size = if (isDir) -1L else (info?.standardInformation?.endOfFile ?: -1L),
                lastModified = info?.basicInformation?.lastWriteTime?.toEpochMillis() ?: -1L,
                createdAt = info?.basicInformation?.creationTime?.toEpochMillis(),
            )
        }
    }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val share = ensureShare()
            val smbPath = toSmbPath(path)
            if (smbPath.isEmpty()) true
            else runCatching { share.fileExists(smbPath) || share.folderExists(smbPath) }.getOrDefault(false)
        }
    }

    override suspend fun mkdir(path: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val share = ensureShare()
            val smbPath = toSmbPath(path)
            if (smbPath.isEmpty()) return@withContext true
            runCatching {
                val parts = smbPath.split('\\').filter { it.isNotBlank() }
                var acc = ""
                for (part in parts) {
                    acc = if (acc.isEmpty()) part else "$acc\\$part"
                    if (!share.folderExists(acc)) {
                        share.mkdir(acc)
                    }
                }
                true
            }.getOrDefault(false)
        }
    }

    override suspend fun createFile(path: String, mime: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val share = ensureShare()
            val smbPath = toSmbPath(path)
            if (smbPath.isEmpty()) return@withContext false
            runCatching {
                share.openFile(
                    smbPath,
                    EnumSet.of(AccessMask.GENERIC_WRITE, AccessMask.GENERIC_READ),
                    EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_CREATE,
                    null,
                ).close()
                true
            }.getOrDefault(false)
        }
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val share = ensureShare()
            val smbPath = toSmbPath(path)
            if (smbPath.isEmpty()) return@withContext false
            runCatching {
                if (share.folderExists(smbPath)) {
                    share.rmdir(smbPath, true)
                } else {
                    share.rm(smbPath)
                }
                true
            }.getOrDefault(false)
        }
    }

    override suspend fun rename(path: String, newPath: String): Boolean = move(path, newPath)

    override suspend fun copy(src: String, dst: String): Boolean = withContext(Dispatchers.IO) {
        val entry = stat(src) ?: return@withContext false
        if (entry.isDirectory) {
            if (!mkdir(dst)) return@withContext false
            list(src).all { child ->
                val dstChild = toLogicalPath(dst, child.name)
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
            val share = ensureShare()
            val oldSmb = toSmbPath(srcPath)
            val newSmb = toSmbPath(dstPath)
            if (oldSmb.isEmpty() || newSmb.isEmpty()) return@withContext false
            runCatching {
                share.open(
                    oldSmb,
                    EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_WRITE, AccessMask.SYNCHRONIZE),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null,
                ).use { diskEntry ->
                    diskEntry.rename(newSmb, true)
                }
                true
            }.getOrDefault(false)
        }
    }

    override suspend fun openInputStream(path: String): InputStream? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val share = ensureShare()
            val smbPath = toSmbPath(path)
            if (smbPath.isEmpty()) return@withContext null
            runCatching {
                val smbFile: SmbFile = share.openFile(
                    smbPath,
                    EnumSet.of(AccessMask.GENERIC_READ),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null,
                )
                val raw = smbFile.inputStream
                val closed = AtomicBoolean(false)
                object : FilterInputStream(raw) {
                    override fun close() {
                        if (closed.compareAndSet(false, true)) {
                            try {
                                super.close()
                            } finally {
                                runCatching { smbFile.close() }
                            }
                        }
                    }
                }
            }.getOrNull()
        }
    }

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val share = ensureShare()
            val smbPath = toSmbPath(path)
            if (smbPath.isEmpty()) return@withContext null
            runCatching {
                val disposition = if (append) {
                    SMB2CreateDisposition.FILE_OPEN_IF
                } else {
                    SMB2CreateDisposition.FILE_OVERWRITE_IF
                }
                val smbFile: SmbFile = share.openFile(
                    smbPath,
                    EnumSet.of(AccessMask.GENERIC_WRITE, AccessMask.GENERIC_READ),
                    EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                    SMB2ShareAccess.ALL,
                    disposition,
                    null,
                )
                val raw = smbFile.outputStream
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
                                runCatching { smbFile.close() }
                            }
                        }
                    }
                }
            }.getOrNull()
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
        runCatching { diskShare?.close() }
        runCatching { session?.close() }
        runCatching { connection?.close() }
        runCatching { client?.close() }
        diskShare = null
        session = null
        connection = null
        client = null
    }
}
