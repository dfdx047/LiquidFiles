package com.dfdx047.liquidfiles.ui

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
import com.dfdx047.liquidfiles.data.archive.ArchiveEntryInfo
import com.dfdx047.liquidfiles.data.archive.CompressOptions
import com.dfdx047.liquidfiles.data.archive.ExtractOptions
import com.dfdx047.liquidfiles.data.archive.JvmArchiveEngine
import com.dfdx047.liquidfiles.data.backend.BackendEntry
import com.dfdx047.liquidfiles.data.backend.BackendMode
import com.dfdx047.liquidfiles.data.backend.BackendRouter
import com.dfdx047.liquidfiles.data.backend.FileOpener
import com.dfdx047.liquidfiles.data.backend.LocalFileBackend
import com.dfdx047.liquidfiles.data.backend.adb.PrivilegedShellRouter
import com.dfdx047.liquidfiles.data.backend.adb.ShizukuSuiProvider
import com.dfdx047.liquidfiles.data.backend.root.RootShell
import com.dfdx047.liquidfiles.data.backend.root.RootStatus
import com.dfdx047.liquidfiles.data.backend.saf.SafRoot
import com.dfdx047.liquidfiles.data.backend.saf.SafStore
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuState
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuStatus
import com.dfdx047.liquidfiles.data.installer.ApkIconLoader
import com.dfdx047.liquidfiles.data.installer.InstallMode
import com.dfdx047.liquidfiles.data.installer.PackageInstallManager
import com.dfdx047.liquidfiles.data.mimeForName
import com.dfdx047.liquidfiles.data.packages.InspectedPackage
import com.dfdx047.liquidfiles.data.packages.PackageInspector
import com.dfdx047.liquidfiles.data.packages.XapkPacker
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.settings.StartupFolder
import com.dfdx047.liquidfiles.data.tasks.LegacyTaskStatus
import com.dfdx047.liquidfiles.data.tasks.TaskKind
import com.dfdx047.liquidfiles.data.tasks.TaskManager
import com.dfdx047.liquidfiles.data.tasks.TaskQueueManager
import com.dfdx047.liquidfiles.data.tasks.TaskState
import com.dfdx047.liquidfiles.data.tasks.TaskType
import com.dfdx047.liquidfiles.data.trash.TrashManager
import com.dfdx047.liquidfiles.service.FileOperationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    val sheetOpen: Boolean = false,
    val busyMessage: String? = null,
    val message: String? = null,
    // v0.1-beta: editor embutido de texto/XML/Markdown/código
    val editor: EditorUi? = null,
    // Etapa 5: inspetor de pacotes (.apk/.xapk/.apks/.apkm)
    val inspectedPackage: InspectedPackage? = null,
)

