// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.saf

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.FileBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * Backend SAF: navega em árvores montadas via OpenDocumentTree
 * (ex.: pastas de apps como Termux em armazenamento externo compartilhado).
 *
 * O [path] das entradas é relativo à raiz da árvore ("" = raiz).
 */
class SafFileBackend(
    private val context: Context,
    val treeUri: Uri,
    val rootName: String = "SAF",
) : FileBackend {

    override val mode = BackendMode.SAF
    override val displayName: String get() = rootName

    private val resolver get() = context.contentResolver

    private fun treeRoot(): DocumentFile? = DocumentFile.fromTreeUri(context, treeUri)

    /** Linha de uma consulta de filhos: tudo o que a listagem precisa, numa só ida ao provider. */
    private data class ChildRow(
        val documentId: String,
        val name: String,
        val mime: String,
        val size: Long,
        val lastModified: Long,
    ) {
        val isDirectory: Boolean get() = mime == DocumentsContract.Document.MIME_TYPE_DIR
    }

    /**
     * Cache caminho-relativo → URI de PASTAS já resolvidas. Sem ele, cada
     * operação refazia a cadeia de `findFile` desde a raiz — e `findFile`
     * lista a pasta inteira fazendo uma consulta IPC por filho.
     */
    private val dirUriCache = java.util.concurrent.ConcurrentHashMap<String, Uri>()

    private fun invalidateCache(relPath: String) {
        val clean = relPath.trim('/')
        if (clean.isEmpty()) {
            dirUriCache.clear()
            return
        }
        dirUriCache.keys.removeIf { it == clean || it.startsWith("$clean/") }
    }

    private fun docFromUri(uri: Uri): DocumentFile? = DocumentFile.fromTreeUri(context, uri)

    /** Lista os filhos de [parentUri] com UMA consulta (id, nome, tipo, tamanho, data). */
    private fun queryChildren(parentUri: Uri): List<ChildRow> {
        val parentId = runCatching { DocumentsContract.getDocumentId(parentUri) }.getOrNull() ?: return emptyList()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        return runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { c ->
                val out = ArrayList<ChildRow>(c.count.coerceAtLeast(0))
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    out += ChildRow(
                        documentId = id,
                        name = c.getString(1) ?: "?",
                        mime = c.getString(2).orEmpty(),
                        size = if (c.isNull(3)) 0L else c.getLong(3),
                        lastModified = if (c.isNull(4)) 0L else c.getLong(4),
                    )
                }
                out
            }
        }.getOrNull().orEmpty()
    }

    private fun childUri(row: ChildRow): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, row.documentId)

    private fun findChildRow(parentUri: Uri, name: String): ChildRow? =
        queryChildren(parentUri).firstOrNull { it.name == name }

    /** Resolve a URI de [relPath] partindo da pasta-ancestral mais profunda já em cache. */
    private fun uriFor(relPath: String): Uri? {
        val root = treeRoot()?.uri ?: return null
        val segments = relPath.split("/").filter { it.isNotBlank() }
        if (segments.isEmpty()) return root
        var depth = segments.size
        var current: Uri? = null
        while (depth > 0) {
            current = dirUriCache[segments.subList(0, depth).joinToString("/")]
            if (current != null) break
            depth--
        }
        if (current == null) {
            current = root
            depth = 0
        }
        for (i in depth until segments.size) {
            val row = findChildRow(current!!, segments[i]) ?: return null
            current = childUri(row)
            if (row.isDirectory) dirUriCache[segments.subList(0, i + 1).joinToString("/")] = current
        }
        return current
    }

    /** Resolve um documento a partir do caminho relativo à raiz. */
    fun documentFor(relPath: String): DocumentFile? {
        val uri = uriFor(relPath) ?: return null
        val doc = docFromUri(uri) ?: return null
        if (doc.exists()) return doc
        // Cache velho (pasta apagada/renomeada fora do app): resolve de novo.
        dirUriCache.clear()
        val fresh = uriFor(relPath) ?: return null
        return docFromUri(fresh)?.takeIf { it.exists() }
    }

    override suspend fun resolveContentUri(path: String): Uri? = withContext(Dispatchers.IO) {
        documentFor(path)?.uri
    }

    private fun joinPath(base: String, name: String): String =
        if (base.isEmpty()) name else "$base/$name"

    private fun splitParentAndName(path: String): Pair<String, String> {
        val clean = path.trim('/')
        val idx = clean.lastIndexOf('/')
        return if (idx < 0) "" to clean else clean.substring(0, idx) to clean.substring(idx + 1)
    }

    private fun entryOf(doc: DocumentFile, relPath: String): BackendEntry {
        val modified = doc.lastModified()
        return BackendEntry(
            name = doc.name ?: "?",
            path = relPath,
            isDirectory = doc.isDirectory,
            size = if (doc.isDirectory) -1 else doc.length(),
            lastModified = modified,
            // SAF não expõe birth time: usa a modificação como fallback
            createdAt = modified.takeIf { it > 0 },
        )
    }

    private fun entryOf(row: ChildRow, relPath: String): BackendEntry = BackendEntry(
        name = row.name,
        path = relPath,
        isDirectory = row.isDirectory,
        size = if (row.isDirectory) -1 else row.size,
        lastModified = row.lastModified,
        createdAt = row.lastModified.takeIf { it > 0 },
    )

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        val dir = documentFor(path) ?: return@withContext emptyList()
        if (!dir.isDirectory) return@withContext emptyList()
        val clean = path.trim('/')
        queryChildren(dir.uri).map { row ->
            val rel = joinPath(clean, row.name)
            if (row.isDirectory) dirUriCache[rel] = childUri(row)
            entryOf(row, rel)
        }
    }

    override suspend fun countChildren(path: String, includeHidden: Boolean): Int? =
        withContext(Dispatchers.IO) {
            val dir = documentFor(path) ?: return@withContext null
            if (!dir.isDirectory) return@withContext null
            queryChildren(dir.uri).count { includeHidden || !it.name.startsWith(".") }
        }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        val doc = documentFor(path) ?: return@withContext null
        entryOf(doc, path)
    }

    override suspend fun mkdir(path: String): Boolean = withContext(Dispatchers.IO) {
        val (parentPath, name) = splitParentAndName(path)
        if (name.isEmpty()) return@withContext false
        val parent = documentFor(parentPath) ?: return@withContext false
        if (findChildRow(parent.uri, name)?.isDirectory == true) return@withContext true
        parent.createDirectory(name)?.also { dirUriCache[joinPath(parentPath.trim('/'), name)] = it.uri } != null
    }

    override suspend fun rename(path: String, newPath: String): Boolean = withContext(Dispatchers.IO) {
        val cleanOld = path.trim('/')
        val cleanNew = newPath.trim('/')
        if (cleanOld == cleanNew) return@withContext true
        val doc = documentFor(cleanOld) ?: return@withContext false
        val (oldParentPath, _) = splitParentAndName(cleanOld)
        val (newParentPath, newName) = splitParentAndName(cleanNew)
        if (newName.isEmpty()) return@withContext false
        invalidateCache(cleanOld)
        if (newParentPath == oldParentPath) {
            doc.renameTo(newName)
        } else {
            // SAF não move entre diretórios: copia e apaga
            val ok = copy(cleanOld, cleanNew)
            if (ok) doc.delete() else false
        }
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        val doc = documentFor(path)
        invalidateCache(path)
        doc?.delete() == true
    }

    override suspend fun copy(src: String, dst: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            copyRecursively(src, dst)
            true
        }.getOrDefault(false)
    }

    override suspend fun move(src: String, dst: String): Boolean = withContext(Dispatchers.IO) {
        val cleanSrc = src.trim('/')
        val cleanDst = dst.trim('/')
        if (cleanSrc == cleanDst) return@withContext true
        if (cleanSrc.isNotEmpty() && cleanDst.startsWith("$cleanSrc/")) return@withContext false
        val (srcParent, _) = splitParentAndName(cleanSrc)
        val (dstParent, dstName) = splitParentAndName(cleanDst)
        if (srcParent == dstParent && dstName.isNotEmpty()) {
            val doc = documentFor(cleanSrc) ?: return@withContext false
            invalidateCache(cleanSrc)
            if (doc.renameTo(dstName)) return@withContext true
        }
        if (copy(cleanSrc, cleanDst)) {
            val doc = documentFor(cleanSrc)
            invalidateCache(cleanSrc)
            doc?.delete() == true
        } else {
            false
        }
    }

    override suspend fun remountRw(): Boolean = false

    private fun copyRecursively(src: String, dst: String) {
        val cleanSrc = src.trim('/')
        val cleanDst = dst.trim('/')
        if (cleanSrc == cleanDst) error("origem e destino iguais")
        if (cleanSrc.isNotEmpty() && cleanDst.startsWith("$cleanSrc/")) {
            error("não é possível copiar uma pasta para dentro de si mesma")
        }
        val srcDoc = documentFor(cleanSrc) ?: error("origem inexistente")
        val (dstParentPath, dstName) = splitParentAndName(cleanDst)
        if (dstName.isEmpty()) error("nome de destino inválido")
        if (srcDoc.isDirectory) {
            val dstDir = documentFor(cleanDst)
                ?: documentFor(dstParentPath)?.createDirectory(dstName)
                ?: error("destino criável não encontrado")
            dirUriCache[cleanDst] = dstDir.uri
            queryChildren(srcDoc.uri).forEach { child ->
                copyRecursively(joinPath(cleanSrc, child.name), joinPath(cleanDst, child.name))
            }
        } else {
            val parent = documentFor(dstParentPath) ?: error("pasta destino ausente")
            val existing = findChildRow(parent.uri, dstName)?.let { childUri(it) }
            val target = existing ?: parent.createFile("application/octet-stream", dstName)?.uri
                ?: error("falha ao criar arquivo")
            resolver.openInputStream(srcDoc.uri)?.use { input ->
                resolver.openOutputStream(target, "rwt")?.use { output ->
                    input.copyTo(output, 1024 * 1024)
                } ?: error("sem stream de saída")
            } ?: error("sem stream de entrada")
        }
    }

    override suspend fun openInputStream(path: String): InputStream? = withContext(Dispatchers.IO) {
        documentFor(path)?.uri?.let { runCatching { resolver.openInputStream(it) }.getOrNull() }
    }

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? =
        withContext(Dispatchers.IO) {
            val target = documentFor(path) ?: run {
                val (parentPath, name) = splitParentAndName(path)
                if (name.isEmpty()) return@withContext null
                val parent = documentFor(parentPath) ?: return@withContext null
                parent.createFile("application/octet-stream", name) ?: return@withContext null
            }
            runCatching { resolver.openOutputStream(target.uri, if (append) "wa" else "rwt") }.getOrNull()
        }

    override suspend fun createFile(path: String, mime: String): Boolean = withContext(Dispatchers.IO) {
        val (parentPath, name) = splitParentAndName(path)
        if (name.isEmpty()) return@withContext false
        val parent = documentFor(parentPath) ?: return@withContext false
        if (findChildRow(parent.uri, name) != null) return@withContext false
        parent.createFile(mime.ifBlank { "application/octet-stream" }, name) != null
    }

    override suspend fun chmod(path: String, octal: String, recursive: Boolean): Boolean = false

    override suspend fun chown(path: String, owner: String, group: String, recursive: Boolean): Boolean = false
}