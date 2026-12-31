// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.archive

import com.dfdx047.liquidfiles.data.packages.PackageKind
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.FileHeader
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import net.lingala.zip4j.model.enums.CompressionLevel as Zip4jLevel
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipParameters
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorInputStream
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.zip.CRC32
import kotlinx.coroutines.CancellationException

/**
 * Implementação JVM do [ArchiveEngine] (Etapa 4B).
 *
 * Bibliotecas:
 * - **ZIP / Split-ZIP** (`.zip` + `.z01`…): Zip4j — criptografia AES-256
 *   (`EncryptionMethod.AES` + `AesKeyStrength.KEY_STRENGTH_256`).
 * - **7z / TAR / .tar.gz / .tar.bz2 / .tar.xz / .tar.lz4**: Apache Commons
 *   Compress (LZMA2/XZ via `org.tukaani:xz`; o LZ4 framing do Commons é Java
 *   puro).
 * - **RAR / .tar.zst**: requer o módulo nativo ([NativeArchiveBridge]); esta
 *   classe lança [UnsupportedOperationException] com mensagem clara.
 *
 * Todas as operações são bloqueantes e executam em [Dispatchers.IO].
 */
class JvmArchiveEngine : ArchiveEngine {

    override val supportedFormats: Set<ArchiveFormat> by lazy { setOf(
        ArchiveFormat.ZIP,
        ArchiveFormat.SEVEN_Z,
        ArchiveFormat.TAR,
        ArchiveFormat.TAR_GZ,
        ArchiveFormat.TAR_BZ2,
        ArchiveFormat.TAR_XZ,
        ArchiveFormat.TAR_LZ4,
        ArchiveFormat.GZ,
        ArchiveFormat.BZ2,
        ArchiveFormat.XZ,
    ) + if (LibArchiveReader.isAvailable) setOf(ArchiveFormat.RAR, ArchiveFormat.TAR_ZST) else emptySet() }

    private companion object {
        /** Buffer de E/S de 512 KB para saturar UFS/flash e reduzir syscalls. */
        const val COPY_BUFFER_SIZE = 512 * 1024

        /** Formatos que dependem de código nativo dedicado ainda não empacotado. */
        val NATIVE_ONLY_FORMATS = setOf(ArchiveFormat.RAR, ArchiveFormat.TAR_ZST)
    }

    private fun isSplitZipFile(file: File): Boolean {
        val lower = file.name.lowercase()
        if (Regex("""\.z\d{2,}$""").containsMatchIn(lower)) return true
        val parent = file.parentFile ?: return false
        return File(parent, "${file.nameWithoutExtension}.z01").isFile
    }

    // ------------------------------------------------------------------
    // Resolução de formato
    // ------------------------------------------------------------------

    /** Resolve o formato pelo caminho; lança para desconhecidos e nativos. */
    private fun formatOrThrow(archivePath: String): ArchiveFormat {
        val format = ArchiveFormat.fromPath(archivePath)
            ?: if (PackageKind.fromPath(archivePath) != null) ArchiveFormat.ZIP else null
            ?: throw IllegalArgumentException(
                tr(
                    "Formato não suportado ou extensão desconhecida: $archivePath",
                    "Unsupported format or unknown extension: $archivePath",
                    "Formato no compatible o extensión desconocida: $archivePath",
                ),
            )
        if (format in NATIVE_ONLY_FORMATS && !LibArchiveReader.isAvailable) {
            throw UnsupportedOperationException(nativeRequiredMessage(format))
        }
        return format
    }

    private fun nativeRequiredMessage(format: ArchiveFormat): String = tr(
        "O formato ${format.label} requer o módulo nativo (NativeArchiveBridge), ainda não disponível. A implementação JVM suporta ZIP (inclusive dividido), 7z, TAR e .tar.gz/.tar.bz2/.tar.xz/.tar.lz4.",
        "The ${format.label} format requires the native module (NativeArchiveBridge), not yet available. The JVM implementation supports ZIP (including split), 7z, TAR, and .tar.gz/.tar.bz2/.tar.xz/.tar.lz4.",
        "El formato ${format.label} requiere el módulo nativo (NativeArchiveBridge), aún no disponible. La implementación JVM admite ZIP (incluido dividido), 7z, TAR y .tar.gz/.tar.bz2/.tar.xz/.tar.lz4.",
    )

    // ------------------------------------------------------------------
    // Utilidades de caminho / segurança
    // ------------------------------------------------------------------

    /** Normaliza o caminho de uma entrada para usar `/` (ZIP às vezes usa `\`). */
    private fun normalizeEntryPath(raw: String): String = raw.replace('\\', '/')

    /** Último segmento do caminho (nome de exibição). */
    private fun displayName(path: String): String = path.trimEnd('/').substringAfterLast('/')

    /**
     * Proteção contra **Zip Slip**: resolve [entryPath] sob [dest] e rejeita
     * qualquer caminho que escape do diretório de destino (ex.:
     * `../../etc/passwd` ou links simbólicos maliciosos).
     */
    private fun safeResolve(dest: File, entryPath: String): File {
        val destCanonical = dest.canonicalFile
        val target = File(destCanonical, normalizeEntryPath(entryPath))
        val targetCanonical = target.canonicalFile
        val destPrefix = destCanonical.path + File.separator
        if (targetCanonical != destCanonical && !targetCanonical.path.startsWith(destPrefix)) {
            throw IOException(
                tr(
                    "Entrada fora do diretório de destino (Zip Slip): $entryPath",
                    "Entry outside destination directory (Zip Slip): $entryPath",
                    "Entrada fuera del directorio de destino (Zip Slip): $entryPath",
                ),
            )
        }
        return targetCanonical
    }

    /** Apaga arquivo/pasta recursivamente (usado por `deleteSourceAfter`), sem seguir symlinks. */
    private fun deleteRecursively(file: File) {
        val isLink = Files.isSymbolicLink(file.toPath())
        if (!file.exists() && !isLink) return
        if (!isLink && file.isDirectory) {
            file.listFiles()?.forEach { deleteRecursively(it) }
        }
        // Best effort: se falhar, a compactação já foi concluída com sucesso.
        file.delete()
    }

    // ------------------------------------------------------------------
    // Listagem
    // ------------------------------------------------------------------

