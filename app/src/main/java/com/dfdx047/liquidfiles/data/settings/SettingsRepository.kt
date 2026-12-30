// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.settings

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** Modos de tema disponíveis no seletor de Aparência. */
enum class AppThemeMode(val rotulo: String) {
    LIQUID_GLASS("Liquid Glass"),
    SOLID("Sólido"),
    SYNTHWAVE("Synthwave"),
}

/** Pasta inicial ao abrir o app. */
enum class StartupFolder(val rotulo: String) {
    INTERNAL("Armazenamento Interno"),
    DOWNLOADS("Downloads"),
    LAST_OPENED("Última pasta aberta"),
}

/** Comportamento ao abrir o app após fechá-lo. */
enum class StartupBehavior {
    /** Reabre nas abas/pastas abertas ao sair (respeitando abas fechadas). */
    RESTORE_LAST_SESSION,

    /** Inicia sempre limpo na pasta inicial padrão (sem restaurar abas antigas). */
    OPEN_HOME_FOLDER,
}

/** Paleta de cor de destaque (Material You desligado). */
enum class AccentColor(val rotulo: String, val corHex: Long) {
    CIANO("Ciano", 0xFF22D3EE),
    AZUL_ELETTRICO("Azul Elétrico", 0xFF3B82F6),
    ROXO("Roxo", 0xFF8B5CF6),
    VERDE_ESMERALDA("Verde Esmeralda", 0xFF10B981),
    LARANJA("Laranja", 0xFFF97316),
    VERMELHO("Vermelho", 0xFFEF4444),
    ROSA("Rosa", 0xFFEC4899),
}

/** Aparência do menu flutuante (FAB / barra de ações). */
enum class FabStyle(val rotulo: String, val descricao: String) {
    CAPSULA("Cápsula Flutuante", "Pill translúcida que abre Armazenamentos & Modos."),
    BARRA_BASE("Barra Acoplada na Base", "Barra de ações fixa grudada na base da tela."),
    FAB_CIRCULAR("Botão Circular Expansível", "FAB que expande os atalhos sob demanda."),
}

/** Nível de detalhes exibido nos itens de arquivo (lista, grade e biblioteca). */
enum class DetailLevel(val rotulo: String) {
    MINIMAL("Mínimo"),
    STANDARD("Padrão"),
    FULL("Completo"),
}

/** Modo de exibição da listagem (Lista vs Grade). */
enum class ViewMode { LIST, GRID }

/** Contextos independentes para salvar o modo Lista/Grade por tela/aba. */
enum class ViewModeContext(val prefKey: String) {
    STORAGE("view_mode_STORAGE"),
    LIBRARY_APPS("view_mode_LIBRARY_APPS"),
    LIBRARY_IMAGES("view_mode_LIBRARY_IMAGES"),
    LIBRARY_VIDEOS("view_mode_LIBRARY_VIDEOS"),
    LIBRARY_DOCS("view_mode_LIBRARY_DOCS"),
}

/** Pasta de outro app conectada via SAF (ex.: Termux, emuladores). */
@Serializable
data class SavedSafFolder(
    val uri: String,
    val label: String,
    val addedAt: Long,
)

/** Atalho de pasta personalizado exibível na barra de atalhos e/ou gaveta de armazenamentos. */
@Serializable
data class CustomShortcut(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val path: String,
    val showInTopBar: Boolean = true,
    val showInStorageSheet: Boolean = true,
)

