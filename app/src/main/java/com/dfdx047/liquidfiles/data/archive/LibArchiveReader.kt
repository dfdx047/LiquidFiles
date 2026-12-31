// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.archive

import com.dfdx047.liquidfiles.ui.i18n.tr
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Leitura via **libarchive** (JNI, `me.zhanghai.android.libarchive`) para os
 * formatos sem implementação JVM viável: **RAR (v4 e RAR5)** e **.tar.zst**.
 *
 * - Listagem e extração em streaming (buffer direto de 1 MB, sem cópias extras).
 * - Senha: libarchive aceita passphrase para ZIP; RAR criptografado não é
 *   suportado pela libarchive — reportado como [SecurityException] com
 *   mensagem clara para a UI.
 * - Carregamento protegido: se a biblioteca nativa não puder ser carregada
 *   (ex.: kernel com páginas de 16 KB), [isAvailable] = false e as chamadas
 *   lançam [UnsupportedOperationException] com mensagem amigável.
 */
/** Operação impossível por limitação do formato/biblioteca (mensagem pronta para a UI). */
class ArchiveUnsupportedException(message: String, cause: Throwable? = null) : IOException(message, cause)

object LibArchiveReader {

    private const val BUFFER_SIZE = 1024 * 1024
    private const val BLOCK_SIZE = 64 * 1024L

    val isAvailable: Boolean by lazy {
        runCatching {
            val a = Archive.readNew()
            Archive.readFree(a)
            true
        }.getOrElse { false }
    }

    private fun ensureAvailable() {
        if (!isAvailable) throw UnsupportedOperationException(
            tr(
                "O leitor nativo (libarchive) não pôde ser carregado neste dispositivo.",
                "The native reader (libarchive) could not be loaded on this device.",
                "El lector nativo (libarchive) no se pudo cargar en este dispositivo.",
            ),
        )
    }

    private inline fun <T> withArchive(file: File, password: String?, block: (Long) -> T): T {
        ensureAvailable()
        val archive = Archive.readNew()
        try {
            Archive.readSupportFilterAll(archive)
            Archive.readSupportFormatAll(archive)
            if (!password.isNullOrEmpty()) Archive.readAddPassphrase(archive, password.toByteArray(Charsets.UTF_8))
            Archive.readOpenFileName(archive, file.absolutePath.toByteArray(Charsets.UTF_8), BLOCK_SIZE)
            return block(archive)
        } catch (e: ArchiveException) {
            throw translate(e)
        } finally {
            runCatching { Archive.readFree(archive) }
        }
    }

    private fun encryptedUnsupported(cause: Throwable? = null) = ArchiveUnsupportedException(
        tr(
            "RAR criptografado (com senha) não é suportado: a biblioteca de descompactação não implementa a criptografia do RAR.",
            "Encrypted (password-protected) RAR is not supported: the decompression library does not implement RAR encryption.",
            "RAR cifrado (con contraseña) no es compatible: la biblioteca de descompresión no implementa el cifrado de RAR.",
        ),
        cause,
    )

    /**
     * Erros de criptografia viram [ArchiveUnsupportedException] (mensagem
     * clara, sem diálogo de senha — a libarchive não decifra RAR); o resto
     * vira [IOException] com a mensagem original.
     */
    private fun translate(e: ArchiveException): Exception {
        val msg = e.message.orEmpty()
        return if (msg.contains("passphrase", true) || msg.contains("encrypt", true) || msg.contains("password", true)) {
            encryptedUnsupported(e)
        } else {
            IOException(msg.ifBlank { "libarchive error ${e.code}" }, e)
        }
    }

    private fun entryPath(entry: Long): String {
        val utf = runCatching { ArchiveEntry.pathnameUtf8(entry) }.getOrNull()
        val raw = utf ?: ArchiveEntry.pathname(entry)?.toString(Charsets.UTF_8).orEmpty()
        return raw.replace('\\', '/').trimStart('/')
    }

    private fun entryInfo(entry: Long): ArchiveEntryInfo {
        val path = entryPath(entry)
        val isDir = (ArchiveEntry.filetype(entry) and ArchiveEntry.AE_IFMT) == ArchiveEntry.AE_IFDIR ||
            path.endsWith("/")
        val size = if (ArchiveEntry.sizeIsSet(entry)) ArchiveEntry.size(entry) else -1L
        val mtime = if (ArchiveEntry.mtimeIsSet(entry)) ArchiveEntry.mtime(entry) * 1000L else 0L
        return ArchiveEntryInfo(
            path = if (isDir) path.trimEnd('/') + "/" else path,
            name = path.trimEnd('/').substringAfterLast('/'),
            sizeBytes = if (isDir) 0L else size.coerceAtLeast(0L),
            compressedSizeBytes = -1L,
            isDirectory = isDir,
            lastModified = mtime,
            isEncrypted = runCatching { ArchiveEntry.isEncrypted(entry) }.getOrDefault(false),
        )
    }

