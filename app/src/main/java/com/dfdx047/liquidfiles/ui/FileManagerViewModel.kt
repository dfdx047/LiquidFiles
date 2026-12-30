// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui

import com.dfdx047.liquidfiles.data.FileNames
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import androidx.documentfile.provider.DocumentFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dfdx047.liquidfiles.R
import com.dfdx047.liquidfiles.data.archive.ArchiveBrowser
import com.dfdx047.liquidfiles.data.archive.ArchiveEntryInfo
import com.dfdx047.liquidfiles.data.archive.CompressOptions
import com.dfdx047.liquidfiles.data.archive.ExtractOptions
import com.dfdx047.liquidfiles.data.archive.JvmArchiveEngine
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.BackendRouter
import com.dfdx047.liquidfiles.data.backend.DefaultAppStore
import com.dfdx047.liquidfiles.data.backend.ExternalStorage
import com.dfdx047.liquidfiles.data.backend.ExternalVolume
import com.dfdx047.liquidfiles.data.backend.FileOpener
import com.dfdx047.liquidfiles.data.backend.LocalFileBackend
import com.dfdx047.liquidfiles.data.backend.OpenWithCandidate
import com.dfdx047.liquidfiles.data.backend.ResolvedOpenTarget
import com.dfdx047.liquidfiles.data.backend.SavedDefaultApp
import com.dfdx047.liquidfiles.data.backend.adb.PrivilegedShellRouter
import com.dfdx047.liquidfiles.data.backend.adb.ShizukuSuiProvider
import com.dfdx047.liquidfiles.data.backend.root.RootShell
import com.dfdx047.liquidfiles.data.backend.root.RootStatus
import com.dfdx047.liquidfiles.data.backend.saf.SafRoot
import com.dfdx047.liquidfiles.data.backend.saf.SafStore
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuState
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuStatus
import com.dfdx047.liquidfiles.data.cloud.CloudAccount
import com.dfdx047.liquidfiles.data.cloud.CloudAccountStore
import com.dfdx047.liquidfiles.data.cloud.CloudClientFactory
import com.dfdx047.liquidfiles.data.installer.ApkIconLoader
import com.dfdx047.liquidfiles.data.mimeForName
import com.dfdx047.liquidfiles.data.network.NetworkServer
import com.dfdx047.liquidfiles.data.packages.InspectedPackage
import com.dfdx047.liquidfiles.data.packages.PackageInspector
import com.dfdx047.liquidfiles.data.packages.XapkPacker
import com.dfdx047.liquidfiles.data.settings.PersistedTab
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.settings.StartupBehavior
import com.dfdx047.liquidfiles.data.settings.StartupFolder
import com.dfdx047.liquidfiles.data.settings.TabSessionPlanner
import com.dfdx047.liquidfiles.data.settings.TabsSessionSnapshot
import com.dfdx047.liquidfiles.data.settings.TabsSessionStore
import com.dfdx047.liquidfiles.data.tasks.TaskQueueManager
import com.dfdx047.liquidfiles.data.tasks.TaskType
import com.dfdx047.liquidfiles.data.trash.TrashManager
import com.dfdx047.liquidfiles.service.FileOperationService
import com.dfdx047.liquidfiles.ui.i18n.tr
import com.dfdx047.liquidfiles.ui.i18n.xmlString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class SortBy { NAME, DATE, SIZE }

data class StorageInfo(val total: Long, val available: Long) {
    val used: Long get() = (total - available).coerceAtLeast(0)
    val fractionUsed: Float get() = if (total <= 0) 0f else used.toFloat() / total.toFloat()
}

/**
 * Estado completo de UMA aba lateral do navegador (Etapa 2): pilha de
 * caminhos, modo/backend, busca, ordenação, seleção, posição de rolagem
 * preservada entre trocas de aba (HorizontalPager) e erro de listagem.
 */
data class BrowserTabState(
    val id: Int,
    val mode: BackendMode,
    val safRootId: String? = null,
    val pathStack: List<String> = emptyList(),
    val items: List<BackendEntry> = emptyList(),
    val isLoading: Boolean = false,
    val query: String = "",
    val sortBy: SortBy = SortBy.NAME,
    val ascending: Boolean = true,
    val showHidden: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val lastSelectedPath: String? = null,
    /** Etapa 2: índice do primeiro item visível (scroll preservado por aba). */
    val scrollIndex: Int = 0,
    /** Etapa 2: offset de rolagem em pixels do item [scrollIndex]. */
    val scrollOffset: Int = 0,
    /** Etapa 2: erro de listagem da aba (null = sem erro). */
    val error: String? = null,
    /** Etapa 4: arquivo compactado aberto como pasta virtual (null = fora de um arquivo). */
    val archiveContextPath: String? = null,
    /** Etapa 4: subpasta virtual atual dentro do arquivo aberto ("" = raiz interna). */
    val archiveInternalDir: String = "",
    /** Contagem assíncrona de itens por pasta (`path -> count`, `-1` = indisponível, ausente = carregando). */
    val folderCounts: Map<String, Int> = emptyMap(),
) {
    val currentPath: String get() = pathStack.lastOrNull() ?: ""

    /** Há para onde voltar: pilha de pastas ou um arquivo compactado aberto (sair dele). */
    val canGoBack: Boolean get() = pathStack.size > 1 || archiveContextPath != null
    val selectionActive: Boolean get() = selectedPaths.isNotEmpty()
}

/** Origem pendente de uma transferência (pode estar em OUTRA aba/backend). */
data class PendingSource(
    val tabId: Int,
    val mode: BackendMode,
    val safRootId: String?,
    val path: String,
    val name: String,
    val isDirectory: Boolean,
)

/** Ação do clipboard global (copiar mantém a origem; mover remove). */
enum class ClipboardAction { COPY, MOVE }

/**
 * Clipboard GLOBAL compartilhado entre todas as abas (Etapa 2): copiar/mover
 * na aba 1 e deslizar para a aba 2 mantém "Colar aqui" disponível. As fontes
 * carregam tab+backend de origem para permitir transferência cross-backend.
 */
data class GlobalClipboardState(
    val sources: List<PendingSource>,
    val action: ClipboardAction = ClipboardAction.COPY,
) {
    /** Caminhos de origem (forma resumida pedida na especificação). */
    val sourcePaths: List<String> get() = sources.map { it.path }
    val isMove: Boolean get() = action == ClipboardAction.MOVE
}

data class RootUiState(
    val tabs: List<BrowserTabState> = emptyList(),
    val activeTabId: Int = -1,
    /** Clipboard global entre abas (null = nada pendente). */
    val clipboard: GlobalClipboardState? = null,
    val storage: StorageInfo? = null,
    val rootStatus: RootStatus = RootStatus.UNKNOWN,
    val shizukuState: ShizukuState = ShizukuState(ShizukuStatus.NOT_INSTALLED),
    val safRoots: List<SafRoot> = emptyList(),
    val externalVolumes: List<ExternalVolume> = emptyList(),
    val sheetOpen: Boolean = false,
    val busyMessage: String? = null,
    val message: String? = null,
    // Etapa 5: inspetor de pacotes (.apk/.xapk/.apks/.apkm)
    val inspectedPackage: InspectedPackage? = null,
    /** Diálogo "Abrir com" pendente (quando não há padrão salvo ou usuário escolheu "Abrir com…"). */
    val pendingOpenWith: ResolvedOpenTarget? = null,
)

class FileManagerViewModel(app: Application) : AndroidViewModel(app) {

    private val context: Context = app
    private val router = BackendRouter(app)

    var uiState by mutableStateOf(RootUiState())
        private set

    private var nextTabId = 1
    private var startupEnsured = false
    private val loadJobs = mutableMapOf<Int, Job>()
    private val loadVersions = mutableMapOf<Int, Long>()
    private val countJobs = mutableMapOf<Int, Job>()
    private val folderCountCache = java.util.concurrent.ConcurrentHashMap<String, Int>()

    init {
        ShizukuManager.init(app)
        ShizukuManager.stateListener = { st ->
            uiState = uiState.copy(shizukuState = st)
        }
        ShizukuManager.permissionListener = { granted ->
            showMessage(
                if (granted) {
                    tr("Permissão do Shizuku concedida", "Shizuku permission granted", "Permiso de Shizuku concedido")
                } else {
                    tr("Permissão do Shizuku negada", "Shizuku permission denied", "Permiso de Shizuku denegado")
                },
            )
            refreshShizuku()
        }
        TabsSessionStore.init(app)
        val initialSettings = SettingsRepository.settings.value
        val home = homeStartupPath()
        val secondaryHome = if (home == downloadsPath()) "/storage/emulated/0" else downloadsPath()
        val resolvedStartup = TabSessionPlanner.resolveStartupTabs(
            behavior = initialSettings.startupBehavior,
            savedSnapshot = TabsSessionStore.loadSnapshot(),
            homePath = home,
            secondaryHomePath = secondaryHome,
            multiTabEnabled = initialSettings.multiTabEnabled,
            dualPanelEnabled = initialSettings.dualPanelEnabled,
        )
        resolvedStartup.tabs.forEach { pt ->
            addTab(pt.backendMode(), pt.safRootId, pt.path, persist = false)
        }
        val activeIdx = resolvedStartup.activeIndex.coerceIn(0, (uiState.tabs.size - 1).coerceAtLeast(0))
        uiState.tabs.getOrNull(activeIdx)?.let { active ->
            uiState = uiState.copy(activeTabId = active.id)
        }
        persistTabsSession()
        refreshStorage()
        refreshExternalVolumes()
        refreshSafRoots()
        refreshShizuku()
        refreshRootStatus()
        observeMultiTabSetting()
        // Etapa 3: ao concluir qualquer tarefa da fila, recarrega as abas
        observeTaskQueue()
        // Etapa 2: limpeza automática da lixeira na inicialização
        // (itens mais velhos que trashRetentionDays são removidos).
        viewModelScope.launch(Dispatchers.IO) {
            val trashBackend = LocalFileBackend()
            try {
                TrashManager.cleanupExpired(
                    trashBackend,
                    SettingsRepository.settings.value.trashRetentionDays,
                )
            } finally {
                trashBackend.close()
            }
        }
    }

    /** Observa alterações em multi-abas/painel duplo e sincroniza as abas sem perder a aba ativa. */
    private fun observeMultiTabSetting() {
        viewModelScope.launch {
            SettingsRepository.settings
                .map { it.multiTabEnabled to it.dualPanelEnabled }
                .distinctUntilChanged()
                .drop(1)
                .collect { (multi, dual) ->
                    if (multi || dual) {
                        if (uiState.tabs.size < 2) {
                            val currentActiveId = uiState.activeTabId
                            val curPath = activeTab?.currentPath ?: startupPath()
                            val secondary = if (curPath == downloadsPath()) {
                                "/storage/emulated/0"
                            } else {
                                downloadsPath()
                            }
                            addTab(BackendMode.LOCAL, null, secondary, persist = false)
                            if (currentActiveId > 0) {
                                uiState = uiState.copy(activeTabId = currentActiveId)
                            }
                            persistTabsSession()
                        }
                    } else if (uiState.tabs.size > 1) {
                        val keepTab = activeTab ?: uiState.tabs.first()
                        val removed = uiState.tabs.filter { it.id != keepTab.id }
                            removed.forEach { t ->
                            loadJobs.remove(t.id)?.cancel()
                            countJobs.remove(t.id)?.cancel()
                            loadVersions.remove(t.id)
                            archivePasswords.remove(t.id)
                            archiveEntriesCache.remove(t.id)
                            synchronized(openArchiveCopies) {
                                openArchiveCopies.remove(t.id)?.let { copy -> runCatching { copy.delete() } }
                            }
                        }
                        uiState = uiState.copy(tabs = listOf(keepTab), activeTabId = keepTab.id)
                        persistTabsSession()
                    }
                }
        }
    }

    /** Caminho da pasta Downloads (pública). */
    private fun downloadsPath(): String =
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath

    /**
     * Rede de segurança da abertura (chamada pela FilesScreen assim que a
     * permissão de armazenamento é concedida): garante que exista a aba
     * inicial ([startupPath]: Interno, Downloads ou Última pasta aberta) e
     * que o carregamento já tenha sido disparado — sem exigir nenhum toque.
     */
    fun ensureStartupLoaded() {
        if (startupEnsured) return
        startupEnsured = true
        if (uiState.tabs.isEmpty()) {
            addTab(BackendMode.LOCAL, null, startupPath())
        } else {
            val tab = activeTab ?: uiState.tabs.first()
            // Primeira carga pode ter falhado (permissão ainda não efetivada): recarrega
            if (!tab.isLoading && tab.items.isEmpty() && tab.pathStack.isNotEmpty()) {
                loadDirectory(tab.id)
            }
        }
    }