/** Preferências do app (estado imutável publicado pelo repository). */
data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.LIQUID_GLASS,
    val materialYou: Boolean = true,
    val accent: AccentColor = AccentColor.CIANO,
    val startupFolder: StartupFolder = StartupFolder.INTERNAL,
    val startupBehavior: StartupBehavior = StartupBehavior.RESTORE_LAST_SESSION,
    val showHiddenByDefault: Boolean = false,
    val lastOpenedPath: String? = null,
    // ------------------------------------------------------------ UI/UX (Fase 4)
    /** Opacidade da barra inferior/painéis flutuantes (35%–100%). */
    val bottomBarOpacity: Float = 0.85f,
    /** Barra superior em modo compacto (menos padding/altura). */
    val topBarCompact: Boolean = false,
    /** Painel duplo lado a lado em modo horizontal/tablet. */
    val dualPanelEnabled: Boolean = false,
    /** Aparência do menu flutuante (FAB / barra de ações). */
    val fabStyle: FabStyle = FabStyle.CAPSULA,
    /** Esconder o menu flutuante ao rolar para baixo. */
    val fabHideOnScroll: Boolean = false,
    // ------------------------------------------------------------ Liquid Glass (controles de vidro)
    /** Intensidade do desfoque (blur) dos orbes/fundo e superfícies (0–1). */
    val liquidBlurIntensity: Float = 0.65f,
    /** Transparência dos cards/componentes em vidro (0.15–0.95). */
    val liquidTransparency: Float = 0.55f,
    // ------------------------------------------------------------ OLED / Extração / Lixeira (Etapa 1)
    /** Preto puro (#000000) nas telas OLED, mantendo os efeitos de vidro. */
    val pureBlack: Boolean = false,
    /** Margem de segurança de espaço livre (MB) antes de extrair/compactar. */
    val keepFreeMb: Int = 512,
    /** Dias de retenção antes da limpeza automática da lixeira. */
    val trashRetentionDays: Int = 30,
    // ------------------------------------------------------------ Pastas SAF de outros apps (Etapa 5B)
    /** Pastas SAF conectadas pelo usuário (ex.: Termux, emuladores). */
    val safFolders: List<SavedSafFolder> = emptyList(),
    // ------------------------------------------------------------ Topo enxuto, Grade & Multi-abas
    /** Modo de exibição independente por tela/aba (STORAGE, LIBRARY_APPS, etc.). */
    val viewModes: Map<ViewModeContext, ViewMode> =
        ViewModeContext.entries.associateWith { ViewMode.LIST },
    /** Modo multi-abas (inicia com 2 abas e exibe faixa de abas). */
    val multiTabEnabled: Boolean = false,
    /** Mostrar card resumo de armazenamento interno no topo. */
    val showStorageCardTop: Boolean = false,
    /** Mostrar barra de atalhos de categoria (Downloads/Documentos/Imagens/Músicas) no topo. */
    val showCategoryShortcutsTop: Boolean = false,
    /** Nível de detalhes exibido na listagem de arquivos. */
    val detailLevel: DetailLevel = DetailLevel.STANDARD,
    /** Deslizar o dedo após long-press para selecionar intervalo de itens. */
    val dragToSelectEnabled: Boolean = true,
    /** Assistente de boas-vindas (onboarding) concluído. */
    val onboardingCompleted: Boolean = false,
    /** Idioma explícito escolhido pelo usuário ("pt", "en", "es") ou null para seguir o sistema. */
    val appLanguage: String? = null,
    // ------------------------------------------------------------ Auto-Update
    /** Verificar atualizações automaticamente ao abrir o app (cooldown de 24h). */
    val autoCheckUpdates: Boolean = true,
    /** Versão ignorada explicitamente pelo usuário (não reabrir aviso automático). */
    val ignoredUpdateVersion: String? = null,
    /** Timestamp da última verificação automática de atualização. */
    val lastUpdateCheckAt: Long = 0L,
    /** Atalhos de pastas personalizados adicionados pelo usuário. */
    val customShortcuts: List<CustomShortcut> = emptyList(),
    /** Chaves de atalhos embutidos ocultados pelo usuário ("INTERNAL", "DOWNLOADS", "DOCUMENTS", "PICTURES", "MUSIC"). */
    val hiddenBuiltinShortcuts: Set<String> = emptySet(),
) {
    fun viewModeFor(context: ViewModeContext): ViewMode = viewModes[context] ?: ViewMode.LIST
    fun isGridFor(context: ViewModeContext): Boolean = viewModeFor(context) == ViewMode.GRID
}

