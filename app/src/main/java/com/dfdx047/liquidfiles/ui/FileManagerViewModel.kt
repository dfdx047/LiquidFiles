package com.dfdx047.liquidfiles.ui

import android.app.Application
import android.content.Context
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dfdx047.liquidfiles.data.FileItem
import com.dfdx047.liquidfiles.data.FileRepository
import com.dfdx047.liquidfiles.data.StorageInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

enum class SortBy { NAME, DATE, SIZE }

data class Shortcut(val label: String, val path: String, val exists: Boolean)

data class PendingTransfer(val sources: List<File>, val move: Boolean)

data class FilesUiState(
    val pathStack: List<String> = emptyList(),
    val items: List<FileItem> = emptyList(),
    val loading: Boolean = false,
    val busy: Boolean = false,
    val query: String = "",
    val sortBy: SortBy = SortBy.NAME,
    val ascending: Boolean = true,
    val showHidden: Boolean = false,
    val selection: Set<String> = emptySet(),
    val pending: PendingTransfer? = null,
    val message: String? = null,
    val storage: StorageInfo? = null,
    val shortcuts: List<Shortcut> = emptyList(),
) {
    val currentPath: String get() = pathStack.lastOrNull() ?: ""
    val canGoBack: Boolean get() = pathStack.size > 1
    val selectionActive: Boolean get() = selection.isNotEmpty()
}

class FileManagerViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = FileRepository()

    var uiState by mutableStateOf(FilesUiState())
        private set

    init {
        val root = repo.root.absolutePath
        uiState = uiState.copy(pathStack = listOf(root))
        loadShortcuts()
        refreshStorage()
        loadDirectory()
    }

    val currentDir: File get() = File(uiState.currentPath)

    // ---------------------------------------------------------------- navegação

    fun navigateTo(path: String) {
        if (path == uiState.currentPath || !File(path).isDirectory) return
        uiState = uiState.copy(
            pathStack = uiState.pathStack + path,
            selection = emptySet(),
        )
        loadDirectory()
    }

    fun jumpTo(path: String) {
        val idx = uiState.pathStack.indexOf(path)
        if (idx < 0 || path == uiState.currentPath) return
        uiState = uiState.copy(
            pathStack = uiState.pathStack.take(idx + 1),
            selection = emptySet(),
        )
        loadDirectory()
    }

    fun goBack(): Boolean {
        if (!uiState.canGoBack) return false
        uiState = uiState.copy(
            pathStack = uiState.pathStack.dropLast(1),
            selection = emptySet(),
        )
        loadDirectory()
        return true
    }

    // ---------------------------------------------------------------- listagem

    fun loadDirectory() {
        val dir = currentDir
        val state = uiState
        uiState = state.copy(loading = true)
        viewModelScope.launch {
            val items = repo.listDirectory(dir, state.showHidden, state.sortBy, state.ascending)
            uiState = uiState.copy(items = items, loading = false)
        }
    }

    fun setQuery(query: String) {
        uiState = uiState.copy(query = query)
    }

    fun setSortBy(sortBy: SortBy) {
        uiState = uiState.copy(sortBy = sortBy)
        loadDirectory()
    }

    fun toggleAscending() {
        uiState = uiState.copy(ascending = !uiState.ascending)
        loadDirectory()
    }

    fun toggleHidden() {
        uiState = uiState.copy(showHidden = !uiState.showHidden)
        loadDirectory()
    }

    fun refreshStorage() {
        viewModelScope.launch {
            uiState = uiState.copy(storage = repo.storageInfo())
        }
    }

    private fun loadShortcuts() {
        fun pub(dirType: String) =
            Environment.getExternalStoragePublicDirectory(dirType).absolutePath
        uiState = uiState.copy(
            shortcuts = listOf(
                Shortcut("Interno", repo.root.absolutePath, true),
                Shortcut("Downloads", pub(Environment.DIRECTORY_DOWNLOADS), false),
                Shortcut("Documentos", pub(Environment.DIRECTORY_DOCUMENTS), false),
                Shortcut("Imagens", pub(Environment.DIRECTORY_PICTURES), false),
                Shortcut("Músicas", pub(Environment.DIRECTORY_MUSIC), false),
            ).map { it.copy(exists = File(it.path).isDirectory) }
        )
    }

    // ---------------------------------------------------------------- seleção

    fun toggleSelection(path: String) {
        val current = uiState.selection
        uiState = uiState.copy(
            selection = if (path in current) current - path else current + path,
        )
    }

    fun clearSelection() {
        if (uiState.selectionActive) uiState = uiState.copy(selection = emptySet())
    }

    // ---------------------------------------------------------------- operações

    fun createFolder(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            uiState = uiState.copy(busy = true)
            val created = repo.createFolder(currentDir, name)
            uiState = uiState.copy(
                busy = false,
                message = if (created != null) "Pasta \"$name\" criada" else "Não foi possível criar a pasta",
            )
            loadDirectory()
            refreshStorage()
        }
    }

    fun renameItem(file: File, newName: String) {
        viewModelScope.launch {
            uiState = uiState.copy(busy = true)
            val renamed = repo.rename(file, newName)
            uiState = uiState.copy(
                busy = false,
                message = if (renamed != null) "Renomeado para \"$newName\"" else "Nome inválido ou já existe",
            )
            loadDirectory()
        }
    }

    fun deleteItems(files: List<File>) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            uiState = uiState.copy(busy = true)
            val ok = repo.delete(files)
            val paths = files.map { it.absolutePath }.toSet()
            uiState = uiState.copy(
                busy = false,
                selection = uiState.selection - paths,
                message = if (ok) {
                    if (files.size == 1) "Item excluído" else "${files.size} itens excluídos"
                } else {
                    "Falha ao excluir um ou mais itens"
                },
            )
            loadDirectory()
            refreshStorage()
        }
    }

    fun beginTransfer(move: Boolean) {
        val selection = uiState.selection
        if (selection.isEmpty()) return
        val files = selection.map(::File).filter { it.exists() }
        uiState = uiState.copy(
            pending = PendingTransfer(files, move),
            selection = emptySet(),
        )
    }

    fun cancelPending() {
        if (uiState.pending != null) uiState = uiState.copy(pending = null)
    }

    fun pasteHere() {
        val pending = uiState.pending ?: return
        viewModelScope.launch {
            uiState = uiState.copy(busy = true, pending = null)
            val done = repo.transfer(pending.sources, currentDir, pending.move)
            val verb = if (pending.move) "movido(s)" else "copiado(s)"
            uiState = uiState.copy(
                busy = false,
                message = if (done > 0) "$done ${if (done == 1) "item" else "itens"} $verb" else "Nada foi transferido",
            )
            loadDirectory()
            refreshStorage()
        }
    }

    fun openFile(context: Context, item: FileItem) {
        if (item.isDirectory) {
            navigateTo(item.file.absolutePath)
            return
        }
        runCatching { context.startActivity(repo.viewIntent(context, item.file)) }
            .onFailure { showMessage("Nenhum app encontrado para abrir este arquivo") }
    }

    fun showMessage(text: String) {
        uiState = uiState.copy(message = text)
        viewModelScope.launch {
            delay(2600)
            if (uiState.message == text) uiState = uiState.copy(message = null)
        }
    }

    fun clearMessage() {
        uiState = uiState.copy(message = null)
    }
}