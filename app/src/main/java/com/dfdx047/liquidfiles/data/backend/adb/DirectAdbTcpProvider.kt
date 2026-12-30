// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.dfdx047.liquidfiles.data.backend.ShellResult
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

enum class DirectAdbStatus {
    DISCONNECTED,
    DISCOVERING,
    CONNECTING,
    PAIRING,
    CONNECTED,
    ERROR,
}

data class DirectAdbState(
    val status: DirectAdbStatus = DirectAdbStatus.DISCONNECTED,
    val host: String = "127.0.0.1",
    val port: Int = 5555,
    val useTls: Boolean = false,
    val uid: Int = -1,
    val discoveredConnectPort: Int? = null,
    val discoveredPairingPort: Int? = null,
    val message: String? = null,
)

/**
 * Provedor ADB TCP/TLS embutido (`127.0.0.1:<porta>`): funciona com Depuração
 * Sem Fio nativa (Android 11+), `adb tcpip 5555`, LADB, Brevent ou Termux ADB,
 * sem depender do app Shizuku estar instalado.
 */
object DirectAdbTcpProvider : PrivilegedShellProvider {

    override val id: String = "direct_adb_tcp"
    override val displayName: String get() = tr("ADB Direto (TCP/TLS)", "Direct ADB (TCP/TLS)", "ADB Directo (TCP/TLS)")

    private const val PREFS = "liquidfiles_adb"
    private const val KEY_HOST = "host"
    private const val KEY_PORT = "port"
    private const val KEY_TLS = "use_tls"

    private var appContext: Context? = null
    private val clientLock = Any()
    @Volatile
    private var client: AdbProtocolClient? = null

    private val _state = MutableStateFlow(DirectAdbState())
    val state: StateFlow<DirectAdbState> = _state.asStateFlow()

