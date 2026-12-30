// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dfdx047.liquidfiles.data.backend.BackendMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

private val Context.startupDataStore by preferencesDataStore(name = "startup_behavior")

/** Representação serializável de uma aba aberta na sessão. */
@Serializable
data class PersistedTab(
    val mode: String = BackendMode.LOCAL.name,
    val safRootId: String? = null,
    val path: String = "/storage/emulated/0",
) {
    fun backendMode(): BackendMode =
        runCatching { BackendMode.valueOf(mode) }.getOrDefault(BackendMode.LOCAL)
}

/** Snapshot completo das abas abertas + índice da aba ativa. */
@Serializable
data class TabsSessionSnapshot(
    val tabs: List<PersistedTab> = emptyList(),
    val activeIndex: Int = 0,
)

/** Contrato de armazenamento injetável para testes unitários JVM. */
interface SessionStorage {
    fun readSnapshotJson(): String?
    fun writeSnapshotJson(raw: String)
    fun clearSnapshot()
}

/**
 * Planejador puro JVM de persistência e restauração de abas.
 *
 * - Em [StartupBehavior.RESTORE_LAST_SESSION]: restaura exatamente as abas
 *   salvas e o índice ativo — uma aba fechada (`closeTab`) é removida e
 *   persistida imediatamente, portanto NUNCA volta ao reabrir o app.
 * - Em [StartupBehavior.OPEN_HOME_FOLDER]: inicia sempre limpo na pasta Início
 *   configurada, ignorando abas da sessão anterior.
 */
object TabSessionPlanner {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(snapshot: TabsSessionSnapshot): String =
        runCatching { json.encodeToString(snapshot) }.getOrDefault("{}")

    fun decode(raw: String?): TabsSessionSnapshot? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<TabsSessionSnapshot>(raw) }
            .getOrNull()
            ?.takeIf { it.tabs.isNotEmpty() }
    }

    /**
     * Resolve quais abas devem ser abertas na inicialização.
     *
     * @param localDirExists validador injetável para verificar se pastas locais salvas ainda existem.
     */
    fun resolveStartupTabs(
        behavior: StartupBehavior,
        savedSnapshot: TabsSessionSnapshot?,
        homePath: String,
        secondaryHomePath: String,
        multiTabEnabled: Boolean,
        dualPanelEnabled: Boolean,
        localDirExists: (String) -> Boolean = { File(it).isDirectory },
    ): TabsSessionSnapshot {
        if (behavior == StartupBehavior.OPEN_HOME_FOLDER) {
            val freshTabs = buildList {
                add(PersistedTab(BackendMode.LOCAL.name, null, homePath))
                if (dualPanelEnabled) {
                    add(PersistedTab(BackendMode.LOCAL.name, null, secondaryHomePath))
                }
            }
            return TabsSessionSnapshot(tabs = freshTabs, activeIndex = 0)
        }

        // RESTORE_LAST_SESSION: restaura exatamente as abas persistidas
        val validSaved = savedSnapshot?.tabs
            ?.mapNotNull { sanitizeTab(it, homePath, localDirExists) }
            .orEmpty()

        if (validSaved.isNotEmpty()) {
            val finalTabs = if (dualPanelEnabled && validSaved.size < 2) {
                val second = if (validSaved.first().path == secondaryHomePath) homePath else secondaryHomePath
                validSaved + PersistedTab(BackendMode.LOCAL.name, null, second)
            } else {
                validSaved
            }
            val activeIdx = (savedSnapshot?.activeIndex ?: 0).coerceIn(0, finalTabs.lastIndex)
            return TabsSessionSnapshot(tabs = finalTabs, activeIndex = activeIdx)
        }

        // Primeira abertura (sem sessão salva ainda)
        val initialTabs = buildList {
            add(PersistedTab(BackendMode.LOCAL.name, null, homePath))
            if (multiTabEnabled || dualPanelEnabled) {
                add(PersistedTab(BackendMode.LOCAL.name, null, secondaryHomePath))
            }
        }
        return TabsSessionSnapshot(tabs = initialTabs, activeIndex = 0)
    }

    private fun sanitizeTab(
        tab: PersistedTab,
        fallbackPath: String,
        localDirExists: (String) -> Boolean,
    ): PersistedTab {
        val mode = tab.backendMode()
        if (mode != BackendMode.LOCAL) return tab
        val clean = tab.path.trim().ifEmpty { fallbackPath }
        if (localDirExists(clean)) return tab.copy(path = clean)
        // Se a pasta foi apagada externamente, sobe para um pai existente ou volta para Início.
        var cur = clean
        while (cur.contains('/')) {
            val parent = cur.substringBeforeLast('/')
            if (parent.isEmpty()) break
            if (localDirExists(parent)) return tab.copy(path = parent)
            cur = parent
        }
        return tab.copy(path = fallbackPath)
    }
}

/**
 * Repositório durável da sessão de abas + espelhamento em DataStore para a
 * preferência [StartupBehavior].
 *
 * Usa gravação síncrona (`commit()`) para garantir que fechar uma aba e matar
 * o processo 1 segundo depois nos recentes NUNCA perca o estado salvo.
 */
object TabsSessionStore {

    private const val PREFS_NAME = "liquidfiles_tabs_session"
    private const val KEY_SNAPSHOT = "tabs_snapshot_json"

    private val KEY_DS_STARTUP_BEHAVIOR = stringPreferencesKey("startup_behavior")
    private val KEY_DS_TABS_SNAPSHOT = stringPreferencesKey("tabs_snapshot_json")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var appContext: Context? = null
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val appCtx = context.applicationContext
        appContext = appCtx
        prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun loadSnapshot(): TabsSessionSnapshot? =
        TabSessionPlanner.decode(prefs?.getString(KEY_SNAPSHOT, null))

    /** Persiste imediatamente em disco (síncrono via commit + espelho em DataStore). */
    fun saveSnapshotImmediate(snapshot: TabsSessionSnapshot) {
        val encoded = TabSessionPlanner.encode(snapshot)
        // commit() síncrono: garante escrita imediata antes de force-stop / remoção dos recentes.
        prefs?.edit()?.putString(KEY_SNAPSHOT, encoded)?.commit()
        val ctx = appContext ?: return
        scope.launch {
            runCatching {
                ctx.startupDataStore.edit { ds ->
                    ds[KEY_DS_TABS_SNAPSHOT] = encoded
                }
            }
        }
    }

    /** Persiste a preferência [StartupBehavior] no DataStore (espelhando SettingsRepository). */
    fun persistStartupBehaviorInDataStore(behavior: StartupBehavior) {
        val ctx = appContext ?: return
        scope.launch {
            runCatching {
                ctx.startupDataStore.edit { ds ->
                    ds[KEY_DS_STARTUP_BEHAVIOR] = behavior.name
                }
            }
        }
    }
}
