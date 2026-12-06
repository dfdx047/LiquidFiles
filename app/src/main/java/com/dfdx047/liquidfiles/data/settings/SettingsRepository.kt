package com.dfdx047.liquidfiles.data.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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

/** Atalhos rápidos que podem aparecer na barra superior dinâmica. */
enum class TopBarShortcut(val rotulo: String) {
    BUSCA("Busca"),
    ORDENAR("Ordenar"),
    OCULTOS("Ocultos"),
    NOVA_PASTA("Nova Pasta"),
    CONFIGURACOES("Configurações"),
}

/** Aparência do menu flutuante (FAB / barra de ações). */
enum class FabStyle(val rotulo: String, val descricao: String) {
    CAPSULA("Cápsula Flutuante", "Pill translúcida que abre Armazenamentos & Modos."),
    BARRA_BASE("Barra Acoplada na Base", "Barra de ações fixa grudada na base da tela."),
    FAB_CIRCULAR("Botão Circular Expansível", "FAB que expande os atalhos sob demanda."),
}

/** Preferências do app (estado imutável publicado pelo repository). */
data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.LIQUID_GLASS,
    val materialYou: Boolean = true,
    val accent: AccentColor = AccentColor.CIANO,
    val startupFolder: StartupFolder = StartupFolder.INTERNAL,
    val showHiddenByDefault: Boolean = false,
    val lastOpenedPath: String? = null,
    // ------------------------------------------------------------ UI/UX (Fase 4)
    /** Opacidade da barra inferior/painéis flutuantes (35%–100%). */
    val bottomBarOpacity: Float = 0.85f,
    /** Atalhos visíveis na barra superior dinâmica. */
    val topBarShortcuts: Set<TopBarShortcut> = TopBarShortcut.entries.toSet(),
    /** Barra superior em modo compacto (menos padding/altura). */
    val topBarCompact: Boolean = false,
    /** Abrir o app já com 2 abas (Interno + Downloads). */
    val dualTabStartup: Boolean = false,
    /** Painel duplo lado a lado em modo horizontal/tablet. */
    val dualPanelEnabled: Boolean = false,
    /** Aparência do menu flutuante (FAB / barra de ações). */
    val fabStyle: FabStyle = FabStyle.CAPSULA,
    /** Esconder o menu flutuante ao rolar para baixo. */
    val fabHideOnScroll: Boolean = false,
)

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
    private const val KEY_SHOW_HIDDEN = "show_hidden_default"
    private const val KEY_LAST_PATH = "last_opened_path"
    private const val KEY_BOTTOM_BAR_OPACITY = "bottom_bar_opacity"
    private const val KEY_TOPBAR_SHORTCUTS = "topbar_shortcuts"
    private const val KEY_TOPBAR_COMPACT = "topbar_compact"
    private const val KEY_DUAL_TAB_STARTUP = "dual_tab_startup"
    private const val KEY_DUAL_PANEL = "dual_panel_enabled"
    private const val KEY_FAB_STYLE = "fab_style"
    private const val KEY_FAB_HIDE_ON_SCROLL = "fab_hide_on_scroll"

    private var prefs: SharedPreferences? = null

    private val _settings = MutableStateFlow(AppSettings())

    /** Fluxo reativo com as preferências atuais. */
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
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
            showHiddenByDefault = p.getBoolean(KEY_SHOW_HIDDEN, false),
            lastOpenedPath = p.getString(KEY_LAST_PATH, null)?.takeIf { it.isNotBlank() },
            bottomBarOpacity = p.getFloat(KEY_BOTTOM_BAR_OPACITY, 0.85f).coerceIn(0.35f, 1f),
            topBarShortcuts = p.getStringSet(KEY_TOPBAR_SHORTCUTS, null)
                ?.mapNotNull { name -> runCatching { TopBarShortcut.valueOf(name) }.getOrNull() }
                ?.toSet()
                ?: TopBarShortcut.entries.toSet(),
            topBarCompact = p.getBoolean(KEY_TOPBAR_COMPACT, false),
            dualTabStartup = p.getBoolean(KEY_DUAL_TAB_STARTUP, false),
            dualPanelEnabled = p.getBoolean(KEY_DUAL_PANEL, false),
            fabStyle = enumOr(FabStyle.CAPSULA) {
                FabStyle.valueOf(p.getString(KEY_FAB_STYLE, null) ?: "")
            },
            fabHideOnScroll = p.getBoolean(KEY_FAB_HIDE_ON_SCROLL, false),
        )
    }

    fun setThemeMode(mode: AppThemeMode) = update { copy(themeMode = mode) }

    fun setMaterialYou(enabled: Boolean) = update { copy(materialYou = enabled) }

    fun setAccent(accent: AccentColor) = update { copy(accent = accent) }

    fun setStartupFolder(folder: StartupFolder) = update { copy(startupFolder = folder) }

    fun setShowHiddenByDefault(enabled: Boolean) = update { copy(showHiddenByDefault = enabled) }

    fun setBottomBarOpacity(opacity: Float) =
        update { copy(bottomBarOpacity = opacity.coerceIn(0.35f, 1f)) }

    fun setTopBarShortcut(shortcut: TopBarShortcut, enabled: Boolean) = update {
        val next = if (enabled) topBarShortcuts + shortcut else topBarShortcuts - shortcut
        copy(topBarShortcuts = next)
    }

    fun setTopBarCompact(compact: Boolean) = update { copy(topBarCompact = compact) }

    fun setDualTabStartup(enabled: Boolean) = update { copy(dualTabStartup = enabled) }

    fun setDualPanelEnabled(enabled: Boolean) = update { copy(dualPanelEnabled = enabled) }

    fun setFabStyle(style: FabStyle) = update { copy(fabStyle = style) }

    fun setFabHideOnScroll(hide: Boolean) = update { copy(fabHideOnScroll = hide) }

    /** Registra a última pasta aberta em modo LOCAL (para StartupFolder.LAST_OPENED). */
    fun rememberOpenedPath(path: String) {
        val clean = path.trim().ifEmpty { return }
        if (_settings.value.lastOpenedPath == clean) return
        update { copy(lastOpenedPath = clean) }
    }

    private fun update(transform: AppSettings.() -> AppSettings) {
        val next = _settings.value.transform()
        _settings.value = next
        prefs?.edit()
            ?.putString(KEY_THEME, next.themeMode.name)
            ?.putBoolean(KEY_MATERIAL_YOU, next.materialYou)
            ?.putString(KEY_ACCENT, next.accent.name)
            ?.putString(KEY_STARTUP_FOLDER, next.startupFolder.name)
            ?.putBoolean(KEY_SHOW_HIDDEN, next.showHiddenByDefault)
            ?.putString(KEY_LAST_PATH, next.lastOpenedPath)
            ?.putFloat(KEY_BOTTOM_BAR_OPACITY, next.bottomBarOpacity)
            ?.putStringSet(KEY_TOPBAR_SHORTCUTS, next.topBarShortcuts.map { it.name }.toSet())
            ?.putBoolean(KEY_TOPBAR_COMPACT, next.topBarCompact)
            ?.putBoolean(KEY_DUAL_TAB_STARTUP, next.dualTabStartup)
            ?.putBoolean(KEY_DUAL_PANEL, next.dualPanelEnabled)
            ?.putString(KEY_FAB_STYLE, next.fabStyle.name)
            ?.putBoolean(KEY_FAB_HIDE_ON_SCROLL, next.fabHideOnScroll)
            ?.apply()
    }

    private inline fun <reified T : Enum<T>> enumOr(default: T, parse: () -> T): T =
        runCatching(parse).getOrDefault(default)
}