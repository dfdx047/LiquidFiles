// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.network

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/** Dispositivo encontrado na sub-rede Wi-Fi com portas SMB (445) ou FTP (21/2121) abertas. */
data class DiscoveredHost(
    val ip: String,
    val hostname: String,
    val smbOpen: Boolean,
    val ftpPorts: List<Int>,
)

/** Scanner assíncrono em LAN (/24) para descobrir compartilhamentos SMB e servidores FTP. */
object LanScanner {

    fun localWifiIpv4(context: Context): String? {
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val preferred = ifaces
                .sortedByDescending { it.name.startsWith("wlan") }
                .firstNotNullOfOrNull { iface ->
                    if (!iface.isUp || iface.isLoopback) return@firstNotNullOfOrNull null
                    iface.inetAddresses.toList()
                        .filterIsInstance<Inet4Address>()
                        .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                        ?.hostAddress
                }
            if (!preferred.isNullOrBlank()) return preferred
        }
        return runCatching {
            @Suppress("DEPRECATION")
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val ipInt = wm?.connectionInfo?.ipAddress ?: 0
            if (ipInt == 0) null
            else "${ipInt and 0xff}.${ipInt shr 8 and 0xff}.${ipInt shr 16 and 0xff}.${ipInt shr 24 and 0xff}"
        }.getOrNull()
    }

    fun scanSubnet(context: Context): Flow<DiscoveredHost> = channelFlow {
        val localIp = localWifiIpv4(context) ?: return@channelFlow
        val parts = localIp.split('.')
        if (parts.size != 4) return@channelFlow
        val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
        val selfOctet = parts[3].toIntOrNull()
        val semaphore = Semaphore(48)

        coroutineScope {
            for (hostOctet in 1..254) {
                if (hostOctet == selfOctet) continue
                val ip = "$prefix.$hostOctet"
                launch(Dispatchers.IO) {
                    semaphore.withPermit {
                        val smbDef = async { isPortOpen(ip, 445, 250) }
                        val ftp21Def = async { isPortOpen(ip, 21, 250) }
                        val ftp2121Def = async { isPortOpen(ip, 2121, 250) }
                        val smbOpen = smbDef.await()
                        val ftpPorts = buildList {
                            if (ftp21Def.await()) add(21)
                            if (ftp2121Def.await()) add(2121)
                        }
                        if (smbOpen || ftpPorts.isNotEmpty()) {
                            val resolved = runCatching {
                                val name = InetAddress.getByName(ip).hostName
                                if (name.isNullOrBlank() || name == ip) ip else name
                            }.getOrDefault(ip)
                            trySend(
                                DiscoveredHost(
                                    ip = ip,
                                    hostname = resolved,
                                    smbOpen = smbOpen,
                                    ftpPorts = ftpPorts,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean =
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
            }
            true
        }.getOrDefault(false)
}
