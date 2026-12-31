// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui

import android.app.Application
import android.media.MediaScannerConnection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dfdx047.liquidfiles.data.apps.AppFilter
import com.dfdx047.liquidfiles.data.apps.InstalledApp
import com.dfdx047.liquidfiles.data.apps.InstalledAppsRepository
import com.dfdx047.liquidfiles.data.apps.LibraryCategory
import com.dfdx047.liquidfiles.data.apps.LibraryItem
import com.dfdx047.liquidfiles.data.apps.LibraryRepository
import com.dfdx047.liquidfiles.data.apps.LibrarySortBy
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.LocalFileBackend
import com.dfdx047.liquidfiles.data.backend.adb.PrivilegedShellRouter
import com.dfdx047.liquidfiles.data.backend.root.RootShell
import com.dfdx047.liquidfiles.data.backend.root.RootStatus
import com.dfdx047.liquidfiles.data.tasks.TaskQueueManager
import com.dfdx047.liquidfiles.data.tasks.TaskStatus
import com.dfdx047.liquidfiles.data.tasks.TaskType
import com.dfdx047.liquidfiles.data.trash.TrashManager
import com.dfdx047.liquidfiles.service.FileOperationService
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppsUiState(
    val category: LibraryCategory = LibraryCategory.APPS,
    val apps: List<InstalledApp> = emptyList(),
    val items: List<LibraryItem> = emptyList(),
    val categoryCounts: Map<LibraryCategory, Int> = emptyMap(),
    val sortBy: LibrarySortBy = LibrarySortBy.DATE,
    val ascending: Boolean = false,
    val loading: Boolean = false,
    val filter: AppFilter = AppFilter.USER,
    val query: String = "",
    val selection: Set<String> = emptySet(),
    val mediaSelection: Set<String> = emptySet(),
    val selectionMode: Boolean = false,
    val lastSelectedKey: String? = null,
    val isPrivileged: Boolean = false,
    val message: String? = null,
    val busy: Boolean = false,
) {
    val currentCount: Int
        get() = if (category == LibraryCategory.APPS) apps.size else items.size
}

/** ViewModel da Central de Biblioteca (Apps, Imagens, Vídeos e Documentos). */
class AppsViewModel(app: Application) : AndroidViewModel(app) {

    private val context = app

    var uiState by mutableStateOf(AppsUiState())
        private set

    private var refreshJob: Job? = null

    init {
        refreshPrivilege()
        refresh()
    }

    private fun refreshPrivilege() {
        viewModelScope.launch {
            val priv = withContext(Dispatchers.IO) {
                PrivilegedShellRouter.bestAvailable() != null ||
                    RootShell.checkStatus(1500) == RootStatus.ACTIVE
            }
            uiState = uiState.copy(isPrivileged = priv)
        }
    }

    fun refresh() {
        val category = uiState.category
        val filter = uiState.filter
        val query = uiState.query
        val sortBy = uiState.sortBy
        val ascending = uiState.ascending
        refreshJob?.cancel()
        uiState = uiState.copy(loading = true)
        if (category == LibraryCategory.APPS) refreshPrivilege()
        refreshJob = viewModelScope.launch {
            if (category == LibraryCategory.APPS) {
                val apps = withContext(Dispatchers.IO) {
                    InstalledAppsRepository.listApps(context, filter, query)
                }
                uiState = uiState.copy(
                    apps = apps,
                    loading = false,
                    categoryCounts = uiState.categoryCounts + (LibraryCategory.APPS to apps.size),
                )
            } else {
                val loaded = withContext(Dispatchers.IO) {
                    LibraryRepository.queryCategory(context, category, query, sortBy, ascending)
                }
                uiState = uiState.copy(
                    items = loaded,
                    loading = false,
                    categoryCounts = uiState.categoryCounts + (category to loaded.size),
                )
            }
        }
    }

    fun selectCategory(category: LibraryCategory) {
        if (uiState.category == category) return
        uiState = uiState.copy(
            category = category,
            selection = emptySet(),
            mediaSelection = emptySet(),
            selectionMode = false,
            lastSelectedKey = null,
        )
        refresh()
    }

    fun setSortBy(sortBy: LibrarySortBy) {
        if (uiState.sortBy == sortBy) {
            toggleAscending()
            return
        }
        uiState = uiState.copy(
            sortBy = sortBy,
            ascending = sortBy == LibrarySortBy.NAME,
        )
        refresh()
    }

    fun toggleAscending() {
        uiState = uiState.copy(ascending = !uiState.ascending)
        refresh()
    }

    fun setFilter(filter: AppFilter) {
        uiState = uiState.copy(filter = filter)
        refresh()
    }

    fun setQuery(query: String) {
        uiState = uiState.copy(query = query)
        // Busca instantânea com debounce leve
        viewModelScope.launch {
            delay(220)
            if (uiState.query == query) refresh()
        }
    }

