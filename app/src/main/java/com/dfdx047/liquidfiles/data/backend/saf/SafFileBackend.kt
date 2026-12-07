package com.dfdx047.liquidfiles.data.backend.saf

import android.content.Context
import android.net.Uri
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

    /** Resolve um documento a partir do caminho relativo à raiz. */
    fun documentFor(relPath: String): DocumentFile? {
        val root = treeRoot() ?: return null
        if (relPath.isEmpty()) return root
        var current = root
        for (segment in relPath.split("/").filter { it.isNotBlank() }) {
            current = current.findFile(segment) ?: return null
        }
        return current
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

    override suspend fun list(path: String): List<BackendEntry> = withContext(Dispatchers.IO) {
        val dir = documentFor(path) ?: return@withContext emptyList()
        if (!dir.isDirectory) return@withContext emptyList()
        dir.listFiles().map { entryOf(it, joinPath(path, it.name ?: "?")) }
    }

    override suspend fun countChildren(path: String, includeHidden: Boolean): Int? =
        withContext(Dispatchers.IO) {
            val dir = documentFor(path) ?: return@withContext null
            if (!dir.isDirectory) return@withContext null
            runCatching {
                dir.listFiles().count { doc ->
                    val name = doc.name
                    includeHidden || (name != null && !name.startsWith("."))
                }
            }.getOrNull()
        }

    override suspend fun stat(path: String): BackendEntry? = withContext(Dispatchers.IO) {
        val doc = documentFor(path) ?: return@withContext null
        entryOf(doc, path)
    }

    override suspend fun mkdir(path: String): Boolean = withContext(Dispatchers.IO) {
        val (parentPath, name) = splitParentAndName(path)
        if (name.isEmpty()) return@withContext false
        val parent = documentFor(parentPath) ?: return@withContext false
        if (parent.findFile(name)?.isDirectory == true) return@withContext true
        parent.createDirectory(name) != null
    }

    override suspend fun rename(path: String, newPath: String): Boolean = withContext(Dispatchers.IO) {
        val cleanOld = path.trim('/')
        val cleanNew = newPath.trim('/')
        if (cleanOld == cleanNew) return@withContext true
        val doc = documentFor(cleanOld) ?: return@withContext false
        val (oldParentPath, _) = splitParentAndName(cleanOld)
        val (newParentPath, newName) = splitParentAndName(cleanNew)
        if (newName.isEmpty()) return@withContext false
        if (newParentPath == oldParentPath) {
            doc.renameTo(newName)
        } else {
            // SAF não move entre diretórios: copia e apaga
            val ok = copy(cleanOld, cleanNew)
            if (ok) doc.delete() else false
        }
    }

    override suspend fun delete(path: String): Boolean = withContext(Dispatchers.IO) {
        documentFor(path)?.delete() == true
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
            if (doc.renameTo(dstName)) return@withContext true
        }
        if (copy(cleanSrc, cleanDst)) documentFor(cleanSrc)?.delete() == true else false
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
            srcDoc.listFiles().forEach { child ->
                val childName = child.name ?: "?"
                copyRecursively(joinPath(cleanSrc, childName), joinPath(cleanDst, childName))
            }
        } else {
            val parent = documentFor(dstParentPath) ?: error("pasta destino ausente")
            val existing = parent.findFile(dstName)
            val target = existing ?: parent.createFile("application/octet-stream", dstName)
                ?: error("falha ao criar arquivo")
            resolver.openInputStream(srcDoc.uri)?.use { input ->
                resolver.openOutputStream(target.uri, "rwt")?.use { output ->
                    input.copyTo(output, 64 * 1024)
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
        if (parent.findFile(name) != null) return@withContext false
        parent.createFile(mime.ifBlank { "application/octet-stream" }, name) != null
    }

    override suspend fun chmod(path: String, octal: String, recursive: Boolean): Boolean = false

    override suspend fun chown(path: String, owner: String, group: String, recursive: Boolean): Boolean = false
}