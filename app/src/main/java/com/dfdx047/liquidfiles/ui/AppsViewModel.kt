package com.dfdx047.liquidfiles.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dfdx047.liquidfiles.data.apps.AppFilter
import com.dfdx047.liquidfiles.data.apps.InstalledApp
import com.dfdx047.liquidfiles.data.apps.InstalledAppsRepository
import com.dfdx047.liquidfiles.data.backend.adb.PrivilegedShellRouter
import com.dfdx047.liquidfiles.data.backend.root.RootShell
import com.dfdx047.liquidfiles.data.backend.root.RootStatus
import com.dfdx047.liquidfiles.data.tasks.TaskQueueManager
import com.dfdx047.liquidfiles.data.tasks.TaskStatus
import com.dfdx047.liquidfiles.data.tasks.TaskType
import com.dfdx047.liquidfiles.service.FileOperationService
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppsUiState(
    val apps: List<InstalledApp> = emptyList(),
    val loading: Boolean = false,
    val filter: AppFilter = AppFilter.USER,
    val query: String = "",
    val selection: Set<String> = emptySet(),
    val selectionMode: Boolean = false,
    val isPrivileged: Boolean = false,
    val message: String? = null,
    val busy: Boolean = false,
)

/** ViewModel da tela "Apps Instalados" (Gerenciador de Apps da Fase 2). */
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
        val filter = uiState.filter
        val query = uiState.query
        refreshJob?.cancel()
        uiState = uiState.copy(loading = true)
        refreshPrivilege()
        refreshJob = viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                InstalledAppsRepository.listApps(context, filter, query)
            }
            uiState = uiState.copy(apps = apps, loading = false)
        }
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
        uiState = uiState.copy(
            selectionMode = true,
            selection = if (packageName in uiState.selection) {
                uiState.selection - packageName
            } else {
                uiState.selection + packageName
            },
        )
    }

    fun clearSelection() {
        uiState = uiState.copy(selection = emptySet(), selectionMode = false)
    }

    fun selectAll() {
        uiState = uiState.copy(selectionMode = true, selection = uiState.apps.map { it.packageName }.toSet())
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