/** Estado do leitor/editor embutido de Texto, XML, Markdown e código. */
data class EditorUi(
    val entry: BackendEntry,
    val loading: Boolean = true,
    val content: String = "",
    /** true quando o arquivo excedeu o limite de leitura (conteúdo parcial). */
    val truncated: Boolean = false,
    val error: String? = null,
    /** v0.1.1: abre já em Modo Edição (arquivo recém-criado/vazio). */
    val startInEditMode: Boolean = false,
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
        // Etapa 2: o navegador abre SEMPRE com 2 abas laterais padrão
        // (pasta inicial configurada + a outra entre Interno/Downloads).
        // Abas extras podem ser abertas com "+" e fechadas pelo "×" da TabStrip.
        val primary = startupPath()
        val secondary = if (primary == downloadsPath()) "/storage/emulated/0" else downloadsPath()
        addTab(BackendMode.LOCAL, null, primary)
        addTab(BackendMode.LOCAL, null, secondary)
        uiState = uiState.copy(activeTabId = uiState.tabs.first().id)
        refreshStorage()
        refreshSafRoots()
        refreshShizuku()
        refreshRootStatus()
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
        // Exibição da lista: ao LIGAR uma opção, recarrega as abas afetadas
        // para que contagem/datas apareçam imediatamente (desligar é só UI).
        viewModelScope.launch {
            var prev = SettingsRepository.settings.value
            SettingsRepository.settings.collect { s ->
                val countTurnedOn = s.showFolderItemCount && !prev.showFolderItemCount
                val dateTurnedOn =
                    (s.showFileCreationDate && !prev.showFileCreationDate) ||
                        (s.showFolderDate && !prev.showFolderDate)
                prev = s
                if (countTurnedOn) {
                    uiState.tabs.forEach { loadDirectory(it.id) }
                } else if (dateTurnedOn) {
                    // Local/SAF sempre trazem createdAt; Root/Shizuku precisam recolistar
                    uiState.tabs
                        .filter { it.mode == BackendMode.ROOT || it.mode == BackendMode.SHIZUKU }
                        .forEach { loadDirectory(it.id) }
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

    /** Pasta inicial conforme as preferências (Interno / Downloads / Última aberta). */
    private fun startupPath(): String {
        val s = SettingsRepository.settings.value
        return when (s.startupFolder) {
            StartupFolder.INTERNAL -> "/storage/emulated/0"
            StartupFolder.DOWNLOADS ->
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
            StartupFolder.LAST_OPENED ->
                s.lastOpenedPath?.takeIf { it.isNotBlank() } ?: "/storage/emulated/0"
        }
    }

    /** Registra a última pasta aberta (somente modo LOCAL) para a opção "Última pasta aberta". */
    private fun rememberLocalPath(tab: BrowserTabState, path: String) {
        if (tab.mode == BackendMode.LOCAL && path.isNotBlank()) {
            SettingsRepository.rememberOpenedPath(path)
        }
    }

    // ---------------------------------------------------------------- abas

    val activeTab: BrowserTabState? get() = uiState.tabs.firstOrNull { it.id == uiState.activeTabId }

    fun addTab(mode: BackendMode, safRootId: String?, path: String? = null) {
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
        loadVersions.remove(id)
        archivePasswords.remove(id)
        synchronized(openArchiveCopies) {
            openArchiveCopies.remove(id)?.let { copy -> runCatching { copy.delete() } }
        }
        val remaining = uiState.tabs.filter { it.id != id }
        if (remaining.isEmpty()) {
            uiState = uiState.copy(tabs = emptyList(), activeTabId = -1)
            addTab(BackendMode.LOCAL, null, startupPath())
            return
        }
        val active = if (uiState.activeTabId == id) remaining.last().id else uiState.activeTabId
        uiState = uiState.copy(tabs = remaining, activeTabId = active)
    }

    fun switchTab(id: Int) {
        // Etapa 2: o HorizontalPager já sincroniza a aba visível — evitar
        // cópias de estado redundantes quando a aba tocada já está ativa.
        if (id == uiState.activeTabId) return
        if (id in uiState.tabs.map { it.id }) uiState = uiState.copy(activeTabId = id)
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
        updateTab(tab.id) { it.copy(pathStack = it.pathStack + joined, selectedPaths = emptySet()) }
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
        updateTab(tab.id) { it.copy(pathStack = it.pathStack + path, selectedPaths = emptySet()) }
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
        updateTab(tab.id) { it.copy(pathStack = newStack, selectedPaths = emptySet()) }
        rememberLocalPath(tab, path)
        loadDirectory(tab.id)
    }

    fun goBack(): Boolean {
        val tab = activeTab ?: return false
        // Etapa 4: dentro de um arquivo compactado, Voltar sobe um nível na
        // árvore virtual; na raiz interna, sai do arquivo e recarrega a pasta real.
        if (tab.archiveContextPath != null) {
            if (tab.archiveInternalDir.isNotEmpty()) {
                navigateArchiveTo(tab.archiveInternalDir.substringBeforeLast('/', ""))
            } else {
                exitArchive()
            }
            return true
        }
        if (!tab.canGoBack) return false
        updateTab(tab.id) { it.copy(pathStack = it.pathStack.dropLast(1), selectedPaths = emptySet()) }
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
            showMessage("Privilégio indisponível para esta aba")
            return
        }
        val path = tab.currentPath
        val sortBy = tab.sortBy
        val ascending = tab.ascending
        val showHidden = tab.showHidden
        val version = (loadVersions[tabId] ?: 0L) + 1L
        loadVersions[tabId] = version
        loadJobs[tabId]?.cancel()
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
            updateTab(tabId) { it.copy(items = filtered, isLoading = false) }
            // v0.1.1.3: contagem de itens das pastas — só com a opção ligada
            // e SEMPRE fora da listagem principal (não bloqueia a UI)
            if (SettingsRepository.settings.value.showFolderItemCount) {
                refreshFolderCounts(tabId, path, showHidden, filtered)
            }
        }
    }

    /**
     * Conta os filhos diretos das pastas de [items] e aplica `itemCount` de
     * forma assíncrona. Descarta o resultado se a aba navegou para outro
     * caminho ou está recarregando (evita sobrescrever uma listagem nova).
     */
    private fun refreshFolderCounts(
        tabId: Int,
        expectedPath: String,
        includeHidden: Boolean,
        items: List<BackendEntry>,
    ) {
        val tab = findTab(tabId) ?: return
        val folders = items.filter { it.isDirectory }
        if (folders.isEmpty()) return
        val backend = router.backendFor(tab.mode, tab.safRootId) ?: return
        viewModelScope.launch {
            val counts = withContext(Dispatchers.IO) {
                try {
                    folders.mapNotNull { folder ->
                        val count = runCatching { backend.countChildren(folder.path, includeHidden) }
                            .getOrNull()
                        count?.let { folder.path to it }
                    }.toMap()
                } finally {
                    backend.close()
                }
            }
            if (counts.isEmpty()) return@launch
            updateTab(tabId) { t ->
                if (t.currentPath != expectedPath || t.isLoading) t
                else t.copy(
                    items = t.items.map { e ->
                        counts[e.path]?.let { e.copy(itemCount = it) } ?: e
                    }
                )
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

    fun toggleSelection(path: String) {
        val tab = activeTab ?: return
        updateTab(tab.id) {
            it.copy(selectedPaths = if (path in it.selectedPaths) it.selectedPaths - path else it.selectedPaths + path)
        }
    }

    fun clearSelection() {
        val tab = activeTab ?: return
        if (tab.selectionActive) updateTab(tab.id) { it.copy(selectedPaths = emptySet()) }
    }

    /** v0.1.1: seleção contínua por arraste — garante que [path] fique selecionado. */
    fun beginDragSelection(path: String) {
        val tab = activeTab ?: return
        if (path !in tab.selectedPaths) updateTab(tab.id) { it.copy(selectedPaths = it.selectedPaths + path) }
    }

    /** v0.1.1: soma ao conjunto selecionado os caminhos da faixa arrastada. */
    fun extendDragSelection(paths: List<String>) {
        if (paths.isEmpty()) return
        val tab = activeTab ?: return
        updateTab(tab.id) { it.copy(selectedPaths = it.selectedPaths + paths) }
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
            if (move) "Na fila: mover ${srcPaths.size} " +
                (if (srcPaths.size == 1) "item" else "itens")
            else "Na fila: copiar ${srcPaths.size} " +
                (if (srcPaths.size == 1) "item" else "itens")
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
        val verb = if (move) "Mover" else "Copiar"
        return if (names.size == 1) "$verb ${names.first()}" else "$verb ${names.size} itens"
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
            showMessage("Abra outra aba (+) para transferir")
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
            if (move) "Na fila: mover para a outra aba" else "Na fila: copiar para a outra aba"
        )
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
            val ok = try {
                withContext(Dispatchers.IO) { backend.mkdir(target) }
            } finally {
                backend.close()
                uiState = uiState.copy(busyMessage = null)
            }
            showMessage(if (ok) "Pasta \"$name\" criada" else "Não foi possível criar a pasta")
            loadDirectory(tab.id)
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
        if (clean.isEmpty()) return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) { showMessage("Backend indisponível"); return }
        val target = joinPath(tab.currentPath, clean)
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = "Criando arquivo…")
            val ok = try {
                withContext(Dispatchers.IO) {
                    runCatching { backend.createFile(target, mimeForName(clean)) }.getOrDefault(false)
                }
            } finally {
                backend.close()
                uiState = uiState.copy(busyMessage = null)
            }
            showMessage(if (ok) "Arquivo \"$clean\" criado" else "Não foi possível criar o arquivo")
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
                if (onOpenCreated != null) {
                    onOpenCreated(created)
                } else {
                    openTextEditor(created, startInEditMode = true)
                }
            }
        }
    }

    // ---------------------------------------------------------------- editor embutido

    /** Limite de leitura do editor: acima disso o conteúdo é truncado. */
    private val maxEditorBytes = 10L * 1024 * 1024

    /** Abre o leitor/editor embutido para [entry] em qualquer backend. */
    fun openTextEditor(entry: BackendEntry, startInEditMode: Boolean = false) {
        val tab = activeTab ?: return
        uiState = uiState.copy(editor = EditorUi(entry, startInEditMode = startInEditMode))
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) {
            uiState = uiState.copy(
                editor = EditorUi(entry, loading = false, error = "Backend indisponível")
            )
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val input = backend.openInputStream(entry.path)
                        ?: throw java.io.IOException("Não foi possível abrir o arquivo")
                    input.use { stream ->
                        val buf = ByteArray(64 * 1024)
                        val out = java.io.ByteArrayOutputStream()
                        var total = 0L
                        while (total < maxEditorBytes) {
                            val want = minOf(buf.size.toLong(), maxEditorBytes - total).toInt()
                            val n = stream.read(buf, 0, want)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            total += n
                        }
                        // Se ainda há dado além do limite, o arquivo foi truncado
                        val truncated = runCatching { stream.read() != -1 }.getOrDefault(false)
                        String(out.toByteArray(), Charsets.UTF_8) to truncated
                    }
                }
            }
            backend.close()
            result
                .onSuccess { (text, truncated) ->
                    uiState = uiState.copy(
                        editor = uiState.editor?.copy(
                            loading = false,
                            content = text,
                            truncated = truncated,
                        )
                    )
                }
                .onFailure {
                    uiState = uiState.copy(
                        editor = uiState.editor?.copy(
                            loading = false,
                            error = "Não foi possível ler o arquivo (privilégio negado?)",
                        )
                    )
                }
        }
    }

    /** Grava o conteúdo do editor no arquivo de origem (openOutputStream). */
    fun saveTextEditor(content: String) {
        val ed = uiState.editor ?: return
        val tab = activeTab ?: return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) { showMessage("Backend indisponível"); return }
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = "Salvando…")
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val output = backend.openOutputStream(ed.entry.path) ?: return@runCatching false
                    output.use {
                        it.write(content.toByteArray(Charsets.UTF_8))
                        it.flush()
                    }
                    true
                }.getOrDefault(false)
            }
            backend.close()
            uiState = uiState.copy(
                busyMessage = null,
                editor = if (ok) uiState.editor?.copy(content = content, error = null) else uiState.editor,
            )
            showMessage(if (ok) "Arquivo salvo" else "Não foi possível salvar o arquivo")
            if (ok) loadDirectory(tab.id)
        }
    }

    /** Fecha o editor embutido (a confirmação de alterações é responsabilidade da UI). */
    fun closeTextEditor() {
        uiState = uiState.copy(editor = null)
    }

    fun renameItem(entry: BackendEntry, newName: String) {
        val tab = activeTab ?: return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) { showMessage("Backend indisponível"); return }
        val clean = newName.trim()
        if (clean.isEmpty()) { showMessage("Nome inválido"); return }
        val parent = if (tab.mode != BackendMode.SAF && entry.path.startsWith("/")) {
            entry.path.substringBeforeLast('/').ifEmpty { "/" }
        } else {
            entry.path.substringBeforeLast('/', "")
        }
        val newPath = joinPath(parent, clean)
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = "Renomeando…")
            val ok = try {
                withContext(Dispatchers.IO) { backend.rename(entry.path, newPath) }
            } finally {
                backend.close()
                uiState = uiState.copy(busyMessage = null)
            }
            showMessage(if (ok) "Renomeado para \"$clean\"" else "Não foi possível renomear")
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
        if (backend == null) { showMessage("Backend indisponível"); return }
        val tabId = tab.id
        val useTrash = toTrash && tab.mode != BackendMode.SAF
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = if (useTrash) "Movendo para a Lixeira…" else "Excluindo…")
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
            val n = entries.size
            showMessage(
                when {
                    ok && wentToTrash ->
                        if (n == 1) "Item movido para a Lixeira" else "$n itens movidos para a Lixeira"
                    wentToTrash -> "Falha ao mover um ou mais itens para a Lixeira"
                    ok ->
                        if (n == 1) "Item excluído" else "$n itens excluídos"
                    else -> "Falha ao excluir um ou mais itens"
                }
            )
            loadDirectory(tabId)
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
                        val resolvedTarget = if (target.startsWith("/")) target else joinPath(tab.currentPath, target)
                        navigateToResolved(tab.id, resolvedTarget)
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
        val tab = findTab(tabId) ?: return
        updateTab(tabId) { it.copy(pathStack = it.pathStack + path, selectedPaths = emptySet()) }
        // Tocar numa pasta também conta como "última pasta aberta"
        rememberLocalPath(tab, path)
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
            val ok = try {
                withContext(Dispatchers.IO) { op(backend) }
            } finally {
                backend.close()
                uiState = uiState.copy(busyMessage = null)
            }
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
            val ok = try {
                if (backend != null) withContext(Dispatchers.IO) { backend.remountRw() } else false
            } finally {
                backend?.close()
                uiState = uiState.copy(busyMessage = null)
            }
            showMessage(if (ok) "Partição remontada como R/W" else "Não foi possível remontar R/W")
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

    /** Abre /Android/data ou /Android/obb via Shizuku/Sui, ADB Direto ou fallback Root. */
    fun openAndroidPrivilegedTab(sub: String) {
        val target = "/storage/emulated/0/Android/$sub"
        val adbProvider = PrivilegedShellRouter.activeAdbProvider()
        if (adbProvider != null) {
            if (adbProvider is ShizukuSuiProvider) {
                ShizukuManager.bindFileService()
            }
            addTab(BackendMode.SHIZUKU, null, target)
            showMessage("Aberto via ${adbProvider.displayName}")
            return
        }
        if (uiState.rootStatus == RootStatus.ACTIVE || RootShell.isRootActive()) {
            addTab(BackendMode.ROOT, null, target)
            showMessage("Aberto via Root (/Android/$sub)")
            return
        }
        val st = ShizukuManager.currentState()
        when (st.status) {
            ShizukuStatus.NEED_PERMISSION -> {
                ShizukuManager.requestPermission()
                showMessage("Conceda a permissão no Shizuku…")
            }
            ShizukuStatus.NOT_RUNNING -> {
                ShizukuManager.openShizukuApp()
                showMessage("Ative Shizuku, ADB Direto ou Root em Armazenamentos & Modos")
            }
            ShizukuStatus.NOT_INSTALLED ->
                showMessage("Ative Shizuku/Sui, ADB Direto ou Root em Armazenamentos & Modos")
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
            showMessage("Pasta SAF conectada")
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
                addTab(BackendMode.LOCAL, null, startupPath())
            } else if (uiState.activeTabId !in remaining.map { it.id }) {
                uiState = uiState.copy(activeTabId = remaining.last().id)
            }
        }
    }

    fun refreshSafRoots() {
        uiState = uiState.copy(safRoots = SafStore.roots(context))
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
        loadDirectory(tab.id)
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
        uiState.tabs.forEach { loadDirectory(it.id) }
        refreshStorage()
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
        if (tab != null && tab.mode == BackendMode.SAF) {
            showMessage("Compactação direta suportada apenas em pastas locais no momento")
            return
        }
        val name = File(outputPath).name
        TaskQueueManager.enqueue(
            type = TaskType.COMPRESS,
            title = if (entries.size == 1) "Compactar ${entries.first().name} → $name"
            else "Compactar ${entries.size} itens → $name",
            sourcePaths = entries.map { it.path },
            destPath = outputPath,
            compressOptions = options,
        )
        FileOperationService.start(getApplication())
        showMessage(
            if (entries.size == 1) "Na fila: compactar ${entries.first().name}"
            else "Na fila: compactar ${entries.size} itens"
        )
    }

    /**
     * Enfileira a extração do arquivo compactado em [archivePath] conforme
     * [options] (destino, senha, in-place, verificação prévia e retomada por
     * journal): fila do [TaskQueueManager] + [FileOperationService].
     */
    fun enqueueExtract(archivePath: String, options: ExtractOptions) {
        val tab = activeTab
        if (tab != null && tab.mode == BackendMode.SAF) {
            showMessage("Extração direta suportada apenas em pastas locais no momento")
            return
        }
        val name = File(archivePath).name
        val dest = if (options.inPlace) archivePath.substringBeforeLast('/', "") else options.destDir
        TaskQueueManager.enqueue(
            type = TaskType.EXTRACT,
            title = "Extrair $name",
            sourcePaths = listOf(archivePath),
            destPath = dest,
            extractOptions = options,
        )
        FileOperationService.start(getApplication())
        showMessage("Na fila: extrair $name")
    }

    // ---------------------------------------------------------------- Etapa 4: navegação em arquivos compactados

    /** Motor JVM usado para listar/navegar em arquivos compactados. */
    private val archiveEngine = JvmArchiveEngine()

    /** Senha do arquivo compactado aberto, por aba (tabId → senha). */
    private val archivePasswords = mutableMapOf<Int, String>()

    /** Cópia local temporária do arquivo aberto, por aba (limpa ao sair/fechar/matar). */
    private val openArchiveCopies = mutableMapOf<Int, File>()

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
            // Trocando de arquivo: descarta a cópia temporária e a senha do anterior.
            if (password == null) archivePasswords.remove(tab.id)
            synchronized(openArchiveCopies) {
                openArchiveCopies.remove(tab.id)?.let { copy -> runCatching { copy.delete() } }
            }
        }
        if (password != null) archivePasswords[tab.id] = password
        updateTab(tab.id) {
            it.copy(
                archiveContextPath = path,
                archiveInternalDir = "",
                selectedPaths = emptySet(),
                error = null,
            )
        }
        loadDirectory(tab.id) // com contexto de arquivo, carrega a árvore virtual
    }

    /** Navega para uma subpasta virtual dentro do arquivo compactado aberto. */
    fun navigateArchiveTo(dir: String) {
        val tab = activeTab ?: return
        if (tab.archiveContextPath == null) return
        updateTab(tab.id) { it.copy(archiveInternalDir = dir, selectedPaths = emptySet(), error = null) }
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
     * Limpa o contexto de arquivo compactado da aba (senha + cópia temporária)
     * sem recarregar — a navegação real assume (Voltar na raiz interna,
     * breadcrumbs, fechar aba).
     */
    private fun detachArchiveContext(tab: BrowserTabState) {
        if (tab.archiveContextPath == null) return
        archivePasswords.remove(tab.id)
        synchronized(openArchiveCopies) {
            openArchiveCopies.remove(tab.id)?.let { copy -> runCatching { copy.delete() } }
        }
        updateTab(tab.id) {
            it.copy(archiveContextPath = null, archiveInternalDir = "", selectedPaths = emptySet(), error = null)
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
        updateTab(tabId) { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val backend = router.backendFor(tab.mode, tab.safRootId)
            if (backend == null) {
                updateTab(tabId) {
                    it.copy(items = emptyList(), isLoading = false, error = "Privilégio indisponível para esta aba")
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
                    val items = virtualChildren(infos, internalDir)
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
                    updateTab(tabId) { t ->
                        if (t.archiveContextPath != archivePath) t
                        else t.copy(items = items, isLoading = false)
                    }
                }
                .onFailure { err ->
                    val message = when {
                        err is SecurityException -> "Senha necessária ou incorreta"
                        else -> "Arquivo corrompido ou formato não suportado"
                    }
                    updateTab(tabId) { t ->
                        if (t.archiveContextPath != archivePath) t
                        else t.copy(items = emptyList(), isLoading = false, error = message)
                    }
                }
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
            ?: throw java.io.IOException("Não foi possível ler o arquivo")
        if (resolved.isTempCopy) {
            synchronized(openArchiveCopies) {
                openArchiveCopies[tabId]?.let { old -> runCatching { old.delete() } }
                openArchiveCopies[tabId] = resolved.file
            }
        }
        return resolved.file
    }

    /**
     * Filtra as entradas do arquivo para os filhos diretos de [internalDir]:
     * pastas (explícitas ou implícitas em caminhos mais profundos) e arquivos.
     * O [BackendEntry.path] virtual é o caminho completo dentro do arquivo.
     */
    private fun virtualChildren(infos: List<ArchiveEntryInfo>, internalDir: String): List<BackendEntry> {
        val prefix = if (internalDir.isEmpty()) "" else internalDir.trim('/') + "/"
        val dirs = sortedSetOf<String>()
        val files = mutableListOf<BackendEntry>()
        infos.forEach { info ->
            val path = info.path.trimStart('/')
            if (!path.startsWith(prefix)) return@forEach
            val rel = path.removePrefix(prefix)
            if (rel.isEmpty()) return@forEach
            val slash = rel.indexOf('/')
            when {
                slash >= 0 -> dirs += rel.substring(0, slash) // pasta implícita
                info.isDirectory -> dirs += rel                // pasta declarada no arquivo
                else -> files += BackendEntry(
                    name = info.name,
                    path = info.path,
                    isDirectory = false,
                    size = info.sizeBytes,
                    lastModified = info.lastModified,
                )
            }
        }
        val dirEntries = dirs.map { d ->
            BackendEntry(name = d, path = prefix + d, isDirectory = true, size = -1, lastModified = -1)
        }
        return dirEntries + files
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
            showMessage("Backend indisponível")
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = "Inspecionando ${entry.name}…")
            var tempCopy: File? = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    try {
                        val resolved = resolveLocalFile(backend, entry.path)
                            ?: throw java.io.IOException("Não foi possível abrir ${entry.name}")
                        if (resolved.isTempCopy) tempCopy = resolved.file
                        PackageInspector.inspect(context, resolved.file.absolutePath)
                    } finally {
                        backend.close()
                    }
                }
            }
            uiState = uiState.copy(busyMessage = null)
            result
                .onSuccess { pkg ->
                    runCatching { inspectedPackageTempFile?.delete() }
                    inspectedPackageTempFile = tempCopy
                    uiState = uiState.copy(inspectedPackage = pkg)
                }
                .onFailure { err ->
                    runCatching { tempCopy?.delete() }
                    showMessage(err.message ?: "Não foi possível inspecionar ${entry.name}")
                }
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
            showMessage("Backend indisponível")
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(busyMessage = "Empacotando XAPK…")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val tempCopies = mutableListOf<File>()
                    try {
                        val resolvedPaths = entries.map { entry ->
                            if (entry.isDirectory && tab.mode == BackendMode.LOCAL && File(entry.path).isDirectory) {
                                entry.path
                            } else {
                                val resolved = resolveLocalFile(backend, entry.path)
                                    ?: throw java.io.IOException("Não foi possível ler ${entry.name}")
                                if (resolved.isTempCopy) tempCopies += resolved.file
                                resolved.file.absolutePath
                            }
                        }

                        val baseName = if (entries.size == 1) {
                            entries.first().name.substringBeforeLast('.').ifBlank { "pacote" }
                        } else {
                            entries.firstOrNull {
                                val lower = it.name.lowercase()
                                lower.endsWith(".apk") &&
                                    lower != "base.apk" &&
                                    !lower.startsWith("config.") &&
                                    !lower.startsWith("split_config.")
                            }?.name?.substringBeforeLast('.')
                                ?: tab.currentPath.trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
                                ?: "pacote"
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
                                ?: throw java.io.IOException("Não foi possível criar $candidate na pasta atual")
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
                    showMessage("Pacote XAPK criado: $outName")
                    reloadAllTabs()
                }
                .onFailure { err ->
                    showMessage(err.message ?: "Falha ao empacotar como XAPK")
                }
        }
    }

    // ---------------------------------------------------------------- Fase 2: instalação de pacotes

    fun installPackages(entries: List<BackendEntry>, mode: InstallMode) {
        if (entries.isEmpty()) return
        val tab = activeTab ?: return
        val backend = router.backendFor(tab.mode, tab.safRootId)
        if (backend == null) { showMessage("Backend indisponível"); return }
        val items = entries.toList()
        val outcomes = java.util.concurrent.CopyOnWriteArrayList<com.dfdx047.liquidfiles.data.installer.InstallOutcome>()
        val id = TaskManager.submit(
            kind = TaskKind.INSTALL,
            title = if (items.size == 1) "Instalar ${items.first().name}" else "Instalar ${items.size} pacotes",
        ) {
            try {
                items.forEachIndexed { index, entry ->
                    ensureNotCancelled()
                    detail(entry.name)
                    val resolved = resolveLocalFile(backend, entry.path)
                        ?: throw java.io.IOException("Não foi possível ler ${entry.name}")
                    try {
                        val outcome = PackageInstallManager.installFile(
                            context = context,
                            file = resolved.file,
                            mode = mode,
                            onBytes = { d, t, _ ->
                                val frac = if (t > 0) (d * 100 / t).coerceIn(0, 99) else 0
                                report(index * 100L + frac, items.size * 100L, entry.name)
                            },
                        )
                        outcomes.add(outcome)
                    } finally {
                        if (resolved.isTempCopy) runCatching { resolved.file.delete() }
                    }
                    report((index + 1) * 100L, items.size * 100L, entry.name)
                }
            } finally {
                backend.close()
            }
        }
        watchTask(id) {
            val failed = outcomes.filter { !it.success }
            when {
                outcomes.isEmpty() -> Unit
                failed.isEmpty() -> showMessage(if (items.size == 1) "Pacote instalado" else "${items.size} pacotes instalados")
                failed.size == outcomes.size -> {
                    val first = failed.first()
                    showMessage(if (first.needsUnknownAppsPermission) "Permita a instalação de apps desconhecidos nas configurações" else "Falha na instalação: ${first.message}")
                }
                else -> showMessage("${failed.size} de ${outcomes.size} pacotes falharam")
            }
            loadDirectory(tab.id)
        }
    }

    /** Aguarda uma tarefa sair da fila e executa [onFinished] (recarregar pasta etc.). */
    private fun watchTask(id: Long, onFinished: (TaskState) -> Unit) {
        viewModelScope.launch {
            while (true) {
                val st = TaskManager.tasks.value.firstOrNull { it.id == id } ?: break
                if (st.status != LegacyTaskStatus.RUNNING && st.status != LegacyTaskStatus.QUEUED) {
                    onFinished(st)
                    break
                }
                delay(250)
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
 * Migalhas do caminho atual para a breadcrumb:
 *  - SAF: [nomeDaÁrvore(""), segmento1, …]
 *  - Raiz "/" vira ["/"]
 *  - /storage/emulated/0 vira "Interno"
 */
fun crumbsFor(tab: BrowserTabState, safRootName: String?): List<Pair<String, String>> {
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