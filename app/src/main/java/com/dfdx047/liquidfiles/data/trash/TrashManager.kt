// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.trash

import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.FileBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Lixeira Inteligente do LiquidFiles: itens "excluídos" são movidos para a
 * pasta oculta `/storage/emulated/0/.LiquidTrash` com um índice JSON
 * (`index.json`) guardando os metadados de cada item (caminho original, nome,
 * tamanho, timestamp). Suporta restaurar para o local original, excluir
 * permanentemente, esvaziar e limpeza automática por idade
 * ([com.dfdx047.liquidfiles.data.settings.AppSettings.trashRetentionDays]).
 *
 * Todas as operações passam pelo [FileBackend] da aba de origem (LOCAL, ROOT
 * ou SHIZUKU — todos enxergam o mesmo caminho absoluto) e rodam em [IO].
 */
object TrashManager {

    const val TRASH_DIR_NAME = ".LiquidTrash"

    /** Pasta única da lixeira (armazenamento interno primário). */
    const val TRASH_ROOT: String = "/storage/emulated/0/$TRASH_DIR_NAME"

    private const val INDEX_FILE = "$TRASH_ROOT/index.json"

    private val mutex = Mutex()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    /** Metadado de um item na lixeira (persistido em index.json). */
    @Serializable
    data class TrashItem(
        val id: String,
        /** Caminho original completo do item antes de ir para a lixeira. */
        val originalPath: String,
        val name: String,
        val sizeBytes: Long,
        val isDirectory: Boolean,
        /** Momento da exclusão (epoch millis) — base da limpeza automática. */
        val deletedAt: Long,
        /** Caminho atual dentro da lixeira. */
        val trashPath: String,
        /** BackendMode.name de origem (LOCAL/ROOT/SHIZUKU) para restaurar. */
        val backendMode: String,
    )

    // ---------------------------------------------------------------- operações

    /**
     * Move [entries] para a lixeira e registra os metadados no índice.
     * Devolve quantos itens foram movidos (falha parcial conta só os
     * bem-sucedidos). Itens já existentes no índice são preservados.
     */
    suspend fun moveToTrash(backend: FileBackend, entries: List<BackendEntry>): Int =
        withContext(Dispatchers.IO) {
            if (entries.isEmpty()) return@withContext 0
            mutex.withLock {
                if (!backend.mkdir(TRASH_ROOT)) return@withContext 0
                val existing = readIndex(backend).toMutableList()
                val takenNames = existing.map { it.trashPath.substringAfterLast('/') }.toMutableSet()
                runCatching { backend.list(TRASH_ROOT) }.getOrNull()?.forEach { child ->
                    takenNames.add(child.name)
                }
                var moved = 0
                for (entry in entries) {
                    val trashName = uniqueName(entry.name, takenNames)
                    val trashPath = "$TRASH_ROOT/$trashName"
                    val ok = runCatching { backend.move(entry.path, trashPath) }.getOrDefault(false)
                    if (!ok) continue
                    takenNames.add(trashName)
                    existing.add(
                        TrashItem(
                            id = UUID.randomUUID().toString(),
                            originalPath = entry.path,
                            name = entry.name,
                            sizeBytes = entry.size,
                            isDirectory = entry.isDirectory,
                            deletedAt = System.currentTimeMillis(),
                            trashPath = trashPath,
                            backendMode = backend.mode.name,
                        )
                    )
                    moved++
                }
                if (moved > 0) writeIndex(backend, existing)
                moved
            }
        }

    /** Lista os itens da lixeira (índice JSON; vazio quando não existe). */
    suspend fun listItems(backend: FileBackend): List<TrashItem> =
        withContext(Dispatchers.IO) {
            mutex.withLock { readIndex(backend) }
        }

