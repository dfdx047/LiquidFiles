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

/** Paleta de cor de destaque do tema Sólido (Material You desligado). */
enum class AccentColor(val rotulo: String, val corHex: Long) {
    CIANO("Ciano", 0xFF22D3EE),
    AZUL_ELETTRICO("Azul Elétrico", 0xFF3B82F6),
    ROXO("Roxo", 0xFF8B5CF6),
    VERDE_ESMERALDA("Verde Esmeralda", 0xFF10B981),
    LARANJA("Laranja", 0xFFF97316),
    VERMELHO("Vermelho", 0xFFEF4444),
    ROSA("Rosa", 0xFFEC4899),
}

/** Preferências do app (estado imutável publicado pelo repository). */
data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.LIQUID_GLASS,
    val materialYou: Boolean = true,
    val accent: AccentColor = AccentColor.CIANO,
    val startupFolder: StartupFolder = StartupFolder.INTERNAL,
    val showHiddenByDefault: Boolean = false,
    val lastOpenedPath: String? = null,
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
        )
    }

    fun setThemeMode(mode: AppThemeMode) = update { copy(themeMode = mode) }

    fun setMaterialYou(enabled: Boolean) = update { copy(materialYou = enabled) }

    fun setAccent(accent: AccentColor) = update { copy(accent = accent) }

    fun setStartupFolder(folder: StartupFolder) = update { copy(startupFolder = folder) }

    fun setShowHiddenByDefault(enabled: Boolean) = update { copy(showHiddenByDefault = enabled) }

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
            ?.apply()
    }

    private inline fun <reified T : Enum<T>> enumOr(default: T, parse: () -> T): T =
        runCatching(parse).getOrDefault(default)
}