    /** Pasta Início padrão (Armazenamento Interno ou Downloads). */
    private fun homeStartupPath(): String {
        val s = SettingsRepository.settings.value
        return when (s.startupFolder) {
            StartupFolder.DOWNLOADS -> downloadsPath()
            else -> "/storage/emulated/0"
        }
    }

    /** Pasta inicial conforme as preferências. */
    private fun startupPath(): String {
        val s = SettingsRepository.settings.value
        if (s.startupBehavior == StartupBehavior.OPEN_HOME_FOLDER) return homeStartupPath()
        return when (s.startupFolder) {
            StartupFolder.INTERNAL -> "/storage/emulated/0"
            StartupFolder.DOWNLOADS -> downloadsPath()
            StartupFolder.LAST_OPENED ->
                s.lastOpenedPath?.takeIf { it.isNotBlank() } ?: "/storage/emulated/0"
        }
    }

    /** Persiste imediatamente (commit síncrono) a lista de abas abertas e a aba ativa. */
    private fun persistTabsSession() {
        val tabs = uiState.tabs
        if (tabs.isEmpty()) return
        val activeIdx = tabs.indexOfFirst { it.id == uiState.activeTabId }.coerceAtLeast(0)
        val snapshot = TabsSessionSnapshot(
            tabs = tabs.map { t ->
                PersistedTab(
                    mode = t.mode.name,
                    safRootId = t.safRootId,
                    path = t.currentPath,
                )
            },
            activeIndex = activeIdx,
        )
        TabsSessionStore.saveSnapshotImmediate(snapshot)
        tabs.getOrNull(activeIdx)?.let { active ->
            if (active.mode == BackendMode.LOCAL && active.currentPath.isNotBlank()) {
                SettingsRepository.rememberOpenedPath(active.currentPath)
            }
        }
    }

    /** Registra a última pasta aberta (somente modo LOCAL) e salva a sessão de abas. */
    private fun rememberLocalPath(tab: BrowserTabState, path: String) {
        if (tab.mode == BackendMode.LOCAL && path.isNotBlank()) {
            SettingsRepository.rememberOpenedPath(path)
        }
        persistTabsSession()
    }

    // ---------------------------------------------------------------- abas

    val activeTab: BrowserTabState? get() = uiState.tabs.firstOrNull { it.id == uiState.activeTabId }

    fun addTab(
        mode: BackendMode,
        safRootId: String?,
        path: String? = null,
        persist: Boolean = true,
    ) {
        val id = nextTabId++
        val p = path ?: router.defaultPathFor(mode, safRootId)
        val tab = BrowserTabState(
            id = id,
            mode = mode,
            safRootId = safRootId,
            pathStack = listOf(p),
            // Preferência: mostrar arquivos ocultos por padrão
            showHidden = SettingsRepository.settings.value.showHiddenByDefault,
        )
        uiState = uiState.copy(tabs = uiState.tabs + tab, activeTabId = id)
        if (persist) persistTabsSession()
        loadDirectory(id)
    }

    /** Nova aba com o mesmo modo/backend da aba ativa. */
    fun addTabSameModeAsActive() {
        val cur = activeTab ?: run {
            addTab(BackendMode.LOCAL, null)
            return
        }
        addTab(cur.mode, cur.safRootId)
    }

    fun closeTab(id: Int) {
        // Etapa 4: descarta senha, job e cópia temporária do arquivo aberto na aba.
        loadJobs.remove(id)?.cancel()
        countJobs.remove(id)?.cancel()
        loadVersions.remove(id)
        archivePasswords.remove(id)
        archiveEntriesCache.remove(id)
        synchronized(openArchiveCopies) {
            openArchiveCopies.remove(id)?.let { copy -> runCatching { copy.delete() } }
        }
        val remaining = uiState.tabs.filter { it.id != id }
        if (remaining.isEmpty()) {
            uiState = uiState.copy(tabs = emptyList(), activeTabId = -1)
            addTab(BackendMode.LOCAL, null, homeStartupPath())
            return
        }
        val active = if (uiState.activeTabId == id) remaining.last().id else uiState.activeTabId
        uiState = uiState.copy(tabs = remaining, activeTabId = active)
        // Persiste imediatamente em disco: matar o app 1s depois não ressuscita a aba fechada.
        persistTabsSession()
    }

    fun switchTab(id: Int) {
        // Etapa 2: o HorizontalPager já sincroniza a aba visível — evitar
        // cópias de estado redundantes quando a aba tocada já está ativa.
        if (id == uiState.activeTabId) return
        if (id in uiState.tabs.map { it.id }) {
            uiState = uiState.copy(activeTabId = id)
            persistTabsSession()
        }
    }

    private fun findTab(id: Int): BrowserTabState? = uiState.tabs.firstOrNull { it.id == id }

    private fun updateTab(tabId: Int, transform: (BrowserTabState) -> BrowserTabState) {
        uiState = uiState.copy(tabs = uiState.tabs.map { if (it.id == tabId) transform(it) else it })
    }

    // ---------------------------------------------------------------- navegação

    fun navigateTo(child: String) {
        val tab = activeTab ?: return
        val hadArchive = tab.archiveContextPath != null
        detachArchiveContext(tab) // navegação real assume: sai do arquivo compactado
        val joined = joinPath(tab.currentPath, child)
        if (joined == tab.currentPath) {
            if (hadArchive) loadDirectory(tab.id)
            return
        }
        updateTab(tab.id) { it.copy(pathStack = it.pathStack + joined, selectedPaths = emptySet(), query = "") }
        rememberLocalPath(tab, joined)
        loadDirectory(tab.id)
    }

    /** Navega para um caminho absoluto (atalhos rápidos, breadcrumbs de sistemas distintos). */
    fun openAbsolute(path: String) {
        val tab = activeTab ?: return
        val hadArchive = tab.archiveContextPath != null
        detachArchiveContext(tab)
        if (path == tab.currentPath) {
            if (hadArchive) loadDirectory(tab.id)
            return
        }
        updateTab(tab.id) { it.copy(pathStack = it.pathStack + path, selectedPaths = emptySet(), query = "") }
        rememberLocalPath(tab, path)
        loadDirectory(tab.id)
    }

    fun jumpTo(path: String) {
        val tab = activeTab ?: return
        val hadArchive = tab.archiveContextPath != null
        detachArchiveContext(tab)
        if (path == tab.currentPath) {
            if (hadArchive) loadDirectory(tab.id)
            return
        }
        val idx = tab.pathStack.indexOf(path)
        val newStack = if (idx >= 0) tab.pathStack.take(idx + 1) else listOf(path)
        updateTab(tab.id) { it.copy(pathStack = newStack, selectedPaths = emptySet(), query = "") }
        rememberLocalPath(tab, path)
        loadDirectory(tab.id)
    }

    fun goBack(): Boolean {
        val tab = activeTab ?: return false
        // Etapa 4: dentro de um arquivo compactado, Voltar sobe um nível na
        // árvore virtual; na raiz interna, sai do arquivo e recarrega a pasta real.
        if (tab.archiveContextPath != null) {
            val cur = ArchiveBrowser.normalizeInternalPath(tab.archiveInternalDir)
            if (cur.isNotEmpty()) {
                navigateArchiveTo(ArchiveBrowser.parentInternalDir(cur))
            } else {
                exitArchive()
            }
            return true
        }
        if (!tab.canGoBack) return false
        updateTab(tab.id) { it.copy(pathStack = it.pathStack.dropLast(1), selectedPaths = emptySet(), query = "") }
        rememberLocalPath(tab, uiState.tabs.first { it.id == tab.id }.currentPath)
        loadDirectory(tab.id)
        return true
    }

    // ---------------------------------------------------------------- listagem

