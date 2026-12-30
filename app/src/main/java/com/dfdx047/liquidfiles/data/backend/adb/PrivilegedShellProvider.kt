// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.adb

import com.dfdx047.liquidfiles.data.backend.ShellResult
import com.dfdx047.liquidfiles.data.backend.root.RootShell
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * Contrato unificado para provedores de shell/E/S privilegiados (uid 2000 ADB
 * ou uid 0 root): Shizuku/Sui, ADB TCP/TLS direto ou Root (fallback).
 */
interface PrivilegedShellProvider {
    val id: String
    val displayName: String
    fun isAvailable(): Boolean
    suspend fun uid(): Int
    suspend fun exec(cmd: String, timeoutMs: Long = 25_000): ShellResult?
    suspend fun openInputStream(path: String): InputStream?
    suspend fun openOutputStream(path: String, append: Boolean = false): OutputStream?
}

/** Provedor Shizuku / Sui / forks compatíveis via UserService AIDL. */
object ShizukuSuiProvider : PrivilegedShellProvider {
    override val id: String = "shizuku_sui"
    override val displayName: String = "Shizuku / Sui"

    override fun isAvailable(): Boolean = ShizukuManager.isReady()

    override suspend fun uid(): Int = ShizukuManager.privilegedUid()

    override suspend fun exec(cmd: String, timeoutMs: Long): ShellResult? =
        ShizukuManager.exec(cmd, timeoutMs)

    override suspend fun openInputStream(path: String): InputStream? =
        ShizukuManager.openInputStream(path)

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? =
        ShizukuManager.openOutputStream(path, append)
}

/** Fallback via `su --mount-master` quando não há serviço ADB ativo. */
object RootFallbackProvider : PrivilegedShellProvider {
    override val id: String = "root_fallback"
    override val displayName: String = "Root (su)"

    override fun isAvailable(): Boolean = RootShell.isRootActive()

    override suspend fun uid(): Int = if (RootShell.isRootActive()) 0 else -1

    override suspend fun exec(cmd: String, timeoutMs: Long): ShellResult? =
        withContext(Dispatchers.IO) { RootShell.exec(cmd, timeoutMs) }

    override suspend fun openInputStream(path: String): InputStream? =
        withContext(Dispatchers.IO) { RootShell.openReadProcessStream(path) }

    override suspend fun openOutputStream(path: String, append: Boolean): OutputStream? =
        withContext(Dispatchers.IO) { RootShell.openWriteProcessStream(path, append) }
}

/** Seleciona automaticamente o melhor provedor privilegiado disponível. */
object PrivilegedShellRouter {

    fun activeAdbProvider(): PrivilegedShellProvider? = when {
        ShizukuSuiProvider.isAvailable() -> ShizukuSuiProvider
        DirectAdbTcpProvider.isAvailable() -> DirectAdbTcpProvider
        else -> null
    }

    fun bestAvailable(): PrivilegedShellProvider? =
        activeAdbProvider() ?: RootFallbackProvider.takeIf { it.isAvailable() }
}
