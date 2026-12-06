package com.dfdx047.liquidfiles.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.BackendRouter
import com.dfdx047.liquidfiles.data.backend.BackendTransfer
import com.dfdx047.liquidfiles.data.backend.FileOpener
import com.dfdx047.liquidfiles.data.backend.TransferSource
import com.dfdx047.liquidfiles.data.backend.root.RootShell
import com.dfdx047.liquidfiles.data.backend.root.RootStatus
import com.dfdx047.liquidfiles.data.backend.saf.SafRoot
import com.dfdx047.liquidfiles.data.backend.saf.SafStore
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuState
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SortBy { NAME, DATE, SIZE }

data class StorageInfo(val total: Long, val available: Long) {
    val used: Long get() = (total - available).coerceAtLeast(0)
    val fractionUsed: Float get() = if (total <= 0) 0f else used.toFloat() / total.toFloat()
}

/** Estado completo de UMA aba (pilha, modo/backend, busca, ordenação, seleção). */
data class TabState(
    val id: Int,
    val mode: BackendMode,
    val safRootId: String? = null,
    val pathStack: List<String> = emptyList(),
    val items: List<BackendEntry> = emptyList(),
    val loading: Boolean = false,
    val query: String = "",
    val sortBy: SortBy = SortBy.NAME,
    val ascending: Boolean = true,
    val showHidden: Boolean = false,
    val selection: Set<String> = emptySet(),
) {
    val currentPath: String get() = pathStack.lastOrNull() ?: ""
    val canGoBack: Boolean get() = pathStack.size > 1
    val selectionActive: Boolean get() = selection.isNotEmpty()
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

data class PendingTransfer(val sources: List<PendingSource>, val move: Boolean)

data class RootUiState(
    val tabs: List<TabState> = emptyList(),
    val activeTabId: Int = -1,
    val pending: PendingTransfer? = null,
    val storage: StorageInfo? = null,
    val rootStatus: RootStatus = RootStatus.UNKNOWN,
    val shizukuState: ShizukuState = ShizukuState(ShizukuStatus.NOT_INSTALLED),
    val safRoots: List<SafRoot> = emptyList(),
    val sheetOpen: Boolean = false,
    val busyMessage: String? = null,
    val message: String? = null,
)

class FileManagerViewModel(app: Application) : AndroidViewModel(app) {

    private val context: Context = app
    private val router = BackendRouter(app)

    var uiState by mutableStateOf(RootUiState())
        private set

    private var nextTabId = 1

    init {
        ShizukuManager.init(app)
        ShizukuManager.stateListener = { st ->
            uiState = uiState.copy(shizukuState = st)
        }
        ShizukuManager.permissionListener = { granted ->
            showMessage(if (granted) "Permissão do Shizuku concedida" else "Permissão do Shizuku negada")
            refreshShizuku()
        }
        FileOpener.cleanOldCache(app)
        addTab(BackendMode.LOCAL, null, "/storage/emulated/0")
        refreshStorage()
        refreshSafRoots()
        refreshShizuku()
        refreshRootStatus()
    }

    // ---------------------------------------------------------------- abas

    val activeTab: TabState? get() = uiState.tabs.firstOrNull { it.id == uiState.activeTabId }

    fun addTab(mode: BackendMode, safRootId: String?, path: String? = null) {
        val id = nextTabId++
        val p = path ?: router.defaultPathFor(mode, safRootId)
        val tab = TabState(id = id, mode = mode, safRootId = safRootId, pathStack = listOf(p))
        uiState = uiState.copy(tabs = uiState.tabs + tab, activeTabId = id)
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
        val remaining = uiState.tabs.filter { it.id != id }
        if (remaining.isEmpty()) {
            uiState = uiState.copy(tabs = emptyList(), activeTabId = -1)
            addTab(BackendMode.LOCAL, null, "/storage/emulated/0")
            return
        }
        val active = if (uiState.activeTabId == id) remaining.last().id else uiState.activeTabId
        uiState = uiState.copy(tabs = remaining, activeTabId = active)
    }

    fun switchTab(id: Int) {
        if (id in uiState.tabs.map { it.id }) uiState = uiState.copy(activeTabId = id)
    }

    private fun findTab(id: Int): TabState? = uiState.tabs.firstOrNull { it.id == id }

    private fun updateTab(tabId: Int, transform: (TabState) -> TabState) {
        uiState = uiState.copy(tabs = uiState.tabs.map { if (it.id == tabId) transform(it) else it })
    }

    // ---------------------------------------------------------------- navegação

    fun navigateTo(child: String) {
        val tab = activeTab ?: return
        val joined = joinPath(tab.currentPath, child)
        if (joined == tab.currentPath) return
        updateTab(tab.id) { it.copy(pathStack = it.pathStack + joined, selection = emptySet()) }
        loadDirectory(tab.id)
    }

    /** Navega para um caminho absoluto (atalhos rápidos, breadcrumbs de sistemas distintos). */
    fun openAbsolute(path: String) {
        val tab = activeTab ?: return
        if (path == tab.currentPath) return
        updateTab(tab.id) { it.copy(pathStack = it.pathStack + path, selection = emptySet()) }
        loadDirectory(tab.id)
    }

    fun jumpTo(path: String) {
        val tab = activeTab ?: return
        val idx = tab.pathStack.indexOf(path)
        if (idx < 0 || path == tab.currentPath) return
        updateTab(tab.id) { it.copy(pathStack = it.pathStack.take(idx + 1), selection = emptySet()) }
        loadDirectory(tab.id)
    }

    fun goBack(): Boolean {
        val tab = activeTab ?: return false
        if (!tab.canGoBack) return false
        updateTab(tab.id) { it.copy(pathStack = it.pathStack.dropLast(1), selection = emptySet()) }
        loadDirectory(tab.id)
        return true
    }

    // ---------------------------------------------------------------- listagem

    fun loadDirectory(tabId: Int) {
        val tab = findTab(tabId) ?: return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) {
            updateTab(tabId) { it.copy(items = emptyList(), loading = false) }
            showMessage("Privilégio indisponível para esta aba")
            return
        }
        val path = tab.currentPath
        val sortBy = tab.sortBy
        val ascending = tab.ascending
        val showHidden = tab.showHidden
        updateTab(tabId) { it.copy(loading = true) }
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) { backend.list(path) }
            backend.close()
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
            updateTab(tabId) { it.copy(items = filtered, loading = false) }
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

    fun toggleSelection(path: String) {
        val tab = activeTab ?: return
        updateTab(tab.id) {
            it.copy(selection = if (path in it.selection) it.selection - path else it.selection + path)
        }
    }

    fun clearSelection() {
        val tab = activeTab ?: return
        if (tab.selectionActive) updateTab(tab.id) { it.copy(selection = emptySet()) }
    }

    // ---------------------------------------------------------------- transferência (cross-aba/backend)

    fun beginTransfer(move: Boolean) {
        val tab = activeTab ?: return
        val selection = tab.selection
        if (selection.isEmpty()) return
        val byPath = tab.items.associateBy { it.path }
        val sources = selection.mapNotNull { p ->
            byPath[p]?.let {
                PendingSource(tab.id, tab.mode, tab.safRootId, it.path, it.name, it.isDirectory)
            } ?: PendingSource(tab.id, tab.mode, tab.safRootId, p, p.substringAfterLast('/'), false)
        }
        uiState = uiState.copy(pending = PendingTransfer(sources, move))
        updateTab(tab.id) { it.copy(selection = emptySet()) }
    }

    fun cancelPending() {
        if (uiState.pending != null) uiState = uiState.copy(pending = null)
    }

    fun pasteHere() {
        val pending = uiState.pending ?: return
        val dstTab = activeTab ?: return
        val dstBackend = router.backendFor(dstTab.mode, dstTab.safRootId)
        if (dstBackend == null) {
            uiState = uiState.copy(pending = null)
            showMessage("Backend de destino indisponível")
            return
        }
        uiState = uiState.copy(pending = null, busyMessage = "Transferindo…")
        viewModelScope.launch {
            val sources = withContext(Dispatchers.IO) {
                pending.sources.mapNotNull { ps ->
                    val b = router.backendFor(ps.mode, ps.safRootId)
                    b?.let { TransferSource(it, ps.path, ps.name, ps.isDirectory) }
                }
            }
            val done = withContext(Dispatchers.IO) {
                BackendTransfer.transferToDir(sources, dstBackend, dstTab.currentPath, pending.move)
            }
            dstBackend.close()
            val verb = if (pending.move) "movido(s)" else "copiado(s)"
            uiState = uiState.copy(
                busyMessage = null,
                message = if (done > 0) "$done ${if (done == 1) "item" else "itens"} $verb" else "Nada foi transferido",
            )
            // Recarrega a aba de destino e as abas de origem afetadas
            val affected = (pending.sources.map { it.tabId } + dstTab.id).distinct()
            affected.forEach { loadDirectory(it) }
            refreshStorage()
        }
    }

    // ---------------------------------------------------------------- operações de arquivo

    fun createFolder(name: String) {
        val tab = activeTab ?: return
        if (name.isBlank()) return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) { showMessage("Backend indisponível"); return }
        val target = joinPath(tab.currentPath, name.trim())
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = "Criando pasta…")
            val ok = withContext(Dispatchers.IO) { backend.mkdir(target) }
            backend.close()
            uiState = uiState.copy(busyMessage = null)
            showMessage(if (ok) "Pasta \"$name\" criada" else "Não foi possível criar a pasta")
            loadDirectory(tab.id)
            refreshStorage()
        }
    }

    fun renameItem(entry: BackendEntry, newName: String) {
        val tab = activeTab ?: return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) { showMessage("Backend indisponível"); return }
        val clean = newName.trim()
        if (clean.isEmpty()) { showMessage("Nome inválido"); return }
        val newPath = joinPath(entry.path.substringBeforeLast('/', ""), clean)
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = "Renomeando…")
            val ok = withContext(Dispatchers.IO) { backend.rename(entry.path, newPath) }
            backend.close()
            uiState = uiState.copy(busyMessage = null)
            showMessage(if (ok) "Renomeado para \"$clean\"" else "Não foi possível renomear")
            loadDirectory(tab.id)
        }
    }

    fun deleteEntries(entries: List<BackendEntry>) {
        val tab = activeTab ?: return
        if (entries.isEmpty()) return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) { showMessage("Backend indisponível"); return }
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = "Excluindo…")
            val ok = withContext(Dispatchers.IO) { entries.all { backend.delete(it.path) } }
            backend.close()
            uiState = uiState.copy(busyMessage = null)
            showMessage(
                if (ok) {
                    if (entries.size == 1) "Item excluído" else "${entries.size} itens excluídos"
                } else "Falha ao excluir um ou mais itens"
            )
            loadDirectory(tab.id)
            refreshStorage()
        }
    }

    fun openEntry(entry: BackendEntry) {
        val tab = activeTab ?: return
        viewModelScope.launch {
            val backend = router.backendFor(tab.mode, tab.safRootId)
            if (backend == null) {
                showMessage("Backend indisponível")
                return@launch
            }
            try {
                if (entry.isSymlink) {
                    val target = withContext(Dispatchers.IO) { backend.resolveSymlink(entry.path) }
                    if (target == null) {
                        showMessage("Atalho inválido ou quebrado")
                        return@launch
                    }
                    val st = withContext(Dispatchers.IO) { backend.stat(target) }
                    if (st != null && st.isDirectory) {
                        val joined = joinPath(tab.currentPath.substringBeforeLast('/', ""), target)
                        navigateToResolved(tab.id, joined)
                    } else {
                        openViaOpener(context, backend, entry)
                    }
                    return@launch
                }
                if (entry.isDirectory) {
                    navigateToResolved(tab.id, joinPath(tab.currentPath, entry.name))
                    return@launch
                }
                openViaOpener(context, backend, entry)
            } finally {
                backend.close()
            }
        }
    }

    private fun navigateToResolved(tabId: Int, path: String) {
        updateTab(tabId) { it.copy(pathStack = it.pathStack + path, selection = emptySet()) }
        loadDirectory(tabId)
    }

    private suspend fun openViaOpener(ctx: Context, backend: com.dfdx047.liquidfiles.data.backend.FileBackend, entry: BackendEntry) {
        val intent = FileOpener.viewIntentFor(ctx, backend, entry)
        if (intent == null) {
            showMessage("Não foi possível abrir este arquivo")
            return
        }
        runCatching { ctx.startActivity(intent) }
            .onFailure { showMessage("Nenhum app encontrado para abrir este arquivo") }
    }

    // ---------------------------------------------------------------- root / shizuku / privilégios

    fun chmodEntry(entry: BackendEntry, octal: String) {
        applyMetadataOp(entry) { backend -> backend.chmod(entry.path, octal) }
        showMessage("Aplicando permissões $octal…")
    }

    fun chownEntry(entry: BackendEntry, owner: String, group: String) {
        applyMetadataOp(entry) { backend -> backend.chown(entry.path, owner, group) }
        showMessage("Alterando dono/grupo…")
    }

    private fun applyMetadataOp(entry: BackendEntry, op: suspend (com.dfdx047.liquidfiles.data.backend.FileBackend) -> Boolean) {
        val tab = activeTab ?: return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null || !backend.supportsMetadata()) {
            showMessage("Operação disponível apenas em modo Root/Shizuku")
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = "Aplicando…")
            val ok = withContext(Dispatchers.IO) { op(backend) }
            backend.close()
            uiState = uiState.copy(busyMessage = null)
            showMessage(if (ok) "Operação concluída" else "Operação falhou (privilégio negado?)")
            loadDirectory(tab.id)
        }
    }

    fun remountRw() {
        val tab = activeTab ?: return
        if (tab.mode != BackendMode.ROOT && tab.mode != BackendMode.SHIZUKU) {
            showMessage("Remount disponível em modo Root/Shizuku")
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = "Tentando remontar R/W…")
            val backend = router.backendFor(tab.mode, tab.safRootId)
            val ok = if (backend != null) withContext(Dispatchers.IO) { backend.remountRw() } else false
            backend?.close()
            uiState = uiState.copy(busyMessage = null)
            showMessage(if (ok) "Partição remontada como R/W" else "Não foi possível remontar R/W")
        }
    }

    fun refreshRootStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            val st = RootShell.probeAvailability()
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
                    showMessage("Modo Root ativo")
                }
                RootStatus.AVAILABLE -> showMessage("Acesso root não concedido")
                else -> showMessage("Root indisponível neste dispositivo")
            }
        }
    }

    fun refreshShizuku() {
        uiState = uiState.copy(shizukuState = ShizukuManager.currentState())
    }

    /** Abre /Android/data ou /Android/obb preferencialmente via Shizuku. */
    fun openAndroidPrivilegedTab(sub: String) {
        when (ShizukuManager.currentState().status) {
            ShizukuStatus.CONNECTED -> {
                ShizukuManager.bindFileService()
                addTab(BackendMode.SHIZUKU, null, "/storage/emulated/0/$sub")
                showMessage("Aberto via Shizuku (${if (ShizukuManager.currentState().isRootPrivilege) "root" else "ADB"})")
            }
            ShizukuStatus.NEED_PERMISSION -> {
                ShizukuManager.requestPermission()
                showMessage("Conceda a permissão no app Shizuku…")
            }
            ShizukuStatus.NOT_RUNNING -> {
                ShizukuManager.openShizukuApp()
                showMessage("Inicie o servidor no app Shizuku (abrindo o app…)")
            }
            ShizukuStatus.NOT_INSTALLED -> showMessage("Shizuku não instalado")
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
        SafStore.add(context, uri, null)
        refreshSafRoots()
        addTab(BackendMode.SAF, uri.toString(), "")
        showMessage("Pasta SAF montada")
    }

    fun removeSafRoot(id: String) {
        SafStore.remove(context, id)
        refreshSafRoots()
        val affected = uiState.tabs.filter { it.mode == BackendMode.SAF && it.safRootId == id }
        if (affected.isNotEmpty()) {
            val remaining = uiState.tabs.filterNot { it in affected }
            uiState = uiState.copy(tabs = remaining)
            if (remaining.isEmpty()) {
                addTab(BackendMode.LOCAL, null, "/storage/emulated/0")
            } else if (uiState.activeTabId !in remaining.map { it.id }) {
                uiState = uiState.copy(activeTabId = remaining.last().id)
            }
        }
    }

    fun refreshSafRoots() {
        uiState = uiState.copy(safRoots = SafStore.roots(context))
    }

    // ---------------------------------------------------------------- UI global

    fun showSheet() { uiState = uiState.copy(sheetOpen = true) }
    fun hideSheet() { uiState = uiState.copy(sheetOpen = false) }

    fun refreshStorage() {
        viewModelScope.launch(Dispatchers.IO) {
            val stat = StatFs(Environment.getDataDirectory().path)
            uiState = uiState.copy(storage = StorageInfo(stat.totalBytes, stat.availableBytes))
        }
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

    // ---------------------------------------------------------------- helpers

    private fun joinPath(base: String, child: String): String = when {
        base.isEmpty() -> child
        base.endsWith("/") -> "$base$child"
        else -> "$base/$child"
    }
}

/**
 * Migalhas do caminho atual para a breadcrumb:
 *  - SAF: [nomeDaÁrvore(""), segmento1, …]
 *  - Raiz "/" vira ["/"]
 *  - /storage/emulated/0 vira "Interno"
 */
fun crumbsFor(tab: TabState, safRootName: String?): List<Pair<String, String>> {
    if (tab.mode == BackendMode.SAF) {
        val rootLabel = safRootName ?: "SAF"
        val cur = tab.currentPath
        if (cur.isEmpty()) return listOf(rootLabel to "")
        val segs = cur.split("/").filter { it.isNotBlank() }
        return listOf(rootLabel to "") + segs.mapIndexed { i, s ->
            s to segs.take(i + 1).joinToString("/")
        }
    }
    val path = tab.currentPath
    if (path == "/") return listOf("/" to "/")
    val segments = path.split("/").filter { it.isNotBlank() }
    if (segments.size >= 3 && segments.take(3) == listOf("storage", "emulated", "0")) {
        val rootPath = "/" + segments.take(3).joinToString("/")
        val rest = segments.drop(3).mapIndexed { i, seg ->
            seg to ("/" + segments.take(4 + i).joinToString("/"))
        }
        return listOf("Interno" to rootPath) + rest
    }
    return segments.mapIndexed { i, seg ->
        seg to ("/" + segments.take(i + 1).joinToString("/"))
    }
}