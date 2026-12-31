// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.apps

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import java.io.File
import java.util.Locale

/** Categorias da Central de Biblioteca. */
enum class LibraryCategory { APPS, IMAGES, VIDEOS, DOCUMENTS }

/** Critério de ordenação para mídias e documentos da biblioteca. */
enum class LibrarySortBy { DATE, NAME, SIZE }

/** Item indexado via MediaStore para a Central de Biblioteca. */
data class LibraryItem(
    val id: Long,
    val contentUri: Uri,
    val path: String,
    val name: String,
    val size: Long,
    val lastModified: Long,
    val mimeType: String,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val category: LibraryCategory,
) {
    val parentPath: String
        get() = path.substringBeforeLast('/', "/storage/emulated/0").ifBlank { "/" }

    fun toBackendEntry(): BackendEntry = BackendEntry(
        name = name,
        path = path,
        isDirectory = false,
        size = size,
        lastModified = lastModified,
    )
}

/** Repositório de consulta on-demand no MediaStore para Imagens, Vídeos e Documentos. */
object LibraryRepository {

    private val DOCUMENT_EXTENSIONS = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
        "txt", "md", "json", "xml", "csv", "epub", "rtf",
        "odt", "ods", "odp", "log", "yml", "yaml", "ini",
        "cfg", "conf", "prop", "toml", "kt", "java", "py",
        "js", "ts", "html", "htm", "css", "sh", "c", "cpp", "h",
    )

    private val DOCUMENT_MIME_PREFIXES = listOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument",
        "application/vnd.ms-",
        "application/vnd.oasis.opendocument",
        "application/epub+zip",
        "application/rtf",
        "application/json",
        "application/xml",
        "text/",
    )

    fun queryCategory(
        context: Context,
        category: LibraryCategory,
        query: String = "",
        sortBy: LibrarySortBy = LibrarySortBy.DATE,
        ascending: Boolean = false,
    ): List<LibraryItem> {
        val raw = when (category) {
            LibraryCategory.APPS -> emptyList()
            LibraryCategory.IMAGES -> queryImages(context)
            LibraryCategory.VIDEOS -> queryVideos(context)
            LibraryCategory.DOCUMENTS -> queryDocuments(context)
        }
        val cleanQuery = query.trim()
        val filtered = if (cleanQuery.isEmpty()) {
            raw
        } else {
            raw.filter {
                it.name.contains(cleanQuery, ignoreCase = true) ||
                    it.parentPath.contains(cleanQuery, ignoreCase = true)
            }
        }
        val comparator = when (sortBy) {
            LibrarySortBy.DATE -> compareBy<LibraryItem> { it.lastModified }
            LibrarySortBy.NAME -> compareBy<LibraryItem> { it.name.lowercase(Locale.ROOT) }
            LibrarySortBy.SIZE -> compareBy<LibraryItem> { it.size }
        }
        val sorted = filtered.sortedWith(comparator)
        return if (ascending) sorted else sorted.asReversed()
    }

    private fun queryImages(context: Context): List<LibraryItem> {
        val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATA,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
        )
        return runQuery(context, uri, projection, LibraryCategory.IMAGES, includeDuration = false)
    }

    private fun queryVideos(context: Context): List<LibraryItem> {
        val uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DURATION,
        )
        return runQuery(context, uri, projection, LibraryCategory.VIDEOS, includeDuration = true)
    }

    private fun queryDocuments(context: Context): List<LibraryItem> {
        val uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.MIME_TYPE,
        )
        val selection = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add("${MediaStore.MediaColumns.IS_TRASHED} = 0")
            }
            add("${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_NONE}")
        }.joinToString(" AND ")

        val result = ArrayList<LibraryItem>()
        runCatching {
            context.contentResolver.query(uri, projection, selection, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val dataIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val modIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                    if (path.isBlank() || path.contains("/.LiquidTrash/")) continue
                    val file = File(path)
                    if (!file.isFile) continue
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() } ?: file.name
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null).orEmpty()
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val isDoc = ext in DOCUMENT_EXTENSIONS ||
                        DOCUMENT_MIME_PREFIXES.any { mime.startsWith(it, ignoreCase = true) }
                    if (!isDoc) continue

                    val rawSize = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val size = if (rawSize > 0L) rawSize else file.length()
                    val modified = normalizeTimestamp(
                        raw = if (modIdx >= 0) cursor.getLong(modIdx) else 0L,
                        fallback = file.lastModified(),
                    )
                    result += LibraryItem(
                        id = id,
                        contentUri = ContentUris.withAppendedId(uri, id),
                        path = path,
                        name = name,
                        size = size,
                        lastModified = modified,
                        mimeType = mime,
                        category = LibraryCategory.DOCUMENTS,
                    )
                }
            }
        }
        return result
    }

    private fun runQuery(
        context: Context,
        uri: Uri,
        projection: Array<String>,
        category: LibraryCategory,
        includeDuration: Boolean,
    ): List<LibraryItem> {
        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.MediaColumns.IS_TRASHED} = 0"
        } else null
        val result = ArrayList<LibraryItem>()
        runCatching {
            context.contentResolver.query(uri, projection, selection, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val widthIdx = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightIdx = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val durIdx = if (includeDuration) cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                    if (path.isBlank() || path.contains("/.LiquidTrash/")) continue
                    val file = File(path)
                    if (!file.isFile) continue
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() } ?: file.name
                    val rawSize = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val size = if (rawSize > 0L) rawSize else file.length()
                    val modified = normalizeTimestamp(
                        raw = if (modIdx >= 0) cursor.getLong(modIdx) else 0L,
                        fallback = file.lastModified(),
                    )
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null).orEmpty()
                    val width = if (widthIdx >= 0) cursor.getInt(widthIdx) else 0
                    val height = if (heightIdx >= 0) cursor.getInt(heightIdx) else 0
                    val durationMs = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                    result += LibraryItem(
                        id = id,
                        contentUri = ContentUris.withAppendedId(uri, id),
                        path = path,
                        name = name,
                        size = size,
                        lastModified = modified,
                        mimeType = mime,
                        durationMs = durationMs,
                        width = width,
                        height = height,
                        category = category,
                    )
                }
            }
        }
        return result
    }

    private fun normalizeTimestamp(raw: Long, fallback: Long): Long = when {
        raw <= 0L -> fallback
        raw < 10_000_000_000L -> raw * 1000L
        else -> raw
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSec = durationMs / 1000L
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