    fun list(file: File, password: String?): List<ArchiveEntryInfo> = withArchive(file, password) { a ->
        val out = ArrayList<ArchiveEntryInfo>()
        while (true) {
            val entry = Archive.readNextHeader(a)
            if (entry == 0L) break
            val info = entryInfo(entry)
            if (info.path.isNotBlank()) out += info
            Archive.readDataSkip(a)
        }
        out
    }

    /**
     * Lê todos os dados sem gravar (verificação de integridade). Retorna as entradas.
     * Lança em caso de dados corrompidos ou senha inválida.
     */
    fun verify(file: File, password: String?, onBytes: (String, Long) -> Boolean): List<ArchiveEntryInfo> =
        withArchive(file, password) { a ->
            val out = ArrayList<ArchiveEntryInfo>()
            val buffer = ByteBuffer.allocateDirect(BUFFER_SIZE)
            while (true) {
                val entry = Archive.readNextHeader(a)
                if (entry == 0L) break
                val info = entryInfo(entry)
                out += info
                if (info.isDirectory) continue
                while (true) {
                    buffer.clear()
                    Archive.readData(a, buffer)
                    val n = buffer.position()
                    if (n <= 0) break
                    if (!onBytes(info.path, n.toLong())) throw kotlinx.coroutines.CancellationException()
                }
            }
            out
        }

    /**
     * Extrai tudo para [dest]. [resolve] aplica a proteção Zip Slip;
     * [skip] permite retomar (journal); [onBytes] reporta progresso e
     * retorna `false` para cancelar; [onEntryDone] marca entradas concluídas.
     */
    fun extract(
        file: File,
        password: String?,
        dest: File,
        resolve: (File, String) -> File,
        skip: (String) -> Boolean,
        onBytes: (String, Long) -> Boolean,
        onEntryDone: (String) -> Unit,
    ) = withArchive(file, password) { a ->
        val buffer = ByteBuffer.allocateDirect(BUFFER_SIZE)
        val heap = ByteArray(BUFFER_SIZE)
        while (true) {
            val entry = Archive.readNextHeader(a)
            if (entry == 0L) break
            val info = entryInfo(entry)
            if (info.path.isBlank()) continue
            val target = resolve(dest, info.path)
            if (info.isDirectory) {
                target.mkdirs()
                continue
            }
            if (skip(info.path)) {
                Archive.readDataSkip(a)
                continue
            }
            val fileType = ArchiveEntry.filetype(entry) and ArchiveEntry.AE_IFMT
            if (fileType == ArchiveEntry.AE_IFLNK) {
                // Symlinks de arquivos não confiáveis não são recriados (segurança).
                Archive.readDataSkip(a)
                continue
            }
            if (info.isEncrypted) throw encryptedUnsupported()
            target.parentFile?.mkdirs()
            FileOutputStream(target).use { fos ->
                val ch = fos.channel
                while (true) {
                    buffer.clear()
                    Archive.readData(a, buffer)
                    val n = buffer.position()
                    if (n <= 0) break
                    buffer.flip()
                    if (ch != null) {
                        while (buffer.hasRemaining()) ch.write(buffer)
                    } else {
                        buffer.get(heap, 0, n)
                        fos.write(heap, 0, n)
                    }
                    if (!onBytes(info.path, n.toLong())) throw kotlinx.coroutines.CancellationException()
                }
            }
            if (info.lastModified > 0L) target.setLastModified(info.lastModified)
            onEntryDone(info.path)
        }
    }

    /** Extrai uma única entrada ([wantedNormalizedPath]) de RAR / `.tar.zst` para [outFile]. */
    fun extractSingle(
        file: File,
        password: String?,
        wantedNormalizedPath: String,
        outFile: File,
    ): Boolean = withArchive(file, password) { a ->
        val buffer = ByteBuffer.allocateDirect(BUFFER_SIZE)
        val heap = ByteArray(BUFFER_SIZE)
        while (true) {
            val entry = Archive.readNextHeader(a)
            if (entry == 0L) break
            val info = entryInfo(entry)
            if (info.isDirectory || ArchiveBrowser.normalizeInternalPath(info.path) != wantedNormalizedPath) {
                Archive.readDataSkip(a)
                continue
            }
            if (info.isEncrypted) throw encryptedUnsupported()
            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { fos ->
                val ch = fos.channel
                while (true) {
                    buffer.clear()
                    Archive.readData(a, buffer)
                    val n = buffer.position()
                    if (n <= 0) break
                    buffer.flip()
                    if (ch != null) {
                        while (buffer.hasRemaining()) ch.write(buffer)
                    } else {
                        buffer.get(heap, 0, n)
                        fos.write(heap, 0, n)
                    }
                }
            }
            return@withArchive true
        }
        false
    }
}
