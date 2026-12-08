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
import java.util.zip.CRC32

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

    override val supportedFormats: Set<ArchiveFormat> = setOf(
        ArchiveFormat.ZIP,
        ArchiveFormat.SEVEN_Z,
        ArchiveFormat.TAR,
        ArchiveFormat.TAR_GZ,
        ArchiveFormat.TAR_BZ2,
        ArchiveFormat.TAR_XZ,
        ArchiveFormat.TAR_LZ4,
    )

    private companion object {
        /** Buffer de E/S usado em cópias, drenagem e verificação. */
        const val COPY_BUFFER_SIZE = 64 * 1024

        /** Formatos que dependem do módulo nativo (ainda não empacotado). */
        val NATIVE_ONLY_FORMATS = setOf(ArchiveFormat.RAR, ArchiveFormat.TAR_ZST)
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
        if (format in NATIVE_ONLY_FORMATS) throw UnsupportedOperationException(nativeRequiredMessage(format))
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

    override suspend fun listEntries(archivePath: String, password: String?): List<ArchiveEntryInfo> =
        withContext(Dispatchers.IO) {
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
            else -> throw UnsupportedOperationException(nativeRequiredMessage(format))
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
    ): Boolean = withContext(Dispatchers.IO) {
        val format = formatOrThrow(archivePath)
        val file = File(archivePath).absoluteFile
        if (!file.isFile) throw IOException("Arquivo não encontrado: $archivePath")
        verifyInternal(format, file, password, onProgress).intact
    }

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
        else -> throw UnsupportedOperationException(nativeRequiredMessage(format))
    }

    /**
     * Passada completa de leitura do ZIP: cada entrada é descomprimida e o
     * CRC-32 calculado é comparado com o CRC do catálogo central. Mismatch
     * explícito => `false`; erros de acesso/senha propagam como exceção.
     */
    private fun verifyZip(archive: File, password: String?, onProgress: ArchiveProgressListener?): VerifyResult {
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
    ): Unit = withContext(Dispatchers.IO) {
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
                format == ArchiveFormat.ZIP || format == ArchiveFormat.SEVEN_Z)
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

        when (format) {
            ArchiveFormat.ZIP -> extractZip(archiveFile, dest, options, journal, totalBytes, onProgress)
            ArchiveFormat.SEVEN_Z -> extractSevenZ(archiveFile, dest, options, journal, totalBytes, onProgress)
            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2,
            ArchiveFormat.TAR_XZ, ArchiveFormat.TAR_LZ4 ->
                extractTarFamily(format, archiveFile, dest, options, journal, totalBytes, onProgress)
            else -> throw UnsupportedOperationException(nativeRequiredMessage(format))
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
     * Wrapper em memória do journal persistente: centraliza a checagem
     * "pulou?" e os checkpoints por entrada (cada `markDone` grava em disco).
     */
    private class JournalContext(var state: ArchiveJournalState?) {

        fun isDone(entryPath: String): Boolean =
            state?.completedEntries?.contains(entryPath) == true

        fun markDone(entryPath: String) {
            state = state?.let { ArchiveJournal.markEntryDone(it, entryPath) }
        }

        fun markTruncated(offset: Long) {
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
                            target.outputStream().use { output ->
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
                                    target.outputStream().use { output ->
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
                        target.outputStream().use { output ->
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
            } catch (e: Exception) {
                // Falhou no meio: não deixa arquivos parciais; origens intactas.
                created.forEach { it.delete() }
                throw e
            }
        } else {
            val output = File(outputPath).absoluteFile
            output.parentFile?.mkdirs()
            try {
                compressSingle(sources, output, format, options, emitter, processed, totalBytes)
            } catch (e: Exception) {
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

    /** ZIP via Zip4j: STORE/DEFLATE + senha opcional com AES-256, com progresso por chunk. */
    private fun compressZip(
        sources: List<File>,
        output: File,
        options: CompressOptions,
        emitter: ProgressEmitter,
        processed: LongRef,
        totalBytes: Long,
    ) {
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
        FileOutputStream(output).use { fileOut ->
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
                if (compOut is XZCompressorOutputStream) {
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
            FileInputStream(source).use { input ->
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
        ArchiveFormat.TAR_GZ -> GzipCompressorOutputStream(
            output,
            GzipParameters().apply { compressionLevel = gzipLevelFor(level) },
        )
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
    private fun xzPresetFor(level: CompressionLevel): Int = when (level) {
        CompressionLevel.STORE, CompressionLevel.FAST -> 0
        CompressionLevel.NORMAL -> 6
        CompressionLevel.MAXIMUM, CompressionLevel.ULTRA -> 9
    }

    /** Soma total (bytes) de um arquivo ou árvore de pastas. */
    private fun sizeOfTree(file: File): Long =
        if (file.isDirectory) {
            file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } else {
            file.length().coerceAtLeast(0L)
        }
}