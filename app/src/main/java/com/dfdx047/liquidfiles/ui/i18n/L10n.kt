// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.ui.i18n

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.dfdx047.liquidfiles.data.apps.AppFilter
import com.dfdx047.liquidfiles.data.apps.LibraryCategory
import com.dfdx047.liquidfiles.data.apps.LibrarySortBy
import com.dfdx047.liquidfiles.data.archive.CompressionLevel
import com.dfdx047.liquidfiles.data.settings.AccentColor
import com.dfdx047.liquidfiles.data.settings.AppThemeMode
import com.dfdx047.liquidfiles.data.settings.DetailLevel
import com.dfdx047.liquidfiles.data.settings.FabStyle
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.data.settings.StartupFolder
import com.dfdx047.liquidfiles.data.tasks.TaskStatus
import com.dfdx047.liquidfiles.data.tasks.TaskType
import java.util.Locale

enum class AppLang { PT, EN, ES }

/** Identificação centralizada de idioma com fallback global garantido para Inglês (`en`). */
object AppLanguage {
    fun resolve(context: Context? = null): String {
        val override = SettingsRepository.settings.value.appLanguage
        if (override == "pt" || override == "es" || override == "en") return override
        val locale = context?.resources?.configuration?.locales?.takeIf { !it.isEmpty }?.get(0)
            ?: Locale.getDefault()
        val lang = locale.language.lowercase(Locale.ROOT)
        return when {
            lang.startsWith("pt") -> "pt"
            lang.startsWith("es") -> "es"
            else -> "en"
        }
    }

    fun resolveLang(context: Context? = null): AppLang = when (resolve(context)) {
        "pt" -> AppLang.PT
        "es" -> AppLang.ES
        else -> AppLang.EN
    }
}

fun AppLang.code(): String = when (this) {
    AppLang.PT -> "pt"
    AppLang.ES -> "es"
    AppLang.EN -> "en"
}

fun currentAppLang(locale: Locale = Locale.getDefault()): AppLang {
    when (SettingsRepository.settings.value.appLanguage) {
        "pt" -> return AppLang.PT
        "es" -> return AppLang.ES
        "en" -> return AppLang.EN
    }
    val lang = locale.language.lowercase(Locale.ROOT)
    return when {
        lang.startsWith("pt") -> AppLang.PT
        lang.startsWith("es") -> AppLang.ES
        else -> AppLang.EN
    }
}

val LocalAppLang = staticCompositionLocalOf { AppLang.EN }

fun tr(pt: String, en: String, es: String, lang: AppLang = currentAppLang()): String = when (lang) {
    AppLang.PT -> pt
    AppLang.EN -> en
    AppLang.ES -> es
}

@Composable
fun s(pt: String, en: String, es: String): String =
    tr(pt, en, es, LocalAppLang.current)

/** Carrega uma string do XML (`values/`, `values-pt/`, `values-es/`) respeitando o idioma ativo no app. */
@SuppressLint("AppBundleLocaleChanges")
fun Context.xmlString(@StringRes id: Int, vararg args: Any, lang: AppLang = AppLanguage.resolveLang(this)): String {
    val locale = when (lang) {
        AppLang.PT -> Locale("pt", "BR")
        AppLang.ES -> Locale("es")
        AppLang.EN -> Locale.ENGLISH
    }
    val res = runCatching {
        val cfg = Configuration(resources.configuration)
        cfg.setLocale(locale)
        createConfigurationContext(cfg).resources
    }.getOrElse { resources }
    return if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
}

@Composable
fun xmlString(@StringRes id: Int, vararg args: Any): String {
    val context = LocalContext.current
    val lang = LocalAppLang.current
    return remember(id, lang, args.contentHashCode()) {
        context.xmlString(id, *args, lang = lang)
    }
}

fun AppThemeMode.localizedLabel(lang: AppLang): String = when (this) {
    AppThemeMode.LIQUID_GLASS -> "Liquid Glass"
    AppThemeMode.SOLID -> tr("Sólido", "Solid", "Sólido", lang)
    AppThemeMode.SYNTHWAVE -> "Synthwave"
}

