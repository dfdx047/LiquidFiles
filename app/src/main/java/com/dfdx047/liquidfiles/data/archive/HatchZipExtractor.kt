package com.dfdx047.liquidfiles.data.archive

import com.dfdx047.liquidfiles.data.tasks.TaskCancelledException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.zip.InflaterInputStream

/**
 * Extração In-Place estilo HatchZip para `.zip`:
 *
 * 1. Lê o Central Directory no fim do arquivo via [RandomAccessFile] (com
 *    suporte a ZIP64);
 * 2. Ordena as entradas do MAIOR offset para o MENOR;
 * 3. Extrai cada arquivo para o destino com `fsync` (force) antes de prosseguir;
 * 4. Encolhe o `.zip` no disco com [FileChannel.truncate] em tempo real (cada
 *    truncate remove a entrada já extraída e tudo depois dela) até remover o
 *    arquivo ao final.
 *
 * Requer espaço livre suficiente (a extração acontece antes do truncate).
 * ZIP com senha/AES não é suportado neste modo.
 */
object HatchZipExtractor {

    private const val BUF = 1 shl 16

    private data class CdEntry(
        val name: String,
        val method: Int,
        val flags: Int,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localOffset: Long,
    )

    /** Bytes disponíveis na partição do destino. */
    fun freeSpaceAt(path: String): Long =
        runCatching { android.os.StatFs(path).availableBytes }.getOrDefault(-1)

    /** Soma dos tamanhos descompactados (espaço que a extração vai consumir). */
    suspend fun requiredBytes(zipFile: File): Long = withContext(Dispatchers.IO) {
        JvmArchiveEngine().listEntries(zipFile.absolutePath)
            .filter { !it.isDirectory }
            .sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }

    /** Extrai o ZIP in-place e o remove ao final. Retorna o nº de arquivos extraídos. */
    suspend fun extractInPlace(
        zipFile: File,
        destDir: String,
        report: (doneBytes: Long, totalBytes: Long, currentFile: String) -> Unit,
        isCancelled: () -> Boolean,
    ): Int = withContext(Dispatchers.IO) {
        if (!zipFile.canWrite()) throw IOException("Sem permissão de escrita no arquivo ZIP")
        var count = 0
        val raf = RandomAccessFile(zipFile, "rw")
        try {
            val entries = readCentralDirectory(raf)
            val files = entries.filter { !it.name.endsWith("/") }
            val dirs = entries.filter { it.name.endsWith("/") }
            val total = files.sumOf { it.uncompressedSize.coerceAtLeast(0) }
            var done = 0L

            val dest = File(destDir)
            if (!dest.isDirectory && !dest.mkdirs() && !dest.isDirectory) {
                throw IOException("Destino inválido: $destDir")
            }
            for (d in dirs) {
                val clean = sanitizeEntryName(d.name.trimEnd('/')) ?: continue
                File(dest, clean).mkdirs()
            }

            val ordered = files.sortedByDescending { it.localOffset }
            val channel = raf.channel
            for (entry in ordered) {
                if (isCancelled()) throw TaskCancelledException()
                if (entry.flags and 0x1 != 0 || entry.method == 99) {
                    throw IOException("ZIP com senha/AES não é suportado no modo In-Place (${entry.name})")
                }
                val clean = sanitizeEntryName(entry.name) ?: continue
                val outFile = File(dest, clean)
                outFile.parentFile?.mkdirs()

                // Cabeçalho local: localiza o início dos dados
                channel.position(entry.localOffset)
                val localHead = ByteBuffer.wrap(ByteArray(30)).order(ByteOrder.LITTLE_ENDIAN)
                readFully(channel, localHead)
                if (localHead.int != 0x04034b50) throw IOException("Cabeçalho local inválido em ${entry.name}")
                val nameLen = localHead.getShort(26).toInt() and 0xFFFF
                val extraLen = localHead.getShort(28).toInt() and 0xFFFF
                val dataStart = entry.localOffset + 30 + nameLen + extraLen

                // Extração com fsync antes de encolher o ZIP
                FileOutputStream(outFile).use { fos ->
                    val input = BoundedChannelInputStream(channel, dataStart, entry.compressedSize)
                    val decompressed: InputStream =
                        if (entry.method == 8) InflaterInputStream(input) else input
                    val buf = ByteArray(BUF)
                    while (true) {
                        val n = decompressed.read(buf)
                        if (n <= 0) break
                        fos.write(buf, 0, n)
                        done += n
                        report(done, total, entry.name)
                    }
                    fos.flush()
                    fos.fd.sync() // fsync: dados no disco antes do truncate
                }

                // Encolhe o ZIP em tempo real: remove esta entrada e tudo após ela
                channel.truncate(entry.localOffset)
                channel.force(true)
                count++
            }

            // Tudo extraído: remove o ZIP
            channel.truncate(0)
            channel.force(true)
        } finally {
            runCatching { raf.close() }
            runCatching { zipFile.delete() }
        }
        count
    }