/**
 * Repositório reativo de preferências (SharedPreferences + StateFlow).
 * Inicializado em [com.dfdx047.liquidfiles.LiquidFilesApp]; chamadas de
 * [init] são idempotentes para uso seguro em qualquer ponto.
 */
object SettingsRepository {

    private const val PREFS_NAME = "liquidfiles_settings"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_MATERIAL_YOU = "material_you"
    private const val KEY_ACCENT = "accent_color"
    private const val KEY_STARTUP_FOLDER = "startup_folder"
    private const val KEY_STARTUP_BEHAVIOR = "startup_behavior"
    private const val KEY_SHOW_HIDDEN = "show_hidden_default"
    private const val KEY_LAST_PATH = "last_opened_path"
    private const val KEY_BOTTOM_BAR_OPACITY = "bottom_bar_opacity"
    private const val KEY_TOPBAR_COMPACT = "topbar_compact"
    private const val KEY_DUAL_PANEL = "dual_panel_enabled"
    private const val KEY_FAB_STYLE = "fab_style"
    private const val KEY_FAB_HIDE_ON_SCROLL = "fab_hide_on_scroll"
    private const val KEY_LIQUID_BLUR = "liquid_blur_intensity"
    private const val KEY_LIQUID_TRANSPARENCY = "liquid_transparency"
    private const val KEY_PURE_BLACK = "pure_black"
    private const val KEY_KEEP_FREE_MB = "keep_free_mb"
    private const val KEY_TRASH_RETENTION_DAYS = "trash_retention_days"
    private const val KEY_SAF_FOLDERS = "saf_folders_json"
    private const val KEY_IS_GRID_VIEW = "is_grid_view"
    private const val KEY_MULTI_TAB = "multi_tab_enabled"
    private const val KEY_SHOW_STORAGE_CARD_TOP = "show_storage_card_top"
    private const val KEY_SHOW_CATEGORY_SHORTCUTS_TOP = "show_category_shortcuts_top"
    private const val KEY_DETAIL_LEVEL = "detail_level"
    private const val KEY_DRAG_TO_SELECT = "drag_to_select_enabled"
    private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
    private const val KEY_APP_LANGUAGE = "app_language"
    private const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates"
    private const val KEY_IGNORED_UPDATE_VERSION = "ignored_update_version"
    private const val KEY_LAST_UPDATE_CHECK_AT = "last_update_check_at"
    private const val KEY_CUSTOM_SHORTCUTS = "custom_shortcuts_json"
    private const val KEY_HIDDEN_BUILTIN_SHORTCUTS = "hidden_builtin_shortcuts_json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var appContext: Context? = null
    private var prefs: SharedPreferences? = null

    private val _settings = MutableStateFlow(AppSettings())

