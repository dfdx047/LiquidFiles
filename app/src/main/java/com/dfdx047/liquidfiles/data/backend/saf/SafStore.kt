// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.saf

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.ui.i18n.tr

data class SafRoot(val id: String, val uri: String, val displayName: String)

/**
 * Fachada unificada de pastas SAF sobre [SettingsRepository.settings] (fonte
 * única de verdade, com liberação de permissão persistida em [remove]).
 */
object SafStore {

    fun roots(context: Context): List<SafRoot> {
        SettingsRepository.init(context)
        return SettingsRepository.settings.value.safFolders
            .map { SafRoot(id = it.uri, uri = it.uri, displayName = it.label) }
            .sortedBy { it.displayName.lowercase() }
    }

    fun add(context: Context, uri: Uri, displayName: String?) {
        SettingsRepository.init(context)
        val name = displayName?.ifBlank { null }
            ?: runCatching { DocumentFile.fromTreeUri(context, uri)?.name }.getOrNull()?.ifBlank { null }
            ?: fallbackName(uri)
        SettingsRepository.addSafFolder(uri.toString(), name)
    }

    fun remove(context: Context, id: String) {
        SettingsRepository.init(context)
        SettingsRepository.removeSafFolder(id)
    }

    fun find(context: Context, id: String): SafRoot? = roots(context).firstOrNull { it.id == id }

    private fun fallbackName(uri: Uri): String =
        Uri.decode(uri.lastPathSegment.orEmpty())
            .substringAfterLast(':')
            .substringAfterLast('/')
            .ifBlank { tr("Pasta SAF", "SAF Folder", "Carpeta SAF") }
}
