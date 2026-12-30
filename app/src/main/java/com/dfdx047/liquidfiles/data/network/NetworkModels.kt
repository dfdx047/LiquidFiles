// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.network

import com.dfdx047.liquidfiles.data.backend.BackendMode
import kotlinx.serialization.Serializable
import java.util.UUID

/** Protocolos de rede local suportados pelo cliente do LiquidFiles. */
@Serializable
enum class NetworkProtocol {
    SMB,
    FTP,
    FTPS,
}

/** Porta padrão sugerida por protocolo. */
fun defaultPortFor(protocol: NetworkProtocol): Int = when (protocol) {
    NetworkProtocol.SMB -> 445
    NetworkProtocol.FTP, NetworkProtocol.FTPS -> 21
}

/** Configuração persistida de um servidor remoto (PC, NAS ou outro aparelho). */
@Serializable
data class NetworkServer(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: NetworkProtocol,
    val host: String,
    val port: Int = defaultPortFor(protocol),
    val shareName: String = "",
    val basePath: String = "",
    val username: String = "",
    val password: String = "",
    val anonymous: Boolean = false,
) {
    fun toBackendMode(): BackendMode = when (protocol) {
        NetworkProtocol.SMB -> BackendMode.SMB
        NetworkProtocol.FTP, NetworkProtocol.FTPS -> BackendMode.FTP
    }

    fun initialBrowsePath(): String = when (protocol) {
        NetworkProtocol.SMB -> basePath.trim().trim('/')
        NetworkProtocol.FTP, NetworkProtocol.FTPS -> {
            val clean = basePath.trim().trim('/')
            if (clean.isEmpty()) "/" else "/$clean"
        }
    }

    fun summarySubtitle(): String {
        val base = "$host:$port"
        return if (protocol == NetworkProtocol.SMB && shareName.isNotBlank()) {
            "$base/${shareName.trim('/')}"
        } else {
            base
        }
    }
}
