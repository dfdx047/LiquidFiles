// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FileKind { FOLDER, IMAGE, VIDEO, AUDIO, APK, ARCHIVE, CODE, TEXT, GENERIC }

private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "ico", "avif", "svg")
private val VIDEO_EXT = setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "3gp", "ts", "flv", "wmv", "mpg", "mpeg")
private val AUDIO_EXT = setOf("mp3", "wav", "flac", "ogg", "oga", "opus", "m4a", "aac", "wma", "aiff", "mid", "midi", "amr")
private val APK_EXT = setOf("apk", "xapk", "apks", "apkm", "aab")
private val ARCHIVE_EXT = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "lz4", "zst", "tgz", "tbz2", "txz", "tzst", "iso", "cab")
private val CODE_EXT = setOf(
    "kt", "kts", "java", "js", "ts", "jsx", "tsx", "py", "c", "cpp", "cc", "h", "hpp",
    "cs", "go", "rs", "rb", "php", "swift", "lua", "sh", "bash", "zsh", "ps1", "bat",
    "html", "htm", "css", "scss", "xml", "json", "yaml", "yml", "toml", "sql", "dart",
    "gradle", "properties", "cmake",
)
private val TEXT_EXT = setOf("txt", "md", "log", "csv", "rtf", "ini", "cfg", "diff", "srt")

/**
 * Extensões que abrem no leitor/editor embutido do LiquidFiles
 * (Texto, XML, Markdown e código).
 */
private val EDITOR_EXT = setOf(
    "txt", "md", "xml", "json", "ini", "cfg", "conf", "prop",
    "sh", "log", "kt", "java", "py", "html", "css", "js",
    "yaml", "yml", "toml", "csv",
)

/** true quando o nome deve abrir no editor embutido de texto/código. */
fun isEditableTextName(name: String): Boolean =
    name.substringAfterLast('.', "").lowercase(Locale.US) in EDITOR_EXT

fun kindOfName(name: String, isDirectory: Boolean): FileKind {
    if (isDirectory) return FileKind.FOLDER
    val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
    return when {
        ext in IMAGE_EXT -> FileKind.IMAGE
        ext in VIDEO_EXT -> FileKind.VIDEO
        ext in AUDIO_EXT -> FileKind.AUDIO
        ext in APK_EXT -> FileKind.APK
        ext in ARCHIVE_EXT -> FileKind.ARCHIVE
        ext in CODE_EXT -> FileKind.CODE
        ext in TEXT_EXT -> FileKind.TEXT
        else -> FileKind.GENERIC
    }
}

fun formatSize(bytes: Long): String {
    if (bytes < 0) return "—"
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    val locale = Locale.getDefault()
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < mb -> String.format(locale, "%.1f KB", bytes / kb)
        bytes < gb -> String.format(locale, "%.1f MB", bytes / mb)
        else -> String.format(locale, "%.2f GB", bytes / gb)
    }
}

fun formatDate(timestamp: Long): String {
    if (timestamp <= 0L) return "—"
    return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))
}

fun mimeForName(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
    return when (ext) {
        "apk", "xapk", "apks", "apkm" -> "application/vnd.android.package-archive"
        "zip" -> "application/zip"
        "7z" -> "application/x-7z-compressed"
        "rar" -> "application/vnd.rar"
        "pdf" -> "application/pdf"
        // Vídeo: tabela explícita garante MIME consistente em todos os OEMs/APIs
        "mp4" -> "video/mp4"
        "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        "ts", "m2ts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "wmv" -> "video/x-ms-wmv"
        "mpg", "mpeg" -> "video/mpeg"
        // Áudio
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "ogg", "oga" -> "audio/ogg"
        "opus" -> "audio/opus"
        else -> android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(ext) ?: "*/*"
    }
}

/**
 * Chave de categoria MIME usada para salvar/aplicar app padrão ("Sempre"):
 * vídeos compartilham categoria de vídeo, áudios categoria de áudio, imagens
 * categoria de imagem, mantendo o MIME específico para PDFs/documentos/outros.
 */
fun mimeCategoryFor(name: String, mime: String = mimeForName(name)): String = when {
    mime.startsWith("video/", ignoreCase = true) || kindOfName(name, false) == FileKind.VIDEO -> "video/*"
    mime.startsWith("audio/", ignoreCase = true) || kindOfName(name, false) == FileKind.AUDIO -> "audio/*"
    mime.startsWith("image/", ignoreCase = true) || kindOfName(name, false) == FileKind.IMAGE -> "image/*"
    mime.startsWith("text/", ignoreCase = true) -> "text/*"
    mime != "*/*" -> mime
    else -> {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isNotEmpty()) "ext:$ext" else "*/*"
    }
}