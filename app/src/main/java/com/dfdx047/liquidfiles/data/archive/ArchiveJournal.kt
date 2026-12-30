// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.archive

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Estado de uma extração em andamento, persistido em disco para permitir
 * **retomar** uma extração interrompida (Etapa 4B).
 *
 * O journal é gravado ao lado do arquivo compactado, com o sufixo
 * [JOURNAL_EXTENSION] (ex.: `backup.tar.gz.liquid-journal`). Cada entrada
 * concluída é registrada em [completedEntries]; ao retomar, o motor pula as
 * entradas já presentes no conjunto.
 *
 * @property archivePath caminho absoluto do arquivo compactado de origem.
 * @property destDir diretório de destino dos arquivos extraídos.
 * @property inPlace `true` quando a extração é no local (mesma pasta do arquivo).
 * @property totalEntries total de entradas (arquivos) esperadas nesta extração.
 * @property completedEntries caminhos (normalizados com `/`) das entradas já extraídas.
 * @property lastTruncatedOffset posição (em bytes) até a qual o arquivo original
 *   já foi truncado no modo in-place; 0 quando ainda não houve truncamento.
 * @property createdAt epoch millis de quando o journal foi criado.
 */
@Serializable
data class ArchiveJournalState(
    val archivePath: String,
    val destDir: String,
    val inPlace: Boolean = false,
    val totalEntries: Int = 0,
    val completedEntries: Set<String> = emptySet(),
    val lastTruncatedOffset: Long = 0L,
    val createdAt: Long = 0L,
)

/**
 * Leitura/gravização do arquivo de controle `.liquid-journal` (Etapa 4B).
 *
 * O arquivo fica **ao lado do arquivo compactado** (mesma pasta, mesmo nome +
 * [JOURNAL_EXTENSION]), de modo que sobrevive a reinicializações do app e
 * permite retomar extrações interrompidas por queda de energia, morte do
 * processo ou cancelamento do usuário.
 *
 * Escrita atômica: o conteúdo é gravado primeiro em `<nome>.tmp` e depois
 * movido por cima do journal final, evitando estados pela metade em caso de
 * falha no meio de um `markEntryDone`.
 */
object ArchiveJournal {

    /** Sufixos dos arquivos de journal. */
    const val JOURNAL_EXTENSION = ".liquid-journal"
    private const val TEMP_EXTENSION = ".tmp"

    private val json = Json {
        ignoreUnknownKeys = true   // compatibilidade forwards/backwards
        encodeDefaults = true
        prettyPrint = false
    }

    /** Arquivo de journal correspondente a [archivePath] (mesma pasta do arquivo). */
    fun journalFileFor(archivePath: String): File {
        val archive = File(archivePath).absoluteFile
        return File(archive.parentFile ?: File("."), archive.name + JOURNAL_EXTENSION)
    }

    /**
     * Lê o journal de [archivePath]; `null` quando não existe ou está
     * corrompido (journal ilegível nunca derruba o app — a extração recomeça
     * do zero sem ele).
     */
    fun findJournal(archivePath: String): ArchiveJournalState? {
        val file = journalFileFor(archivePath)
        if (!file.isFile) return null
        return runCatching {
            json.decodeFromString(ArchiveJournalState.serializer(), file.readText())
        }.getOrNull()
    }

    /** Grava (ou sobrescreve) o journal de [state], de forma atômica. */
    fun save(state: ArchiveJournalState) {
        val file = journalFileFor(state.archivePath)
        val dir = file.parentFile ?: File(".")
        if (!dir.exists()) dir.mkdirs()
        val temp = File(dir, file.name + TEMP_EXTENSION)
        temp.writeText(json.encodeToString(ArchiveJournalState.serializer(), state))
        if (!temp.renameTo(file)) {
            // renameTo falha apenas em cenários raros (filesystems exoticos);
            // nesse caso copia por cima e remove o temporário.
            file.outputStream().use { out -> temp.inputStream().use { it.copyTo(out) } }
            temp.delete()
        }
    }

    /**
     * Registra [entryPath] como concluída no journal de [state] e persiste o
     * novo estado (checkpoint). Retorna o estado atualizado para uso em
     * memória pelo chamador.
     */
    fun markEntryDone(state: ArchiveJournalState, entryPath: String): ArchiveJournalState {
        val updated = state.copy(completedEntries = state.completedEntries + entryPath)
        save(updated)
        return updated
    }

    /**
     * Registra que o arquivo original foi truncado até [offset] bytes
     * (modo in-place) e persiste o checkpoint.
     */
    fun markTruncated(state: ArchiveJournalState, offset: Long): ArchiveJournalState {
        val updated = state.copy(lastTruncatedOffset = offset)
        save(updated)
        return updated
    }

    /** Remove o journal (e eventual temporário) de [archivePath]. */
    fun clear(archivePath: String) {
        val file = journalFileFor(archivePath)
        if (file.isFile) file.delete()
        val temp = File(file.parentFile ?: File("."), file.name + TEMP_EXTENSION)
        if (temp.isFile) temp.delete()
    }
}