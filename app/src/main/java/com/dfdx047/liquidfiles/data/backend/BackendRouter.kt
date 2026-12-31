// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.dfdx047.liquidfiles.data.backend.adb.AdbFileBackend
import com.dfdx047.liquidfiles.data.backend.adb.PrivilegedShellRouter
import com.dfdx047.liquidfiles.data.backend.root.RootFileBackend
import com.dfdx047.liquidfiles.data.backend.root.RootShell
import com.dfdx047.liquidfiles.data.backend.saf.SafFileBackend
import com.dfdx047.liquidfiles.data.backend.saf.SafStore
import com.dfdx047.liquidfiles.data.cloud.CloudAccountStore
import com.dfdx047.liquidfiles.data.cloud.CloudFileBackend
import com.dfdx047.liquidfiles.data.network.FtpFileBackend
import com.dfdx047.liquidfiles.data.network.NetworkStore
import com.dfdx047.liquidfiles.data.network.SmbFileBackend
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import java.io.File

/**
 * Escolhe o backend adequado para um caminho/mode. A heurística [routeFor]
 * decide automaticamente entre LOCAL, ROOT e SHIZUKU conforme o caminho e a
 * disponibilidade de cada privilégio.
 */
class BackendRouter(private val context: Context) {

    /** Backend para um mode específico; null se o privilégio não estiver ativo. */
    fun backendFor(mode: BackendMode, safRootId: String? = null): FileBackend? = when (mode) {
        BackendMode.LOCAL -> LocalFileBackend()
        BackendMode.ROOT -> RootFileBackend()
        BackendMode.SHIZUKU -> PrivilegedShellRouter.activeAdbProvider()?.let { AdbFileBackend(it) }
        BackendMode.SAF -> {
            val rootId = safRootId?.takeIf { it.isNotBlank() }
            if (rootId == null) {
                null
            } else {
                val stored = SafStore.find(context, rootId)
                if (stored != null) {
                    SafFileBackend(context, Uri.parse(stored.uri), stored.displayName)
                } else {
                    val saved = SettingsRepository.settings.value.safFolders
                        .firstOrNull { it.uri == rootId }
                    val uri = runCatching { Uri.parse(saved?.uri ?: rootId) }.getOrNull()
                    if (uri == null || uri.scheme.isNullOrBlank()) {
                        null
                    } else {
                        val label = saved?.label?.takeIf { it.isNotBlank() }
                            ?: runCatching { DocumentFile.fromTreeUri(context, uri)?.name }
                                .getOrNull()
                                ?.takeIf { it.isNotBlank() }
                            ?: "SAF"
                        SafFileBackend(context, uri, label)
                    }
                }
            }
        }
        BackendMode.SMB -> NetworkStore.find(context, safRootId)?.let { SmbFileBackend(it) }
        BackendMode.FTP -> NetworkStore.find(context, safRootId)?.let { FtpFileBackend(it) }
        BackendMode.CLOUD -> CloudAccountStore.find(context, safRootId)?.let { CloudFileBackend(context, it) }
    }

    /**
     * Heurística automática de roteamento para um caminho:
     *  - /Android/data e /Android/obb → SHIZUKU (se disponível) senão LOCAL
     *  - raiz do sistema /data /system /vendor... → ROOT (se disponível)
     *  - demais → LOCAL
     */
    fun routeFor(path: String): BackendMode {
        val normalized = path.trimEnd('/').ifBlank { "/" }
        val androidDataPrefixes = listOf(
            "/storage/emulated/0/Android/data",
            "/storage/emulated/0/Android/obb",
        )
        if (androidDataPrefixes.any { normalized == it || normalized.startsWith("$it/") }) {
            return when {
                PrivilegedShellRouter.activeAdbProvider() != null -> BackendMode.SHIZUKU
                RootShell.isRootActive() -> BackendMode.ROOT
                else -> BackendMode.LOCAL
            }
        }
        val rootOnly = listOf("/", "/data", "/system", "/vendor", "/proc", "/sys", "/dev", "/sbin")
        if (rootOnly.any { normalized == it } ||
            listOf("/data/", "/system/", "/vendor/", "/proc/", "/sys/").any { normalized.startsWith(it) }
        ) {
            return BackendMode.ROOT
        }
        if (normalized == "/mnt/media_rw" || normalized.startsWith("/mnt/media_rw/")) {
            return if (!File(normalized).canRead() && RootShell.isRootActive()) {
                BackendMode.ROOT
            } else {
                BackendMode.LOCAL
            }
        }
        return BackendMode.LOCAL
    }

    /** Caminho inicial padrão para um mode. */
    fun defaultPathFor(mode: BackendMode, safRootId: String?): String = when (mode) {
        BackendMode.LOCAL -> "/storage/emulated/0"
        BackendMode.ROOT -> "/"
        BackendMode.SHIZUKU -> "/storage/emulated/0/Android/data"
        BackendMode.SAF -> "" // raiz da árvore SAF
        BackendMode.SMB -> NetworkStore.find(context, safRootId)?.initialBrowsePath() ?: ""
        BackendMode.FTP -> NetworkStore.find(context, safRootId)?.initialBrowsePath() ?: "/"
        BackendMode.CLOUD -> "/"
    }
}