    private var connectListener: NsdManager.DiscoveryListener? = null
    private var pairingListener: NsdManager.DiscoveryListener? = null

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedHost = prefs.getString(KEY_HOST, "127.0.0.1") ?: "127.0.0.1"
        val savedPort = prefs.getInt(KEY_PORT, 5555)
        val savedTls = prefs.getBoolean(KEY_TLS, false)
        _state.update {
            if (it.status == DirectAdbStatus.CONNECTED) it
            else it.copy(host = savedHost, port = savedPort, useTls = savedTls)
        }
    }

    override fun isAvailable(): Boolean = _state.value.status == DirectAdbStatus.CONNECTED

    override suspend fun uid(): Int {
        val cached = _state.value.uid
        if (cached >= 0 && isAvailable()) return cached
        val res = exec("id -u", 5_000) ?: return -1
        return res.outText.trim().toIntOrNull() ?: -1
    }

    suspend fun connectLocal(host: String = "127.0.0.1", port: Int = 5555): Result<Int> =
        connectInternal(host.ifBlank { "127.0.0.1" }, port, useTls = false)

    suspend fun connectWireless(host: String = "127.0.0.1", port: Int): Result<Int> =
        connectInternal(host.ifBlank { "127.0.0.1" }, port, useTls = true)

    private suspend fun connectInternal(host: String, port: Int, useTls: Boolean): Result<Int> =
        withContext(Dispatchers.IO) {
            val ctx = appContext ?: return@withContext Result.failure(
                IllegalStateException(tr("Contexto indisponível", "Context unavailable", "Contexto no disponible")),
            )
            _state.update {
                it.copy(
                    status = DirectAdbStatus.CONNECTING,
                    host = host,
                    port = port,
                    useTls = useTls,
                    message = tr("Conectando a $host:$port…", "Connecting to $host:$port…", "Conectando a $host:$port…"),
                )
            }
            runCatching {
                val keys = AdbCryptoKeys.getOrCreate(ctx)
                val newClient = AdbProtocolClient.connect(host, port, useTls, keys)
                val idRes = newClient.execCommand("id -u", 6_000)
                val resolvedUid = idRes?.outText?.trim()?.toIntOrNull() ?: 2000
                synchronized(clientLock) {
                    client?.close()
                    client = newClient
                }
                saveEndpoint(ctx, host, port, useTls)
                _state.update {
                    it.copy(
                        status = DirectAdbStatus.CONNECTED,
                        host = host,
                        port = port,
                        useTls = useTls,
                        uid = resolvedUid,
                        message = tr(
                            "Conectado ($host:$port · uid $resolvedUid)",
                            "Connected ($host:$port · uid $resolvedUid)",
                            "Conectado ($host:$port · uid $resolvedUid)",
                        ),
                    )
                }
                resolvedUid
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        status = DirectAdbStatus.ERROR,
                        uid = -1,
                        message = err.message ?: tr(
                            "Falha ao conectar em $host:$port",
                            "Failed to connect to $host:$port",
                            "Error al conectar con $host:$port",
                        ),
                    )
                }
            }
        }

    suspend fun pairWireless(
        host: String = "127.0.0.1",
        pairingPort: Int,
        pairingCode: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val ctx = appContext ?: return@withContext Result.failure(
            IllegalStateException(tr("Contexto indisponível", "Context unavailable", "Contexto no disponible")),
        )
        val cleanHost = host.ifBlank { "127.0.0.1" }
        _state.update {
            it.copy(
                status = DirectAdbStatus.PAIRING,
                message = tr(
                    "Pareando em $cleanHost:$pairingPort…",
                    "Pairing on $cleanHost:$pairingPort…",
                    "Emparejando en $cleanHost:$pairingPort…",
                ),
            )
        }
        val pairResult = runCatching {
            val keys = AdbCryptoKeys.getOrCreate(ctx)
            AdbWirelessPairing.pair(cleanHost, pairingPort, pairingCode, keys)
        }
        pairResult.onSuccess {
            val discoveredPort = _state.value.discoveredConnectPort
            _state.update {
                it.copy(
                    status = DirectAdbStatus.DISCONNECTED,
                    message = if (discoveredPort != null) {
                        tr(
                            "Pareado! Conectando na porta TLS $discoveredPort…",
                            "Paired! Connecting on TLS port $discoveredPort…",
                            "¡Emparejado! Conectando en el puerto TLS $discoveredPort…",
                        )
                    } else {
                        tr(
                            "Pareado com sucesso! Informe a porta de conexão sem fio para conectar.",
                            "Paired successfully! Enter the wireless connection port to connect.",
                            "¡Emparejado con éxito! Ingresa el puerto de conexión inalámbrica para conectar.",
                        )
                    },
                )
            }
            if (discoveredPort != null) {
                connectWireless(cleanHost, discoveredPort)
            }
        }.onFailure { err ->
            _state.update {
                it.copy(
                    status = DirectAdbStatus.ERROR,
                    message = err.message ?: tr(
                        "Falha no pareamento sem fio",
                        "Wireless pairing failed",
                        "Error en el emparejamiento inalámbrico",
                    ),
                )
            }
        }
        pairResult
    }

    fun disconnect() {
        synchronized(clientLock) {
            client?.close()
            client = null
        }
        _state.update {
            it.copy(
                status = DirectAdbStatus.DISCONNECTED,
                uid = -1,
                message = tr("Desconectado", "Disconnected", "Desconectado"),
            )
        }
    }

    override suspend fun exec(cmd: String, timeoutMs: Long): ShellResult? =
        withContext(Dispatchers.IO) {
            val c = ensureClient() ?: return@withContext null
            val first = runCatching { c.execCommand(cmd, timeoutMs) }.getOrNull()
            if (first != null) return@withContext first

            // Reconecta uma vez caso a conexão TCP tenha caído
            val reconnected = reconnectClient() ?: return@withContext null
            runCatching { reconnected.execCommand(cmd, timeoutMs) }.getOrNull()
        }

    override suspend fun openInputStream(path: String): InputStream? =
        withContext(Dispatchers.IO) {
            val ctx = appContext ?: return@withContext null
            val st = _state.value
            if (st.status != DirectAdbStatus.CONNECTED) return@withContext null
            val keys = runCatching { AdbCryptoKeys.getOrCreate(ctx) }.getOrNull() ?: return@withContext null
            AdbProtocolClient.openReadStream(st.host, st.port, st.useTls, keys, path)
        }

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? =
        withContext(Dispatchers.IO) {
            val ctx = appContext ?: return@withContext null
            val st = _state.value
            if (st.status != DirectAdbStatus.CONNECTED) return@withContext null
            val keys = runCatching { AdbCryptoKeys.getOrCreate(ctx) }.getOrNull() ?: return@withContext null
            AdbProtocolClient.openWriteStream(st.host, st.port, st.useTls, keys, path, append)
        }

    // ------------------------------------------------------------- descoberta mDNS (Android 11+)

    fun startDiscovery() {
        val ctx = appContext ?: return
        val nsd = ctx.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        stopDiscovery()
        if (_state.value.status == DirectAdbStatus.DISCONNECTED) {
            _state.update {
                it.copy(
                    status = DirectAdbStatus.DISCOVERING,
                    message = tr(
                        "Procurando Depuração Sem Fio…",
                        "Searching for Wireless Debugging…",
                        "Buscando Depuración inalámbrica…",
                    ),
                )
            }
        }
        connectListener = createDiscoveryListener(nsd, "_adb-tls-connect._tcp.") { port ->
            _state.update { it.copy(discoveredConnectPort = port) }
        }
        pairingListener = createDiscoveryListener(nsd, "_adb-tls-pairing._tcp.") { port ->
            _state.update { it.copy(discoveredPairingPort = port) }
        }
        runCatching { nsd.discoverServices("_adb-tls-connect._tcp.", NsdManager.PROTOCOL_DNS_SD, connectListener) }
        runCatching { nsd.discoverServices("_adb-tls-pairing._tcp.", NsdManager.PROTOCOL_DNS_SD, pairingListener) }
    }

    fun stopDiscovery() {
        val ctx = appContext ?: return
        val nsd = ctx.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        connectListener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        pairingListener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        connectListener = null
        pairingListener = null
        if (_state.value.status == DirectAdbStatus.DISCOVERING) {
            _state.update { it.copy(status = DirectAdbStatus.DISCONNECTED, message = null) }
        }
    }

    private fun createDiscoveryListener(
        nsd: NsdManager,
        serviceType: String,
        onPortResolved: (Int) -> Unit,
    ): NsdManager.DiscoveryListener = object : NsdManager.DiscoveryListener {
        override fun onStartDiscoveryFailed(type: String?, errorCode: Int) = Unit
        override fun onStopDiscoveryFailed(type: String?, errorCode: Int) = Unit
        override fun onDiscoveryStarted(type: String?) = Unit
        override fun onDiscoveryStopped(type: String?) = Unit
        override fun onServiceLost(serviceInfo: NsdServiceInfo?) = Unit

        override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
            val info = serviceInfo ?: return
            if (info.serviceType?.contains(serviceType.trimEnd('.')) != true) return
            @Suppress("DEPRECATION")
            runCatching {
                nsd.resolveService(
                    info,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(si: NsdServiceInfo?, err: Int) = Unit
                        override fun onServiceResolved(resolved: NsdServiceInfo?) {
                            val port = resolved?.port ?: return
                            if (port > 0) onPortResolved(port)
                        }
                    },
                )
            }
        }
    }

    private fun ensureClient(): AdbProtocolClient? {
        val cur = client
        if (cur != null && cur.isConnected) return cur
        if (_state.value.status != DirectAdbStatus.CONNECTED) return null
        return reconnectClient()
    }

    private fun reconnectClient(): AdbProtocolClient? {
        val ctx = appContext ?: return null
        val st = _state.value
        return synchronized(clientLock) {
            val cur = client
            if (cur != null && cur.isConnected) return@synchronized cur
            runCatching {
                val keys = AdbCryptoKeys.getOrCreate(ctx)
                AdbProtocolClient.connect(st.host, st.port, st.useTls, keys, 8_000)
            }.onSuccess {
                client?.close()
                client = it
            }.onFailure {
                client = null
                _state.update { s ->
                    if (s.status == DirectAdbStatus.CONNECTED) {
                        s.copy(
                            status = DirectAdbStatus.DISCONNECTED,
                            uid = -1,
                            message = tr("Conexão ADB perdida", "ADB connection lost", "Conexión ADB perdida"),
                        )
                    } else s
                }
            }.getOrNull()
        }
    }

    private fun saveEndpoint(ctx: Context, host: String, port: Int, useTls: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_HOST, host)
            .putInt(KEY_PORT, port)
            .putBoolean(KEY_TLS, useTls)
            .apply()
    }
}