    fun loadDirectory(tabId: Int) {
        val tab = findTab(tabId) ?: return
        // Etapa 4: com um arquivo compactado aberto, a listagem é a árvore
        // virtual do arquivo (não a pasta real).
        if (tab.archiveContextPath != null) {
            loadArchiveDirectory(tabId, tab.archiveContextPath, tab.archiveInternalDir)
            return
        }
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) {
            updateTab(tabId) { it.copy(items = emptyList(), isLoading = false) }
            showMessage(
                tr(
                    "Privilégio indisponível para esta aba",
                    "Privilege unavailable for this tab",
                    "Privilegio no disponible para esta pestaña",
                ),
            )
            return
        }
        val path = tab.currentPath
        val sortBy = tab.sortBy
        val ascending = tab.ascending
        val showHidden = tab.showHidden
        val version = (loadVersions[tabId] ?: 0L) + 1L
        loadVersions[tabId] = version
        loadJobs[tabId]?.cancel()
        countJobs[tabId]?.cancel()
        updateTab(tabId) { it.copy(isLoading = true) }
        loadJobs[tabId] = viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                try {
                    backend.list(path)
                } finally {
                    backend.close()
                }
            }
            if (loadVersions[tabId] != version) return@launch
            val filtered = raw
                .filter { showHidden || !it.name.startsWith(".") }
                .sortedWith(
                    compareByDescending<BackendEntry> { it.isDirectory }
                        .thenComparator { a, b ->
                            val cmp = when (sortBy) {
                                SortBy.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                                SortBy.DATE -> b.lastModified.compareTo(a.lastModified)
                                SortBy.SIZE -> b.size.compareTo(a.size)
                            }
                            if (ascending) cmp else -cmp
                        }
                )
            val initialCounts = buildMap {
                filtered.forEach { entry ->
                    if (entry.isDirectory) {
                        val key = folderCacheKey(tab.mode, tab.safRootId, showHidden, entry.path)
                        folderCountCache[key]?.let { put(entry.path, it) }
                    }
                }
            }
            updateTab(tabId) {
                // Seleção fantasma: após excluir/mover, itens que sumiram da
                // listagem saem da seleção (e o modo seleção encerra se vazio).
                val pruned = pruneSelectionTo(it.selectedPaths, filtered)
                it.copy(
                    items = filtered,
                    folderCounts = initialCounts,
                    isLoading = false,
                    selectedPaths = pruned,
                    lastSelectedPath = it.lastSelectedPath?.takeIf { p -> p in pruned },
                )
            }
            launchFolderCounts(tabId, tab.mode, tab.safRootId, showHidden, filtered, version)
        }
    }

    private fun folderCacheKey(
        mode: BackendMode,
        safRootId: String?,
        showHidden: Boolean,
        folderPath: String,
    ): String = "${mode.name}|${safRootId.orEmpty()}|$showHidden|$folderPath"

    private fun invalidateFolderCountCache(tab: BrowserTabState? = null) {
        if (tab == null) {
            folderCountCache.clear()
            return
        }
        val prefix = "${tab.mode.name}|${tab.safRootId.orEmpty()}|"
        val parent = tab.currentPath.trimEnd('/')
        folderCountCache.keys.removeIf { key ->
            key.startsWith(prefix) && (parent.isEmpty() || key.contains("|$parent"))
        }
    }

    private fun launchFolderCounts(
        tabId: Int,
        mode: BackendMode,
        safRootId: String?,
        showHidden: Boolean,
        entries: List<BackendEntry>,
        version: Long,
    ) {
        val pendingDirs = entries.filter { entry ->
            entry.isDirectory &&
                entry.itemCount == null &&
                !folderCountCache.containsKey(folderCacheKey(mode, safRootId, showHidden, entry.path))
        }
        if (pendingDirs.isEmpty()) return

        countJobs[tabId]?.cancel()
        countJobs[tabId] = viewModelScope.launch {
            if (mode == BackendMode.SMB || mode == BackendMode.FTP || mode == BackendMode.CLOUD) {
                val unavailable = pendingDirs.associate { it.path to -1 }
                unavailable.forEach { (p, c) ->
                    folderCountCache[folderCacheKey(mode, safRootId, showHidden, p)] = c
                }
                if (loadVersions[tabId] == version) {
                    updateTab(tabId) { t -> t.copy(folderCounts = t.folderCounts + unavailable) }
                }
                return@launch
            }
            val batch = mutableMapOf<String, Int>()
            withContext(Dispatchers.IO) {
                val backend = router.backendFor(mode, safRootId) ?: return@withContext
                try {
                    for ((idx, dir) in pendingDirs.withIndex()) {
                        if (loadVersions[tabId] != version) break
                        val count = runCatching { backend.countChildren(dir.path, showHidden) }.getOrNull() ?: -1
                        folderCountCache[folderCacheKey(mode, safRootId, showHidden, dir.path)] = count
                        batch[dir.path] = count
                        if (batch.size >= 4 || idx == pendingDirs.lastIndex) {
                            val snapshot = batch.toMap()
                            batch.clear()
                            withContext(Dispatchers.Main) {
                                if (loadVersions[tabId] == version) {
                                    updateTab(tabId) { t -> t.copy(folderCounts = t.folderCounts + snapshot) }
                                }
                            }
                        }
                    }
                } finally {
                    backend.close()
                }
            }
        }
    }

    fun setQuery(query: String) {
        val tab = activeTab ?: return
        updateTab(tab.id) { it.copy(query = query) }
    }

    fun setSortBy(sortBy: SortBy) {
        val tab = activeTab ?: return
        updateTab(tab.id) { it.copy(sortBy = sortBy) }
        loadDirectory(tab.id)
    }

    fun toggleAscending() {
        val tab = activeTab ?: return
        updateTab(tab.id) { it.copy(ascending = !it.ascending) }
        loadDirectory(tab.id)
    }

    fun toggleHidden() {
        val tab = activeTab ?: return
        updateTab(tab.id) { it.copy(showHidden = !it.showHidden) }
        loadDirectory(tab.id)
    }

    // ---------------------------------------------------------------- seleção

    fun toggleSelection(path: String, tabId: Int? = null) {
        val targetId = tabId ?: activeTab?.id ?: return
        updateTab(targetId) {
            val adding = path !in it.selectedPaths
            val next = if (adding) it.selectedPaths + path else it.selectedPaths - path
            val nextAnchor = when {
                next.isEmpty() -> null
                adding -> path
                it.lastSelectedPath == path -> next.lastOrNull()
                else -> it.lastSelectedPath
            }
            it.copy(selectedPaths = next, lastSelectedPath = nextAnchor)
        }
    }

    fun setSelection(tabId: Int, paths: Set<String>, anchorPath: String? = null) {
        updateTab(tabId) {
            val nextAnchor = if (paths.isEmpty()) {
                null
            } else {
                anchorPath?.takeIf { p -> p in paths }
                    ?: it.lastSelectedPath?.takeIf { p -> p in paths }
                    ?: paths.lastOrNull()
            }
            it.copy(selectedPaths = paths, lastSelectedPath = nextAnchor)
        }
    }

    /**
     * Remove [paths] (e descendentes) da seleção e da listagem de TODAS as abas
     * imediatamente — usado logo após exclusão/movimentação, antes mesmo do
     * recarregamento, para não deixar itens apagados marcados na UI.
     */
    private fun dropPathsFromTabs(paths: Collection<String>) {
        if (paths.isEmpty()) return
        uiState = uiState.copy(
            tabs = uiState.tabs.map { t ->
                val nextSel = removeAffectedPaths(t.selectedPaths, paths)
                val nextItems = t.items.filterNot { e -> isAffectedPath(e.path, paths) }
                if (nextSel.size == t.selectedPaths.size && nextItems.size == t.items.size) {
                    t
                } else {
                    t.copy(
                        selectedPaths = nextSel,
                        items = nextItems,
                        lastSelectedPath = t.lastSelectedPath?.takeIf { it in nextSel },
                    )
                }
            },
        )
    }

    fun clearSelection() {
        val tab = activeTab ?: return
        if (tab.selectionActive) updateTab(tab.id) { it.copy(selectedPaths = emptySet(), lastSelectedPath = null) }
    }

    // ---------------------------------------------------------------- transferência (cross-aba/backend)

    fun beginTransfer(move: Boolean) {
        val tab = activeTab ?: return
        val selected = tab.selectedPaths
        if (selected.isEmpty()) return
        val byPath = tab.items.associateBy { it.path }
        val sources = selected.mapNotNull { p ->
            byPath[p]?.let {
                PendingSource(tab.id, tab.mode, tab.safRootId, it.path, it.name, it.isDirectory)
            } ?: PendingSource(tab.id, tab.mode, tab.safRootId, p, p.substringAfterLast('/'), false)
        }
        uiState = uiState.copy(
            clipboard = GlobalClipboardState(
                sources,
                if (move) ClipboardAction.MOVE else ClipboardAction.COPY,
            )
        )
        updateTab(tab.id) { it.copy(selectedPaths = emptySet()) }
    }

    /** Inicia Cópia/Movimento diretamente para uma lista explícita de itens (ex.: menu de contexto). */
    fun beginTransferForEntries(entries: List<BackendEntry>, move: Boolean) {
        val tab = activeTab ?: return
        if (entries.isEmpty()) return
        val sources = entries.map {
            PendingSource(tab.id, tab.mode, tab.safRootId, it.path, it.name, it.isDirectory)
        }
        uiState = uiState.copy(
            clipboard = GlobalClipboardState(
                sources,
                if (move) ClipboardAction.MOVE else ClipboardAction.COPY,
            ),
        )
        if (tab.selectionActive) {
            updateTab(tab.id) { it.copy(selectedPaths = emptySet(), lastSelectedPath = null) }
        }
    }

    fun cancelPending() {
        if (uiState.clipboard != null) uiState = uiState.copy(clipboard = null)
    }

    fun pasteHere() {
        val clipboard = uiState.clipboard ?: return
        val dstTab = activeTab ?: return
        val srcPaths = clipboard.sources.map { it.path }
        if (srcPaths.isEmpty()) {
            uiState = uiState.copy(clipboard = null)
            return
        }
        // Etapa 3: transferência vai para a fila (FileOperationService) em vez
        // de bloquear a UI; a conclusão recarrega as abas via observeTaskQueue.
        val move = clipboard.isMove
        val type = if (move) TaskType.MOVE else TaskType.COPY
        val title = transferTitle(move, clipboard.sources.map { it.name })
        val firstSrc = clipboard.sources.firstOrNull()
        uiState = uiState.copy(clipboard = null)
        enqueueTransfer(
            type = type,
            title = title,
            sourcePaths = srcPaths,
            destPath = dstTab.currentPath,
            sourceMode = firstSrc?.mode,
            sourceSafRootId = firstSrc?.safRootId,
            destMode = dstTab.mode,
            destSafRootId = dstTab.safRootId,
        )
        showMessage(
            if (move) {
                tr(
                    "Na fila: mover ${srcPaths.size} " + (if (srcPaths.size == 1) "item" else "itens"),
                    "Queued: move ${srcPaths.size} " + (if (srcPaths.size == 1) "item" else "items"),
                    "En cola: mover ${srcPaths.size} " + (if (srcPaths.size == 1) "elemento" else "elementos"),
                )
            } else {
                tr(
                    "Na fila: copiar ${srcPaths.size} " + (if (srcPaths.size == 1) "item" else "itens"),
                    "Queued: copy ${srcPaths.size} " + (if (srcPaths.size == 1) "item" else "items"),
                    "En cola: copiar ${srcPaths.size} " + (if (srcPaths.size == 1) "elemento" else "elementos"),
                )
            },
        )
    }

    // ---------------------------------------------------------------- Etapa 3: fila de tarefas

    /** Enfileira uma transferência e liga o serviço foreground (dataSync). */
    private fun enqueueTransfer(
        type: TaskType,
        title: String,
        sourcePaths: List<String>,
        destPath: String,
        sourceMode: BackendMode? = null,
        sourceSafRootId: String? = null,
        destMode: BackendMode? = null,
        destSafRootId: String? = null,
    ) {
        TaskQueueManager.enqueue(
            type = type,
            title = title,
            sourcePaths = sourcePaths,
            destPath = destPath,
            sourceMode = sourceMode,
            sourceSafRootId = sourceSafRootId,
            destMode = destMode,
            destSafRootId = destSafRootId,
        )
        FileOperationService.start(getApplication())
    }

    /** Título amigável da tarefa: "Copiar foto.jpg" ou "Mover 3 itens". */
    private fun transferTitle(move: Boolean, names: List<String>): String {
        return if (move) {
            if (names.size == 1) {
                tr("Mover ${names.first()}", "Move ${names.first()}", "Mover ${names.first()}")
            } else {
                tr("Mover ${names.size} itens", "Move ${names.size} items", "Mover ${names.size} elementos")
            }
        } else {
            if (names.size == 1) {
                tr("Copiar ${names.first()}", "Copy ${names.first()}", "Copiar ${names.first()}")
            } else {
                tr("Copiar ${names.size} itens", "Copy ${names.size} items", "Copiar ${names.size} elementos")
            }
        }
    }

    /**
     * Observa a fila do [TaskQueueManager]: quando alguma tarefa termina
     * (concluída/falha/cancelada), recarrega todas as abas automaticamente —
     * com um pequeno atraso para agrupar tarefas que terminam juntas.
     */
    private fun observeTaskQueue() {
        viewModelScope.launch {
            val announced = mutableSetOf<String>()
            TaskQueueManager.tasks.collect { list ->
                val finished = list.filter { it.status.isTerminal && it.id !in announced }
                if (finished.isNotEmpty()) {
                    announced.addAll(finished.map { it.id })
                    delay(400)
                    reloadAllTabs()
                }
            }
        }
    }

    // ---------------------------------------------------------------- Etapa 2: abas laterais

    /**
     * Persiste a posição de rolagem de uma aba (HorizontalPager): ao voltar
     * para a página, a [FileList] restaura [index]/[offset] em vez de começar
     * do topo. Chamada de forma barata — o estado só muda quando a posição
     * visível realmente muda.
     */
    fun saveTabScroll(tabId: Int, index: Int, offset: Int) {
        val tab = findTab(tabId) ?: return
        if (tab.scrollIndex == index && tab.scrollOffset == offset) return
        updateTab(tabId) { it.copy(scrollIndex = index, scrollOffset = offset) }
    }

    /**
     * Copia/move [entries] DIRETO para o currentPath de outra aba (um único
     * toque, sem passar pelo clipboard). Etapa 3: vai para a fila do
     * [TaskQueueManager] — a conclusão recarrega as duas abas via
     * [observeTaskQueue]. Requer pelo menos 2 abas abertas.
     */
    fun transferEntriesToOtherTab(entries: List<BackendEntry>, move: Boolean) {
        val src = activeTab ?: return
        if (entries.isEmpty()) return
        val dst = uiState.tabs.firstOrNull { it.id != src.id }
        if (dst == null) {
            showMessage(tr("Abra outra aba (+) para transferir", "Open another tab (+) to transfer", "Abre otra pestaña (+) para transferir"))
            return
        }
        val byPath = src.items.associateBy { it.path }
        val resolved = entries.mapNotNull { e -> byPath[e.path] ?: e }
        if (resolved.isEmpty()) return
        val type = if (move) TaskType.MOVE else TaskType.COPY
        val title = transferTitle(move, resolved.map { it.name })
        updateTab(src.id) {
            it.copy(selectedPaths = it.selectedPaths - entries.map { e -> e.path }.toSet())
        }
        enqueueTransfer(
            type = type,
            title = title,
            sourcePaths = resolved.map { it.path },
            destPath = dst.currentPath,
            sourceMode = src.mode,
            sourceSafRootId = src.safRootId,
            destMode = dst.mode,
            destSafRootId = dst.safRootId,
        )
        showMessage(
            if (move) {
                tr("Na fila: mover para a outra aba", "Queued: move to other tab", "En cola: mover a la otra pestaña")
            } else {
                tr("Na fila: copiar para a outra aba", "Queued: copy to other tab", "En cola: copiar a la otra pestaña")
            },
        )
    }

    // ---------------------------------------------------------------- operações de arquivo

    fun createFolder(name: String, enterAfter: Boolean = false, onCreated: ((String) -> Unit)? = null) {
        val tab = activeTab ?: return
        val clean = name.trim()
        FileNames.validate(clean)?.let { showMessage(FileNames.message(it)); return }
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) {
            showMessage(tr("Backend indisponível", "Backend unavailable", "Backend no disponible"))
            return
        }
        val target = joinPath(tab.currentPath, clean)
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = tr("Criando pasta…", "Creating folder…", "Creando carpeta…"))
            val outcome = try {
                withContext(Dispatchers.IO) {
                    when {
                        runCatching { backend.exists(target) }.getOrDefault(false) -> CreateOutcome.EXISTS
                        runCatching { backend.mkdir(target) }.getOrDefault(false) -> CreateOutcome.CREATED
                        else -> CreateOutcome.FAILED
                    }
                }
            } finally {
                backend.close()
                uiState = uiState.copy(busyMessage = null)
            }
            val ok = outcome == CreateOutcome.CREATED
            showMessage(
                when (outcome) {
                    CreateOutcome.CREATED ->
                        tr("Pasta \"$clean\" criada", "Folder \"$clean\" created", "Carpeta \"$clean\" creada")
                    CreateOutcome.EXISTS -> tr(
                        "Já existe um item chamado \"$clean\"",
                        "An item named \"$clean\" already exists",
                        "Ya existe un elemento llamado \"$clean\"",
                    )
                    CreateOutcome.FAILED ->
                        tr("Não foi possível criar a pasta", "Could not create folder", "No se pudo crear la carpeta")
                },
            )
            if (ok) onCreated?.invoke(target)
            invalidateFolderCountCache(tab)
            if (ok && enterAfter) {
                navigateToResolved(tab.id, target)
            } else {
                loadDirectory(tab.id)
            }
            refreshStorage()
        }
    }

    /**
     * Cria um arquivo real vazio na pasta atual (Local, Root, Shizuku ou SAF)
     * e, se [openInEditor], abre o editor embutido logo após a criação.
     */
    fun createFile(
        name: String,
        openInEditor: Boolean,
        onOpenCreated: ((BackendEntry) -> Unit)? = null,
    ) {
        val tab = activeTab ?: return
        val clean = name.trim()
        FileNames.validate(clean)?.let { showMessage(FileNames.message(it)); return }
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) {
            showMessage(tr("Backend indisponível", "Backend unavailable", "Backend no disponible"))
            return
        }
        val target = joinPath(tab.currentPath, clean)
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = tr("Criando arquivo…", "Creating file…", "Creando archivo…"))
            // Checa existência ANTES: no Root/Shizuku o createFile padrão abre um
            // stream de escrita, que truncaria um arquivo existente (perda de dados).
            val outcome = try {
                withContext(Dispatchers.IO) {
                    when {
                        runCatching { backend.exists(target) }.getOrDefault(false) -> CreateOutcome.EXISTS
                        runCatching { backend.createFile(target, mimeForName(clean)) }.getOrDefault(false) ->
                            CreateOutcome.CREATED
                        else -> CreateOutcome.FAILED
                    }
                }
            } finally {
                backend.close()
                uiState = uiState.copy(busyMessage = null)
            }
            val ok = outcome == CreateOutcome.CREATED
            showMessage(
                when (outcome) {
                    CreateOutcome.CREATED ->
                        tr("Arquivo \"$clean\" criado", "File \"$clean\" created", "Archivo \"$clean\" creado")
                    CreateOutcome.EXISTS -> tr(
                        "Já existe um item chamado \"$clean\"",
                        "An item named \"$clean\" already exists",
                        "Ya existe un elemento llamado \"$clean\"",
                    )
                    CreateOutcome.FAILED ->
                        tr("Não foi possível criar o arquivo", "Could not create file", "No se pudo crear el archivo")
                },
            )
            invalidateFolderCountCache(tab)
            loadDirectory(tab.id)
            refreshStorage()
            if (ok && openInEditor) {
                val created = BackendEntry(
                    name = clean,
                    path = target,
                    isDirectory = false,
                    size = 0,
                    lastModified = System.currentTimeMillis(),
                )
                onOpenCreated?.invoke(created)
            }
        }
    }

    fun renameItem(entry: BackendEntry, newName: String) {
        val tab = activeTab ?: return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) {
            showMessage(tr("Backend indisponível", "Backend unavailable", "Backend no disponible"))
            return
        }
        val clean = newName.trim()
        FileNames.validate(clean)?.let { showMessage(FileNames.message(it)); return }
        if (clean == entry.name) return
        val parent = if (tab.mode != BackendMode.SAF && tab.mode != BackendMode.SMB && entry.path.startsWith("/")) {
            entry.path.substringBeforeLast('/').ifEmpty { "/" }
        } else {
            entry.path.substringBeforeLast('/', "")
        }
        val newPath = joinPath(parent, clean)
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = tr("Renomeando…", "Renaming…", "Renombrando…"))
            // File.renameTo sobrescreve o destino em Linux: recusa colisão (exceto
            // troca só de maiúsculas/minúsculas no mesmo item).
            val collides = withContext(Dispatchers.IO) {
                !clean.equals(entry.name, ignoreCase = true) &&
                    runCatching { backend.exists(newPath) }.getOrDefault(false)
            }
            if (collides) {
                backend.close()
                uiState = uiState.copy(busyMessage = null)
                showMessage(
                    tr(
                        "Já existe um item chamado \"$clean\"",
                        "An item named \"$clean\" already exists",
                        "Ya existe un elemento llamado \"$clean\"",
                    ),
                )
                return@launch
            }
            val ok = try {
                withContext(Dispatchers.IO) { backend.rename(entry.path, newPath) }
            } finally {
                backend.close()
                uiState = uiState.copy(busyMessage = null)
            }
            showMessage(
                if (ok) {
                    tr("Renomeado para \"$clean\"", "Renamed to \"$clean\"", "Renombrado a \"$clean\"")
                } else {
                    tr("Não foi possível renomear", "Could not rename", "No se pudo renombrar")
                },
            )
            invalidateFolderCountCache(tab)
            loadDirectory(tab.id)
        }
    }

    /**
     * Exclui [entries] da aba ativa. Com [toTrash] = true (padrão) e backend
     * com caminho absoluto (LOCAL/ROOT/SHIZUKU), move para a Lixeira
     * Inteligente (.LiquidTrash com índice JSON) em vez de apagar (sem fallback
     * silencioso para exclusão permanente); SAF usa exclusão direta.
     */
    fun deleteEntries(entries: List<BackendEntry>, toTrash: Boolean = true) {
        val tab = activeTab ?: return
        if (entries.isEmpty()) return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) {
            showMessage(tr("Backend indisponível", "Backend unavailable", "Backend no disponible"))
            return
        }
        val tabId = tab.id
        val useTrash = toTrash &&
            tab.mode != BackendMode.SAF &&
            tab.mode != BackendMode.SMB &&
            tab.mode != BackendMode.FTP &&
            tab.mode != BackendMode.CLOUD
        viewModelScope.launch {
            uiState = uiState.copy(
                busyMessage = if (useTrash) {
                    tr("Movendo para a Lixeira…", "Moving to Trash…", "Moviendo a la Papelera…")
                } else {
                    tr("Excluindo…", "Deleting…", "Eliminando…")
                },
            )
            val result = try {
                withContext(Dispatchers.IO) {
                    if (useTrash) {
                        val moved = runCatching { TrashManager.moveToTrash(backend, entries) }
                            .getOrDefault(-1)
                        (moved == entries.size) to true
                    } else {
                        val deletedCount = entries.count { runCatching { backend.delete(it.path) }.getOrDefault(false) }
                        (deletedCount == entries.size) to false
                    }
                }
            } finally {
                backend.close()
                uiState = uiState.copy(busyMessage = null)
            }
            val (ok, wentToTrash) = result
            // Remove da seleção/listagem o que realmente sumiu (total ou parcial).
            val gone = if (ok) {
                entries.map { it.path }
            } else {
                withContext(Dispatchers.IO) {
                    val checker = router.backendFor(tab.mode, tab.safRootId)
                    try {
                        entries.filter { e ->
                            checker != null && runCatching { checker.stat(e.path) == null }.getOrDefault(false)
                        }.map { it.path }
                    } finally {
                        checker?.close()
                    }
                }
            }
            dropPathsFromTabs(gone)
            val n = entries.size
            showMessage(
                when {
                    ok && wentToTrash ->
                        if (n == 1) {
                            tr("Item movido para a Lixeira", "Item moved to Trash", "Elemento movido a la Papelera")
                        } else {
                            tr("$n itens movidos para a Lixeira", "$n items moved to Trash", "$n elementos movidos a la Papelera")
                        }
                    wentToTrash -> tr(
                        "Falha ao mover um ou mais itens para a Lixeira",
                        "Failed to move one or more items to Trash",
                        "Error al mover uno o más elementos a la Papelera",
                    )
                    ok ->
                        if (n == 1) {
                            tr("Item excluído", "Item deleted", "Elemento eliminado")
                        } else {
                            tr("$n itens excluídos", "$n items deleted", "$n elementos eliminados")
                        }
                    else -> tr(
                        "Falha ao excluir um ou mais itens",
                        "Failed to delete one or more items",
                        "Error al eliminar uno o más elementos",
                    )
                },
            )
            invalidateFolderCountCache(tab)
            loadDirectory(tabId)
            refreshStorage()
        }
    }

    fun openEntry(entry: BackendEntry, launchContext: Context = context) {
        val tab = activeTab ?: return
        // Dentro de um arquivo compactado: pastas navegam na árvore virtual
        // (sem tocar em pathStack) e arquivos extraem sob demanda para abrir.
        if (tab.archiveContextPath != null) {
            if (entry.isDirectory) {
                navigateArchiveTo(entry.path)
            } else {
                openArchiveEntry(tab, entry, launchContext, forceChooser = false)
            }
            return
        }
        viewModelScope.launch {
            val backend = router.backendFor(tab.mode, tab.safRootId)
            if (backend == null) {
                showMessage(tr("Backend indisponível", "Backend unavailable", "Backend no disponible"))
                return@launch
            }
            try {
                if (entry.isSymlink) {
                    val target = withContext(Dispatchers.IO) { backend.resolveSymlink(entry.path) }
                    if (target == null) {
                        showMessage(tr("Atalho inválido ou quebrado", "Invalid or broken symlink", "Enlace simbólico inválido o roto"))
                        return@launch
                    }
                    val st = withContext(Dispatchers.IO) { backend.stat(target) }
                    if (st != null && st.isDirectory) {
                        val resolvedTarget = if (target.startsWith("/")) target else joinPath(tab.currentPath, target)
                        navigateToResolved(tab.id, resolvedTarget)
                    } else {
                        openViaOpener(launchContext, backend, entry, forceChooser = false)
                    }
                    return@launch
                }
                if (entry.isDirectory) {
                    navigateToResolved(tab.id, joinPath(tab.currentPath, entry.name))
                    return@launch
                }
                openViaOpener(launchContext, backend, entry, forceChooser = false)
            } finally {
                backend.close()
            }
        }
    }

    /** Abre explicitamente o diálogo "Abrir com" para [entry]. */
    fun openEntryWithDialog(entry: BackendEntry, launchContext: Context = context) {
        val tab = activeTab ?: return
        if (entry.isDirectory) return
        if (tab.archiveContextPath != null) {
            openArchiveEntry(tab, entry, launchContext, forceChooser = true)
            return
        }
        viewModelScope.launch {
            val backend = router.backendFor(tab.mode, tab.safRootId)
            if (backend == null) {
                showMessage(tr("Backend indisponível", "Backend unavailable", "Backend no disponible"))
                return@launch
            }
            try {
                openViaOpener(launchContext, backend, entry, forceChooser = true)
            } finally {
                backend.close()
            }
        }
    }

    fun dismissOpenWith() {
        uiState = uiState.copy(pendingOpenWith = null)
    }

    fun openWithCandidate(
        candidate: OpenWithCandidate,
        always: Boolean,
        launchContext: Context = context,
    ) {
        val target = uiState.pendingOpenWith ?: return
        uiState = uiState.copy(pendingOpenWith = null)
        if (always) {
            DefaultAppStore.setDefault(
                target.categoryKey,
                SavedDefaultApp(
                    packageName = candidate.packageName,
                    activityName = candidate.activityName,
                    label = candidate.label,
                ),
            )
        }
        val ok = FileOpener.launchInPackage(launchContext, target, candidate.packageName)
        if (!ok) {
            if (always) DefaultAppStore.clearDefault(target.categoryKey)
            showMessage(context.xmlString(R.string.open_with_failed))
        }
    }

    fun clearDefaultForOpenWith() {
        val target = uiState.pendingOpenWith ?: return
        DefaultAppStore.clearDefault(target.categoryKey)
        uiState = uiState.copy(pendingOpenWith = target.copy(savedDefault = null))
        showMessage(context.xmlString(R.string.default_apps_cleared))
    }

    private fun navigateToResolved(tabId: Int, path: String) {
        val tab = findTab(tabId) ?: return
        updateTab(tabId) { it.copy(pathStack = it.pathStack + path, selectedPaths = emptySet(), query = "") }
        // Tocar numa pasta também conta como "última pasta aberta"
        rememberLocalPath(tab, path)
        loadDirectory(tabId)
    }

    private fun openArchiveEntry(
        tab: BrowserTabState,
        entry: BackendEntry,
        launchContext: Context,
        forceChooser: Boolean,
    ) {
        val archivePath = tab.archiveContextPath ?: return
        val password = archivePasswords[tab.id]
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = context.xmlString(R.string.archive_opening_entry, entry.name))
            val extractedFile = try {
                withContext(Dispatchers.IO) {
                    val backend = router.backendFor(tab.mode, tab.safRootId) ?: return@withContext null
                    try {
                        val localArchive = localFileForOpenArchive(tab.id, backend, archivePath)
                        val previewDir = File(context.cacheDir, "archive_preview_cache").apply { mkdirs() }
                        val safeName = entry.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(100)
                        val hash = "${localArchive.absolutePath}|${entry.path}|${entry.size}".hashCode().toUInt().toString(16)
                        val outFile = File(previewDir, "${hash}_$safeName")
                        if (!outFile.isFile || (entry.size > 0L && outFile.length() != entry.size)) {
                            val ok = archiveEngine.extractSingleEntry(
                                archivePath = localArchive.absolutePath,
                                internalPath = entry.path,
                                outFile = outFile,
                                password = password,
                            )
                            if (!ok) return@withContext null
                        }
                        outFile
                    } finally {
                        backend.close()
                    }
                }
            } catch (_: Exception) {
                null
            } finally {
                uiState = uiState.copy(busyMessage = null)
            }
            if (extractedFile == null) {
                showMessage(context.xmlString(R.string.archive_extract_entry_error))
                return@launch
            }
            val target = FileOpener.resolveLocalFileTarget(launchContext, extractedFile, entry.name)
            if (target == null) {
                showMessage(context.xmlString(R.string.archive_extract_entry_error))
                return@launch
            }
            openResolvedTarget(launchContext, target, forceChooser)
        }
    }

    private suspend fun openViaOpener(
        ctx: Context,
        backend: com.dfdx047.liquidfiles.data.backend.FileBackend,
        entry: BackendEntry,
        forceChooser: Boolean = false,
    ) {
        val target = FileOpener.resolveOpenTarget(ctx, backend, entry)
        if (target == null) {
            showMessage(
                tr("Não foi possível abrir este arquivo", "Could not open this file", "No se pudo abrir este archivo"),
            )
            return
        }
        openResolvedTarget(ctx, target, forceChooser)
    }

    private fun openResolvedTarget(ctx: Context, target: ResolvedOpenTarget, forceChooser: Boolean) {
        if (!forceChooser) {
            if (target.savedDefault != null) {
                if (FileOpener.tryLaunchSavedDefault(ctx, target)) return
                // Padrão salvo falhou ou foi removido: abre diálogo limpo para escolher outro.
                val updated = target.copy(savedDefault = null)
                if (updated.candidates.isNotEmpty()) {
                    uiState = uiState.copy(pendingOpenWith = updated)
                    return
                }
            }
            if (target.candidates.size == 1) {
                val only = target.candidates.first()
                if (FileOpener.launchInPackage(ctx, target, only.packageName)) return
            }
        }
        if (target.candidates.isNotEmpty()) {
            uiState = uiState.copy(pendingOpenWith = target)
            return
        }
        if (!FileOpener.launchSystemFallback(ctx, target)) {
            showMessage(context.xmlString(R.string.open_with_no_apps))
        }
    }

    // ---------------------------------------------------------------- root / shizuku / privilégios

    fun chmodEntry(entry: BackendEntry, octal: String) {
        applyMetadataOp(entry) { backend -> backend.chmod(entry.path, octal) }
        showMessage(tr("Aplicando permissões $octal…", "Applying permissions $octal…", "Aplicando permisos $octal…"))
    }

    fun chownEntry(entry: BackendEntry, owner: String, group: String) {
        applyMetadataOp(entry) { backend -> backend.chown(entry.path, owner, group) }
        showMessage(tr("Alterando dono/grupo…", "Changing owner/group…", "Cambiando dueño/grupo…"))
    }

    private fun applyMetadataOp(entry: BackendEntry, op: suspend (com.dfdx047.liquidfiles.data.backend.FileBackend) -> Boolean) {
        val tab = activeTab ?: return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null || !backend.supportsMetadata()) {
            showMessage(
                tr(
                    "Operação disponível apenas em modo Root/Shizuku",
                    "Operation available only in Root/Shizuku mode",
                    "Operación disponible solo en modo Root/Shizuku",
                ),
            )
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = tr("Aplicando…", "Applying…", "Aplicando…"))
            val ok = try {
                withContext(Dispatchers.IO) { op(backend) }
            } finally {
                backend.close()
                uiState = uiState.copy(busyMessage = null)
            }
            showMessage(
                if (ok) {
                    tr("Operação concluída", "Operation completed", "Operación completada")
                } else {
                    tr(
                        "Operação falhou (privilégio negado?)",
                        "Operation failed (permission denied?)",
                        "Operación fallida (¿permiso denegado?)",
                    )
                },
            )
            loadDirectory(tab.id)
        }
    }

    fun remountRw() {
        val tab = activeTab ?: return
        if (tab.mode != BackendMode.ROOT && tab.mode != BackendMode.SHIZUKU) {
            showMessage(
                tr(
                    "Remount disponível em modo Root/Shizuku",
                    "Remount available in Root/Shizuku mode",
                    "Remount disponible en modo Root/Shizuku",
                ),
            )
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(
                busyMessage = tr("Tentando remontar R/W…", "Trying to remount R/W…", "Intentando remontar R/W…"),
            )
            val backend = router.backendFor(tab.mode, tab.safRootId)
            val ok = try {
                if (backend != null) withContext(Dispatchers.IO) { backend.remountRw() } else false
            } finally {
                backend?.close()
                uiState = uiState.copy(busyMessage = null)
            }
            showMessage(
                if (ok) {
                    tr("Partição remontada como R/W", "Partition remounted as R/W", "Partición remontada como R/W")
                } else {
                    tr("Não foi possível remontar R/W", "Could not remount R/W", "No se pudo remontar R/W")
                },
            )
        }
    }

    fun refreshRootStatus() {
        viewModelScope.launch {
            val st = withContext(Dispatchers.IO) { RootShell.probeAvailability() }
            uiState = uiState.copy(rootStatus = st)
        }
    }

    /** Pede acesso root (dispara o diálogo do Magisk/KernelSU) e abre a aba raiz se concedido. */
    fun openRootTab() {
        viewModelScope.launch {
            val st = withContext(Dispatchers.IO) { RootShell.requestAccess() }
            uiState = uiState.copy(rootStatus = st)
            when (st) {
                RootStatus.ACTIVE -> {
                    addTab(BackendMode.ROOT, null, "/")
                    showMessage(tr("Modo Root ativo", "Root mode active", "Modo Root activo"))
                }
                RootStatus.AVAILABLE -> showMessage(
                    tr("Acesso root não concedido", "Root access not granted", "Acceso root no concedido"),
                )
                else -> showMessage(
                    tr("Root indisponível neste dispositivo", "Root unavailable on this device", "Root no disponible en este dispositivo"),
                )
            }
        }
    }

    fun refreshShizuku() {
        uiState = uiState.copy(shizukuState = ShizukuManager.currentState())
    }

    /** Abre /Android/data ou /Android/obb via Shizuku/Sui, ADB Direto ou fallback Root. */
    fun openAndroidPrivilegedTab(sub: String) {
        val target = "/storage/emulated/0/Android/$sub"
        val adbProvider = PrivilegedShellRouter.activeAdbProvider()
        if (adbProvider != null) {
            if (adbProvider is ShizukuSuiProvider) {
                ShizukuManager.bindFileService()
            }
            addTab(BackendMode.SHIZUKU, null, target)
            showMessage(tr("Aberto via ${adbProvider.displayName}", "Opened via ${adbProvider.displayName}", "Abierto vía ${adbProvider.displayName}"))
            return
        }
        if (uiState.rootStatus == RootStatus.ACTIVE || RootShell.isRootActive()) {
            addTab(BackendMode.ROOT, null, target)
            showMessage(tr("Aberto via Root (/Android/$sub)", "Opened via Root (/Android/$sub)", "Abierto vía Root (/Android/$sub)"))
            return
        }
        val st = ShizukuManager.currentState()
        when (st.status) {
            ShizukuStatus.NEED_PERMISSION -> {
                ShizukuManager.requestPermission()
                showMessage(tr("Conceda a permissão no Shizuku…", "Grant permission in Shizuku…", "Concede el permiso en Shizuku…"))
            }
            ShizukuStatus.NOT_RUNNING -> {
                ShizukuManager.openShizukuApp()
                showMessage(
                    tr(
                        "Ative Shizuku, ADB Direto ou Root em Armazenamentos & Modos",
                        "Enable Shizuku, Direct ADB, or Root in Storage & Modes",
                        "Activa Shizuku, ADB Directo o Root en Almacenamiento y Modos",
                    ),
                )
            }
            ShizukuStatus.NOT_INSTALLED ->
                showMessage(
                    tr(
                        "Ative Shizuku/Sui, ADB Direto ou Root em Armazenamentos & Modos",
                        "Enable Shizuku/Sui, Direct ADB, or Root in Storage & Modes",
                        "Activa Shizuku/Sui, ADB Directo o Root en Almacenamiento y Modos",
                    ),
                )
            ShizukuStatus.CONNECTED -> Unit
        }
    }

    fun requestShizukuPermission() {
        ShizukuManager.requestPermission()
    }

    fun openShizukuApp() {
        ShizukuManager.openShizukuApp()
    }

    // ---------------------------------------------------------------- SAF

    fun addSafRoot(uri: Uri) {
        viewModelScope.launch {
            val label = withContext(Dispatchers.IO) {
                runCatching { DocumentFile.fromTreeUri(context, uri)?.name }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
            }
            SafStore.add(context, uri, label)
            refreshSafRoots()
            openSafFolder(uri.toString())
            showMessage(tr("Pasta SAF conectada", "SAF folder connected", "Carpeta SAF conectada"))
        }
    }

    fun removeSafRoot(id: String) {
        SafStore.remove(context, id)
        refreshSafRoots()
        val affected = uiState.tabs.filter { it.mode == BackendMode.SAF && it.safRootId == id }
        if (affected.isNotEmpty()) {
            val remaining = uiState.tabs.filterNot { it in affected }
            uiState = uiState.copy(tabs = remaining)
            if (remaining.isEmpty()) {
                addTab(BackendMode.LOCAL, null, homeStartupPath())
            } else {
                if (uiState.activeTabId !in remaining.map { it.id }) {
                    uiState = uiState.copy(activeTabId = remaining.last().id)
                }
                persistTabsSession()
            }
        }
    }

    fun refreshSafRoots() {
        uiState = uiState.copy(safRoots = SafStore.roots(context))
    }

    /** Lista volumes removíveis (SD Card / USB OTG) via StorageManager. */
    fun refreshExternalVolumes() {
        viewModelScope.launch {
            val vols = withContext(Dispatchers.IO) {
                ExternalStorage.listRemovableVolumes(context)
            }
            uiState = uiState.copy(externalVolumes = vols)
        }
    }

    /**
     * Abre um volume externo (SD / OTG) na aba ativa: usa pasta SAF vinculada
     * caso exista e não haja escrita direta; senão abre pelo caminho local quando
     * legível, ou aciona o seletor SAF de fallback.
     */
    fun openExternalVolume(
        volume: ExternalVolume,
        onRequestSafFallback: (ExternalVolume) -> Unit,
    ) {
        val existingSaf = ExternalStorage.findMatchingSafUri(volume.uuid)
        if (existingSaf != null && !volume.canWriteDirect) {
            openSafFolder(existingSaf)
            return
        }
        val path = volume.path
        if (path != null && volume.canReadDirect) {
            val tab = activeTab
            if (tab == null) {
                addTab(BackendMode.LOCAL, null, path)
            } else {
                detachArchiveContext(tab)
                updateTab(tab.id) {
                    it.copy(
                        mode = BackendMode.LOCAL,
                        safRootId = null,
                        pathStack = listOf(path),
                        items = emptyList(),
                        selectedPaths = emptySet(),
                        scrollIndex = 0,
                        scrollOffset = 0,
                        error = null,
                        archiveContextPath = null,
                        archiveInternalDir = "",
                    )
                }
                persistTabsSession()
                loadDirectory(tab.id)
            }
            if (!volume.canWriteDirect) {
                showMessage(
                    tr(
                        "Aberto em modo leitura — conecte via SAF para gravar",
                        "Opened read-only — connect via SAF to write",
                        "Abierto en solo lectura — conecta vía SAF para escribir",
                    ),
                )
            }
            return
        }
        onRequestSafFallback(volume)
    }

    /** Etapa 5: abre uma pasta SAF (treeUri) diretamente na aba ativa do HorizontalPager. */
    fun openSafFolder(treeUri: String) {
        val cleanUri = treeUri.trim()
        if (cleanUri.isEmpty()) return
        val tab = activeTab
        if (tab == null) {
            addTab(BackendMode.SAF, cleanUri, "")
            return
        }
        detachArchiveContext(tab)
        updateTab(tab.id) {
            it.copy(
                mode = BackendMode.SAF,
                safRootId = cleanUri,
                pathStack = listOf(""),
                items = emptyList(),
                selectedPaths = emptySet(),
                scrollIndex = 0,
                scrollOffset = 0,
                error = null,
                archiveContextPath = null,
                archiveInternalDir = "",
            )
        }
        persistTabsSession()
        loadDirectory(tab.id)
    }

    /** Abre um servidor remoto SMB/FTP/FTPS na aba ativa do navegador. */
    fun openNetworkServer(server: NetworkServer) {
        val targetMode = server.toBackendMode()
        val initialPath = server.initialBrowsePath()
        val existing = uiState.tabs.firstOrNull { it.mode == targetMode && it.safRootId == server.id }
        if (existing != null) {
            switchTab(existing.id)
            return
        }
        val tab = activeTab
        if (tab == null) {
            addTab(targetMode, server.id, initialPath)
            return
        }
        detachArchiveContext(tab)
        updateTab(tab.id) {
            it.copy(
                mode = targetMode,
                safRootId = server.id,
                pathStack = listOf(initialPath),
                items = emptyList(),
                selectedPaths = emptySet(),
                scrollIndex = 0,
                scrollOffset = 0,
                error = null,
                archiveContextPath = null,
                archiveInternalDir = "",
            )
        }
        persistTabsSession()
        loadDirectory(tab.id)
    }

    /** Remove ou reinicia abas vinculadas a um servidor remoto excluído. */
    fun onNetworkServerDeleted(serverId: String) {
        val affected = uiState.tabs.filter {
            (it.mode == BackendMode.SMB || it.mode == BackendMode.FTP) && it.safRootId == serverId
        }
        if (affected.isEmpty()) return
        val remaining = uiState.tabs.filterNot { it in affected }
        uiState = uiState.copy(tabs = remaining)
        if (remaining.isEmpty()) {
            addTab(BackendMode.LOCAL, null, startupPath())
        } else if (uiState.activeTabId !in remaining.map { it.id }) {
            uiState = uiState.copy(activeTabId = remaining.last().id)
        }
    }

    /** Abre uma conta de nuvem conectada na aba ativa do navegador. */
    fun openCloudAccount(accountId: String) {
        val ctx = getApplication<Application>()
        val account = CloudAccountStore.find(ctx, accountId) ?: return
        uiState = uiState.copy(sheetOpen = false)
        val existing = uiState.tabs.firstOrNull { it.mode == BackendMode.CLOUD && it.safRootId == account.id }
        if (existing != null) {
            switchTab(existing.id)
        } else {
            val tab = activeTab
            if (tab == null) {
                addTab(BackendMode.CLOUD, account.id, "/")
            } else {
                detachArchiveContext(tab)
                updateTab(tab.id) {
                    it.copy(
                        mode = BackendMode.CLOUD,
                        safRootId = account.id,
                        pathStack = listOf("/"),
                        items = emptyList(),
                        selectedPaths = emptySet(),
                        scrollIndex = 0,
                        scrollOffset = 0,
                        error = null,
                        archiveContextPath = null,
                        archiveInternalDir = "",
                    )
                }
                persistTabsSession()
                loadDirectory(tab.id)
            }
        }
        // Atualiza cota de armazenamento em segundo plano
        viewModelScope.launch(Dispatchers.IO) {
            val quota = runCatching { CloudClientFactory.create(ctx, account).getQuota() }.getOrNull()
            if (quota != null) {
                CloudAccountStore.updateQuota(ctx, account.id, quota)
            }
        }
    }

    /** Remove ou reinicia abas vinculadas a uma conta na nuvem desconectada. */
    fun onCloudAccountDeleted(accountId: String) {
        val affected = uiState.tabs.filter { it.mode == BackendMode.CLOUD && it.safRootId == accountId }
        if (affected.isEmpty()) return
        val remaining = uiState.tabs.filterNot { it in affected }
        uiState = uiState.copy(tabs = remaining)
        if (remaining.isEmpty()) {
            addTab(BackendMode.LOCAL, null, startupPath())
        } else if (uiState.activeTabId !in remaining.map { it.id }) {
            uiState = uiState.copy(activeTabId = remaining.last().id)
        }
    }

    /** Enfileira upload em segundo plano de [entries] da aba ativa para [accountId]/[targetDir]. */
    fun sendToCloud(entries: List<BackendEntry>, accountId: String, targetDir: String) {
        val tab = activeTab ?: return
        if (entries.isEmpty()) return
        val account = CloudAccountStore.find(getApplication(), accountId) ?: return
        val destPath = targetDir.trim().ifBlank { "/" }
        val title = if (entries.size == 1) {
            tr(
                "Enviar ${entries.first().name} → ${account.displayName}",
                "Upload ${entries.first().name} → ${account.displayName}",
                "Subir ${entries.first().name} → ${account.displayName}",
            )
        } else {
            tr(
                "Enviar ${entries.size} itens → ${account.displayName}",
                "Upload ${entries.size} items → ${account.displayName}",
                "Subir ${entries.size} elementos → ${account.displayName}",
            )
        }
        TaskQueueManager.enqueue(
            type = TaskType.COPY,
            title = title,
            sourcePaths = entries.map { it.path },
            destPath = destPath,
            sourceMode = tab.mode,
            sourceSafRootId = tab.safRootId,
            destMode = BackendMode.CLOUD,
            destSafRootId = account.id,
        )
        FileOperationService.start(getApplication())
        showMessage(
            tr(
                "Enviando para ${account.displayName}…",
                "Uploading to ${account.displayName}…",
                "Subiendo a ${account.displayName}…",
            ),
        )
    }

    // ---------------------------------------------------------------- UI global

    fun showSheet() { uiState = uiState.copy(sheetOpen = true) }
    fun hideSheet() { uiState = uiState.copy(sheetOpen = false) }

    fun refreshStorage() {
        viewModelScope.launch {
            val (total, available) = withContext(Dispatchers.IO) {
                val stat = StatFs(Environment.getDataDirectory().path)
                stat.totalBytes to stat.availableBytes
            }
            uiState = uiState.copy(storage = StorageInfo(total, available))
        }
    }

    /** Recarrega todas as abas + o armazenamento (ex.: após restaurar da Lixeira). */
    fun reloadAllTabs() {
        invalidateFolderCountCache(null)
        uiState.tabs.forEach { loadDirectory(it.id) }
        refreshStorage()
        refreshExternalVolumes()
    }

    fun showMessage(text: String) {
        uiState = uiState.copy(message = text)
        viewModelScope.launch {
            delay(2800)
            if (uiState.message == text) uiState = uiState.copy(message = null)
        }
    }

    fun clearMessage() {
        uiState = uiState.copy(message = null)
    }

    // ---------------------------------------------------------------- Fase 2: seleção turbinada

    fun selectAllFiles() {
        val tab = activeTab ?: return
        updateTab(tab.id) { it.copy(selectedPaths = it.items.map { e -> e.path }.toSet()) }
    }

    fun invertSelection() {
        val tab = activeTab ?: return
        updateTab(tab.id) { it.copy(selectedPaths = it.items.map { e -> e.path }.toSet() - it.selectedPaths) }
    }

    /** Seleciona o intervalo entre o primeiro e o último item marcados (na ordem da lista). */
    fun selectRange() {
        val tab = activeTab ?: return
        if (tab.selectedPaths.size < 2) return
        val indices = tab.items.mapIndexedNotNull { i, e -> if (e.path in tab.selectedPaths) i else null }
        if (indices.isEmpty()) return
        val min = indices.min()
        val max = indices.max()
        val range = tab.items.subList(min, max + 1).map { it.path }.toSet()
        updateTab(tab.id) { it.copy(selectedPaths = range) }
    }

    // ---------------------------------------------------------------- Fase 2: arquivos compactados

    /** true quando há provedor privilegiado ativo (Shizuku/Sui, ADB Direto ou Root). */
    fun canInstallSilent(): Boolean = PrivilegedShellRouter.bestAvailable() != null

    /** Ícone real de um APK/XAPK da listagem (assíncrono, com cache em memória). */
    suspend fun apkIconFor(entry: BackendEntry): android.graphics.drawable.Drawable? {
        if (entry.isDirectory) return null
        val tab = activeTab ?: return null
        val backend = router.backendFor(tab.mode, tab.safRootId) ?: return null
        return try {
            ApkIconLoader.iconForEntry(context, backend, entry.path)
        } finally {
            backend.close()
        }
    }

    // ---------------------------------------------------------------- Etapa 4: compactação/extração (fila)

    /**
     * Enfileira a compactação de [entries] em [outputPath] conforme [options]:
     * fila do [TaskQueueManager] + serviço foreground ([FileOperationService]);
     * a conclusão recarrega as abas via [observeTaskQueue].
     */
    fun enqueueCompress(entries: List<BackendEntry>, outputPath: String, options: CompressOptions) {
        if (entries.isEmpty()) return
        val tab = activeTab
        if (tab != null && (tab.mode == BackendMode.SAF || tab.mode == BackendMode.SMB || tab.mode == BackendMode.FTP || tab.mode == BackendMode.CLOUD)) {
            showMessage(
                tr(
                    "Compactação direta suportada apenas em pastas locais no momento",
                    "Direct compression is currently supported only in local folders",
                    "La compresión directa solo es compatible en carpetas locales por ahora",
                ),
            )
            return
        }
        val name = File(outputPath).name
        TaskQueueManager.enqueue(
            type = TaskType.COMPRESS,
            title = if (entries.size == 1) {
                tr("Compactar ${entries.first().name} → $name", "Compress ${entries.first().name} → $name", "Comprimir ${entries.first().name} → $name")
            } else {
                tr("Compactar ${entries.size} itens → $name", "Compress ${entries.size} items → $name", "Comprimir ${entries.size} elementos → $name")
            },
            sourcePaths = entries.map { it.path },
            destPath = outputPath,
            compressOptions = options,
        )
        FileOperationService.start(getApplication())
        showMessage(
            if (entries.size == 1) {
                tr("Na fila: compactar ${entries.first().name}", "Queued: compress ${entries.first().name}", "En cola: comprimir ${entries.first().name}")
            } else {
                tr("Na fila: compactar ${entries.size} itens", "Queued: compress ${entries.size} items", "En cola: comprimir ${entries.size} elementos")
            },
        )
    }

    /**
     * Enfileira a extração do arquivo compactado em [archivePath] conforme
     * [options] (destino, senha, in-place, verificação prévia e retomada por
     * journal): fila do [TaskQueueManager] + [FileOperationService].
     */
    fun enqueueExtract(archivePath: String, options: ExtractOptions) {
        val tab = activeTab
        if (tab != null && (tab.mode == BackendMode.SAF || tab.mode == BackendMode.SMB || tab.mode == BackendMode.FTP || tab.mode == BackendMode.CLOUD)) {
            showMessage(
                tr(
                    "Extração direta suportada apenas em pastas locais no momento",
                    "Direct extraction is currently supported only in local folders",
                    "La extracción directa solo es compatible en carpetas locales por ahora",
                ),
            )
            return
        }
        val name = File(archivePath).name
        val dest = if (options.inPlace) archivePath.substringBeforeLast('/', "") else options.destDir
        TaskQueueManager.enqueue(
            type = TaskType.EXTRACT,
            title = tr("Extrair $name", "Extract $name", "Extraer $name"),
            sourcePaths = listOf(archivePath),
            destPath = dest,
            extractOptions = options,
        )
        FileOperationService.start(getApplication())
        showMessage(tr("Na fila: extrair $name", "Queued: extract $name", "En cola: extraer $name"))
    }

    // ---------------------------------------------------------------- Etapa 4: navegação em arquivos compactados

    /** Motor JVM usado para listar/navegar em arquivos compactados. */
    private val archiveEngine = JvmArchiveEngine()

    /** Senha do arquivo compactado aberto, por aba (tabId → senha). */
    private val archivePasswords = mutableMapOf<Int, String>()

    /** Cópia local temporária do arquivo aberto, por aba (limpa ao sair/fechar/matar). */
    private val openArchiveCopies = mutableMapOf<Int, File>()

    /** Cache da lista de entradas já lida do arquivo compactado por aba (navegação instantânea em subpastas). */
    private data class CachedArchiveEntries(
        val archivePath: String,
        val password: String?,
        val entries: List<ArchiveEntryInfo>,
    )
    private val archiveEntriesCache = mutableMapOf<Int, CachedArchiveEntries>()

    /** Arquivo local entregue ao motor + se é cópia temporária (apagar ao usar). */
    private data class ResolvedLocal(val file: File, val isTempCopy: Boolean)

    /**
     * Entrega um [File] local para [path]: direto quando o backend lê o caminho
     * no disco (LOCAL, ou ROOT/SHIZUKU em /storage legível); caso contrário
     * copia para o cache via openInputStream (SAF e afins).
     */
    private suspend fun resolveLocalFile(
        backend: com.dfdx047.liquidfiles.data.backend.FileBackend,
        path: String,
    ): ResolvedLocal? = withContext(Dispatchers.IO) {
        val f = File(path)
        val direct = f.isFile && (
            backend.mode == BackendMode.LOCAL ||
                ((backend.mode == BackendMode.ROOT || backend.mode == BackendMode.SHIZUKU) &&
                    path.startsWith("/storage/") && f.canRead())
            )
        if (direct) return@withContext ResolvedLocal(f, isTempCopy = false)
        val input = backend.openInputStream(path) ?: return@withContext null
        val dir = File(context.cacheDir, "archive_cache").apply { mkdirs() }
        val safe = path.substringAfterLast('/').replace(Regex("[^a-zA-Z0-9._-]"), "_").take(100)
        val tmp = File(dir, "${System.currentTimeMillis()}_$safe")
        input.use { i -> tmp.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
        ResolvedLocal(tmp, isTempCopy = true)
    }

    /** Abre o arquivo compactado [path] como pasta virtual na aba ativa. */
    fun openArchive(path: String, password: String? = null) {
        val tab = activeTab ?: return
        if (tab.archiveContextPath != null && tab.archiveContextPath != path) {
            // Trocando de arquivo: descarta a cópia temporária, cache e senha do anterior.
            if (password == null) archivePasswords.remove(tab.id)
            archiveEntriesCache.remove(tab.id)
            synchronized(openArchiveCopies) {
                openArchiveCopies.remove(tab.id)?.let { copy -> runCatching { copy.delete() } }
            }
        }
        if (password != null) {
            archivePasswords[tab.id] = password
            archiveEntriesCache.remove(tab.id)
        }
        updateTab(tab.id) {
            it.copy(
                archiveContextPath = path,
                archiveInternalDir = "",
                selectedPaths = emptySet(),
                error = null,
                // A busca da pasta real não vale dentro do compactado.
                query = "",
            )
        }
        loadDirectory(tab.id) // com contexto de arquivo, carrega a árvore virtual
    }

    /** Navega para uma subpasta virtual dentro do arquivo compactado aberto. */
    fun navigateArchiveTo(dir: String) {
        val tab = activeTab ?: return
        if (tab.archiveContextPath == null) return
        val normalized = ArchiveBrowser.normalizeInternalPath(dir)
        updateTab(tab.id) {
            it.copy(archiveInternalDir = normalized, selectedPaths = emptySet(), error = null, query = "")
        }
        loadDirectory(tab.id)
    }

    /** Sai do arquivo compactado e recarrega a pasta real onde ele está. */
    fun exitArchive() {
        val tab = activeTab ?: return
        if (tab.archiveContextPath == null) return
        detachArchiveContext(tab)
        loadDirectory(tab.id)
    }

    /**
     * Limpa o contexto de arquivo compactado da aba (senha + cache + cópia temporária)
     * sem recarregar — a navegação real assume (Voltar na raiz interna,
     * breadcrumbs, fechar aba).
     */
    private fun detachArchiveContext(tab: BrowserTabState) {
        if (tab.archiveContextPath == null) return
        archivePasswords.remove(tab.id)
        archiveEntriesCache.remove(tab.id)
        synchronized(openArchiveCopies) {
            openArchiveCopies.remove(tab.id)?.let { copy -> runCatching { copy.delete() } }
        }
        updateTab(tab.id) {
            it.copy(archiveContextPath = null, archiveInternalDir = "", selectedPaths = emptySet(), error = null, query = "")
        }
    }

    /**
     * Carrega a listagem VIRTUAL do arquivo compactado: filhos diretos de
     * [internalDir] (criando pastas implícitas quando o arquivo não as declara),
     * com o filtro de ocultos e a ordenação da pasta real.
     */
    private fun loadArchiveDirectory(tabId: Int, archivePath: String, internalDir: String) {
        val tab = findTab(tabId) ?: return
        val sortBy = tab.sortBy
        val ascending = tab.ascending
        val showHidden = tab.showHidden
        val password = archivePasswords[tabId]
        val normalizedDir = ArchiveBrowser.normalizeInternalPath(internalDir)
        val cached = archiveEntriesCache[tabId]?.takeIf {
            it.archivePath == archivePath && it.password == password
        }
        if (cached != null) {
            applyArchiveEntries(tabId, archivePath, normalizedDir, cached.entries, sortBy, ascending, showHidden)
            return
        }
        updateTab(tabId) { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val backend = router.backendFor(tab.mode, tab.safRootId)
            if (backend == null) {
                updateTab(tabId) {
                    it.copy(
                        items = emptyList(),
                        isLoading = false,
                        error = tr(
                            "Privilégio indisponível para esta aba",
                            "Privilege unavailable for this tab",
                            "Privilegio no disponible para esta pestaña",
                        ),
                    )
                }
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                try {
                    runCatching {
                        val local = localFileForOpenArchive(tabId, backend, archivePath)
                        archiveEngine.listEntries(local.absolutePath, password)
                    }
                } finally {
                    backend.close()
                }
            }
            // A aba pode ter saído do arquivo (ou navegado) enquanto listava.
            val current = findTab(tabId) ?: return@launch
            if (current.archiveContextPath != archivePath) return@launch
            result
                .onSuccess { infos ->
                    archiveEntriesCache[tabId] = CachedArchiveEntries(archivePath, password, infos)
                    val targetDir = ArchiveBrowser.normalizeInternalPath(current.archiveInternalDir)
                    applyArchiveEntries(tabId, archivePath, targetDir, infos, sortBy, ascending, showHidden)
                }
                .onFailure { err ->
                    val message = when {
                        err is SecurityException -> tr(
                            "Senha necessária ou incorreta",
                            "Password required or incorrect",
                            "Contraseña requerida o incorrecta",
                        )
                        err is com.dfdx047.liquidfiles.data.archive.ArchiveUnsupportedException ||
                            err is UnsupportedOperationException -> err.message ?: tr(
                            "Formato não suportado", "Unsupported format", "Formato no compatible",
                        )
                        else -> tr(
                            "Arquivo corrompido ou formato não suportado",
                            "Corrupted archive or unsupported format",
                            "Archivo dañado o formato no compatible",
                        )
                    }
                    updateTab(tabId) { t ->
                        if (t.archiveContextPath != archivePath) t
                        else t.copy(items = emptyList(), isLoading = false, error = message)
                    }
                }
        }
    }

    private fun applyArchiveEntries(
        tabId: Int,
        archivePath: String,
        normalizedDir: String,
        infos: List<ArchiveEntryInfo>,
        sortBy: SortBy,
        ascending: Boolean,
        showHidden: Boolean,
    ) {
        val items = ArchiveBrowser.virtualChildren(infos, normalizedDir)
            .filter { showHidden || !it.name.startsWith(".") }
            .sortedWith(
                compareByDescending<BackendEntry> { it.isDirectory }
                    .thenComparator { a, b ->
                        val cmp = when (sortBy) {
                            SortBy.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                            SortBy.DATE -> b.lastModified.compareTo(a.lastModified)
                            SortBy.SIZE -> b.size.compareTo(a.size)
                        }
                        if (ascending) cmp else -cmp
                    }
            )
        val virtualCounts = ArchiveBrowser.folderItemCounts(infos, items, showHidden)
        updateTab(tabId) { t ->
            if (t.archiveContextPath != archivePath) t
            else t.copy(
                archiveInternalDir = normalizedDir,
                items = items,
                folderCounts = virtualCounts,
                isLoading = false,
                error = null,
            )
        }
    }

    /** Cópia local do arquivo aberto (reaproveitada entre subpastas virtuais). */
    private suspend fun localFileForOpenArchive(
        tabId: Int,
        backend: com.dfdx047.liquidfiles.data.backend.FileBackend,
        archivePath: String,
    ): File {
        synchronized(openArchiveCopies) {
            openArchiveCopies[tabId]?.takeIf { it.isFile }?.let { return it }
        }
        val resolved = resolveLocalFile(backend, archivePath)
            ?: throw java.io.IOException(
                tr("Não foi possível ler o arquivo", "Could not read file", "No se pudo leer el archivo"),
            )
        if (resolved.isTempCopy) {
            synchronized(openArchiveCopies) {
                openArchiveCopies[tabId]?.let { old -> runCatching { old.delete() } }
                openArchiveCopies[tabId] = resolved.file
            }
        }
        return resolved.file
    }

    /** Cópia local temporária do pacote inspecionado (limpa ao fechar/sair). */
    private var inspectedPackageTempFile: File? = null

    /** Limpeza final: cópias temporárias, jobs e listeners globais. */
    override fun onCleared() {
        super.onCleared()
        ShizukuManager.stateListener = null
        ShizukuManager.permissionListener = null
        loadJobs.values.forEach { it.cancel() }
        loadJobs.clear()
        archivePasswords.clear()
        archiveEntriesCache.clear()
        synchronized(openArchiveCopies) {
            openArchiveCopies.values.forEach { copy -> runCatching { copy.delete() } }
            openArchiveCopies.clear()
        }
        runCatching { inspectedPackageTempFile?.delete() }
        inspectedPackageTempFile = null
    }

    // ---------------------------------------------------------------- Etapa 5: inspetor & empacotador XAPK

    /** Inspeciona um `.apk`, `.xapk`, `.apks` ou `.apkm` e abre o [PackageInspectorSheet]. */
    fun inspectPackage(entry: BackendEntry) {
        val tab = activeTab ?: return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) {
            showMessage(tr("Backend indisponível", "Backend unavailable", "Backend no disponible"))
            return
        }
        viewModelScope.launch {
            var showedBusy = false
            val debounceJob = launch {
                delay(250L)
                showedBusy = true
                uiState = uiState.copy(
                    busyMessage = tr(
                        "Inspecionando ${entry.name}…",
                        "Inspecting ${entry.name}…",
                        "Inspeccionando ${entry.name}…",
                    ),
                )
            }
            var tempCopy: File? = null
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        try {
                            val resolved = resolveLocalFile(backend, entry.path)
                                ?: throw java.io.IOException(
                                    tr(
                                        "Não foi possível abrir ${entry.name}",
                                        "Could not open ${entry.name}",
                                        "No se pudo abrir ${entry.name}",
                                    ),
                                )
                            if (resolved.isTempCopy) tempCopy = resolved.file
                            PackageInspector.inspect(context, resolved.file.absolutePath)
                        } finally {
                            backend.close()
                        }
                    }
                }
            } finally {
                debounceJob.cancel()
                if (showedBusy) {
                    uiState = uiState.copy(busyMessage = null)
                }
            }
            result
                .onSuccess { pkg ->
                    runCatching { inspectedPackageTempFile?.delete() }
                    inspectedPackageTempFile = tempCopy
                    uiState = uiState.copy(inspectedPackage = pkg)
                }
                .onFailure { err ->
                    runCatching { tempCopy?.delete() }
                    showMessage(
                        err.message ?: tr(
                            "Não foi possível inspecionar ${entry.name}",
                            "Could not inspect ${entry.name}",
                            "No se pudo inspeccionar ${entry.name}",
                        ),
                    )
                }
        }
    }

    /** Resolve um arquivo local (ou copia temporariamente de qualquer backend) para uso em Ferramentas APK. */
    fun prepareLocalFileForTool(
        entry: BackendEntry,
        onReady: (sourceFile: File, outputDir: String) -> Unit,
    ) {
        val tab = activeTab ?: return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) {
            showMessage(tr("Backend indisponível", "Backend unavailable", "Backend no disponible"))
            return
        }
        val localOutDir = if (tab.mode == BackendMode.LOCAL && entry.path.startsWith("/")) {
            File(entry.path).parent ?: "/storage/emulated/0/Download"
        } else {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
        }
        viewModelScope.launch {
            var showedBusy = false
            val debounceJob = launch {
                delay(250L)
                showedBusy = true
                uiState = uiState.copy(
                    busyMessage = tr(
                        "Preparando ${entry.name}…",
                        "Preparing ${entry.name}…",
                        "Preparando ${entry.name}…",
                    ),
                )
            }
            val res = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        try {
                            resolveLocalFile(backend, entry.path)?.file
                                ?: error(tr("Arquivo indisponível", "File unavailable", "Archivo no disponible"))
                        } finally {
                            backend.close()
                        }
                    }
                }
            } finally {
                debounceJob.cancel()
                if (showedBusy) uiState = uiState.copy(busyMessage = null)
            }
            res.onSuccess { file -> onReady(file, localOutDir) }
                .onFailure { err -> showMessage(err.message ?: "APK preparation failed") }
        }
    }

    /** Fecha o inspetor de pacotes e limpa eventual cópia temporária. */
    fun dismissPackageInspector() {
        runCatching { inspectedPackageTempFile?.delete() }
        inspectedPackageTempFile = null
        uiState = uiState.copy(inspectedPackage = null)
    }

    /**
     * Empacota `.apk` e/ou `.obb` selecionados em um arquivo `.xapk` na pasta
     * atual da aba ativa usando [XapkPacker.packAsXapk] em [Dispatchers.IO].
     */
    fun packAsXapk(entries: List<BackendEntry>) {
        if (entries.isEmpty()) return
        val tab = activeTab ?: return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) {
            showMessage(tr("Backend indisponível", "Backend unavailable", "Backend no disponible"))
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = tr("Empacotando XAPK…", "Packing XAPK…", "Empaquetando XAPK…"))
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val tempCopies = mutableListOf<File>()
                    try {
                        val resolvedPaths = entries.map { entry ->
                            if (entry.isDirectory && tab.mode == BackendMode.LOCAL && File(entry.path).isDirectory) {
                                entry.path
                            } else {
                                val resolved = resolveLocalFile(backend, entry.path)
                                    ?: throw java.io.IOException(
                                        tr(
                                            "Não foi possível ler ${entry.name}",
                                            "Could not read ${entry.name}",
                                            "No se pudo leer ${entry.name}",
                                        ),
                                    )
                                if (resolved.isTempCopy) tempCopies += resolved.file
                                resolved.file.absolutePath
                            }
                        }

                        val baseName = XapkPacker.suggestOutputBaseName(context, resolvedPaths)
                            ?: if (entries.size == 1) {
                            entries.first().name.substringBeforeLast('.').ifBlank { tr("pacote", "package", "paquete") }
                        } else {
                            entries.firstOrNull {
                                val lower = it.name.lowercase()
                                lower.endsWith(".apk") &&
                                    lower != "base.apk" &&
                                    !lower.startsWith("config.") &&
                                    !lower.startsWith("split_config.")
                            }?.name?.substringBeforeLast('.')
                                ?: tab.currentPath.trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
                                ?: tr("pacote", "package", "paquete")
                        }

                        val canWriteDirect = tab.mode == BackendMode.LOCAL ||
                            (File(tab.currentPath).isDirectory && File(tab.currentPath).canWrite())
                        if (canWriteDirect) {
                            val outDir = File(tab.currentPath)
                            var outFile = File(outDir, "$baseName.xapk")
                            var suffix = 1
                            while (outFile.exists()) {
                                outFile = File(outDir, "$baseName ($suffix).xapk")
                                suffix++
                            }
                            XapkPacker.packAsXapk(context, resolvedPaths, outFile.absolutePath)
                            outFile.name
                        } else {
                            val existingNames = runCatching {
                                backend.list(tab.currentPath).map { it.name }.toSet()
                            }.getOrDefault(emptySet())
                            var candidate = "$baseName.xapk"
                            var suffix = 1
                            while (candidate in existingNames) {
                                candidate = "$baseName ($suffix).xapk"
                                suffix++
                            }
                            val tmpDir = File(context.cacheDir, "xapk_pack").apply { mkdirs() }
                            val tmpOut = File(tmpDir, "${System.currentTimeMillis()}_$candidate")
                            tempCopies += tmpOut
                            XapkPacker.packAsXapk(context, resolvedPaths, tmpOut.absolutePath)
                            val destPath = joinPath(tab.currentPath, candidate)
                            val outStream = backend.openOutputStream(destPath)
                                ?: throw java.io.IOException(
                                    tr(
                                        "Não foi possível criar $candidate na pasta atual",
                                        "Could not create $candidate in current folder",
                                        "No se pudo crear $candidate en la carpeta actual",
                                    ),
                                )
                            tmpOut.inputStream().use { input ->
                                outStream.use { output -> input.copyTo(output, 64 * 1024) }
                            }
                            candidate
                        }
                    } finally {
                        tempCopies.forEach { runCatching { it.delete() } }
                        backend.close()
                    }
                }
            }
            uiState = uiState.copy(busyMessage = null)
            clearSelection()
            result
                .onSuccess { outName ->
                    showMessage(tr("Pacote XAPK criado: $outName", "XAPK package created: $outName", "Paquete XAPK creado: $outName"))
                    reloadAllTabs()
                }
                .onFailure { err ->
                    showMessage(
                        err.message ?: tr(
                            "Falha ao empacotar como XAPK",
                            "Failed to pack as XAPK",
                            "Error al empaquetar como XAPK",
                        ),
                    )
                }
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun joinPath(base: String, child: String): String = when {
        base.isEmpty() -> child
        base.endsWith("/") -> "$base$child"
        else -> "$base/$child"
    }
}

