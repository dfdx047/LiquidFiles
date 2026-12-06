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
import com.dfdx047.liquidfiles.data.backend.root.RootShell
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import com.dfdx047.liquidfiles.data.tasks.TaskKind
import com.dfdx047.liquidfiles.data.tasks.TaskManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppsUiState(
    val apps: List<InstalledApp> = emptyList(),
    val loading: Boolean = false,
    val filter: AppFilter = AppFilter.USER,
    val query: String = "",
    val selection: Set<String> = emptySet(),
    val selectionMode: Boolean = false,
    val message: String? = null,
    val busy: Boolean = false,
)

/** ViewModel da tela "Apps Instalados" (Gerenciador de Apps da Fase 2). */
class AppsViewModel(app: Application) : AndroidViewModel(app) {

    private val context = app

    var uiState by mutableStateOf(AppsUiState())
        private set

    /** true quando há Root/Shizuku ativo (ações privilegiadas disponíveis). */
    val privileged: Boolean
        get() = ShizukuManager.isReady() ||
            runCatching { RootShell.execDetached("id -u", 1500) }
                .getOrNull()?.let { it.isSuccess && it.outText.trim() == "0" } == true

    init {
        refresh()
    }

    fun refresh() {
        val filter = uiState.filter
        val query = uiState.query
        uiState = uiState.copy(loading = true)
        viewModelScope.launch {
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
        uiState = uiState.copy(selection = emptySet(), selectionMode = false)
        TaskManager.submit(
            TaskKind.BACKUP,
            if (pkgs.size == 1) "Backup de APK" else "Backup de ${pkgs.size} apps",
        ) {
            pkgs.forEachIndexed { index, pkg ->
                ensureNotCancelled()
                detail(pkg)
                val path = InstalledAppsRepository.backupApk(context, pkg) { item -> detail("$pkg · $item") }
                if (path == null) throw IllegalStateException("Falha no backup de $pkg")
                report(((index + 1) * 100).toLong(), (pkgs.size * 100).toLong(), pkg)
            }
        }
        showMessageIfFails()
        clearSelection()
    }

    /** Desinstala os selecionados (silencioso com Root/Shizuku; senão UI do sistema). */
    fun uninstallSelected() {
        val pkgs = uiState.selection.toList()
        if (pkgs.isEmpty()) return
        clearSelection()
        TaskManager.submit(
            TaskKind.UNINSTALL,
            if (pkgs.size == 1) "Desinstalando app" else "Desinstalando ${pkgs.size} apps",
        ) {
            var done = 0
            pkgs.forEach { pkg ->
                ensureNotCancelled()
                detail(pkg)
                InstalledAppsRepository.uninstall(context, pkg)
                done++
                report(done * 100L, pkgs.size * 100L, pkg)
            }
        }
        clearSelection()
    }

    /** Limpa o cache dos selecionados (exige Root/Shizuku). */
    fun clearCacheSelected() {
        val pkgs = uiState.selection.toList()
        if (pkgs.isEmpty()) return
        if (!privileged) {
            showMessage("Limpar cache exige Root ou Shizuku ativo")
            return
        }
        clearSelection()
        TaskManager.submit(
            TaskKind.UNINSTALL,
            if (pkgs.size == 1) "Limpando cache" else "Limpando cache de ${pkgs.size} apps",
        ) {
            var done = 0
            pkgs.forEach { pkg ->
                ensureNotCancelled()
                detail(pkg)
                InstalledAppsRepository.clearCache(pkg)
                done++
                report(done * 100L, pkgs.size * 100L, pkg)
            }
        }
        clearSelection()
    }

    fun openDetails(packageName: String) {
        InstalledAppsRepository.openAppDetails(context, packageName)
    }

    private fun showMessageIfFails() {
        viewModelScope.launch {
            delay(400)
            val failed = TaskManager.tasks.value.any { it.kind == TaskKind.BACKUP && it.errorMessage != null }
            if (failed) showMessage("Falha no backup — verifique o painel de tarefas")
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