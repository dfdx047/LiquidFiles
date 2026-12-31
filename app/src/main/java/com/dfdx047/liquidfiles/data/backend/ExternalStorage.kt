// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.ui.i18n.tr
import java.io.File

/** Volume removível montado (SD Card ou USB OTG). */
data class ExternalVolume(
    val id: String,
    val label: String,
    val path: String?,
    val uuid: String?,
    val isUsbOtg: Boolean,
    val totalBytes: Long,
    val availableBytes: Long,
    val canReadDirect: Boolean,
    val canWriteDirect: Boolean,
    val storageVolume: StorageVolume,
)

/**
 * Detector de volumes externos removíveis (cartão SD e USB OTG) via
 * [StorageManager.getStorageVolumes], resolvendo o caminho real e testando
 * acesso direto de leitura/escrita antes de sugerir fallback SAF.
 */
object ExternalStorage {

    fun listRemovableVolumes(context: Context): List<ExternalVolume> {
        val manager = context.getSystemService(StorageManager::class.java) ?: return emptyList()
        val volumes = runCatching { manager.storageVolumes }.getOrNull() ?: return emptyList()
        val seenIds = mutableSetOf<String>()

        return volumes.mapNotNull { vol ->
            if (!vol.isRemovable || vol.state != Environment.MEDIA_MOUNTED) return@mapNotNull null

            val resolvedPath = resolveVolumePath(vol)
            val uuid = vol.uuid?.takeIf { it.isNotBlank() }
            val id = uuid ?: resolvedPath ?: vol.getDescription(context) ?: return@mapNotNull null
            if (!seenIds.add(id)) return@mapNotNull null

            val dir = resolvedPath?.let { File(it) }
            val canReadDirect = dir != null && dir.isDirectory && dir.canRead() && dir.listFiles() != null
            val canWriteDirect = canReadDirect && dir!!.canWrite()

            val (totalBytes, availableBytes) = if (resolvedPath != null) {
                runCatching {
                    val stat = StatFs(resolvedPath)
                    stat.totalBytes to stat.availableBytes
                }.getOrDefault(0L to 0L)
            } else {
                0L to 0L
            }

            val label = vol.getDescription(context)?.takeIf { it.isNotBlank() }
                ?: uuid
                ?: tr("Armazenamento Externo", "External Storage", "Almacenamiento externo")
            val isUsbOtg = label.contains("usb", ignoreCase = true) ||
                label.contains("otg", ignoreCase = true) ||
                label.contains("drive", ignoreCase = true) ||
                (resolvedPath?.contains("usbotg", ignoreCase = true) == true)

            ExternalVolume(
                id = id,
                label = label,
                path = resolvedPath,
                uuid = uuid,
                isUsbOtg = isUsbOtg,
                totalBytes = totalBytes,
                availableBytes = availableBytes,
                canReadDirect = canReadDirect,
                canWriteDirect = canWriteDirect,
                storageVolume = vol,
            )
        }
    }

    /** Procura uma árvore SAF já salva cujo URI corresponda ao [uuid] do volume. */
    fun findMatchingSafUri(uuid: String?): String? {
        val clean = uuid?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val targetToken = "$clean:"
        return SettingsRepository.settings.value.safFolders
            .firstOrNull { Uri.decode(it.uri).contains(targetToken, ignoreCase = true) }
            ?.uri
    }

    private fun resolveVolumePath(vol: StorageVolume): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val apiDir = runCatching { vol.directory?.absolutePath }.getOrNull()
            if (!apiDir.isNullOrBlank()) return apiDir
        }
        val reflected = runCatching {
            vol.javaClass.getMethod("getPath").invoke(vol) as? String
        }.getOrNull()
        if (!reflected.isNullOrBlank()) return reflected
        return vol.uuid?.takeIf { it.isNotBlank() }?.let { "/storage/$it" }
    }
}