/**
 * Segmento da barra de diretório (breadcrumb):
 *  - [label]: texto curto exibido na barra (ex.: `"Internal"`, `"Download"`, `"plain-ub-main.zip"`).
 *  - [navPath]: caminho usado ao tocar no segmento para navegar.
 *  - [copyPath]: caminho completo até aquele segmento copiado ao pressionar e segurar.
 *  - [isArchiveSegment]: `true` quando representa o arquivo compactado aberto ou uma subpasta interna dele.
 *  - [archiveInternalDir]: caminho interno no arquivo compactado (`""` = raiz do arquivo).
 */
data class BreadcrumbSegment(
    val label: String,
    val navPath: String,
    val copyPath: String,
    val isArchiveSegment: Boolean = false,
    val archiveInternalDir: String = "",
)

/**
 * Migalhas do caminho atual para a breadcrumb (incluindo arquivos compactados
 * abertos e suas subpastas virtuais):
 *  - SAF/SMB: [nomeDaÁrvore(""), segmento1, …]
 *  - Raiz "/" vira ["/"]
 *  - /storage/emulated/0 vira "Interno"
 *  - Arquivo compactado aberto acrescenta `arquivo.zip > sub1 > sub2`.
 */
fun crumbsFor(
    tab: BrowserTabState,
    safRootName: String?,
    externalVolumes: List<ExternalVolume> = emptyList(),
): List<BreadcrumbSegment> {
    val base: List<BreadcrumbSegment> = when {
        tab.mode == BackendMode.SAF || tab.mode == BackendMode.SMB -> {
            val rootLabel = safRootName ?: if (tab.mode == BackendMode.SMB) "SMB" else "SAF"
            val cur = tab.currentPath.trim('/')
            if (cur.isEmpty()) {
                listOf(BreadcrumbSegment(rootLabel, "", rootLabel))
            } else {
                val segs = cur.split("/").filter { it.isNotBlank() }
                listOf(BreadcrumbSegment(rootLabel, "", rootLabel)) + segs.mapIndexed { i, s ->
                    val rel = segs.take(i + 1).joinToString("/")
                    BreadcrumbSegment(s, rel, "$rootLabel/$rel")
                }
            }
        }
        tab.mode == BackendMode.FTP || tab.mode == BackendMode.CLOUD -> {
            val rootLabel = safRootName ?: if (tab.mode == BackendMode.CLOUD) tr("Nuvem", "Cloud", "Nube") else "FTP"
            val cur = tab.currentPath.trim('/')
            if (cur.isEmpty()) {
                listOf(BreadcrumbSegment(rootLabel, "/", "/"))
            } else {
                val segs = cur.split("/").filter { it.isNotBlank() }
                listOf(BreadcrumbSegment(rootLabel, "/", "/")) + segs.mapIndexed { i, s ->
                    val full = "/" + segs.take(i + 1).joinToString("/")
                    BreadcrumbSegment(s, full, full)
                }
            }
        }
        tab.currentPath == "/" -> listOf(BreadcrumbSegment("/", "/", "/"))
        else -> {
            val path = tab.currentPath
            val matchedVolume = externalVolumes.firstOrNull { vol ->
                val vp = vol.path?.trimEnd('/') ?: return@firstOrNull false
                path == vp || path.startsWith("$vp/")
            }
            if (matchedVolume != null) {
                val vp = matchedVolume.path!!.trimEnd('/')
                val suffix = path.removePrefix(vp).trim('/')
                val restSegs = if (suffix.isEmpty()) emptyList() else suffix.split('/').filter { it.isNotBlank() }
                val rest = restSegs.mapIndexed { i, seg ->
                    val full = vp + "/" + restSegs.take(i + 1).joinToString("/")
                    BreadcrumbSegment(seg, full, full)
                }
                listOf(BreadcrumbSegment(matchedVolume.label, vp, vp)) + rest
            } else {
                val segments = path.split("/").filter { it.isNotBlank() }
                if (segments.size >= 3 && segments.take(3) == listOf("storage", "emulated", "0")) {
                    val rootPath = "/" + segments.take(3).joinToString("/")
                    val rest = segments.drop(3).mapIndexed { i, seg ->
                        val full = "/" + segments.take(4 + i).joinToString("/")
                        BreadcrumbSegment(seg, full, full)
                    }
                    listOf(BreadcrumbSegment(tr("Interno", "Internal", "Interno"), rootPath, rootPath)) + rest
                } else {
                    segments.mapIndexed { i, seg ->
                        val full = "/" + segments.take(i + 1).joinToString("/")
                        BreadcrumbSegment(seg, full, full)
                    }
                }
            }
        }
    }

    val archivePath = tab.archiveContextPath ?: return base
    val archiveName = archivePath.trimEnd('/').substringAfterLast('/').ifBlank { archivePath }
    val archiveCopyBase = if (archivePath.startsWith("/")) {
        archivePath.trimEnd('/')
    } else {
        val parentCopy = base.lastOrNull()?.copyPath?.trimEnd('/').orEmpty()
        if (parentCopy.isEmpty()) archiveName else "$parentCopy/$archiveName"
    }
    val archiveRootSeg = BreadcrumbSegment(
        label = archiveName,
        navPath = archivePath,
        copyPath = archiveCopyBase,
        isArchiveSegment = true,
        archiveInternalDir = "",
    )
    val internalSegs = ArchiveBrowser.internalSegments(tab.archiveInternalDir)
    val internalCrumbs = internalSegs.mapIndexed { i, seg ->
        val rel = internalSegs.take(i + 1).joinToString("/")
        BreadcrumbSegment(
            label = seg,
            navPath = rel,
            copyPath = "$archiveCopyBase/$rel",
            isArchiveSegment = true,
            archiveInternalDir = rel,
        )
    }
    return base + archiveRootSeg + internalCrumbs
}

/** Mantém em [selected] apenas os caminhos ainda presentes em [items]. */
internal fun pruneSelectionTo(selected: Set<String>, items: List<BackendEntry>): Set<String> {
    if (selected.isEmpty()) return selected
    val present = items.mapTo(HashSet(items.size)) { it.path }
    val kept = selected.filterTo(LinkedHashSet()) { it in present }
    return if (kept.size == selected.size) selected else kept
}

/** `true` se [path] é um dos [removed] ou está dentro de algum deles. */
internal fun isAffectedPath(path: String, removed: Collection<String>): Boolean =
    removed.any { r -> path == r || path.startsWith(r.trimEnd('/') + "/") }

/** Remove de [selected] os [removed] e seus descendentes. */
internal fun removeAffectedPaths(selected: Set<String>, removed: Collection<String>): Set<String> {
    if (selected.isEmpty() || removed.isEmpty()) return selected
    val kept = selected.filterTo(LinkedHashSet()) { !isAffectedPath(it, removed) }
    return if (kept.size == selected.size) selected else kept
}

private enum class CreateOutcome { CREATED, EXISTS, FAILED }