    fun toggleSelection(packageName: String) {
        val adding = packageName !in uiState.selection
        val next = if (adding) uiState.selection + packageName else uiState.selection - packageName
        val nextAnchor = when {
            next.isEmpty() -> null
            adding -> packageName
            uiState.lastSelectedKey == packageName -> next.lastOrNull()
            else -> uiState.lastSelectedKey
        }
        uiState = uiState.copy(
            selectionMode = next.isNotEmpty(),
            selection = next,
            lastSelectedKey = nextAnchor,
        )
    }

    fun longPressSelection(packageName: String) {
        if (!uiState.selectionMode || packageName in uiState.selection) {
            toggleSelection(packageName)
            return
        }
        val apps = uiState.apps
        val pressedIdx = apps.indexOfFirst { it.packageName == packageName }
        if (pressedIdx < 0) {
            toggleSelection(packageName)
            return
        }
        val anchorKey = uiState.lastSelectedKey
        val anchorIdx = if (anchorKey != null && anchorKey in uiState.selection) {
            apps.indexOfFirst { it.packageName == anchorKey }.takeIf { it >= 0 }
        } else {
            null
        } ?: apps.indices
            .filter { apps[it].packageName in uiState.selection }
            .minByOrNull { kotlin.math.abs(it - pressedIdx) }
            ?: pressedIdx
        val lo = minOf(anchorIdx, pressedIdx)
        val hi = maxOf(anchorIdx, pressedIdx)
        val range = (lo..hi).map { apps[it].packageName }.toSet()
        uiState = uiState.copy(
            selectionMode = true,
            selection = uiState.selection + range,
            lastSelectedKey = packageName,
        )
    }

    fun toggleMediaSelection(path: String) {
        val adding = path !in uiState.mediaSelection
        val next = if (adding) uiState.mediaSelection + path else uiState.mediaSelection - path
        val nextAnchor = when {
            next.isEmpty() -> null
            adding -> path
            uiState.lastSelectedKey == path -> next.lastOrNull()
            else -> uiState.lastSelectedKey
        }
        uiState = uiState.copy(
            selectionMode = next.isNotEmpty(),
            mediaSelection = next,
            lastSelectedKey = nextAnchor,
        )
    }

    fun longPressMediaSelection(path: String) {
        if (!uiState.selectionMode || path in uiState.mediaSelection) {
            toggleMediaSelection(path)
            return
        }
        val items = uiState.items
        val pressedIdx = items.indexOfFirst { it.path == path }
        if (pressedIdx < 0) {
            toggleMediaSelection(path)
            return
        }
        val anchorKey = uiState.lastSelectedKey
        val anchorIdx = if (anchorKey != null && anchorKey in uiState.mediaSelection) {
            items.indexOfFirst { it.path == anchorKey }.takeIf { it >= 0 }
        } else {
            null
        } ?: items.indices
            .filter { items[it].path in uiState.mediaSelection }
            .minByOrNull { kotlin.math.abs(it - pressedIdx) }
            ?: pressedIdx
        val lo = minOf(anchorIdx, pressedIdx)
        val hi = maxOf(anchorIdx, pressedIdx)
        val range = (lo..hi).map { items[it].path }.toSet()
        uiState = uiState.copy(
            selectionMode = true,
            mediaSelection = uiState.mediaSelection + range,
            lastSelectedKey = path,
        )
    }

    fun clearSelection() {
        uiState = uiState.copy(
            selection = emptySet(),
            mediaSelection = emptySet(),
            selectionMode = false,
            lastSelectedKey = null,
        )
    }

    fun selectAll() {
        if (uiState.category == LibraryCategory.APPS) {
            val all = uiState.apps.map { it.packageName }.toSet()
            uiState = uiState.copy(selectionMode = all.isNotEmpty(), selection = all)
        } else {
            val all = uiState.items.map { it.path }.toSet()
            uiState = uiState.copy(selectionMode = all.isNotEmpty(), mediaSelection = all)
        }
    }

    fun deleteMediaEntries(entries: List<BackendEntry>, toTrash: Boolean) {
        if (entries.isEmpty()) return
        clearSelection()
        uiState = uiState.copy(busy = true)
        viewModelScope.launch {
            val movedOrDeleted = withContext(Dispatchers.IO) {
                val backend = LocalFileBackend()
                try {
                    if (toTrash) {
                        TrashManager.moveToTrash(backend, entries)
                    } else {
                        entries.count { runCatching { backend.delete(it.path) }.getOrDefault(false) }
                    }
                } finally {
                    backend.close()
                }
            }
            if (movedOrDeleted > 0) {
                runCatching {
                    MediaScannerConnection.scanFile(
                        context,
                        entries.map { it.path }.toTypedArray(),
                        null,
                        null,
                    )
                }
            }
            uiState = uiState.copy(busy = false)
            val n = entries.size
            showMessage(
                when {
                    movedOrDeleted == n && toTrash ->
                        if (n == 1) tr("Item movido para a Lixeira", "Item moved to Trash", "Elemento movido a la Papelera")
                        else tr("$n itens movidos para a Lixeira", "$n items moved to Trash", "$n elementos movidos a la Papelera")
                    movedOrDeleted == n ->
                        if (n == 1) tr("Item excluído", "Item deleted", "Elemento eliminado")
                        else tr("$n itens excluídos", "$n items deleted", "$n elementos eliminados")
                    else ->
                        tr("Falha ao excluir um ou mais itens", "Failed to delete one or more items", "Error al eliminar uno o más elementos")
                },
            )
            delay(150)
            refresh()
        }
    }