    // ------------------------------------------------------------ parsing ZIP

    /** Impede zip-slip: rejeita caminhos absolutos e travessias "..". */
    private fun sanitizeEntryName(raw: String): String? {
        val normalized = raw.replace('\\', '/').trimStart('/')
        if (normalized.isEmpty()) return null
        if (normalized.split("/").any { it == ".." }) return null
        return normalized.trimEnd('/')
    }

    private fun readFully(channel: FileChannel, buf: ByteBuffer) {
        while (buf.hasRemaining()) {
            if (channel.read(buf) <= 0) throw IOException("Fim inesperado do ZIP")
        }
    }

    /** Lê o EOCD (+ZIP64) e devolve as entradas do Central Directory. */
    private fun readCentralDirectory(raf: RandomAccessFile): List<CdEntry> {
        val len = raf.length()
        val ecdOffset = findEocd(raf, len)
        val ecd = ByteBuffer.wrap(ByteArray(22)).order(ByteOrder.LITTLE_ENDIAN)
        raf.seek(ecdOffset)
        readFully(raf.channel, ecd)
        if (ecd.int != 0x06054b50) throw IOException("EOCD não encontrado — ZIP corrompido?")

        var entriesOnDisk = ecd.getShort(8).toInt() and 0xFFFF
        var cdSize = ecd.getInt(12).toLong() and 0xFFFFFFFFL
        var cdOffset = ecd.getInt(16).toLong() and 0xFFFFFFFFL

        // ZIP64: campos 0xFFFF/0xFFFFFFFF apontam para locator/EOCD estendidos
        if (entriesOnDisk == 0xFFFF || cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL) {
            val locOffset = findZip64Locator(raf, ecdOffset)
            if (locOffset < 0) throw IOException("ZIP64 necessário mas locator não encontrado")
            val locator = ByteBuffer.wrap(ByteArray(20)).order(ByteOrder.LITTLE_ENDIAN)
            raf.seek(locOffset)
            readFully(raf.channel, locator)
            if (locator.int != 0x07064b50) throw IOException("Locator ZIP64 inválido")
            val z64Offset = locator.getLong(8)
            val z64 = ByteBuffer.wrap(ByteArray(56)).order(ByteOrder.LITTLE_ENDIAN)
            raf.seek(z64Offset)
            readFully(raf.channel, z64)
            if (z64.int != 0x06064b50) throw IOException("ZIP64 EOCD inválido")
            entriesOnDisk = z64.getLong(24).toInt()
            cdSize = z64.getLong(32)
            cdOffset = z64.getLong(40)
        }

        val cd = ByteArray(cdSize.coerceAtMost(64L * 1024 * 1024).toInt())
        raf.seek(cdOffset)
        readFully(raf.channel, ByteBuffer.wrap(cd))
        val buf = ByteBuffer.wrap(cd).order(ByteOrder.LITTLE_ENDIAN)

        val out = mutableListOf<CdEntry>()
        var pos = 0
        repeat(entriesOnDisk) {
            if (pos + 46 > cd.size) return@repeat
            if (buf.getInt(pos) != 0x02014b50) throw IOException("Assinatura de Central Directory inválida")
            val flags = buf.getShort(pos + 8).toInt() and 0xFFFF
            val method = buf.getShort(pos + 10).toInt() and 0xFFFF
            var compSize = buf.getInt(pos + 20).toLong() and 0xFFFFFFFFL
            var uncompSize = buf.getInt(pos + 24).toLong() and 0xFFFFFFFFL
            val nameLen = buf.getShort(pos + 28).toInt() and 0xFFFF
            val extraLen = buf.getShort(pos + 30).toInt() and 0xFFFF
            val commentLen = buf.getShort(pos + 32).toInt() and 0xFFFF
            var localOffset = buf.getInt(pos + 42).toLong() and 0xFFFFFFFFL
            val name = String(cd, pos + 46, nameLen, Charsets.UTF_8)

            // Extra field ZIP64 (id 0x0001): substitui campos 0xFFFFFFFF
            if (compSize == 0xFFFFFFFFL || uncompSize == 0xFFFFFFFFL || localOffset == 0xFFFFFFFFL) {
                parseZip64Extra(buf, pos + 46 + nameLen, extraLen, compSize, uncompSize, localOffset)
                    ?.let { (c, u, l) -> compSize = c; uncompSize = u; localOffset = l }
            }
            out.add(CdEntry(name, method, flags, compSize, uncompSize, localOffset))
            pos += 46 + nameLen + extraLen + commentLen
        }
        return out
    }