    /**
     * Restaura [item] para o caminho original. Quando o destino já existe,
     * restaura com sufixo " (1)", " (2)"… no mesmo diretório.
     * [restoreBackend] resolve o backend do item (pelo mode de origem).
     */
    suspend fun restoreItem(
        backend: FileBackend,
        item: TrashItem,
        restoreBackend: (String) -> FileBackend?,
    ): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val target = restoreBackend(item.backendMode) ?: return@withContext false
            try {
                val dst = if (target.exists(item.originalPath)) {
                    val dir = item.originalPath.substringBeforeLast('/', "")
                    val existing = target.list(dir).map { it.name }.toMutableSet()
                    val dstName = uniqueName(item.name, existing)
                    if (dir.isEmpty()) "/$dstName" else "$dir/$dstName"
                } else {
                    item.originalPath
                }
                val ok = runCatching { target.move(item.trashPath, dst) }.getOrDefault(false)
                if (ok) {
                    val remaining = readIndex(backend).filterNot { it.id == item.id }
                    writeIndex(backend, remaining)
                }
                ok
            } finally {
                if (target !== backend) target.close()
            }
        }
    }

    /** Exclui [item] definitivamente (arquivo na lixeira + registro no índice). */
    suspend fun deleteForever(backend: FileBackend, item: TrashItem): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val ok = runCatching { backend.delete(item.trashPath) }.getOrDefault(false)
                if (ok) {
                    val remaining = readIndex(backend).filterNot { it.id == item.id }
                    writeIndex(backend, remaining)
                }
                ok
            }
        }

    /** Esvazia a lixeira: apaga todos os itens e limpa sobras fora do índice. */
    suspend fun emptyTrash(backend: FileBackend): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val items = readIndex(backend)
            items.forEach { runCatching { backend.delete(it.trashPath) } }
            // Sobras (pastas/arquivos sem registro no índice) — melhor esforço
            runCatching {
                backend.list(TRASH_ROOT).forEach { child ->
                    if (child.name != "index.json" && child.name != "index.json.tmp") {
                        backend.delete(child.path)
                    }
                }
            }
            writeIndex(backend, emptyList())
            items.size
        }
    }

    /**
     * Limpeza automática na inicialização: remove itens mais velhos que
     * [retentionDays] dias. Devolve quantos foram removidos.
     */
    suspend fun cleanupExpired(backend: FileBackend, retentionDays: Int): Int =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val days = retentionDays.coerceAtLeast(1)
                val cutoff = System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L
                val items = readIndex(backend)
                val expired = items.filter { it.deletedAt < cutoff }
                if (expired.isEmpty()) return@withContext 0
                expired.forEach { runCatching { backend.delete(it.trashPath) } }
                val expiredIds = expired.map { it.id }.toSet()
                writeIndex(backend, items.filterNot { it.id in expiredIds })
                expired.size
            }
        }

    // ---------------------------------------------------------------- índice JSON

    private suspend fun readIndex(backend: FileBackend): List<TrashItem> {
        val bytes = runCatching {
            backend.openInputStream(INDEX_FILE)?.use { it.readBytes() }
        }.getOrNull() ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<TrashItem>>(String(bytes, Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    private suspend fun writeIndex(backend: FileBackend, items: List<TrashItem>) {
        runCatching {
            val payload = json.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(TrashItem.serializer()),
                items,
            ).toByteArray(Charsets.UTF_8)
            val tmpFile = "$INDEX_FILE.tmp"
            runCatching { backend.delete(tmpFile) }
            val out = backend.openOutputStream(tmpFile) ?: return
            out.use {
                it.write(payload)
                it.flush()
            }
            if (!backend.rename(tmpFile, INDEX_FILE)) {
                backend.delete(INDEX_FILE)
                if (!backend.rename(tmpFile, INDEX_FILE)) {
                    runCatching { backend.delete(tmpFile) }
                }
            }
        }
    }

    /** Nome único dentro da lixeira ("foto.jpg" → "foto (1).jpg"). */
    private fun uniqueName(name: String, existing: Set<String>): String {
        if (name !in existing) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while ("$base ($i)$ext" in existing) i++
        return "$base ($i)$ext"
    }
}