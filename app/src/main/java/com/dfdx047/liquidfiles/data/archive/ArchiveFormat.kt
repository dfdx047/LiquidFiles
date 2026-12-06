package com.dfdx047.liquidfiles.data.archive

import java.util.Locale

/** Formatos de arquivo suportados pelo motor da Fase 2. */
enum class ArchiveFormat(val extension: String, val label: String) {
    ZIP("zip", "ZIP"),
    SEVEN_Z("7z", "7Z"),
    TAR("tar", "TAR"),
    TAR_GZ("tar.gz", "TAR.GZ"),
    TAR_BZ2("tar.bz2", "TAR.BZ2"),
    TAR_XZ("tar.xz", "TAR.XZ"),
}

/** Níveis de compressão oferecidos no diálogo (estilo ZArchiver Pro). */
enum class CompressLevel(val label: String) {
    STORE("Armazenar"),
    FAST("Rápido"),
    NORMAL("Normal"),
    MAX("Máximo"),
}

private val EXT_MAP: Map<String, ArchiveFormat> = mapOf(
    "zip" to ArchiveFormat.ZIP,
    "apk" to ArchiveFormat.ZIP,
    "xapk" to ArchiveFormat.ZIP,
    "apks" to ArchiveFormat.ZIP,
    "apkm" to ArchiveFormat.ZIP,
    "aab" to ArchiveFormat.ZIP,
    "jar" to ArchiveFormat.ZIP,
    "7z" to ArchiveFormat.SEVEN_Z,
    "tar" to ArchiveFormat.TAR,
    "gz" to ArchiveFormat.TAR_GZ,
    "tgz" to ArchiveFormat.TAR_GZ,
    "bz2" to ArchiveFormat.TAR_BZ2,
    "tbz2" to ArchiveFormat.TAR_BZ2,
    "xz" to ArchiveFormat.TAR_XZ,
    "txz" to ArchiveFormat.TAR_XZ,
)

object ArchiveFormats {

    /** Detecta o formato pelo nome do arquivo (.tar.gz é composto). */
    fun detect(name: String): ArchiveFormat? {
        val lower = name.lowercase(Locale.US)
        if (lower.endsWith(".tar.gz") || lower.endsWith(".tgz")) return ArchiveFormat.TAR_GZ
        if (lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2")) return ArchiveFormat.TAR_BZ2
        if (lower.endsWith(".tar.xz") || lower.endsWith(".txz")) return ArchiveFormat.TAR_XZ
        val ext = lower.substringAfterLast('.', "")
        return EXT_MAP[ext]
    }

    fun isSupported(name: String): Boolean = detect(name) != null

    /** Formatos que podem receber senha (AES-256). */
    fun supportsPassword(format: ArchiveFormat): Boolean = format == ArchiveFormat.ZIP
}

/** Entrada listada dentro de um arquivo compactado. */
data class ArchiveEntry(
    val name: String,
    val size: Long,
    val compressedSize: Long = -1,
    val isDirectory: Boolean = false,
    val lastModified: Long = -1,
)

/** Resultado do teste de integridade. */
data class ArchiveTestResult(
    val ok: Boolean,
    val entries: Int,
    val bytes: Long,
    val error: String? = null,
)