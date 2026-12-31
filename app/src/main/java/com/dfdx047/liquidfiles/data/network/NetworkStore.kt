// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.network

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Armazenamento persistente (SharedPreferences + JSON + StateFlow) das
 * conexões de rede local (SMB / FTP / FTPS) configuradas pelo usuário.
 */
object NetworkStore {

    private const val PREFS_NAME = "liquidfiles_network"
    private const val KEY_SERVERS = "network_servers_json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var prefs: SharedPreferences? = null
    private val _servers = MutableStateFlow<List<NetworkServer>>(emptyList())
    val servers: StateFlow<List<NetworkServer>> = _servers.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        _servers.value = decode(p.getString(KEY_SERVERS, null))
    }

    fun find(context: Context, id: String?): NetworkServer? {
        if (id.isNullOrBlank()) return null
        init(context)
        return _servers.value.firstOrNull { it.id == id }
    }

    @Synchronized
    fun save(context: Context, server: NetworkServer) {
        init(context)
        val current = _servers.value.toMutableList()
        val idx = current.indexOfFirst { it.id == server.id }
        if (idx >= 0) current[idx] = server else current += server
        persist(current)
    }

    @Synchronized
    fun delete(context: Context, id: String) {
        init(context)
        persist(_servers.value.filterNot { it.id == id })
    }

    private fun persist(list: List<NetworkServer>) {
        _servers.value = list
        prefs?.edit()?.putString(KEY_SERVERS, encode(list))?.apply()
    }

    private fun decode(raw: String?): List<NetworkServer> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<NetworkServer>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun encode(list: List<NetworkServer>): String =
        runCatching { json.encodeToString(list) }.getOrDefault("[]")
}
