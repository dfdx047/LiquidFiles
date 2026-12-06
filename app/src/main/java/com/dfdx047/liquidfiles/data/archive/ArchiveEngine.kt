package com.dfdx047.liquidfiles.data.archive

import android.content.Context
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.FileBackend
import com.dfdx047.liquidfiles.data.tasks.TaskCancelledException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile as Zip4jFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.EncryptionMethod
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
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Arquivo compactado já resolvido para um [File] local (direto ou cópia de cache). */
class ResolvedArchive(val file: File, val isTempCopy: Boolean) {
    fun release() {
        if (isTempCopy) runCatching { file.delete() }
    }
}

/** Fonte de entrada para compactação (backend + caminho + nome + tamanho). */
data class CompressSource(
    val backend: FileBackend,
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long = -1,
)

/** Relatório de progresso do motor: bytes acumulados, total, arquivo atual. */
typealias ArchiveReport = (doneBytes: Long, totalBytes: Long, currentFile: String) -> Unit

private const val BUF = 1 shl 16

/**
 * Motor multi-formato da Fase 2: lista, extrai, testa integridade e compacta
 * ZIP/7z/TAR/TAR.GZ/TAR.BZ2/TAR.XZ sobre qualquer [FileBackend] (Local, Root,
 * Shizuku, SAF). Arquivos de backends remotos são resolvidos para uma cópia
 * local de cache antes de usar as bibliotecas (zip4j/commons-compress).
 */
object ArchiveEngine {

    // ------------------------------------------------------------ resolução

    /** Entrega um [File] local para o arquivo: direto (LOCAL/ROOT/Shizuku em /storage) ou cópia de cache. */
    suspend fun resolveToLocal(context: Context, backend: FileBackend, path: String): ResolvedArchive =
        withContext(Dispatchers.IO) {
            val f = File(path)
            if (f.isFile) {
                val direct = backend.mode == BackendMode.LOCAL ||
                    ((backend.mode == BackendMode.ROOT || backend.mode == BackendMode.SHIZUKU) &&
                        path.startsWith("/storage/") && f.canRead())
                if (direct) return@withContext ResolvedArchive(f, isTempCopy = false)
            }
            val input = backend.openInputStream(path) ?: throw IOException("Não foi possível abrir $path")
            val dir = File(context.cacheDir, "archive_cache").apply { mkdirs() }
            val safe = path.substringAfterLast('/').replace(Regex("[^a-zA-Z0-9._-]"), "_").take(100)
            val tmp = File(dir, "${System.currentTimeMillis()}_$safe")
            input.use { i ->
                FileOutputStream(tmp).use { o -> i.copyTo(o, BUF) }
            }
            ResolvedArchive(tmp, isTempCopy = true)
        }

    // ------------------------------------------------------------ listagem

    suspend fun listEntries(
        resolved: ResolvedArchive,
        format: ArchiveFormat,
        password: CharArray? = null,
    ): List<ArchiveEntry> = withContext(Dispatchers.IO) {
        when (format) {
            ArchiveFormat.ZIP -> listZip(resolved.file, password)
            ArchiveFormat.SEVEN_Z -> listSevenZip(resolved.file, password)
            else -> listTar(resolved.file, format)
        }
    }

