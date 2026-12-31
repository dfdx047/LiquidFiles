// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** App padrão salvo pelo usuário ao escolher "Sempre" no diálogo "Abrir com". */
@Serializable
data class SavedDefaultApp(
    val packageName: String,
    val activityName: String = "",
    val label: String = "",
)

/**
 * Persistência reativa de apps padrão escolhidos com "Sempre" por categoria/MIME
 * (ex.: vídeo, áudio, imagem, PDF).
 */
object DefaultAppStore {

    private const val PREFS_NAME = "liquidfiles_default_apps"
    private const val KEY_MAP = "defaults_json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var prefs: SharedPreferences? = null

    private val _defaults = MutableStateFlow<Map<String, SavedDefaultApp>>(emptyMap())
    val defaults: StateFlow<Map<String, SavedDefaultApp>> = _defaults.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        _defaults.value = decode(p.getString(KEY_MAP, null))
    }

    fun getDefault(categoryKey: String): SavedDefaultApp? = _defaults.value[categoryKey]

    fun setDefault(categoryKey: String, app: SavedDefaultApp) {
        val next = _defaults.value + (categoryKey to app)
        _defaults.value = next
        persist(next)
    }

    fun clearDefault(categoryKey: String) {
        if (categoryKey !in _defaults.value) return
        val next = _defaults.value - categoryKey
        _defaults.value = next
        persist(next)
    }

    fun clearAll() {
        _defaults.value = emptyMap()
        prefs?.edit { remove(KEY_MAP) }
    }

    private fun persist(map: Map<String, SavedDefaultApp>) {
        prefs?.edit { putString(KEY_MAP, encode(map)) }
    }

    internal fun encode(map: Map<String, SavedDefaultApp>): String =
        runCatching { json.encodeToString(map) }.getOrDefault("{}")

    internal fun decode(raw: String?): Map<String, SavedDefaultApp> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, SavedDefaultApp>>(raw) }
            .getOrDefault(emptyMap())
    }
}