    /**
     * Padroniza "senha ausente/incorreta" de cada biblioteca (commons-compress,
     * zip4j, libarchive) como [SecurityException] — é o que a UI usa para
     * abrir o diálogo de senha em vez de "arquivo corrompido".
     */
    private inline fun <T> mapPasswordErrors(archivePath: String, password: String?, block: () -> T): T = try {
        block()
    } catch (e: SecurityException) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // 7z/ZIP com senha informada: senha errada costuma aparecer como erro
        // de dados (cabeçalho ilegível, CRC, LZMA) — trata como senha incorreta
        // para a UI oferecer nova tentativa em vez de "arquivo corrompido".
        val format = ArchiveFormat.fromPath(archivePath)
        val wrongPasswordLikely = !password.isNullOrEmpty() &&
            (format == ArchiveFormat.SEVEN_Z || format == ArchiveFormat.ZIP) &&
            e is IOException && e !is java.io.FileNotFoundException && e !is ArchiveUnsupportedException
        if (wrongPasswordLikely || isPasswordError(e)) {
            throw SecurityException(
                tr("Senha necessária ou incorreta", "Password required or incorrect", "Contraseña requerida o incorrecta"),
                e,
            )
        }
        throw e
    }

    internal fun isPasswordError(e: Throwable): Boolean {
        var cur: Throwable? = e
        while (cur != null) {
            if (cur is org.apache.commons.compress.PasswordRequiredException) return true
            if (cur is net.lingala.zip4j.exception.ZipException &&
                cur.type == net.lingala.zip4j.exception.ZipException.Type.WRONG_PASSWORD
            ) return true
            val msg = cur.message.orEmpty().lowercase()
            if ("password" in msg || "passphrase" in msg || "wrong key" in msg) return true
            // 7z AES com senha errada costuma falhar como erro de dados (CRC/LZMA).
            if (cur is java.io.IOException && "checksum" in msg && "7z" in msg) return true
            cur = cur.cause
        }
        return false
    }

    override suspend fun listEntries(archivePath: String, password: String?): List<ArchiveEntryInfo> =
        withContext(Dispatchers.IO) { mapPasswordErrors(archivePath, password) { listEntriesUnmapped(archivePath, password) } }

    private fun listEntriesUnmapped(archivePath: String, password: String?): List<ArchiveEntryInfo> =
        run {
            val format = formatOrThrow(archivePath)
            val file = File(archivePath).absoluteFile
            if (!file.isFile) throw IOException(
                tr("Arquivo não encontrado: $archivePath", "Archive not found: $archivePath", "Archivo no encontrado: $archivePath"),
            )
            listEntriesInternal(format, file, password)
        }

    private fun listEntriesInternal(format: ArchiveFormat, file: File, password: String?): List<ArchiveEntryInfo> =
        when (format) {
            ArchiveFormat.ZIP -> listZip(file, password)
            ArchiveFormat.SEVEN_Z -> listSevenZ(file, password)
            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2,
            ArchiveFormat.TAR_XZ, ArchiveFormat.TAR_LZ4 -> listTar(format, file)
            ArchiveFormat.RAR, ArchiveFormat.TAR_ZST -> LibArchiveReader.list(file, password)
            ArchiveFormat.GZ, ArchiveFormat.BZ2, ArchiveFormat.XZ -> listOf(singleStreamInfo(format, file))
        }

    // ------------------------------------------------------------------
    // Fluxo único (.gz / .bz2 / .xz sem TAR)
    // ------------------------------------------------------------------

    /** Nome do arquivo descomprimido: "foto.png.gz" → "foto.png". */
    private fun singleStreamOutputName(format: ArchiveFormat, file: File): String {
        val ext = format.extensions.first()
        val name = file.name
        return if (name.length > ext.length + 1 && name.endsWith(".$ext", ignoreCase = true)) {
            name.dropLast(ext.length + 1)
        } else {
            "${file.nameWithoutExtension}.out"
        }
    }

    /** GZIP guarda o tamanho original (mod 2^32) nos 4 últimos bytes (ISIZE). */
    private fun gzipOriginalSize(file: File): Long = runCatching {
        if (file.length() < 18L || file.length() >= 0xFFFFFFFFL) return@runCatching -1L
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(file.length() - 4)
            val b = ByteArray(4).also { raf.readFully(it) }
            (b[0].toLong() and 0xFF) or ((b[1].toLong() and 0xFF) shl 8) or
                ((b[2].toLong() and 0xFF) shl 16) or ((b[3].toLong() and 0xFF) shl 24)
        }
    }.getOrDefault(-1L)

    private fun singleStreamInfo(format: ArchiveFormat, file: File): ArchiveEntryInfo {
        val name = singleStreamOutputName(format, file)
        val size = if (format == ArchiveFormat.GZ) gzipOriginalSize(file) else -1L
        return ArchiveEntryInfo(
            path = name,
            name = name,
            sizeBytes = size.coerceAtLeast(0L),
            compressedSizeBytes = file.length(),
            isDirectory = false,
            lastModified = file.lastModified(),
            isEncrypted = false,
        )
    }

    private fun openSingleStream(format: ArchiveFormat, input: InputStream): InputStream = when (format) {
        ArchiveFormat.GZ -> GzipCompressorInputStream(input, true)
        ArchiveFormat.BZ2 -> BZip2CompressorInputStream(input, true)
        ArchiveFormat.XZ -> XZCompressorInputStream(input, true)
        else -> throw IllegalArgumentException(format.label)
    }

    /**
     * Descomprime o fluxo único. O progresso usa os bytes COMPRIMIDOS lidos
     * sobre o tamanho do arquivo (o tamanho final nem sempre é conhecido).
     */
    private fun extractSingleStream(
        format: ArchiveFormat,
        archiveFile: File,
        dest: File?,
        onProgress: ArchiveProgressListener?,
    ) {
        val emitter = ProgressEmitter(onProgress)
        val total = archiveFile.length()
        val name = singleStreamOutputName(format, archiveFile)
        val target = dest?.let { safeResolve(it, name) }
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        val counting = CountingInputStream(BufferedInputStream(archiveFile.inputStream(), COPY_BUFFER_SIZE))
        try {
            openSingleStream(format, counting).use { input ->
                val out = target?.outputStream()
                try {
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out?.write(buffer, 0, n)
                        emitter.emit(name, counting.count, total)
                    }
                } finally {
                    out?.close()
                }
            }
        } catch (t: Throwable) {
            if (target != null) runCatching { target.delete() }
            throw t
        }
        emitter.emit(null, total, total, force = true)
    }

    // ------------------------------------------------------------------
    // libarchive (RAR v4/RAR5, .tar.zst)
    // ------------------------------------------------------------------

    private fun extractNative(
        archiveFile: File,
        dest: File,
        options: ExtractOptions,
        journal: JournalContext?,
        totalBytes: Long,
        onProgress: ArchiveProgressListener?,
    ) {
        val emitter = ProgressEmitter(onProgress)
        var processed = 0L
        LibArchiveReader.extract(
            file = archiveFile,
            password = options.password,
            dest = dest,
            resolve = { d, p -> safeResolve(d, p) },
            skip = { p -> journal?.isDone(p) == true },
            onBytes = { p, n ->
                processed += n
                emitter.emit(displayName(p), processed, totalBytes.coerceAtLeast(processed))
                true
            },
            onEntryDone = { p -> journal?.markDone(p) },
        )
        emitter.emit(null, processed, totalBytes.coerceAtLeast(processed), force = true)
    }

    private fun openZip(archive: File, password: String?): ZipFile =
        if (password != null) ZipFile(archive, password.toCharArray()) else ZipFile(archive)

    /** Stream de descompressão correspondente ao formato TAR (camada sem TAR). */
    private fun decompressStream(format: ArchiveFormat, input: InputStream): InputStream = when (format) {
        ArchiveFormat.TAR -> input
        ArchiveFormat.TAR_GZ -> GzipCompressorInputStream(input)
        ArchiveFormat.TAR_BZ2 -> BZip2CompressorInputStream(input)
        ArchiveFormat.TAR_XZ -> XZCompressorInputStream(input)
        ArchiveFormat.TAR_LZ4 -> FramedLZ4CompressorInputStream(input)
        else -> throw IllegalArgumentException(
            tr("Formato TAR não reconhecido: $format", "Unrecognized TAR format: $format", "Formato TAR no reconocido: $format"),
        )
    }

    private fun listZip(archive: File, password: String?): List<ArchiveEntryInfo> =
        openZip(archive, password).use { zip -> zip.fileHeaders.map { zipHeaderToInfo(it) } }

    private fun listSevenZ(archive: File, password: String?): List<ArchiveEntryInfo> {
        val sevenZ = if (password != null) SevenZFile(archive, password.toCharArray()) else SevenZFile(archive)
        return sevenZ.use { zf -> zf.entries.map { sevenZEntryToInfo(it) } }
    }

    private fun listTar(format: ArchiveFormat, archive: File): List<ArchiveEntryInfo> {
        val entries = mutableListOf<ArchiveEntryInfo>()
        val fileIn = FileInputStream(archive)
        val decompressed = try {
            decompressStream(format, fileIn)
        } catch (e: Exception) {
            runCatching { fileIn.close() }
            throw e
        }
        TarArchiveInputStream(decompressed).use { tar ->
            while (true) {
                val entry = tar.nextEntry as? TarArchiveEntry ?: break
                entries += tarEntryToInfo(entry)
            }
        }
        return entries
    }

    private fun zipHeaderToInfo(header: FileHeader): ArchiveEntryInfo {
        val path = normalizeEntryPath(header.fileName)
        return ArchiveEntryInfo(
            path = path,
            name = displayName(path),
            sizeBytes = header.uncompressedSize.coerceAtLeast(0L),
            compressedSizeBytes = header.compressedSize.coerceAtLeast(0L),
            isDirectory = header.isDirectory,
            lastModified = header.lastModifiedTimeEpoch,
            isEncrypted = header.isEncrypted,
        )
    }

    private fun sevenZEntryToInfo(entry: SevenZArchiveEntry): ArchiveEntryInfo {
        val path = normalizeEntryPath(entry.name)
        return ArchiveEntryInfo(
            path = path,
            name = displayName(path),
            sizeBytes = entry.size.coerceAtLeast(0L),
            // 7z não expõe tamanho comprimido por entrada (pacotes agrupam várias).
            compressedSizeBytes = entry.size.coerceAtLeast(0L),
            isDirectory = entry.isDirectory,
            lastModified = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L,
            // Criptografia do 7z é global (cabeçalho + conteúdo), não por entrada.
            isEncrypted = false,
        )
    }

    private fun tarEntryToInfo(entry: TarArchiveEntry): ArchiveEntryInfo {
        val path = normalizeEntryPath(entry.name)
        return ArchiveEntryInfo(
            path = path,
            name = displayName(path),
            sizeBytes = entry.size.coerceAtLeast(0L),
            // TAR não registra tamanho comprimido por entrada.
            compressedSizeBytes = entry.size.coerceAtLeast(0L),
            isDirectory = entry.isDirectory,
            lastModified = entry.lastModifiedDate?.time ?: 0L,
            isEncrypted = false,
        )
    }

    // ------------------------------------------------------------------
    // Utilidades de extração / truncamento in-place
    // ------------------------------------------------------------------

    /** Emissor com throttle (~100 ms) para evitar tempestade de updates na fila/notificação. */
    private class ProgressEmitter(
        private val listener: ArchiveProgressListener?,
        private val intervalMs: Long = 100L,
    ) {
        private var lastEmitAt = 0L

        fun emit(file: String?, processed: Long, total: Long, force: Boolean = false) {
            val l = listener ?: return
            val now = System.currentTimeMillis()
            if (!force && now - lastEmitAt < intervalMs) return
            lastEmitAt = now
            l.onProgress(ArchiveProgress(file, processed, total))
        }
    }

    private class LongRef(var value: Long = 0L)

    /** InputStream que conta os bytes puxados do stream subjacente. */
    private class CountingInputStream(upstream: InputStream) : FilterInputStream(upstream) {

        /** Total de bytes já puxados do arquivo físico. */
        var count: Long = 0L
            private set

        override fun read(): Int {
            val b = super.read()
            if (b >= 0) count++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) count += n
            return n
        }

        override fun read(b: ByteArray): Int = read(b, 0, b.size)
    }

    /**
     * Trunca [file] para [newLength] bytes, liberando a região final.
     * Usa [RandomAccessFile.setLength] (mapeia `ftruncate(2)`; alternativa
     * raiz: `android.system.Os.ftruncate`). Só chamar quando o leitor jamais
     * lerá além de [newLength].
     */
    private fun truncateFile(file: File, newLength: Long): Long {
        val current = file.length()
        if (newLength < 0L || newLength >= current) return current
        RandomAccessFile(file, "rw").use { raf -> raf.setLength(newLength) }
        return newLength
    }

    /**
     * Consome os dados da entrada atual sem gravá-los. Essencial no TAR
     * (stream sequencial): pular uma entrada sem drenar desalinha o stream.
     */
    private fun drainEntry(tar: TarArchiveInputStream) {
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        while (tar.read(buffer) >= 0) {
            // Descarta os bytes da entrada já extraída.
        }
    }

    // ------------------------------------------------------------------
    // Verificação (CRC-32 / integridade de stream)
    // ------------------------------------------------------------------

    /** Resultado da verificação: integridade + entradas coletadas na passada. */
    private data class VerifyResult(
        val intact: Boolean,
        val entries: List<ArchiveEntryInfo>,
    )

    override suspend fun verifyArchive(
        archivePath: String,
        password: String?,
        onProgress: ArchiveProgressListener?,
    ): Boolean = withContext(Dispatchers.IO) { mapPasswordErrors(archivePath, password) {
        val format = formatOrThrow(archivePath)
        val file = File(archivePath).absoluteFile
        if (!file.isFile) throw IOException("Arquivo não encontrado: $archivePath")
        verifyInternal(format, file, password, onProgress).intact
    } }

    private fun verifyInternal(
        format: ArchiveFormat,
        file: File,
        password: String?,
        onProgress: ArchiveProgressListener?,
    ): VerifyResult = when (format) {
        ArchiveFormat.ZIP -> verifyZip(file, password, onProgress)
        ArchiveFormat.SEVEN_Z -> verifySevenZ(file, password, onProgress)
        ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2,
        ArchiveFormat.TAR_XZ, ArchiveFormat.TAR_LZ4 -> verifyTar(format, file, onProgress)
        ArchiveFormat.RAR, ArchiveFormat.TAR_ZST -> {
            val emitter = ProgressEmitter(onProgress)
            var processed = 0L
            val entries = LibArchiveReader.verify(file, password) { p, n ->
                processed += n
                emitter.emit(displayName(p), processed, 0L)
                true
            }
            VerifyResult(true, entries)
        }
        ArchiveFormat.GZ, ArchiveFormat.BZ2, ArchiveFormat.XZ -> {
            extractSingleStream(format, file, null, onProgress)
            VerifyResult(true, listOf(singleStreamInfo(format, file)))
        }
    }

    /**
     * Passada completa de leitura do ZIP: cada entrada é descomprimida e o
     * CRC-32 calculado é comparado com o CRC do catálogo central. Mismatch
     * explícito => `false`; erros de acesso/senha propagam como exceção.
     */
    private fun verifyZip(archive: File, password: String?, onProgress: ArchiveProgressListener?): VerifyResult {
        if (password == null && NativeArchiveBridge.isNativeAvailable() && !isSplitZipFile(archive)) {
            var nativeErr: String? = null
            var bridgeFailure: Throwable? = null
            val emitter = ProgressEmitter(onProgress)
            val callback = object : NativeProgressCallback {
                override fun onProgress(currentFile: String?, bytesProcessed: Long, totalBytes: Long): Boolean {
                    val label = currentFile?.let {
                        tr("Verificando: $it", "Verifying: $it", "Verificando: $it")
                    }
                    return try {
                        emitter.emit(label, bytesProcessed, totalBytes, force = currentFile == null)
                        true
                    } catch (t: Throwable) {
                        bridgeFailure = t
                        false
                    }
                }

                override fun onEntryDone(entryPath: String) = Unit
                override fun onError(message: String) {
                    nativeErr = message
                }
            }
            when (NativeArchiveBridge.verifyZip(archive.absolutePath, callback)) {
                NativeArchiveBridge.RESULT_OK -> return VerifyResult(true, listZip(archive, null))
                NativeArchiveBridge.RESULT_CANCELLED -> throw (bridgeFailure ?: CancellationException("Verification cancelled"))
                NativeArchiveBridge.RESULT_ERROR -> {
                    if (nativeErr?.contains("CRC-32", ignoreCase = true) == true) {
                        return VerifyResult(false, listZip(archive, null))
                    }
                    throw IOException(nativeErr ?: "Native ZIP verification failed")
                }
                // RESULT_FALLBACK_JVM: segue para Zip4j
            }
        }
        openZip(archive, password).use { zip ->
            val headers = zip.fileHeaders
            if (password == null && headers.any { it.isEncrypted }) {
                throw SecurityException(
                    tr(
                        "O arquivo ZIP está criptografado; informe a senha para verificá-lo.",
                        "ZIP archive is encrypted; provide a password to verify it.",
                        "El archivo ZIP está cifrado; proporciona la contraseña para verificarlo.",
                    ),
                )
            }
            val totalBytes = headers.asSequence()
                .filter { !it.isDirectory }
                .sumOf { it.uncompressedSize.coerceAtLeast(0L) }
            val emitter = ProgressEmitter(onProgress)
            val crc = CRC32()
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            var processed = 0L
            var intact = true
            for (header in headers) {
                if (header.isDirectory) continue
                val label = tr(
                    "Verificando: ${displayName(header.fileName)}",
                    "Verifying: ${displayName(header.fileName)}",
                    "Verificando: ${displayName(header.fileName)}",
                )
                emitter.emit(label, processed, totalBytes, force = true)
                crc.reset()
                zip.getInputStream(header).use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        crc.update(buffer, 0, n)
                        processed += n
                        emitter.emit(label, processed, totalBytes)
                    }
                }
                val stored = header.crc
                if (stored != 0L && crc.value != stored) {
                    intact = false
                    break
                }
            }
            if (intact) emitter.emit(null, totalBytes, totalBytes, force = true)
            return VerifyResult(intact, headers.map { zipHeaderToInfo(it) })
        }
    }

    /**
     * Passada completa de leitura do 7z. A primeira abertura coleta os metadados
     * (barata — o catálogo fica no fim do arquivo) para o total de progresso; a
     * segunda lê todos os dados e compara o CRC-32 por entrada quando presente.
     */
    private fun verifySevenZ(archive: File, password: String?, onProgress: ArchiveProgressListener?): VerifyResult {
        val metaFile = if (password != null) SevenZFile(archive, password.toCharArray()) else SevenZFile(archive)
        val entries = metaFile.use { zf -> zf.entries.map { sevenZEntryToInfo(it) } }
        val totalBytes = entries.asSequence().filter { !it.isDirectory }.sumOf { it.sizeBytes }

        val dataFile = if (password != null) SevenZFile(archive, password.toCharArray()) else SevenZFile(archive)
        val emitter = ProgressEmitter(onProgress)
        var intact = true
        var processed = 0L
        val crc = CRC32()
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        dataFile.use { zf ->
            var entry = zf.nextEntry
            while (entry != null && intact) {
                if (!entry.isDirectory && entry.hasStream()) {
                    val label = tr(
                        "Verificando: ${displayName(entry.name)}",
                        "Verifying: ${displayName(entry.name)}",
                        "Verificando: ${displayName(entry.name)}",
                    )
                    emitter.emit(label, processed, totalBytes, force = true)
                    crc.reset()
                    zf.getInputStream(entry).use { input ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            crc.update(buffer, 0, n)
                            processed += n
                            emitter.emit(label, processed, totalBytes)
                        }
                    }
                    if (entry.hasCrc) {
                        val stored = entry.crcValue
                        if (stored != 0L && crc.value != stored) intact = false
                    }
                }
                entry = zf.nextEntry
            }
        }
        if (intact) emitter.emit(null, totalBytes, totalBytes, force = true)
        return VerifyResult(intact, entries)
    }

    /**
     * Passada completa de leitura do TAR: o Commons Compress valida os checksums
     * de cabeçalho a cada entrada, e o fechamento da cadeia valida a integridade
     * do stream (CRC-32 do gzip no close; checksums de XZ/BZip2/LZ4). O TAR não
     * possui CRC por entrada, então não há comparação explícita aqui. O total é
     * desconhecido antes da passada (progresso indeterminado).
     */
    private fun verifyTar(format: ArchiveFormat, archive: File, onProgress: ArchiveProgressListener?): VerifyResult {
        val entries = mutableListOf<ArchiveEntryInfo>()
        val archiveBytes = archive.length().coerceAtLeast(1L)
        val counting = CountingInputStream(FileInputStream(archive))
        val emitter = ProgressEmitter(onProgress)
        val decompressed = try {
            decompressStream(format, counting)
        } catch (e: Exception) {
            runCatching { counting.close() }
            throw e
        }
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        TarArchiveInputStream(decompressed).use { tar ->
            while (true) {
                val entry = tar.nextEntry as? TarArchiveEntry ?: break
                entries += tarEntryToInfo(entry)
                if (entry.isDirectory) continue
                val label = tr(
                    "Verificando: ${displayName(entry.name)}",
                    "Verifying: ${displayName(entry.name)}",
                    "Verificando: ${displayName(entry.name)}",
                )
                emitter.emit(label, counting.count.coerceAtMost(archiveBytes), archiveBytes, force = true)
                while (true) {
                    val n = tar.read(buffer)
                    if (n < 0) break
                    emitter.emit(label, counting.count.coerceAtMost(archiveBytes), archiveBytes)
                }
            }
        }
        emitter.emit(null, archiveBytes, archiveBytes, force = true)
        return VerifyResult(true, entries)
    }

    // ------------------------------------------------------------------
    // Extração
    // ------------------------------------------------------------------

    override suspend fun extract(
        archivePath: String,
        options: ExtractOptions,
        onProgress: ArchiveProgressListener?,
    ): Unit = withContext(Dispatchers.IO) { mapPasswordErrors(archivePath, options.password) { extractUnmapped(archivePath, options, onProgress) } }

    private fun extractUnmapped(
        archivePath: String,
        options: ExtractOptions,
        onProgress: ArchiveProgressListener?,
    ) {
        val format = formatOrThrow(archivePath)
        val archiveFile = File(archivePath).absoluteFile
        if (!archiveFile.isFile) throw IOException(
            tr("Arquivo não encontrado: $archivePath", "Archive not found: $archivePath", "Archivo no encontrado: $archivePath"),
        )

        val destDir = if (options.inPlace) {
            archiveFile.parentFile?.absolutePath
                ?: throw IOException(
                    tr(
                        "Arquivo sem pasta pai para extração no local: $archivePath",
                        "Archive has no parent folder for in-place extraction: $archivePath",
                        "Archivo sin carpeta contenedora para extracción in-place: $archivePath",
                    ),
                )
        } else {
            options.destDir
        }
        val dest = File(destDir).absoluteFile
        val destCreatedHere = !dest.exists()
        if (!dest.isDirectory && !dest.mkdirs()) {
            throw IOException(
                tr(
                    "Não foi possível criar o diretório de destino: $destDir",
                    "Could not create destination directory: $destDir",
                    "No se pudo crear el directorio de destino: $destDir",
                ),
            )
        }

        val useJournal = options.inPlace || options.resumeFromJournal

        // Reaproveita journal compatível (mesmo arquivo e mesmo destino) ao retomar.
        val existingJournal = if (options.resumeFromJournal) {
            ArchiveJournal.findJournal(archiveFile.absolutePath)?.takeIf {
                it.archivePath == archiveFile.absolutePath && it.destDir == dest.absolutePath
            }
        } else {
            null
        }

        // Passada prévia: verifyFirst já fornece as entradas; sem ele, lista
        // quando o journal precisa do total ou o formato torna a listagem barata
        // (ZIP/7z leem catálogo central/cabeçalho). TAR puro sem journal nem
        // verificação evita uma segunda passada de descompressão (progresso
        // indeterminado, totalBytes = 0).
        var entries: List<ArchiveEntryInfo>? = null
        if (options.verifyFirst) {
            val result = verifyInternal(format, archiveFile, options.password, onProgress)
            if (!result.intact) throw IOException(
                tr(
                    "Verificação de integridade falhou; extração abortada.",
                    "Integrity check failed; extraction aborted.",
                    "Falló la verificación de integridad; extracción abortada.",
                ),
            )
            entries = result.entries
        }
        val needList = entries == null &&
            ((existingJournal == null && useJournal) ||
                format == ArchiveFormat.ZIP || format == ArchiveFormat.SEVEN_Z || format == ArchiveFormat.RAR)
        if (needList) {
            entries = listEntriesInternal(format, archiveFile, options.password)
        }

        val journal = if (useJournal) {
            val state = existingJournal ?: ArchiveJournalState(
                archivePath = archiveFile.absolutePath,
                destDir = dest.absolutePath,
                inPlace = options.inPlace,
                totalEntries = entries?.count { !it.isDirectory } ?: 0,
                completedEntries = emptySet(),
                lastTruncatedOffset = 0L,
                createdAt = System.currentTimeMillis(),
            ).also { ArchiveJournal.save(it) }
            JournalContext(state)
        } else {
            null
        }

        val totalBytes = entries.orEmpty().asSequence()
            .filter { !it.isDirectory }
            .sumOf { it.sizeBytes }

        try {
            when (format) {
                ArchiveFormat.ZIP -> extractZip(archiveFile, dest, options, journal, totalBytes, onProgress)
                ArchiveFormat.SEVEN_Z -> extractSevenZ(archiveFile, dest, options, journal, totalBytes, onProgress)
                ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2,
                ArchiveFormat.TAR_XZ, ArchiveFormat.TAR_LZ4 ->
                    extractTarFamily(format, archiveFile, dest, options, journal, totalBytes, onProgress)
                ArchiveFormat.RAR, ArchiveFormat.TAR_ZST ->
                    extractNative(archiveFile, dest, options, journal, totalBytes, onProgress)
                ArchiveFormat.GZ, ArchiveFormat.BZ2, ArchiveFormat.XZ ->
                    extractSingleStream(format, archiveFile, dest, onProgress)
            }
        } catch (t: Throwable) {
            if (t is CancellationException && destCreatedHere && !useJournal) {
                // Cancelamento em pasta nova sem journal: limpa arquivos parciais gerados.
                runCatching { deleteRecursively(dest) }
            } else if (destCreatedHere && dest.list()?.isEmpty() == true) {
                // Falha logo no início (senha, formato): não deixa pasta vazia.
                runCatching { dest.delete() }
            }
            throw t
        } finally {
            journal?.flush()
        }

        // Sucesso: no modo in-place remove o original (e volumes divididos) e
        // o journal. Em falha, ambos permanecem intactos para retry/resume.
        if (options.inPlace) {
            deleteInPlaceArtifacts(archiveFile, format)
        }
        if (useJournal) {
            ArchiveJournal.clear(archiveFile.absolutePath)
        }
        onProgress?.onProgress(ArchiveProgress(null, totalBytes, totalBytes))
    }

    /**
     * Extrai uma única entrada ([internalPath]) para [outFile] (usado ao tocar
     * num arquivo dentro da navegação virtual de `.zip`/`.7z`/`.tar.*`/`.rar`).
     */
    suspend fun extractSingleEntry(
        archivePath: String,
        internalPath: String,
        outFile: File,
        password: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        mapPasswordErrors(archivePath, password) {
            val format = formatOrThrow(archivePath)
            val archiveFile = File(archivePath).absoluteFile
            if (!archiveFile.isFile) return@mapPasswordErrors false
            val wanted = ArchiveBrowser.normalizeInternalPath(internalPath)
            outFile.parentFile?.mkdirs()
            val buf = ByteArray(COPY_BUFFER_SIZE)
            when (format) {
                ArchiveFormat.ZIP -> {
                    openZip(archiveFile, password).use { zip ->
                        val header = zip.fileHeaders.firstOrNull {
                            !it.isDirectory && ArchiveBrowser.normalizeInternalPath(it.fileName) == wanted
                        } ?: return@mapPasswordErrors false
                        zip.getInputStream(header).use { input ->
                            BufferedOutputStream(outFile.outputStream(), COPY_BUFFER_SIZE).use { output ->
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    output.write(buf, 0, n)
                                }
                            }
                        }
                        true
                    }
                }
                ArchiveFormat.SEVEN_Z -> {
                    val sevenZ = if (password != null) SevenZFile(archiveFile, password.toCharArray()) else SevenZFile(archiveFile)
                    sevenZ.use { zf ->
                        var entry = zf.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory && ArchiveBrowser.normalizeInternalPath(entry.name) == wanted) {
                                if (entry.hasStream()) {
                                    zf.getInputStream(entry).use { input ->
                                        BufferedOutputStream(outFile.outputStream(), COPY_BUFFER_SIZE).use { output ->
                                            while (true) {
                                                val n = input.read(buf)
                                                if (n < 0) break
                                                output.write(buf, 0, n)
                                            }
                                        }
                                    }
                                } else {
                                    outFile.createNewFile()
                                }
                                return@mapPasswordErrors true
                            }
                            entry = zf.nextEntry
                        }
                        false
                    }
                }
                ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2,
                ArchiveFormat.TAR_XZ, ArchiveFormat.TAR_LZ4 -> {
                    val fileIn = FileInputStream(archiveFile)
                    val decompressed = try {
                        decompressStream(format, fileIn)
                    } catch (e: Exception) {
                        runCatching { fileIn.close() }
                        throw e
                    }
                    TarArchiveInputStream(decompressed).use { tar ->
                        while (true) {
                            val entry = tar.nextEntry as? TarArchiveEntry ?: break
                            if (!entry.isDirectory && ArchiveBrowser.normalizeInternalPath(entry.name) == wanted) {
                                BufferedOutputStream(outFile.outputStream(), COPY_BUFFER_SIZE).use { output ->
                                    while (true) {
                                        val n = tar.read(buf)
                                        if (n < 0) break
                                        output.write(buf, 0, n)
                                    }
                                }
                                return@mapPasswordErrors true
                            }
                        }
                        false
                    }
                }
                ArchiveFormat.GZ, ArchiveFormat.BZ2, ArchiveFormat.XZ -> {
                    openSingleStream(format, BufferedInputStream(archiveFile.inputStream(), COPY_BUFFER_SIZE)).use { input ->
                        BufferedOutputStream(outFile.outputStream(), COPY_BUFFER_SIZE).use { output ->
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                            }
                        }
                    }
                    true
                }
                ArchiveFormat.RAR, ArchiveFormat.TAR_ZST -> {
                    LibArchiveReader.extractSingle(archiveFile, password, wanted, outFile)
                }
            }
        }
    }

    /**
     * Wrapper em memória do journal persistente: centraliza a checagem "pulou?"
     * e grava checkpoints em lotes (a cada 50 entradas ou 500 ms), sempre com
     * [flush] garantido no `finally` de [extract].
     */
    private class JournalContext(var state: ArchiveJournalState?) {
        private var pendingCount = 0
        private var lastSaveAt = System.currentTimeMillis()

        fun isDone(entryPath: String): Boolean =
            state?.completedEntries?.contains(entryPath) == true

        fun markDone(entryPath: String) {
            val s = state ?: return
            state = s.copy(completedEntries = s.completedEntries + entryPath)
            pendingCount++
            val now = System.currentTimeMillis()
            if (pendingCount >= 50 || now - lastSaveAt >= 500L) {
                flush()
            }
        }

        fun flush() {
            val s = state ?: return
            if (pendingCount == 0) return
            ArchiveJournal.save(s)
            pendingCount = 0
            lastSaveAt = System.currentTimeMillis()
        }

        fun markTruncated(offset: Long) {
            flush()
            state = state?.let { ArchiveJournal.markTruncated(it, offset) }
        }
    }

    private fun extractZip(
        archiveFile: File,
        dest: File,
        options: ExtractOptions,
        journal: JournalContext?,
        totalBytes: Long,
        onProgress: ArchiveProgressListener?,
    ) {
        if (options.password == null && NativeArchiveBridge.isNativeAvailable() && !isSplitZipFile(archiveFile)) {
            var nativeErr: String? = null
            var bridgeFailure: Throwable? = null
            val emitter = ProgressEmitter(onProgress)
            val completed = journal?.state?.completedEntries ?: emptySet()
            val callback = object : NativeProgressCallback {
                override fun onProgress(currentFile: String?, bytesProcessed: Long, totalBytes: Long): Boolean {
                    return try {
                        emitter.emit(currentFile, bytesProcessed, totalBytes, force = currentFile == null)
                        true
                    } catch (t: Throwable) {
                        bridgeFailure = t
                        false
                    }
                }

                override fun onEntryDone(entryPath: String) {
                    journal?.markDone(entryPath)
                }

                override fun onError(message: String) {
                    nativeErr = message
                }
            }
            when (NativeArchiveBridge.extractZip(archiveFile.absolutePath, dest.absolutePath, completed, callback)) {
                NativeArchiveBridge.RESULT_OK -> {
                    journal?.flush()
                    return
                }
                NativeArchiveBridge.RESULT_CANCELLED -> {
                    journal?.flush()
                    throw (bridgeFailure ?: CancellationException("Extraction cancelled"))
                }
                NativeArchiveBridge.RESULT_ERROR -> {
                    journal?.flush()
                    throw IOException(nativeErr ?: "Native ZIP extraction failed")
                }
                // RESULT_FALLBACK_JVM: arquivo criptografado, dividido ou método exótico -> cai no Zip4j
            }
        }

        val emitter = ProgressEmitter(onProgress)
        openZip(archiveFile, options.password).use { zip ->
            val headers = zip.fileHeaders
            if (options.password == null && headers.any { it.isEncrypted }) {
                throw SecurityException(
                    tr(
                        "O arquivo ZIP está criptografado; informe a senha para extraí-lo.",
                        "ZIP archive is encrypted; provide a password to extract it.",
                        "El archivo ZIP está cifrado; proporciona la contraseña para extraerlo.",
                    ),
                )
            }
            val effectiveTotal = if (totalBytes > 0L) {
                totalBytes
            } else {
                headers.asSequence().filter { !it.isDirectory }.sumOf { it.uncompressedSize.coerceAtLeast(0L) }
            }
            var processed = 0L
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            for (header in headers) {
                val entryPath = normalizeEntryPath(header.fileName)
                // ZIP permite acesso aleatório: entradas concluídas são puladas
                // sem leitura (diferente do TAR, que precisa ser drenado).
                if (journal?.isDone(entryPath) == true) {
                    if (!header.isDirectory) {
                        processed += header.uncompressedSize.coerceAtLeast(0L)
                        emitter.emit(displayName(entryPath), processed, effectiveTotal)
                    }
                    continue
                }
                val target = safeResolve(dest, entryPath)
                if (header.isDirectory) {
                    if (!target.isDirectory && !target.mkdirs()) {
                        throw IOException(
                            tr(
                                "Não foi possível criar o diretório: ${target.path}",
                                "Could not create directory: ${target.path}",
                                "No se pudo crear el directorio: ${target.path}",
                            ),
                        )
                    }
                } else {
                    val label = displayName(entryPath)
                    emitter.emit(label, processed, effectiveTotal, force = true)
                    target.parentFile?.mkdirs()
                    try {
                        zip.getInputStream(header).use { input ->
                            BufferedOutputStream(target.outputStream(), COPY_BUFFER_SIZE).use { output ->
                                while (true) {
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    output.write(buffer, 0, n)
                                    processed += n
                                    emitter.emit(label, processed, effectiveTotal)
                                }
                            }
                        }
                    } catch (t: Throwable) {
                        runCatching { target.delete() }
                        throw t
                    }
                    val mtime = header.lastModifiedTimeEpoch
                    if (mtime > 0L) target.setLastModified(mtime)
                }
                journal?.markDone(entryPath)
            }
            emitter.emit(null, processed, effectiveTotal.coerceAtLeast(processed), force = true)
        }
    }

    private fun extractSevenZ(
        archiveFile: File,
        dest: File,
        options: ExtractOptions,
        journal: JournalContext?,
        totalBytes: Long,
        onProgress: ArchiveProgressListener?,
    ) {
        val emitter = ProgressEmitter(onProgress)
        val sevenZ = if (options.password != null) {
            SevenZFile(archiveFile, options.password.toCharArray())
        } else {
            SevenZFile(archiveFile)
        }
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        sevenZ.use { zf ->
            var processed = 0L
            var entry = zf.nextEntry
            while (entry != null) {
                val entryPath = normalizeEntryPath(entry.name)
                if (journal?.isDone(entryPath) == true) {
                    if (!entry.isDirectory) {
                        processed += entry.size.coerceAtLeast(0L)
                        emitter.emit(displayName(entryPath), processed, totalBytes)
                    }
                } else {
                    val target = safeResolve(dest, entryPath)
                    if (entry.isDirectory) {
                        if (!target.isDirectory && !target.mkdirs()) {
                            throw IOException(
                                tr(
                                    "Não foi possível criar o diretório: ${target.path}",
                                    "Could not create directory: ${target.path}",
                                    "No se pudo crear el directorio: ${target.path}",
                                ),
                            )
                        }
                    } else {
                        val label = displayName(entryPath)
                        emitter.emit(label, processed, totalBytes, force = true)
                        target.parentFile?.mkdirs()
                        try {
                            if (entry.hasStream()) {
                                zf.getInputStream(entry).use { input ->
                                    BufferedOutputStream(target.outputStream(), COPY_BUFFER_SIZE).use { output ->
                                        while (true) {
                                            val n = input.read(buffer)
                                            if (n < 0) break
                                            output.write(buffer, 0, n)
                                            processed += n
                                            emitter.emit(label, processed, totalBytes)
                                        }
                                    }
                                }
                            } else {
                                // Entrada sem stream: cria o arquivo vazio.
                                target.createNewFile()
                            }
                        } catch (t: Throwable) {
                            runCatching { target.delete() }
                            throw t
                        }
                        val mtime = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L
                        if (mtime > 0L) target.setLastModified(mtime)
                    }
                    journal?.markDone(entryPath)
                }
                entry = zf.nextEntry
            }
            emitter.emit(null, processed, totalBytes.coerceAtLeast(processed), force = true)
        }
    }

    private fun extractTarFamily(
        format: ArchiveFormat,
        archiveFile: File,
        dest: File,
        options: ExtractOptions,
        journal: JournalContext?,
        totalBytes: Long,
        onProgress: ArchiveProgressListener?,
    ) {
        val emitter = ProgressEmitter(onProgress)
        val archiveBytes = archiveFile.length().coerceAtLeast(1L)
        // O stream contador mede quantos bytes foram puxados do arquivo físico —
        // base do truncamento in-place seguro e do progresso quando totalBytes == 0.
        val counting = CountingInputStream(FileInputStream(archiveFile))
        val decompressed = try {
            decompressStream(format, counting)
        } catch (e: Exception) {
            runCatching { counting.close() }
            throw e
        }
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        var consumedArchiveBytes = 0L
        TarArchiveInputStream(decompressed).use { tar ->
            var processed = 0L
            while (true) {
                val entry = tar.nextEntry as? TarArchiveEntry ?: break
                val entryPath = normalizeEntryPath(entry.name)
                val label = displayName(entryPath)
                val target = safeResolve(dest, entryPath)
                if (journal?.isDone(entryPath) == true) {
                    // Resume: a entrada já está em disco, mas o stream TAR é
                    // sequencial — drenar mantém o alinhamento da leitura.
                    if (!entry.isDirectory) {
                        drainEntry(tar)
                        processed += entry.size.coerceAtLeast(0L)
                        val repProcessed = if (totalBytes > 0L) processed else counting.count.coerceAtMost(archiveBytes)
                        val repTotal = if (totalBytes > 0L) totalBytes else archiveBytes
                        emitter.emit(label, repProcessed, repTotal)
                    }
                    continue
                }
                if (entry.isDirectory) {
                    if (!target.isDirectory && !target.mkdirs()) {
                        throw IOException(
                            tr(
                                "Não foi possível criar o diretório: ${target.path}",
                                "Could not create directory: ${target.path}",
                                "No se pudo crear el directorio: ${target.path}",
                            ),
                        )
                    }
                } else {
                    val startProcessed = if (totalBytes > 0L) processed else counting.count.coerceAtMost(archiveBytes)
                    val repTotal = if (totalBytes > 0L) totalBytes else archiveBytes
                    emitter.emit(label, startProcessed, repTotal, force = true)
                    target.parentFile?.mkdirs()
                    try {
                        BufferedOutputStream(target.outputStream(), COPY_BUFFER_SIZE).use { output ->
                            while (true) {
                                val n = tar.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                                processed += n
                                val repProcessed = if (totalBytes > 0L) processed else counting.count.coerceAtMost(archiveBytes)
                                emitter.emit(label, repProcessed, repTotal)
                            }
                        }
                    } catch (t: Throwable) {
                        runCatching { target.delete() }
                        throw t
                    }
                    val mtime = entry.lastModifiedDate?.time ?: 0L
                    if (mtime > 0L) target.setLastModified(mtime)
                }
                journal?.markDone(entryPath)
            }
            consumedArchiveBytes = counting.count
            val finalTotal = if (totalBytes > 0L) totalBytes else archiveBytes
            emitter.emit(null, finalTotal, finalTotal, force = true)
        }
        // In-place: o TarArchiveInputStream já foi fechado (sem fd aberto no Android FUSE);
        // os bytes além dos puxados não são mais necessários e são liberados via truncamento.
        if (options.inPlace) {
            val newLength = truncateFile(archiveFile, consumedArchiveBytes)
            journal?.markTruncated(newLength)
        }
    }

    /**
     * Remove o original após extração in-place bem-sucedida, incluindo volumes
     * divididos de ZIP (`.z01`, `.z02`…) pela convenção de nomenclatura
     * (best effort — falha de remoção não derruba a operação já concluída).
     */
    private fun deleteInPlaceArtifacts(archiveFile: File, format: ArchiveFormat) {
        fun truncateAndDelete(target: File) {
            if (!target.isFile) return
            runCatching { RandomAccessFile(target, "rw").use { it.setLength(0L) } }
            target.delete()
        }

        if (format == ArchiveFormat.ZIP) {
            val parent = archiveFile.parentFile
            if (parent != null) {
                val baseName = archiveFile.nameWithoutExtension
                val mainZip = File(parent, "$baseName.zip")
                if (mainZip.absolutePath != archiveFile.absolutePath) {
                    truncateAndDelete(mainZip)
                }
                var index = 1
                while (index <= 99) {
                    val part = File(parent, "$baseName.z%02d".format(index))
                    if (!part.isFile) break
                    if (part.absolutePath != archiveFile.absolutePath) {
                        truncateAndDelete(part)
                    }
                    index++
                }
            }
        }
        truncateAndDelete(archiveFile)
    }

    // ------------------------------------------------------------------
    // Compressão
    // ------------------------------------------------------------------

    override suspend fun compress(
        sourcePaths: List<String>,
        outputPath: String,
        options: CompressOptions,
        onProgress: ArchiveProgressListener?,
    ): Unit = withContext(Dispatchers.IO) {
        val format = options.format
        if (format in NATIVE_ONLY_FORMATS) throw UnsupportedOperationException(nativeRequiredMessage(format))
        if (format !in supportedFormats) {
            throw IllegalArgumentException(
                tr(
                    "Formato não suportado pela implementação JVM: ${format.label}",
                    "Format not supported by JVM implementation: ${format.label}",
                    "Formato no compatible con la implementación JVM: ${format.label}",
                ),
            )
        }
        if (options.encryptFileNames) {
            throw UnsupportedOperationException(
                tr(
                    "Criptografia de nomes de arquivo não é suportada pelas bibliotecas JVM (ZIP/7z); requer o módulo nativo (NativeArchiveBridge, RAR).",
                    "Filename encryption is not supported by JVM libraries (ZIP/7z); requires native module (NativeArchiveBridge, RAR).",
                    "El cifrado de nombres de archivo no es compatible con las bibliotecas JVM (ZIP/7z); requiere módulo nativo (NativeArchiveBridge, RAR).",
                ),
            )
        }
        if (sourcePaths.isEmpty()) throw IllegalArgumentException(
            tr(
                "Nenhum item selecionado para compactar.",
                "No items selected to compress.",
                "Ningún elemento seleccionado para comprimir.",
            ),
        )

        val sources = sourcePaths.map { path ->
            File(path).absoluteFile.also {
                if (!it.exists()) throw IOException(
                    tr("Origem não encontrada: $path", "Source not found: $path", "Origen no encontrado: $path"),
                )
            }
        }

        val emitter = ProgressEmitter(onProgress)
        val totalBytes = sources.sumOf { sizeOfTree(it) }
        val processed = LongRef(0L)

        if (options.separateArchivePerItem) {
            // Um arquivo por item: <dir>/<nomeDoItem>.<ext> (.001, .002… em colisão).
            val created = mutableListOf<File>()
            try {
                sources.forEach { source ->
                    val target = perItemOutputFor(source, outputPath, format)
                    created += target
                    compressSingle(listOf(source), target, format, options, emitter, processed, totalBytes)
                }
            } catch (e: Throwable) {
                // Falhou no meio (inclusive OutOfMemoryError): não deixa
                // arquivos parciais; origens intactas.
                created.forEach { it.delete() }
                throw e
            }
        } else {
            val output = File(outputPath).absoluteFile
            output.parentFile?.mkdirs()
            try {
                compressSingle(sources, output, format, options, emitter, processed, totalBytes)
            } catch (e: Throwable) {
                runCatching { output.delete() }
                throw e
            }
        }

        emitter.emit(null, totalBytes, totalBytes, force = true)

        // deleteSourceAfter somente após TUDO concluir sem erros.
        if (options.deleteSourceAfter) {
            sources.forEach { deleteRecursively(it) }
        }
    }

    /**
     * Caminho de saída para `separateArchivePerItem`: `<dir>/<nomeDoItem>.<ext>`,
     * em que dir é o próprio [outputPath] (se for diretório) ou o pai. Em
     * colisão de nome, acresce `.001`, `.002`…
     */
    private fun perItemOutputFor(source: File, outputPath: String, format: ArchiveFormat): File {
        val base = File(outputPath).absoluteFile
        val dir = if (base.isDirectory) base else base.parentFile ?: File(".")
        return firstUnused(File(dir, "${source.name}.${format.extensions.first()}"))
    }

    private fun firstUnused(file: File): File {
        if (!file.exists()) return file
        var index = 1
        while (true) {
            val candidate = File(file.parentFile, "${file.name}.%03d".format(index))
            if (!candidate.exists()) return candidate
            index++
        }
    }

    private fun compressSingle(
        sources: List<File>,
        output: File,
        format: ArchiveFormat,
        options: CompressOptions,
        emitter: ProgressEmitter,
        processed: LongRef,
        totalBytes: Long,
    ) {
        // Começo limpo: nunca anexar a um arquivo pré-existente.
        if (output.exists()) output.delete()
        when (format) {
            ArchiveFormat.ZIP -> compressZip(sources, output, options, emitter, processed, totalBytes)
            ArchiveFormat.SEVEN_Z -> compressSevenZ(sources, output, options, emitter, processed, totalBytes)
            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2,
            ArchiveFormat.TAR_XZ, ArchiveFormat.TAR_LZ4 ->
                compressTarFamily(sources, output, format, options, emitter, processed, totalBytes)
            else -> throw IllegalArgumentException("Formato não suportado pela implementação JVM: ${format.label}")
        }
    }

    /** ZIP nativo multi-core (NEON + HW CRC32) quando sem senha; fallback para Zip4j com AES-256. */
    private fun compressZip(
        sources: List<File>,
        output: File,
        options: CompressOptions,
        emitter: ProgressEmitter,
        processed: LongRef,
        totalBytes: Long,
    ) {
        if (options.password == null && NativeArchiveBridge.isNativeAvailable()) {
            val baseDone = processed.value
            var nativeErr: String? = null
            var bridgeFailure: Throwable? = null
            val callback = object : NativeProgressCallback {
                override fun onProgress(currentFile: String?, bytesProcessed: Long, totalBytesLocal: Long): Boolean {
                    return try {
                        val combined = (baseDone + bytesProcessed).coerceAtMost(totalBytes)
                        emitter.emit(currentFile, combined, totalBytes, force = currentFile == null)
                        true
                    } catch (t: Throwable) {
                        bridgeFailure = t
                        false
                    }
                }

                override fun onEntryDone(entryPath: String) = Unit
                override fun onError(message: String) {
                    nativeErr = message
                }
            }
            when (NativeArchiveBridge.compressZip(sources.map { it.absolutePath }, output.absolutePath, options.level, callback)) {
                NativeArchiveBridge.RESULT_OK -> {
                    processed.value = baseDone + sources.sumOf { sizeOfTree(it) }
                    return
                }
                NativeArchiveBridge.RESULT_CANCELLED -> throw (bridgeFailure ?: CancellationException("Compression cancelled"))
                NativeArchiveBridge.RESULT_ERROR -> throw IOException(nativeErr ?: "Native ZIP compression failed")
                // RESULT_FALLBACK_JVM: segue para Zip4j
            }
        }

        val useStore = options.level == CompressionLevel.STORE && options.password == null
        val baseParams = ZipParameters().apply {
            compressionMethod = if (useStore) CompressionMethod.STORE else CompressionMethod.DEFLATE
            compressionLevel = zip4jLevelFor(options.level)
            // AES exige compressão; STORE + senha seria combinação inválida.
            if (options.password != null) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }
        val zipFile = if (options.password != null) {
            ZipFile(output, options.password.toCharArray())
        } else {
            ZipFile(output)
        }

        fun collectEntries(file: File, prefix: String, out: MutableList<Pair<File, String>>) {
            val entryName = prefix + file.name
            if (file.isDirectory) {
                val children = file.listFiles()?.sortedBy { it.name }.orEmpty()
                if (children.isEmpty()) {
                    out += file to "$entryName/"
                } else {
                    children.forEach { collectEntries(it, "$entryName/", out) }
                }
            } else {
                out += file to entryName
            }
        }

        val entries = mutableListOf<Pair<File, String>>()
        sources.forEach { collectEntries(it, "", entries) }

        zipFile.use { zip ->
            entries.forEach { (file, entryName) ->
                if (file.isDirectory) {
                    val dirParams = ZipParameters(baseParams).apply {
                        fileNameInZip = entryName
                        lastModifiedFileTime = file.lastModified()
                        if (useStore) entrySize = 0L
                    }
                    zip.addStream(ByteArrayInputStream(ByteArray(0)), dirParams)
                } else {
                    val label = file.name
                    emitter.emit(label, processed.value, totalBytes, force = true)
                    val entryParams = ZipParameters(baseParams).apply {
                        fileNameInZip = entryName
                        lastModifiedFileTime = file.lastModified()
                        if (useStore) entrySize = file.length().coerceAtLeast(0L)
                    }
                    FileInputStream(file).use { rawIn ->
                        val progressStream = object : FilterInputStream(rawIn) {
                            override fun read(): Int {
                                val b = super.read()
                                if (b >= 0) {
                                    processed.value++
                                    emitter.emit(label, processed.value, totalBytes)
                                }
                                return b
                            }

                            override fun read(b: ByteArray, off: Int, len: Int): Int {
                                val n = super.read(b, off, len)
                                if (n > 0) {
                                    processed.value += n
                                    emitter.emit(label, processed.value, totalBytes)
                                }
                                return n
                            }
                        }
                        zip.addStream(progressStream, entryParams)
                    }
                }
            }
        }
    }

    /** 7z via Commons Compress: COPY/DEFLATE/LZMA2 + senha opcional. */
    private fun compressSevenZ(
        sources: List<File>,
        output: File,
        options: CompressOptions,
        emitter: ProgressEmitter,
        processed: LongRef,
        totalBytes: Long,
    ) {
        val sevenZ = if (options.password != null) {
            SevenZOutputFile(output, options.password.toCharArray())
        } else {
            SevenZOutputFile(output)
        }
        sevenZ.use { out ->
            // Método padrão para todas as entradas; consumido no finish().
            out.setContentCompression(sevenZMethodFor(options.level))
            sources.forEach { source ->
                addSourceToSevenZ(out, source, "", emitter, processed, totalBytes)
            }
        }
    }

    /** Adiciona arquivo/pasta recursivamente ao 7z em escrita. */
    private fun addSourceToSevenZ(
        out: SevenZOutputFile,
        source: File,
        prefix: String,
        emitter: ProgressEmitter,
        processed: LongRef,
        totalBytes: Long,
    ) {
        val entryName = prefix + source.name
        if (source.isDirectory) {
            val dirEntry = SevenZArchiveEntry()
            dirEntry.name = entryName
            dirEntry.isDirectory = true
            out.putArchiveEntry(dirEntry)
            out.closeArchiveEntry()
            source.listFiles()?.sortedBy { it.name }?.forEach {
                addSourceToSevenZ(out, it, entryName + "/", emitter, processed, totalBytes)
            }
        } else {
            val label = source.name
            emitter.emit(label, processed.value, totalBytes, force = true)
            val entry = out.createArchiveEntry(source, entryName)
            out.putArchiveEntry(entry)
            FileInputStream(source).use { input ->
                // SevenZOutputFile não é um OutputStream: cópia manual em blocos.
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    processed.value += read
                    emitter.emit(label, processed.value, totalBytes)
                }
            }
            out.closeArchiveEntry()
        }
    }

    /**
     * TAR + compressão (gzip/bzip2/xz/lz4 ou puro) via Commons Compress.
     *
     * Fechamento em cascata via `use`: `TarArchiveOutputStream.close()` chama
     * `finish()` (marcadores de fim do TAR) e fecha a cadeia até o
     * `FileOutputStream`. Exceção: o `XZCompressorOutputStream` NÃO grava o
     * trailer no `close()` — o `finish()` é chamado explicitamente antes.
     */
    private fun compressTarFamily(
        sources: List<File>,
        output: File,
        format: ArchiveFormat,
        options: CompressOptions,
        emitter: ProgressEmitter,
        processed: LongRef,
        totalBytes: Long,
    ) {
        BufferedOutputStream(FileOutputStream(output), COPY_BUFFER_SIZE).use { fileOut ->
            val compOut = outputCompressorFor(format, fileOut, options.level)
            TarArchiveOutputStream(compOut).use { tarOut ->
                tarOut.setLongFileMode(TarArchiveOutputStream.LONGFILE_GNU)
                tarOut.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                sources.forEach { source ->
                    addSourceToTar(tarOut, source, "", emitter, processed, totalBytes)
                }
                // Marca o fim do TAR (dois blocos zeros) ANTES do trailer do
                // compressor; os marcadores fazem parte dos dados comprimidos.
                tarOut.finish()
                // XZ: o close() do XZOutputStream já grava o trailer. Um finish()
                // explícito aqui fazia o flush() do close em cascata falhar com
                // "Stream finished or closed" (TAR.XZ nunca concluía).
                if (compOut is ParallelGzipOutputStream) {
                    compOut.finish()
                }
            }
            // fileOut já foi fechado pela cascata; este close é idempotente.
        }
    }

    /** Adiciona arquivo/pasta recursivamente ao TAR em escrita. */
    private fun addSourceToTar(
        tarOut: TarArchiveOutputStream,
        source: File,
        prefix: String,
        emitter: ProgressEmitter,
        processed: LongRef,
        totalBytes: Long,
    ) {
        val entryName = prefix + source.name
        if (source.isDirectory) {
            val dirEntry = TarArchiveEntry(source, entryName)
            tarOut.putArchiveEntry(dirEntry)
            tarOut.closeArchiveEntry()
            source.listFiles()?.sortedBy { it.name }?.forEach {
                addSourceToTar(tarOut, it, entryName + "/", emitter, processed, totalBytes)
            }
        } else {
            val label = source.name
            emitter.emit(label, processed.value, totalBytes, force = true)
            val fileEntry = TarArchiveEntry(source, entryName)
            tarOut.putArchiveEntry(fileEntry)
            BufferedInputStream(FileInputStream(source), COPY_BUFFER_SIZE).use { input ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    tarOut.write(buffer, 0, read)
                    processed.value += read
                    emitter.emit(label, processed.value, totalBytes)
                }
            }
            tarOut.closeArchiveEntry()
        }
    }

    /** Stream de saída do compressor correspondente ao formato TAR. */
    private fun outputCompressorFor(
        format: ArchiveFormat,
        output: OutputStream,
        level: CompressionLevel,
    ): OutputStream = when (format) {
        ArchiveFormat.TAR -> output
        ArchiveFormat.TAR_GZ -> {
            val zLevel = gzipLevelFor(level)
            if (zLevel > 0 && NativeArchiveBridge.isNativeAvailable()) {
                ParallelGzipOutputStream(output, zLevel)
            } else {
                GzipCompressorOutputStream(
                    output,
                    GzipParameters().apply { compressionLevel = zLevel },
                )
            }
        }
        ArchiveFormat.TAR_BZ2 -> BZip2CompressorOutputStream(output, bzip2LevelFor(level))
        ArchiveFormat.TAR_XZ -> XZCompressorOutputStream(output, xzPresetFor(level))
        ArchiveFormat.TAR_LZ4 -> FramedLZ4CompressorOutputStream(output)
        else -> throw IllegalArgumentException(
            tr(
                "Formato TAR não suportado para escrita: $format",
                "TAR format not supported for writing: $format",
                "Formato TAR no compatible para escritura: $format",
            ),
        )
    }

    // ------------------------------------------------------------------
    // Mapeamentos de níveis de compressão
    // ------------------------------------------------------------------

    private fun zip4jLevelFor(level: CompressionLevel): Zip4jLevel = when (level) {
        CompressionLevel.STORE -> Zip4jLevel.NO_COMPRESSION
        CompressionLevel.FAST -> Zip4jLevel.FAST
        CompressionLevel.NORMAL -> Zip4jLevel.NORMAL
        CompressionLevel.MAXIMUM -> Zip4jLevel.MAXIMUM
        CompressionLevel.ULTRA -> Zip4jLevel.ULTRA
    }

    private fun sevenZMethodFor(level: CompressionLevel): SevenZMethod = when (level) {
        CompressionLevel.STORE -> SevenZMethod.COPY
        CompressionLevel.FAST -> SevenZMethod.DEFLATE
        CompressionLevel.NORMAL, CompressionLevel.MAXIMUM, CompressionLevel.ULTRA -> SevenZMethod.LZMA2
    }

    /** gzip: nível do Deflater 0–9 (0 = sem compressão). */
    private fun gzipLevelFor(level: CompressionLevel): Int = when (level) {
        CompressionLevel.STORE -> 0
        CompressionLevel.FAST -> 1
        CompressionLevel.NORMAL -> 5
        CompressionLevel.MAXIMUM, CompressionLevel.ULTRA -> 9
    }

    /** bzip2: nível de bloco 1–9. */
    private fun bzip2LevelFor(level: CompressionLevel): Int = when (level) {
        CompressionLevel.STORE, CompressionLevel.FAST -> 1
        CompressionLevel.NORMAL -> 5
        CompressionLevel.MAXIMUM, CompressionLevel.ULTRA -> 9
    }

    /** xz: preset 0–9 (0 = mais rápido; o xz não possui modo "store"). */
    private fun xzPresetFor(level: CompressionLevel): Int {
        val requested = when (level) {
            CompressionLevel.STORE, CompressionLevel.FAST -> 0
            CompressionLevel.NORMAL -> 6
            CompressionLevel.MAXIMUM -> 8
            CompressionLevel.ULTRA -> 9
        }
        return xzPresetWithinMemory(requested, Runtime.getRuntime().maxMemory())
    }

    /** Soma total (bytes) de um arquivo ou árvore de pastas. */
    private fun sizeOfTree(file: File): Long =
        if (file.isDirectory) {
            file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } else {
            file.length().coerceAtLeast(0L)
        }

    /**
     * Stream GZIP paralelo multi-core (RFC 1952) usando blocos de 1 MB
     * comprimidos em paralelo via JNI + CRC32 acelerado por hardware ARMv8.
     */
    private class ParallelGzipOutputStream(
        private val out: OutputStream,
        private val level: Int,
        private val blockSize: Int = 1024 * 1024,
    ) : OutputStream() {

        private val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
        private val pool = Executors.newFixedThreadPool(threads)
        private val pending = ArrayDeque<Future<BlockResult>>()
        private var currentBuf = ByteArray(blockSize)
        private var currentPos = 0
        private var totalInputBytes = 0L
        private var totalCrc = 0L
        private var hasCrc = false
        private var finished = false
        private var closed = false

        private class BlockResult(
            val comp: ByteArray,
            val rawLen: Int,
            val crc: Long,
        )

        init {
            // Cabeçalho RFC 1952 padrão (10 bytes)
            out.write(byteArrayOf(0x1f, 0x8b.toByte(), 0x08, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x03))
        }

        override fun write(b: Int) {
            currentBuf[currentPos++] = b.toByte()
            if (currentPos == blockSize) {
                submitBlock(isFinal = false)
            }
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            var pos = off
            var rem = len
            while (rem > 0) {
                val space = blockSize - currentPos
                val chunk = minOf(rem, space)
                System.arraycopy(b, pos, currentBuf, currentPos, chunk)
                currentPos += chunk
                pos += chunk
                rem -= chunk
                if (currentPos == blockSize) {
                    submitBlock(isFinal = false)
                }
            }
        }

        private fun submitBlock(isFinal: Boolean) {
            val data = currentBuf
            val size = currentPos
            currentBuf = if (isFinal) ByteArray(0) else ByteArray(blockSize)
            currentPos = 0
            totalInputBytes += size
            val fut = pool.submit(Callable {
                val crc = NativeArchiveBridge.crc32(data, size, 0L)
                    ?: CRC32().apply { update(data, 0, size) }.value
                val comp = NativeArchiveBridge.deflateBlock(data, size, level, isFinal)
                    ?: throw IOException("Native deflateBlock failed")
                BlockResult(comp, size, crc)
            })
            pending.addLast(fut)
            // Mantém até 2x núcleos em voo para limitar uso de RAM
            while (pending.size > threads * 2) {
                drainOne()
            }
        }

        private fun drainOne() {
            val res = pending.removeFirst().get()
            if (res.comp.isNotEmpty()) {
                out.write(res.comp)
            }
            if (res.rawLen > 0) {
                totalCrc = if (!hasCrc) {
                    hasCrc = true
                    res.crc
                } else {
                    NativeArchiveBridge.crc32Combine(totalCrc, res.crc, res.rawLen.toLong())
                        ?: throw IOException("Native crc32Combine failed")
                }
            }
        }

        fun finish() {
            if (finished) return
            finished = true
            try {
                // Bloco final usa Z_FINISH (encerra o stream deflate RFC 1951)
                submitBlock(isFinal = true)
                while (pending.isNotEmpty()) {
                    drainOne()
                }
                // Trailer RFC 1952: CRC32 (4 bytes LE) + ISIZE mod 2^32 (4 bytes LE)
                val isize = totalInputBytes and 0xFFFFFFFFL
                val trailer = ByteArray(8)
                trailer[0] = (totalCrc and 0xFF).toByte()
                trailer[1] = ((totalCrc ushr 8) and 0xFF).toByte()
                trailer[2] = ((totalCrc ushr 16) and 0xFF).toByte()
                trailer[3] = ((totalCrc ushr 24) and 0xFF).toByte()
                trailer[4] = (isize and 0xFF).toByte()
                trailer[5] = ((isize ushr 8) and 0xFF).toByte()
                trailer[6] = ((isize ushr 16) and 0xFF).toByte()
                trailer[7] = ((isize ushr 24) and 0xFF).toByte()
                out.write(trailer)
                out.flush()
            } finally {
                pool.shutdownNow()
            }
        }

        override fun close() {
            if (closed) return
            closed = true
            try {
                if (!finished) finish()
            } finally {
                pool.shutdownNow()
                out.close()
            }
        }
    }
}

/**
 * Maior preset XZ ≤ [requested] cujo encoder cabe em ~1/3 de [maxHeapBytes].
 * O preset 9 do XZ pede ~674 MB (dicionário de 64 MB) — no heap típico de
 * 256 MB de um app Android isso dava OutOfMemoryError ao compactar TAR.XZ
 * em "Máxima"/"Ultra".
 */
internal fun xzPresetWithinMemory(requested: Int, maxHeapBytes: Long): Int {
    val budgetKiB = (maxHeapBytes / 3L / 1024L).coerceAtLeast(1L)
    var preset = requested.coerceIn(0, 9)
    while (preset > 0 && org.tukaani.xz.LZMA2Options(preset).encoderMemoryUsage > budgetKiB) preset--
    return preset
}