fun AccentColor.localizedLabel(lang: AppLang): String = when (this) {
    AccentColor.CIANO -> tr("Ciano", "Cyan", "Cian", lang)
    AccentColor.AZUL_ELETTRICO -> tr("Azul Elétrico", "Electric Blue", "Azul Eléctrico", lang)
    AccentColor.ROXO -> tr("Roxo", "Purple", "Púrpura", lang)
    AccentColor.VERDE_ESMERALDA -> tr("Verde Esmeralda", "Emerald Green", "Verde Esmeralda", lang)
    AccentColor.LARANJA -> tr("Laranja", "Orange", "Naranja", lang)
    AccentColor.VERMELHO -> tr("Vermelho", "Red", "Rojo", lang)
    AccentColor.ROSA -> tr("Rosa", "Pink", "Rosa", lang)
}

fun FabStyle.localizedLabel(lang: AppLang): String = when (this) {
    FabStyle.CAPSULA -> tr("Cápsula Flutuante", "Floating Pill", "Cápsula Flotante", lang)
    FabStyle.BARRA_BASE -> tr("Barra Acoplada na Base", "Docked Bottom Bar", "Barra Inferior Fija", lang)
    FabStyle.FAB_CIRCULAR -> tr("Botão Circular Expansível", "Expandable FAB", "Botón Circular Expandible", lang)
}

fun FabStyle.localizedDescription(lang: AppLang): String = when (this) {
    FabStyle.CAPSULA -> tr(
        "Pill translúcida que abre Armazenamentos & Modos.",
        "Translucent pill that opens Storage & Modes.",
        "Píldora translúcida que abre Almacenamiento y Modos.",
        lang,
    )
    FabStyle.BARRA_BASE -> tr(
        "Barra de ações fixa grudada na base da tela.",
        "Action bar pinned to the bottom of the screen.",
        "Barra de acciones fija en la parte inferior.",
        lang,
    )
    FabStyle.FAB_CIRCULAR -> tr(
        "FAB que expande os atalhos sob demanda.",
        "Circular FAB that expands shortcuts on demand.",
        "Botón circular que despliega accesos directos.",
        lang,
    )
}

fun StartupFolder.localizedLabel(lang: AppLang): String = when (this) {
    StartupFolder.INTERNAL -> tr("Armazenamento Interno", "Internal Storage", "Almacenamiento Interno", lang)
    StartupFolder.DOWNLOADS -> tr("Downloads", "Downloads", "Descargas", lang)
    StartupFolder.LAST_OPENED -> tr("Última pasta aberta", "Last opened folder", "Última carpeta abierta", lang)
}

fun DetailLevel.localizedLabel(lang: AppLang): String = when (this) {
    DetailLevel.MINIMAL -> tr("Mínimo", "Minimal", "Mínimo", lang)
    DetailLevel.STANDARD -> tr("Padrão", "Standard", "Estándar", lang)
    DetailLevel.FULL -> tr("Completo", "Full", "Completo", lang)
}

fun DetailLevel.localizedShortLabel(lang: AppLang): String = when (this) {
    DetailLevel.MINIMAL -> tr("Mín.", "Min", "Mín.", lang)
    DetailLevel.STANDARD -> tr("Padrão", "Std", "Est.", lang)
    DetailLevel.FULL -> tr("Compl.", "Full", "Compl.", lang)
}

fun DetailLevel.localizedDescription(lang: AppLang): String = when (this) {
    DetailLevel.MINIMAL -> tr(
        "Apenas ícone e nome do arquivo.",
        "Icon and filename only.",
        "Solo icono y nombre de archivo.",
        lang,
    )
    DetailLevel.STANDARD -> tr(
        "Nome, tamanho e data de modificação.",
        "Name, size, and modification date.",
        "Nombre, tamaño y fecha de modificación.",
        lang,
    )
    DetailLevel.FULL -> tr(
        "Nome, tamanho, data, tipo, permissões e caminho.",
        "Name, size, date, type, permissions, and path.",
        "Nombre, tamaño, fecha, tipo, permisos y ruta.",
        lang,
    )
}