    /**
     * Percorre extra fields do registro do Central Directory; no campo 0x0001
     * (ZIP64) lê, na ordem canônica, apenas os valores 8 bytes cujos
     * equivalentes de 32 bits estão ausentes (0xFFFFFFFF).
     */
    private fun parseZip64Extra(
        buf: ByteBuffer,
        extraStart: Int,
        extraLen: Int,
        compSize: Long,
        uncompSize: Long,
        localOffset: Long,
    ): Triple<Long, Long, Long>? {
        var p = extraStart
        val end = extraStart + extraLen
        while (p + 4 <= end) {
            val headerId = buf.getShort(p).toInt() and 0xFFFF
            val dataSize = buf.getShort(p + 2).toInt() and 0xFFFF
            if (headerId == 0x0001) {
                var q = p + 4
                var c = compSize
                var u = uncompSize
                var l = localOffset
                if (u == 0xFFFFFFFFL && q + 8 <= end) { u = buf.getLong(q); q += 8 }
                if (c == 0xFFFFFFFFL && q + 8 <= end) { c = buf.getLong(q); q += 8 }
                if (l == 0xFFFFFFFFL && q + 8 <= end) { l = buf.getLong(q); q += 8 }
                return Triple(c, u, l)
            }
            p += 4 + dataSize
        }
        return null
    }

    private fun findEocd(raf: RandomAccessFile, len: Long): Long {
        val scan = minOf(len, 66_000L).toInt()
        val buf = ByteArray(scan)
        raf.seek(len - scan)
        raf.readFully(buf)
        var i = scan - 22
        while (i >= 0) {
            if (buf[i] == 0x50.toByte() && buf[i + 1] == 0x4b.toByte() &&
                buf[i + 2] == 0x05.toByte() && buf[i + 3] == 0x06.toByte()
            ) {
                return len - scan + i
            }
            i--
        }
        throw IOException("EOCD não encontrado — não é um ZIP válido")
    }

    private fun findZip64Locator(raf: RandomAccessFile, ecdOffset: Long): Long {
        if (ecdOffset < 20) return -1
        val buf = ByteArray(20)
        raf.seek(ecdOffset - 20)
        raf.readFully(buf)
        val b = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        return if (b.int == 0x07064b50) ecdOffset - 20 else -1
    }

    /** Stream de leitura limitado a [length] bytes a partir de [start] num FileChannel. */
    private class BoundedChannelInputStream(
        private val channel: FileChannel,
        start: Long,
        length: Long,
    ) : InputStream() {
        private val bb = ByteBuffer.allocate(BUF)
        private var remaining = length
        private var eof = false

        init {
            channel.position(start)
        }

        override fun read(): Int {
            val tmp = ByteArray(1)
            val n = read(tmp, 0, 1)
            return if (n <= 0) -1 else tmp[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (eof || remaining <= 0) return -1
            val want = minOf(len.toLong(), remaining, BUF.toLong()).toInt()
            bb.clear()
            bb.limit(want)
            val read = channel.read(bb)
            if (read <= 0) { eof = true; return -1 }
            bb.flip()
            bb.get(b, off, read)
            remaining -= read
            if (remaining <= 0) eof = true
            return read
        }

        override fun available(): Int = minOf(remaining, BUF.toLong()).toInt()
    }
}