    // ------------------------------------------------------------ ações em lote (fila de tarefas)

    /** Backup APK/.apks dos apps selecionados para /storage/emulated/0/LiquidFiles/Backups/. */
    fun backupSelected() {
        val pkgs = uiState.selection.toList()
        if (pkgs.isEmpty()) return
        clearSelection()
        val taskId = TaskQueueManager.enqueue(
            type = TaskType.BACKUP_APPS,
            title = if (pkgs.size == 1) {
                tr("Backup de APK", "APK Backup", "Copia de APK")
            } else {
                tr(
                    "Backup de ${pkgs.size} apps",
                    "Backup of ${pkgs.size} apps",
                    "Copia de ${pkgs.size} apps",
                )
            },
            sourcePaths = pkgs,
            destPath = InstalledAppsRepository.BACKUP_DIR,
        )
        FileOperationService.start(context)
        observeTaskCompletion(
            taskId,
            errorMessage = tr(
                "Falha no backup — verifique a fila de tarefas",
                "Backup failed — check task queue",
                "Error en la copia — revisa la cola de tareas",
            ),
        )
    }

    /** Desinstala os selecionados (silencioso com Root/Shizuku/ADB; senão UI do sistema). */
    fun uninstallSelected() {
        val pkgs = uiState.selection.toList()
        if (pkgs.isEmpty()) return
        clearSelection()
        val taskId = TaskQueueManager.enqueue(
            type = TaskType.UNINSTALL_APPS,
            title = if (pkgs.size == 1) {
                tr("Desinstalando app", "Uninstalling app", "Desinstalando app")
            } else {
                tr(
                    "Desinstalando ${pkgs.size} apps",
                    "Uninstalling ${pkgs.size} apps",
                    "Desinstalando ${pkgs.size} apps",
                )
            },
            sourcePaths = pkgs,
            destPath = "",
        )
        FileOperationService.start(context)
        observeTaskCompletion(taskId, refreshAfter = true)
    }

    /** Limpa o cache dos selecionados (exige Root/Shizuku/ADB). */
    fun clearCacheSelected() {
        val pkgs = uiState.selection.toList()
        if (pkgs.isEmpty()) return
        if (!uiState.isPrivileged) {
            showMessage(
                tr(
                    "Limpar cache exige Root, Shizuku ou ADB ativo",
                    "Clearing cache requires Root, Shizuku, or active ADB",
                    "Limpiar caché requiere Root, Shizuku o ADB activo",
                ),
            )
            return
        }
        clearSelection()
        val taskId = TaskQueueManager.enqueue(
            type = TaskType.CLEAR_CACHE_APPS,
            title = if (pkgs.size == 1) {
                tr("Limpando cache", "Clearing cache", "Limpiando caché")
            } else {
                tr(
                    "Limpando cache de ${pkgs.size} apps",
                    "Clearing cache for ${pkgs.size} apps",
                    "Limpiando caché de ${pkgs.size} apps",
                )
            },
            sourcePaths = pkgs,
            destPath = "",
        )
        FileOperationService.start(context)
        observeTaskCompletion(
            taskId,
            errorMessage = tr(
                "Falha ao limpar cache de um ou mais apps",
                "Failed to clear cache for one or more apps",
                "Error al limpiar caché de una o más apps",
            ),
        )
    }

    fun openDetails(packageName: String) {
        InstalledAppsRepository.openAppDetails(context, packageName)
    }

    private fun observeTaskCompletion(
        taskId: String,
        errorMessage: String? = null,
        refreshAfter: Boolean = false,
    ) {
        viewModelScope.launch {
            val finished = TaskQueueManager.tasks.first { list ->
                val t = list.firstOrNull { it.id == taskId }
                t == null || t.status.isTerminal
            }.firstOrNull { it.id == taskId }
            if (finished?.status == TaskStatus.FAILED && errorMessage != null) {
                showMessage(errorMessage)
            }
            if (refreshAfter) refresh()
        }
    }

    fun showMessage(text: String) {
        uiState = uiState.copy(message = text)
        viewModelScope.launch {
            delay(2800)
            if (uiState.message == text) uiState = uiState.copy(message = null)
        }
    }
}