    private fun listZip(file: File, password: CharArray?): List<ArchiveEntry> {
        val zf = if (password != null) Zip4jFile(file, password) else Zip4jFile(file)
        return zf.getFileHeaders().map { h ->
            ArchiveEntry(
                name = h.fileName,
                size = h.uncompressedSize,
                compressedSize = h.compressedSize,
                isDirectory = h.isDirectory,
                lastModified = h.lastModifiedTimeEpoch,
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun listSevenZip(file: File, password: CharArray?): List<ArchiveEntry> {
        SevenZFile(file).use { z7 ->
            return z7.entries.map { e ->
                ArchiveEntry(
                    name = e.name ?: "",
                    size = e.size,
                    compressedSize = -1,
                    isDirectory = e.isDirectory,
                    lastModified = -1,
                )
            }
        }
    }

    private fun listTar(file: File, format: ArchiveFormat): List<ArchiveEntry> {
        openTarInput(file, format).use { tas ->
            val out = mutableListOf<ArchiveEntry>()
            while (true) {
                val e = tas.nextEntry ?: break
                out.add(
                    ArchiveEntry(
                        name = e.name,
                        size = if (e.isDirectory) -1 else e.size,
                        compressedSize = -1,
                        isDirectory = e.isDirectory,
                        lastModified = -1,
                    )
                )
            }
            return out
        }
    }

    // ------------------------------------------------------------ extração

    /**
     * Extrai entradas para [destDir] via [backend]. [selectedNames] = null extrai
     * tudo; caso contrário, apenas as entradas cujos nomes batem. Retorna quantos
     * itens foram criados.
     */
    suspend fun extract(
        resolved: ResolvedArchive,
        format: ArchiveFormat,
        backend: FileBackend,
        destDir: String,
        selectedNames: Set<String>?,
        password: CharArray?,
        report: ArchiveReport,
        isCancelled: () -> Boolean,
    ): Int = withContext(Dispatchers.IO) {
        val entries = listEntries(resolved, format, password)
        val targets = if (selectedNames == null) {
            entries
        } else {
            entries.filter { it.name in selectedNames }
        }
        if (targets.isEmpty()) return@withContext 0

        val total = targets.filter { !it.isDirectory }.sumOf { it.size.coerceAtLeast(0) }
        var done = 0L
        fun emit(current: String) {
            report(done, total, current)
            if (isCancelled()) throw TaskCancelledException()
        }

        var count = 0
        when (format) {
            ArchiveFormat.ZIP -> count = extractZip(resolved.file, password, backend, destDir, targets) { d, cur ->
                done += d; emit(cur)
            }
            ArchiveFormat.SEVEN_Z -> count = extractSevenZip(resolved.file, password, backend, destDir, targets) { d, cur ->
                done += d; emit(cur)
            }
            else -> count = extractTar(resolved.file, format, backend, destDir, targets) { d, cur ->
                done += d; emit(cur)
            }
        }
        report(done.coerceAtMost(total), total, "")
        count
    }

    private suspend fun extractZip(
        file: File,
        password: CharArray?,
        backend: FileBackend,
        destDir: String,
        targets: List<ArchiveEntry>,
        onBytes: (Long, String) -> Unit,
    ): Int {
        val zf = if (password != null) Zip4jFile(file, password) else Zip4jFile(file)
        val headers = zf.getFileHeaders()
        var count = 0
        for (target in targets) {
            val clean = sanitizeEntryName(target.name) ?: continue
            val destPath = joinPath(destDir, clean)
            if (target.isDirectory) {
                backend.mkdir(destPath)
                count++
                continue
            }
            val header = headers.firstOrNull { it.fileName == target.name } ?: continue
            ensureParents(backend, destPath)
            val input = zf.getInputStream(header)
            val output = backend.openOutputStream(destPath)
                ?: throw IOException("Destino inacessível: $destPath")
            input.use { i -> output.use { o -> copyReporting(i, o, onBytes, clean) } }
            count++
        }
        return count
    }

    @Suppress("DEPRECATION")
    private suspend fun extractSevenZip(
        file: File,
        password: CharArray?,
        backend: FileBackend,
        destDir: String,
        targets: List<ArchiveEntry>,
        onBytes: (Long, String) -> Unit,
    ): Int {
        SevenZFile(file).use { z7 ->
            val byName = z7.entries.associateBy { it.name ?: "" }
            var count = 0
            for (target in targets) {
                val clean = sanitizeEntryName(target.name) ?: continue
                val entry = byName[target.name] ?: continue
                val destPath = joinPath(destDir, clean)
                if (target.isDirectory || entry.isDirectory) {
                    backend.mkdir(destPath)
                    count++
                    continue
                }
                ensureParents(backend, destPath)
                val input = z7.getInputStream(entry)
                val output = backend.openOutputStream(destPath)
                    ?: throw IOException("Destino inacessível: $destPath")
                input.use { i -> output.use { o -> copyReporting(i, o, onBytes, clean) } }
                count++
            }
            return count
        }
    }

    private suspend fun extractTar(
        file: File,
        format: ArchiveFormat,
        backend: FileBackend,
        destDir: String,
        targets: List<ArchiveEntry>,
        onBytes: (Long, String) -> Unit,
    ): Int {
        val names = targets.map { it.name }.toSet()
        var count = 0
        openTarInput(file, format).use { tas ->
            while (true) {
                val e = tas.nextEntry ?: break
                if (e.name !in names) continue
                val clean = sanitizeEntryName(e.name) ?: continue
                val destPath = joinPath(destDir, clean)
                if (e.isDirectory) {
                    backend.mkdir(destPath)
                    count++
                    continue
                }
                ensureParents(backend, destPath)
                val output = backend.openOutputStream(destPath)
                    ?: throw IOException("Destino inacessível: $destPath")
                output.use { o -> copyReporting(tas, o, onBytes, clean) }
                count++
            }
        }
        return count
    }

    // ------------------------------------------------------------ integridade

    /**
     * Testa integridade: valida a estrutura e lê todas as entradas até o fim
     * conferindo CRC (ZIP/7z) ou ausência de truncamento (TAR).
     */
    suspend fun testIntegrity(
        resolved: ResolvedArchive,
        format: ArchiveFormat,
        password: CharArray?,
        report: ArchiveReport,
        isCancelled: () -> Boolean,
    ): ArchiveTestResult = withContext(Dispatchers.IO) {
        try {
            var entries = 0
            var bytes = 0L
            fun emit(current: String) {
                report(bytes, -1, current)
                if (isCancelled()) throw TaskCancelledException()
            }
            when (format) {
                ArchiveFormat.ZIP -> {
                    val zf = if (password != null) Zip4jFile(resolved.file, password) else Zip4jFile(resolved.file)
                    for (h in zf.getFileHeaders()) {
                        if (h.isDirectory) continue
                        entries++
                        emit(h.fileName)
                        val crc = CRC32()
                        zf.getInputStream(h).use { i -> drainCounted(i) { b, buf, off, len -> crc.update(buf, off, len); b } }
                        if (h.crc.toInt() != 0 && crc.value != h.crc.toLong() && crc.value != h.crc.toLong() and 0xFFFFFFFFL) {
                            throw IOException("CRC inválido em ${h.fileName}")
                        }
                        bytes += h.uncompressedSize
                    }
                }
                ArchiveFormat.SEVEN_Z -> {
                    @Suppress("DEPRECATION")
                    SevenZFile(resolved.file).use { z7 ->
                        for (e in z7.entries) {
                            if (e.isDirectory) continue
                            entries++
                            emit(e.name ?: "")
                            // a leitura completa valida o CRC internamente (7z)
                            z7.getInputStream(e).use { i -> drainCounted(i) { b, _, _, _ -> b } }
                            bytes += e.size
                        }
                    }
                }
                else -> {
                    openTarInput(resolved.file, format).use { tas ->
                        while (true) {
                            val e = tas.nextEntry ?: break
                            if (e.isDirectory) continue
                            entries++
                            emit(e.name)
                            drainCounted(tas) { b, _, _, _ -> b }
                            bytes += e.size
                        }
                    }
                }
            }
            ArchiveTestResult(ok = true, entries = entries, bytes = bytes)
        } catch (t: TaskCancelledException) {
            throw t
        } catch (t: Throwable) {
            ArchiveTestResult(
                ok = false,
                entries = 0,
                bytes = 0,
                error = t.message?.take(200) ?: t.javaClass.simpleName,
            )
        }
    }

    /** Drena o stream contando bytes; [count] permite alimentar CRC32. */
    private fun drainCounted(input: InputStream, count: (Int, ByteArray, Int, Int) -> Int): Long {
        val buf = ByteArray(BUF)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            count(n, buf, 0, n)
            total += n
        }
        return total
    }

    // ------------------------------------------------------------ compactação

    private data class StagedFile(val relName: String, val file: File, val size: Long, val crc: Long)

    /**
     * Compacta [sources] (arquivos e/ou pastas) em [destDir]/[destName].
     * Estratégia: staging local dos fontes (necessário para CRC antecipado,
     * senha e nomes de entrada controlados), escrita do arquivo temporário e
     * transferência final via backend de destino.
     */
    suspend fun compress(
        context: Context,
        sources: List<CompressSource>,
        format: ArchiveFormat,
        level: CompressLevel,
        password: CharArray?,
        destBackend: FileBackend,
        destDir: String,
        destName: String,
        report: ArchiveReport,
        isCancelled: () -> Boolean,
    ): String = withContext(Dispatchers.IO) {
        // 1)Achata a árvore de origem
        val flat = mutableListOf<CompressSource>()
        for (src in sources) collectSources(src, "", flat)
        if (flat.isEmpty()) throw IOException("Nada para compactar")

        val payload = flat.sumOf { it.size.coerceAtLeast(0).let { s -> if (s <= 0) 1024 else s } }
        val totalPhases = payload * 3 // staging + escrita + transferência

        val tmpRoot = File(context.cacheDir, "compress_${System.currentTimeMillis()}").apply { mkdirs() }
        val stageDir = File(tmpRoot, "stage").apply { mkdirs() }
        val tmpArchive = File(tmpRoot, "archive_tmp.${format.extension}")
        try {
            // 2)Staging: copia cada fonte preservando o nome relativo + calcula CRC
            val staged = mutableListOf<StagedFile>()
            var stagedBytes = 0L
            for (src in flat) {
                if (isCancelled()) throw TaskCancelledException()
                val size = if (src.size > 0) src.size else runCatching {
                    src.backend.stat(src.path)?.size ?: -1
                }.getOrDefault(-1).coerceAtLeast(0)
                val target = File(stageDir, src.name)
                target.parentFile?.mkdirs()
                val input = src.backend.openInputStream(src.path) ?: throw IOException("Falha ao ler ${src.name}")
                val crc = CRC32()
                var written = 0L
                input.use { i ->
                    FileOutputStream(target).use { o ->
                        val buf = ByteArray(BUF)
                        while (true) {
                            val n = i.read(buf)
                            if (n <= 0) break
                            o.write(buf, 0, n)
                            crc.update(buf, 0, n)
                            written += n
                            stagedBytes += n
                            report(stagedBytes, totalPhases, src.name)
                            if (isCancelled()) throw TaskCancelledException()
                        }
                    }
                }
                staged.add(StagedFile(src.name, target, written, crc.value))
            }

            // 3)Escrita do arquivo compactado
            var writeBytes = 0L
            fun reportWrite(delta: Long, current: String) {
                writeBytes += delta
                report(payload + writeBytes, totalPhases, current)
                if (isCancelled()) throw TaskCancelledException()
            }
            when (format) {
                ArchiveFormat.ZIP ->
                    if (password != null) writeZipWithPassword(stageDir, tmpArchive, level, password, ::reportWrite)
                    else writeZipPlain(staged, tmpArchive, level, ::reportWrite)
                ArchiveFormat.SEVEN_Z -> writeSevenZip(staged, tmpArchive, level, ::reportWrite)
                else -> writeTar(staged, tmpArchive, format, level, ::reportWrite)
            }

            // 4)Transferência para o destino final
            val destPath = joinPath(destDir, destName)
            ensureParents(destBackend, destPath)
            val output = destBackend.openOutputStream(destPath)
                ?: throw IOException("Destino inacessível: $destPath")
            var transferred = 0L
            FileInputStream(tmpArchive).use { i ->
                output.use { o ->
                    val buf = ByteArray(BUF)
                    while (true) {
                        val n = i.read(buf)
                        if (n <= 0) break
                        o.write(buf, 0, n)
                        transferred += n
                        report(payload * 2 + transferred, totalPhases, destName)
                        if (isCancelled()) throw TaskCancelledException()
                    }
                }
            }
            destPath
        } finally {
            runCatching { tmpRoot.deleteRecursively() }
        }
    }

    private suspend fun collectSources(src: CompressSource, prefix: String, out: MutableList<CompressSource>) {
        if (src.isDirectory) {
            val base = prefix + src.name
            for (child in src.backend.list(src.path)) {
                collectSources(
                    CompressSource(src.backend, child.path, child.name, child.isDirectory, child.size),
                    "$base/",
                    out,
                )
            }
        } else {
            out.add(src.copy(name = prefix + src.name))
        }
    }

    /** ZIP sem senha: java.util.zip com controle total de método/nível (Armazenar = STORED real). */
    private fun writeZipPlain(staged: List<StagedFile>, dest: File, level: CompressLevel, report: (Long, String) -> Unit) {
        ZipOutputStream(FileOutputStream(dest)).use { zos ->
            zos.setLevel(deflateLevel(level))
            for (st in staged) {
                val entry = ZipEntry(st.relName)
                if (level == CompressLevel.STORE) {
                    entry.setMethod(ZipEntry.STORED)
                    entry.size = st.size
                    entry.compressedSize = st.size
                    entry.crc = st.crc
                } else {
                    entry.setMethod(ZipEntry.DEFLATED)
                }
                zos.putNextEntry(entry)
                FileInputStream(st.file).use { i ->
                    val buf = ByteArray(BUF)
                    while (true) {
                        val n = i.read(buf)
                        if (n <= 0) break
                        zos.write(buf, 0, n)
                        report(n.toLong(), st.relName)
                    }
                }
                zos.closeEntry()
            }
        }
    }

    /** ZIP com senha: zip4j com AES-256 a partir do diretório de staging. */
    private fun writeZipWithPassword(
        stageDir: File,
        dest: File,
        level: CompressLevel,
        password: CharArray,
        report: (Long, String) -> Unit,
    ) {
        val zf = Zip4jFile(dest)
        zf.setPassword(password)
        val params = ZipParameters().apply {
            compressionLevel = when (level) {
                CompressLevel.STORE -> CompressionLevel.NO_COMPRESSION
                CompressLevel.FAST -> CompressionLevel.FAST
                CompressLevel.NORMAL -> CompressionLevel.NORMAL
                CompressLevel.MAX -> CompressionLevel.MAXIMUM
            }
            isEncryptFiles = true
            encryptionMethod = EncryptionMethod.AES
            aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
        }
        zf.addFolder(stageDir, params)
        // Progresso granular não exposto pelo zip4j: reporta a fase escrita como concluída
        report(0, "")
    }

    private fun writeSevenZip(staged: List<StagedFile>, dest: File, level: CompressLevel, report: (Long, String) -> Unit) {
        SevenZOutputFile(dest).use { z7 ->
            z7.setContentCompression(
                when (level) {
                    CompressLevel.STORE -> SevenZMethod.COPY
                    CompressLevel.FAST -> SevenZMethod.LZMA
                    else -> SevenZMethod.LZMA2
                }
            )
            for (st in staged) {
                val entry = SevenZArchiveEntry().apply {
                    name = st.relName
                    size = st.size
                    setHasStream(true)
                }
                z7.putArchiveEntry(entry)
                FileInputStream(st.file).use { i ->
                    val buf = ByteArray(BUF)
                    while (true) {
                        val n = i.read(buf)
                        if (n <= 0) break
                        z7.write(buf, 0, n)
                        report(n.toLong(), st.relName)
                    }
                }
                z7.closeArchiveEntry()
            }
        }
    }

    private fun writeTar(staged: List<StagedFile>, dest: File, format: ArchiveFormat, level: CompressLevel, report: (Long, String) -> Unit) {
        val base: OutputStream = FileOutputStream(dest)
        val tar: TarArchiveOutputStream = when (format) {
            ArchiveFormat.TAR -> TarArchiveOutputStream(base)
            ArchiveFormat.TAR_GZ -> TarArchiveOutputStream(
                GzipCompressorOutputStream(
                    base,
                    GzipParameters().apply { setCompressionLevel(gzipLevel(level)) },
                )
            )
            ArchiveFormat.TAR_BZ2 -> TarArchiveOutputStream(BZip2CompressorOutputStream(base))
            ArchiveFormat.TAR_XZ -> TarArchiveOutputStream(XZCompressorOutputStream(base))
            ArchiveFormat.ZIP, ArchiveFormat.SEVEN_Z -> error("unreachable")
        }
        tar.use { t ->
            // entradas de diretório (pais únicos, na ordem)
            val dirs = sortedSetOf<String>()
            for (st in staged) {
                var parent = st.relName.substringBeforeLast('/', "")
                while (parent.isNotEmpty()) {
                    dirs.add(parent)
                    parent = parent.substringBeforeLast('/', "")
                }
            }
            for (d in dirs) {
                val entry = TarArchiveEntry("$d/")
                entry.setSize(0)
                t.putArchiveEntry(entry)
                t.closeArchiveEntry()
            }
            for (st in staged) {
                val entry = TarArchiveEntry(st.relName)
                entry.setSize(st.size)
                t.putArchiveEntry(entry)
                FileInputStream(st.file).use { i ->
                    val buf = ByteArray(BUF)
                    while (true) {
                        val n = i.read(buf)
                        if (n <= 0) break
                        t.write(buf, 0, n)
                        report(n.toLong(), st.relName)
                    }
                }
                t.closeArchiveEntry()
            }
        }
    }

    private fun openTarInput(file: File, format: ArchiveFormat): TarArchiveInputStream {
        val fi = FileInputStream(file)
        return when (format) {
            ArchiveFormat.TAR -> TarArchiveInputStream(fi)
            ArchiveFormat.TAR_GZ -> TarArchiveInputStream(GzipCompressorInputStream(fi))
            ArchiveFormat.TAR_BZ2 -> TarArchiveInputStream(BZip2CompressorInputStream(fi))
            ArchiveFormat.TAR_XZ -> TarArchiveInputStream(XZCompressorInputStream(fi))
            else -> throw IOException("Formato $format não é TAR")
        }
    }

    private fun deflateLevel(level: CompressLevel): Int = when (level) {
        CompressLevel.STORE -> -1
        CompressLevel.FAST -> 1
        CompressLevel.NORMAL -> 5
        CompressLevel.MAX -> 9
    }

    private fun gzipLevel(level: CompressLevel): Int = when (level) {
        CompressLevel.STORE -> 0
        CompressLevel.FAST -> 1
        CompressLevel.NORMAL -> 6
        CompressLevel.MAX -> 9
    }

    // ------------------------------------------------------------ helpers

    /** Impede zip-slip: rejeita caminhos absolutos e travessias "..". */
    fun sanitizeEntryName(raw: String): String? {
        val normalized = raw.replace('\\', '/').trimStart('/')
        if (normalized.isEmpty()) return null
        if (normalized.split("/").any { it == ".." }) return null
        return normalized.trimEnd('/')
    }

    fun joinPath(base: String, name: String): String = when {
        base.isEmpty() -> name
        base.endsWith("/") -> "$base$name"
        else -> "$base/$name"
    }

    private suspend fun ensureParents(backend: FileBackend, path: String) {
        var parent = path.substringBeforeLast('/', "")
        while (parent.isNotEmpty()) {
            runCatching { backend.mkdir(parent) }
            parent = parent.substringBeforeLast('/', "")
        }
    }

    private fun copyReporting(input: InputStream, output: OutputStream, onBytes: (Long, String) -> Unit, name: String) {
        val buf = ByteArray(BUF)
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            output.write(buf, 0, n)
            onBytes(n.toLong(), name)
        }
        output.flush()
    }
}