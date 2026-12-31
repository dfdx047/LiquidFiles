// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data

import com.dfdx047.liquidfiles.ui.i18n.tr

/**
 * Regras de nomes de arquivo/pasta compartilhadas por criação, renomeação,
 * transferência e automação (política de conflito "Renomear automaticamente").
 *
 * Funções puras — cobertas por testes unitários.
 */
object FileNames {

    /** Caracteres proibidos em FAT32/exFAT (cartão SD) e em SAF/SMB. */
    private val FORBIDDEN = charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|', '\u0000')

    /** Limite de bytes por componente de caminho (ext4/f2fs/FAT LFN). */
    const val MAX_NAME_BYTES = 255

    enum class Problem { EMPTY, DOT_NAME, FORBIDDEN_CHAR, TOO_LONG, TRAILING_DOT_OR_SPACE }

    /** Valida [raw] já aparado; `null` = nome válido. */
    fun validate(raw: String): Problem? {
        val name = raw.trim()
        return when {
            name.isEmpty() -> Problem.EMPTY
            name == "." || name == ".." -> Problem.DOT_NAME
            name.any { it in FORBIDDEN || it.code < 0x20 } -> Problem.FORBIDDEN_CHAR
            name.toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES -> Problem.TOO_LONG
            // FAT/exFAT descartam silenciosamente ponto/espaço finais → colisões estranhas.
            name.endsWith('.') -> Problem.TRAILING_DOT_OR_SPACE
            else -> null
        }
    }

    fun message(problem: Problem): String = when (problem) {
        Problem.EMPTY -> tr("Informe um nome", "Enter a name", "Introduce un nombre")
        Problem.DOT_NAME -> tr("Nome reservado (. ou ..)", "Reserved name (. or ..)", "Nombre reservado (. o ..)")
        Problem.FORBIDDEN_CHAR -> tr(
            "Caracteres inválidos: / \\ : * ? \" < > |",
            "Invalid characters: / \\ : * ? \" < > |",
            "Caracteres no válidos: / \\ : * ? \" < > |",
        )
        Problem.TOO_LONG -> tr("Nome muito longo (máx. 255 bytes)", "Name too long (max 255 bytes)", "Nombre demasiado largo (máx. 255 bytes)")
        Problem.TRAILING_DOT_OR_SPACE -> tr(
            "O nome não pode terminar com ponto",
            "Name cannot end with a dot",
            "El nombre no puede terminar en punto",
        )
    }

    /** Divide "foto.tar.gz" em ("foto", ".tar.gz"); pastas não têm extensão. */
    fun splitExtension(name: String, isDirectory: Boolean = false): Pair<String, String> {
        if (isDirectory) return name to ""
        val lower = name.lowercase()
        val doubleExt = listOf(".tar.gz", ".tar.bz2", ".tar.xz", ".tar.lz4", ".tar.zst")
            .firstOrNull { lower.endsWith(it) && name.length > it.length }
        if (doubleExt != null) return name.dropLast(doubleExt.length) to name.takeLast(doubleExt.length)
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) name to "" else name.substring(0, dot) to name.substring(dot)
    }

    /**
     * Gera um nome livre no estilo "arquivo (1).txt", "arquivo (2).txt"…
     * [taken] responde se um nome já existe no destino.
     */
    fun uniqueName(name: String, isDirectory: Boolean = false, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val (base, ext) = splitExtension(name, isDirectory)
        val cleanBase = base.replace(Regex(""" \(\d+\)$"""), "")
        for (i in 1..9_999) {
            val candidate = "$cleanBase ($i)$ext"
            if (!taken(candidate)) return candidate
        }
        return "$cleanBase (${System.currentTimeMillis()})$ext"
    }
}