    /** Fluxo reativo com as preferências atuais. */
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val appCtx = context.applicationContext
        appContext = appCtx
        val p = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        _settings.value = AppSettings(
            themeMode = enumOr(AppThemeMode.LIQUID_GLASS) {
                AppThemeMode.valueOf(p.getString(KEY_THEME, null) ?: "")
            },
            materialYou = p.getBoolean(KEY_MATERIAL_YOU, true),
            accent = enumOr(AccentColor.CIANO) {
                AccentColor.valueOf(p.getString(KEY_ACCENT, null) ?: "")
            },
            startupFolder = enumOr(StartupFolder.INTERNAL) {
                StartupFolder.valueOf(p.getString(KEY_STARTUP_FOLDER, null) ?: "")
            },
            startupBehavior = p.getString(KEY_STARTUP_BEHAVIOR, null)?.let { raw ->
                enumOr(StartupBehavior.RESTORE_LAST_SESSION) { StartupBehavior.valueOf(raw) }
            } ?: StartupBehavior.RESTORE_LAST_SESSION,
            showHiddenByDefault = p.getBoolean(KEY_SHOW_HIDDEN, false),
            lastOpenedPath = p.getString(KEY_LAST_PATH, null)?.takeIf { it.isNotBlank() },
            bottomBarOpacity = p.getFloat(KEY_BOTTOM_BAR_OPACITY, 0.85f).coerceIn(0f, 1f),
            topBarCompact = p.getBoolean(KEY_TOPBAR_COMPACT, false),
            dualPanelEnabled = p.getBoolean(KEY_DUAL_PANEL, false),
            fabStyle = enumOr(FabStyle.CAPSULA) {
                FabStyle.valueOf(p.getString(KEY_FAB_STYLE, null) ?: "")
            },
            fabHideOnScroll = p.getBoolean(KEY_FAB_HIDE_ON_SCROLL, false),
            liquidBlurIntensity = p.getFloat(KEY_LIQUID_BLUR, 0.65f).coerceIn(0f, 1f),
            liquidTransparency = p.getFloat(KEY_LIQUID_TRANSPARENCY, 0.55f).coerceIn(0.15f, 0.95f),
            pureBlack = p.getBoolean(KEY_PURE_BLACK, false),
            keepFreeMb = p.getInt(KEY_KEEP_FREE_MB, 512).coerceIn(64, 8192),
            trashRetentionDays = p.getInt(KEY_TRASH_RETENTION_DAYS, 30).coerceIn(1, 365),
            safFolders = decodeSafFolders(p.getString(KEY_SAF_FOLDERS, null)),
            viewModes = ViewModeContext.entries.associateWith { ctx ->
                val raw = p.getString(ctx.prefKey, null)
                when {
                    raw != null -> enumOr(ViewMode.LIST) { ViewMode.valueOf(raw) }
                    ctx == ViewModeContext.STORAGE && p.contains(KEY_IS_GRID_VIEW) ->
                        if (p.getBoolean(KEY_IS_GRID_VIEW, false)) ViewMode.GRID else ViewMode.LIST
                    else -> ViewMode.LIST
                }
            },
            multiTabEnabled = p.getBoolean(KEY_MULTI_TAB, false),
            showStorageCardTop = p.getBoolean(KEY_SHOW_STORAGE_CARD_TOP, false),
            showCategoryShortcutsTop = p.getBoolean(KEY_SHOW_CATEGORY_SHORTCUTS_TOP, false),
            detailLevel = enumOr(DetailLevel.STANDARD) {
                DetailLevel.valueOf(p.getString(KEY_DETAIL_LEVEL, null) ?: "")
            },
            dragToSelectEnabled = p.getBoolean(KEY_DRAG_TO_SELECT, true),
            onboardingCompleted = p.getBoolean(KEY_ONBOARDING_COMPLETED, false),
            appLanguage = p.getString(KEY_APP_LANGUAGE, null)?.lowercase()?.takeIf { it in setOf("pt", "en", "es") },
            autoCheckUpdates = p.getBoolean(KEY_AUTO_CHECK_UPDATES, true),
            ignoredUpdateVersion = p.getString(KEY_IGNORED_UPDATE_VERSION, null)?.takeIf { it.isNotBlank() },
            lastUpdateCheckAt = p.getLong(KEY_LAST_UPDATE_CHECK_AT, 0L),
            customShortcuts = decodeCustomShortcuts(p.getString(KEY_CUSTOM_SHORTCUTS, null)),
            hiddenBuiltinShortcuts = decodeStringSet(p.getString(KEY_HIDDEN_BUILTIN_SHORTCUTS, null)),
        )
        migrateLegacySafStore(appCtx, p)
    }

    /** Migra entradas antigas de `liquidfiles_saf` (`saf_roots`) para `safFolders`. */
    private fun migrateLegacySafStore(context: Context, settingsPrefs: SharedPreferences) {
        val legacyPrefs = context.getSharedPreferences("liquidfiles_saf", Context.MODE_PRIVATE)
        val raw = legacyPrefs.getStringSet("saf_roots", emptySet())
        if (raw.isNullOrEmpty()) return
        val existingUris = _settings.value.safFolders.map { it.uri }.toMutableSet()
        val migrated = _settings.value.safFolders.toMutableList()
        val sep = "\u0001"
        raw.forEach { entry ->
            val parts = entry.split(sep)
            val uriStr = parts.getOrNull(1)?.trim().orEmpty()
            if (uriStr.isNotEmpty() && uriStr !in existingUris) {
                existingUris += uriStr
                val label = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
                    ?: runCatching { DocumentFile.fromTreeUri(context, Uri.parse(uriStr))?.name }.getOrNull()
                    ?: tr("Pasta SAF", "SAF Folder", "Carpeta SAF")
                migrated += SavedSafFolder(
                    uri = uriStr,
                    label = label,
                    addedAt = System.currentTimeMillis(),
                )
            }
        }
        _settings.value = _settings.value.copy(safFolders = migrated)
        settingsPrefs.edit().putString(KEY_SAF_FOLDERS, encodeSafFolders(migrated)).apply()
        legacyPrefs.edit().remove("saf_roots").apply()
    }

    fun setThemeMode(mode: AppThemeMode) = update { copy(themeMode = mode) }

    fun setMaterialYou(enabled: Boolean) = update { copy(materialYou = enabled) }

    fun setAccent(accent: AccentColor) = update { copy(accent = accent) }

    fun setStartupFolder(folder: StartupFolder) {
        update { copy(startupFolder = folder) }
        prefs?.edit()?.putString(KEY_STARTUP_FOLDER, folder.name)?.commit()
    }

    fun setStartupBehavior(behavior: StartupBehavior) {
        update { copy(startupBehavior = behavior) }
        // commit() síncrono + espelho em DataStore para efeito imediato mesmo com force-stop logo após.
        prefs?.edit()?.putString(KEY_STARTUP_BEHAVIOR, behavior.name)?.commit()
        TabsSessionStore.persistStartupBehaviorInDataStore(behavior)
    }

    fun setShowHiddenByDefault(enabled: Boolean) = update { copy(showHiddenByDefault = enabled) }

    fun setBottomBarOpacity(opacity: Float) =
        update { copy(bottomBarOpacity = opacity.coerceIn(0f, 1f)) }

    fun setTopBarCompact(compact: Boolean) = update { copy(topBarCompact = compact) }

    fun setDualPanelEnabled(enabled: Boolean) = update { copy(dualPanelEnabled = enabled) }

    fun setFabStyle(style: FabStyle) = update { copy(fabStyle = style) }

    fun setFabHideOnScroll(hide: Boolean) = update { copy(fabHideOnScroll = hide) }

    fun setLiquidBlurIntensity(intensity: Float) =
        update { copy(liquidBlurIntensity = intensity.coerceIn(0f, 1f)) }

    fun setLiquidTransparency(transparency: Float) =
        update { copy(liquidTransparency = transparency.coerceIn(0.15f, 0.95f)) }

    fun setPureBlack(enabled: Boolean) = update { copy(pureBlack = enabled) }

    fun setKeepFreeMb(megabytes: Int) =
        update { copy(keepFreeMb = megabytes.coerceIn(64, 8192)) }

    fun setTrashRetentionDays(days: Int) =
        update { copy(trashRetentionDays = days.coerceIn(1, 365)) }

    fun setViewMode(context: ViewModeContext, mode: ViewMode) =
        update { copy(viewModes = viewModes + (context to mode)) }

    fun toggleViewMode(context: ViewModeContext) = update {
        val next = if (viewModeFor(context) == ViewMode.GRID) ViewMode.LIST else ViewMode.GRID
        copy(viewModes = viewModes + (context to next))
    }

    fun setMultiTabEnabled(enabled: Boolean) = update { copy(multiTabEnabled = enabled) }

    fun setShowStorageCardTop(enabled: Boolean) = update { copy(showStorageCardTop = enabled) }

    fun setShowCategoryShortcutsTop(enabled: Boolean) =
        update { copy(showCategoryShortcutsTop = enabled) }

    fun setDetailLevel(level: DetailLevel) = update { copy(detailLevel = level) }

    fun setDragToSelectEnabled(enabled: Boolean) = update { copy(dragToSelectEnabled = enabled) }

    fun setOnboardingCompleted(completed: Boolean) = update { copy(onboardingCompleted = completed) }

    fun setAppLanguage(langCode: String?) = update {
        copy(appLanguage = langCode?.lowercase()?.takeIf { it in setOf("pt", "en", "es") })
    }

    fun setAutoCheckUpdates(enabled: Boolean) = update { copy(autoCheckUpdates = enabled) }

    fun setIgnoredUpdateVersion(version: String?) = update {
        copy(ignoredUpdateVersion = version?.trim()?.takeIf { it.isNotEmpty() })
    }

    fun setLastUpdateCheckAt(timestampMs: Long) = update { copy(lastUpdateCheckAt = timestampMs) }

    /** Salva ou atualiza uma pasta SAF conectada (ex.: Termux / Emuladores). */
    fun addSafFolder(uri: String, label: String) {
        val cleanUri = uri.trim()
        if (cleanUri.isEmpty()) return
        val cleanLabel = label.trim().ifEmpty { cleanUri }
        val entry = SavedSafFolder(
            uri = cleanUri,
            label = cleanLabel,
            addedAt = System.currentTimeMillis(),
        )
        update {
            val filtered = safFolders.filterNot { it.uri == cleanUri }
            copy(safFolders = filtered + entry)
        }
    }

    /** Remove uma pasta SAF salva e tenta liberar a permissão persistida no sistema. */
    fun removeSafFolder(uri: String) {
        val cleanUri = uri.trim()
        if (cleanUri.isEmpty()) return
        releasePersistedSafPermission(cleanUri)
        update {
            copy(safFolders = safFolders.filterNot { it.uri == cleanUri })
        }
    }

    fun addCustomShortcut(
        label: String,
        path: String,
        showInTopBar: Boolean = true,
        showInStorageSheet: Boolean = true,
    ) {
        val cleanPath = path.trimEnd('/').ifBlank { "/" }
        val cleanLabel = label.trim().ifBlank {
            cleanPath.substringAfterLast('/').ifBlank { "Pasta" }
        }
        update {
            val idx = customShortcuts.indexOfFirst { it.path == cleanPath }
            val next = if (idx >= 0) {
                customShortcuts.toMutableList().apply {
                    this[idx] = this[idx].copy(
                        label = cleanLabel,
                        showInTopBar = showInTopBar,
                        showInStorageSheet = showInStorageSheet,
                    )
                }
            } else {
                customShortcuts + CustomShortcut(
                    label = cleanLabel,
                    path = cleanPath,
                    showInTopBar = showInTopBar,
                    showInStorageSheet = showInStorageSheet,
                )
            }
            copy(customShortcuts = next)
        }
    }

    fun removeCustomShortcut(id: String) = update {
        copy(customShortcuts = customShortcuts.filterNot { it.id == id })
    }

    fun updateCustomShortcut(shortcut: CustomShortcut) = update {
        copy(customShortcuts = customShortcuts.map { if (it.id == shortcut.id) shortcut else it })
    }

    fun toggleBuiltinShortcut(key: String) = update {
        val next = if (key in hiddenBuiltinShortcuts) {
            hiddenBuiltinShortcuts - key
        } else {
            hiddenBuiltinShortcuts + key
        }
        copy(hiddenBuiltinShortcuts = next)
    }

    /** Registra a última pasta aberta em modo LOCAL (para StartupFolder.LAST_OPENED). */
    fun rememberOpenedPath(path: String) {
        val clean = path.trim().ifEmpty { return }
        if (_settings.value.lastOpenedPath == clean) return
        update { copy(lastOpenedPath = clean) }
        // commit() síncrono: a última pasta precisa estar gravada em disco antes
        // de qualquer morte do processo (apply() é assíncrono e podia se perder).
        prefs?.edit()?.putString(KEY_LAST_PATH, clean)?.commit()
    }

    private fun update(transform: AppSettings.() -> AppSettings) {
        val next = _settings.value.transform()
        _settings.value = next
        val editor = prefs?.edit() ?: return
        editor
            .putString(KEY_THEME, next.themeMode.name)
            .putBoolean(KEY_MATERIAL_YOU, next.materialYou)
            .putString(KEY_ACCENT, next.accent.name)
            .putString(KEY_STARTUP_FOLDER, next.startupFolder.name)
            .putString(KEY_STARTUP_BEHAVIOR, next.startupBehavior.name)
            .putBoolean(KEY_SHOW_HIDDEN, next.showHiddenByDefault)
            .putString(KEY_LAST_PATH, next.lastOpenedPath)
            .putFloat(KEY_BOTTOM_BAR_OPACITY, next.bottomBarOpacity)
            .putBoolean(KEY_TOPBAR_COMPACT, next.topBarCompact)
            .putBoolean(KEY_DUAL_PANEL, next.dualPanelEnabled)
            .putString(KEY_FAB_STYLE, next.fabStyle.name)
            .putBoolean(KEY_FAB_HIDE_ON_SCROLL, next.fabHideOnScroll)
            .putFloat(KEY_LIQUID_BLUR, next.liquidBlurIntensity)
            .putFloat(KEY_LIQUID_TRANSPARENCY, next.liquidTransparency)
            .putBoolean(KEY_PURE_BLACK, next.pureBlack)
            .putInt(KEY_KEEP_FREE_MB, next.keepFreeMb)
            .putInt(KEY_TRASH_RETENTION_DAYS, next.trashRetentionDays)
            .putString(KEY_SAF_FOLDERS, encodeSafFolders(next.safFolders))
            .putBoolean(KEY_MULTI_TAB, next.multiTabEnabled)
            .putBoolean(KEY_SHOW_STORAGE_CARD_TOP, next.showStorageCardTop)
            .putBoolean(KEY_SHOW_CATEGORY_SHORTCUTS_TOP, next.showCategoryShortcutsTop)
            .putString(KEY_DETAIL_LEVEL, next.detailLevel.name)
            .putBoolean(KEY_DRAG_TO_SELECT, next.dragToSelectEnabled)
            .putBoolean(KEY_ONBOARDING_COMPLETED, next.onboardingCompleted)
            .putString(KEY_APP_LANGUAGE, next.appLanguage)
            .putBoolean(KEY_AUTO_CHECK_UPDATES, next.autoCheckUpdates)
            .putString(KEY_IGNORED_UPDATE_VERSION, next.ignoredUpdateVersion)
            .putLong(KEY_LAST_UPDATE_CHECK_AT, next.lastUpdateCheckAt)
            .putString(KEY_CUSTOM_SHORTCUTS, encodeCustomShortcuts(next.customShortcuts))
            .putString(KEY_HIDDEN_BUILTIN_SHORTCUTS, encodeStringSet(next.hiddenBuiltinShortcuts))
        ViewModeContext.entries.forEach { ctx ->
            editor.putString(ctx.prefKey, next.viewModeFor(ctx).name)
        }
        editor.apply()
    }

    private fun decodeSafFolders(raw: String?): List<SavedSafFolder> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<SavedSafFolder>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun encodeSafFolders(folders: List<SavedSafFolder>): String =
        runCatching { json.encodeToString(folders) }.getOrDefault("[]")

    private fun decodeCustomShortcuts(raw: String?): List<CustomShortcut> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<CustomShortcut>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun encodeCustomShortcuts(list: List<CustomShortcut>): String =
        runCatching { json.encodeToString(list) }.getOrDefault("[]")

    private fun decodeStringSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching { json.decodeFromString<Set<String>>(raw) }
            .getOrDefault(emptySet())
    }

    private fun encodeStringSet(set: Set<String>): String =
        runCatching { json.encodeToString(set) }.getOrDefault("[]")

    private fun releasePersistedSafPermission(uriString: String) {
        val resolver = appContext?.contentResolver ?: return
        val parsed = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.releasePersistableUriPermission(parsed, rwFlags) }
            .onFailure {
                runCatching {
                    resolver.releasePersistableUriPermission(parsed, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    resolver.releasePersistableUriPermission(parsed, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }
            }
    }

    private inline fun <reified T : Enum<T>> enumOr(default: T, parse: () -> T): T =
        runCatching(parse).getOrDefault(default)
}