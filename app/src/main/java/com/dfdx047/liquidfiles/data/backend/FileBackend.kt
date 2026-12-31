// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend

import com.dfdx047.liquidfiles.data.FileKind
import com.dfdx047.liquidfiles.data.kindOfName
import java.io.InputStream
import java.io.OutputStream

/** Níveis de privilégio / origem dos arquivos. */
enum class BackendMode { LOCAL, ROOT, SHIZUKU, SAF, SMB, FTP, CLOUD }

/**
 * Entrada de arquivo unificada: cobre File comum, root (dono/grupo/permissões),
 * Shizuku (shell) e SAF (metadata mínima).
 */
data class BackendEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val isSymlink: Boolean = false,
    val size: Long = -1,
    val lastModified: Long = -1,
    val owner: String? = null,
    val group: String? = null,
    /** Octal sem prefixo, ex: "755". Null quando o backend não expõe. */
    val modeOctal: String? = null,
    val symlinkTarget: String? = null,
    /** Quantidade de itens dentro da pasta (só pastas; null quando não calculada). */
    val itemCount: Int? = null,
    /** Data de criação em milissegundos (null quando o backend não expõe). */
    val createdAt: Long? = null,
) {
    val kind: FileKind
        get() = kindOfName(name, isDirectory)

    /** "rwxr-xr-x" ou null. */
    val modeString: String?
        get() = modeOctal?.let { octalToRwx(it) }
}

/** Resultado cru de um comando de shell (root ou Shizuku). */
data class ShellResult(
    val code: Int,
    val out: List<String>,
    val err: String,
) {
    val isSuccess: Boolean get() = code == 0
    val outText: String get() = out.joinToString("\n")
}

interface FileBackend {

    val mode: BackendMode

    /** Nome amigável para UI (ex: "Interno", "Root", "Shizuku", nome da árvore SAF). */
    val displayName: String

    /** Backend expõe dono/grupo/permissões (root e Shizuku com metadata). */
    fun supportsMetadata(): Boolean = false

    /** Lista o diretório. Paths vazios "" só ocorrem em SAF (raiz da árvore). */
    suspend fun list(path: String): List<BackendEntry>

    /**
     * Conta os filhos diretos de uma pasta (contagem da exibição da lista).
     * [includeHidden] decide se itens iniciados por "." entram na conta.
     * Null quando indisponível (sem permissão, pasta virtual ou erro de I/O).
     */
    suspend fun countChildren(path: String, includeHidden: Boolean = true): Int? = null

    suspend fun stat(path: String): BackendEntry?

    suspend fun exists(path: String): Boolean = stat(path) != null

    suspend fun mkdir(path: String): Boolean

    suspend fun rename(path: String, newPath: String): Boolean

    suspend fun delete(path: String): Boolean

    /** Copia src → dst (dst é o caminho final completo). Recursivo para pastas. */
    suspend fun copy(src: String, dst: String): Boolean

    suspend fun move(src: String, dst: String): Boolean

    suspend fun openInputStream(path: String): InputStream?

    suspend fun openOutputStream(path: String, append: Boolean = false): OutputStream?

    /**
     * Cria um arquivo vazio em [path] (não sobrescreve um existente). Padrão:
     * abre o stream de saída — Local/Root/Shizuku criam o arquivo; o backend
     * SAF sobrepõe este método para criar o DocumentFile.
     */
    suspend fun createFile(path: String, mime: String = "application/octet-stream"): Boolean {
        val out = openOutputStream(path) ?: return false
        out.close()
        return true
    }

    /** [octal] ex: "755". [recursive] aplica em subtree. */
    suspend fun chmod(path: String, octal: String, recursive: Boolean = false): Boolean

    suspend fun chown(path: String, owner: String, group: String, recursive: Boolean = false): Boolean

    /** Tenta remontar a partição atual como leitura/escrita (best-effort). */
    suspend fun remountRw(): Boolean

    /** Resolve symlink para o caminho final (readlink -f). Null se não for symlink. */
    suspend fun resolveSymlink(path: String): String? = null

    /**
     * Devolve um `content://` [android.net.Uri] direto para [path] quando o backend
     * já opera sobre URIs compartilháveis (ex.: SAF), evitando cópias de gigabytes
     * para o cache temporário ao abrir vídeos/arquivos grandes.
     */
    suspend fun resolveContentUri(path: String): android.net.Uri? = null

    fun close() {}
}

// ---------------------------------------------------------------------- helpers

/** Aspa simples POSIX: 'a'b'c' → 'a'\''b'\''c' */
fun shq(path: String): String = "'" + path.replace("'", "'\\''") + "'"

/** Converte octal ("755"/"0755") para "rwxr-xr-x". */
fun octalToRwx(octal: String): String {
    val digits = octal.trim().removePrefix("0").padStart(3, '0').takeLast(3)
    val perms = digits.map { it.digitToIntOrNull() ?: 0 }
    if (perms.size != 3) return octal
    fun build(v: Int): String = buildString {
        append(if (v and 4 != 0) 'r' else '-')
        append(if (v and 2 != 0) 'w' else '-')
        append(if (v and 1 != 0) 'x' else '-')
    }
    return build(perms[0]) + build(perms[1]) + build(perms[2])
}

/** Converte rwx bits (3 ints 0..7) para octal string ("755"). */
fun rwxToOctal(owner: Int, group: Int, others: Int): String =
    "${owner}${group}${others}"

/**
 * Formato único usado por RootFileBackend e ShizukuFileBackend via
 * `find <path> -mindepth 1 -maxdepth 1 -printf FMT`:
 *   tipo \t tamanho \t mtime \t nome \t dono \t grupo \t octal \t symlink-target
 */
const val FIND_PRINTF_FMT = "%y\\t%s\\t%T@\\t%f\\t%u\\t%g\\t%m\\t%l\\n"

/** Formato reduzido (sem %T@) para toybox antigo. */
const val FIND_PRINTF_FMT_NO_MTIME = "%y\\t%s\\t-\\t%f\\t%u\\t%g\\t%m\\t%l\\n"

/** Interpreta uma linha de saída do find -printf acima. */
fun parseFindLine(line: String, basePath: String): BackendEntry? {
    if (line.isBlank()) return null
    val parts = line.split("\t")
    if (parts.size < 7) return null
    val type = parts[0]
    val size = parts[1].toLongOrNull() ?: -1
    val mtime = parts[2].toDoubleOrNull()?.toLong() ?: -1
    val name = parts[3]
    val owner = parts[4].ifBlank { null }
    val group = parts[5].ifBlank { null }
    val octal = parts.getOrNull(6)?.trimStart('0')?.ifBlank { null }
    val symlink = parts.getOrNull(7)?.ifBlank { null }
    val clean = basePath.trimEnd('/')
    return BackendEntry(
        name = name,
        path = if (clean.isEmpty()) "/$name" else "$clean/$name",
        isDirectory = type == "d",
        isSymlink = type == "l",
        size = if (type == "d" && size <= 0) -1 else size,
        lastModified = if (mtime > 0) mtime * 1000 else -1,
        owner = owner,
        group = group,
        modeOctal = octal,
        symlinkTarget = symlink,
    )
}