fun CompressionLevel.localizedLabel(lang: AppLang): String = when (this) {
    CompressionLevel.STORE -> tr("Sem compressão (somente armazenamento)", "Store only (no compression)", "Sin compresión (solo almacenamiento)", lang)
    CompressionLevel.FAST -> tr("Rápida", "Fast", "Rápida", lang)
    CompressionLevel.NORMAL -> tr("Normal", "Normal", "Normal", lang)
    CompressionLevel.MAXIMUM -> tr("Máxima", "Maximum", "Máxima", lang)
    CompressionLevel.ULTRA -> tr("Ultra (compressão máxima, mais lenta)", "Ultra (maximum compression, slower)", "Ultra (compresión máxima, más lenta)", lang)
}

fun CompressionLevel.localizedShortLabel(lang: AppLang): String = when (this) {
    CompressionLevel.STORE -> tr("Store", "Store", "Store", lang)
    CompressionLevel.FAST -> tr("Rápida", "Fast", "Rápida", lang)
    CompressionLevel.NORMAL -> "Normal"
    CompressionLevel.MAXIMUM -> tr("Máxima", "Max", "Máxima", lang)
    CompressionLevel.ULTRA -> "Ultra"
}

fun AppFilter.localizedLabel(lang: AppLang): String = when (this) {
    AppFilter.USER -> tr("Usuário", "User", "Usuario", lang)
    AppFilter.SYSTEM -> tr("Sistema", "System", "Sistema", lang)
    AppFilter.ALL -> tr("Todos", "All", "Todos", lang)
}

fun LibraryCategory.localizedLabel(lang: AppLang): String = when (this) {
    LibraryCategory.APPS -> "Apps"
    LibraryCategory.IMAGES -> tr("Imagens", "Images", "Imágenes", lang)
    LibraryCategory.VIDEOS -> tr("Vídeos", "Videos", "Videos", lang)
    LibraryCategory.DOCUMENTS -> tr("Documentos", "Documents", "Documentos", lang)
}

fun LibrarySortBy.localizedLabel(lang: AppLang): String = when (this) {
    LibrarySortBy.DATE -> tr("Data", "Date", "Fecha", lang)
    LibrarySortBy.NAME -> tr("Nome", "Name", "Nombre", lang)
    LibrarySortBy.SIZE -> tr("Tamanho", "Size", "Tamaño", lang)
}

fun TaskType.localizedLabel(lang: AppLang): String = when (this) {
    TaskType.COPY -> tr("Copiar", "Copy", "Copiar", lang)
    TaskType.MOVE -> tr("Mover", "Move", "Mover", lang)
    TaskType.DELETE -> tr("Excluir", "Delete", "Eliminar", lang)
    TaskType.EXTRACT -> tr("Extrair", "Extract", "Extraer", lang)
    TaskType.COMPRESS -> tr("Compactar", "Compress", "Comprimir", lang)
    TaskType.BACKUP_APPS -> tr("Backup de App", "App Backup", "Copia de App", lang)
    TaskType.UNINSTALL_APPS -> tr("Desinstalar", "Uninstall", "Desinstalar", lang)
    TaskType.CLEAR_CACHE_APPS -> tr("Limpar cache", "Clear cache", "Limpiar caché", lang)
}

fun TaskStatus.localizedLabel(lang: AppLang): String = when (this) {
    TaskStatus.QUEUED -> tr("Na fila", "Queued", "En cola", lang)
    TaskStatus.RUNNING -> tr("Em andamento", "Running", "En curso", lang)
    TaskStatus.PAUSED -> tr("Pausada", "Paused", "Pausada", lang)
    TaskStatus.WAITING_CONFLICT -> tr("Conflito pendente", "Conflict pending", "Conflicto pendiente", lang)
    TaskStatus.COMPLETED -> tr("Concluída", "Completed", "Completada", lang)
    TaskStatus.FAILED -> tr("Falhou", "Failed", "Error", lang)
    TaskStatus.CANCELLED -> tr("Cancelada", "Cancelled", "Cancelada", lang)
}
