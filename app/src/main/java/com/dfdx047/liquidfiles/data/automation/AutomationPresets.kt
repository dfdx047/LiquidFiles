// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.automation

import com.dfdx047.liquidfiles.ui.i18n.tr
import java.io.File
import java.util.UUID

/** Regras prontas de 1 toque. Criadas só com gatilho manual: o usuário simula antes de automatizar. */
object AutomationPresets {

    enum class Preset { TELEGRAM_GALLERY, WHATSAPP_GALLERY, CLEAN_DOWNLOAD_APKS }

    private val MEDIA_EXTENSIONS = listOf("jpg", "jpeg", "png", "webp", "gif", "heic", "mp4", "mov", "webm")

    fun label(preset: Preset): String = when (preset) {
        Preset.TELEGRAM_GALLERY -> tr("Telegram → Galeria", "Telegram → Gallery", "Telegram → Galería")
        Preset.WHATSAPP_GALLERY -> tr("WhatsApp → Galeria", "WhatsApp → Gallery", "WhatsApp → Galería")
        Preset.CLEAN_DOWNLOAD_APKS -> tr("Limpar APKs de Downloads", "Clean APKs from Downloads", "Limpiar APKs de Descargas")
    }

    /** Primeira pasta existente entre [candidates] (ou a primeira, se nenhuma existir ainda). */
    private fun firstExisting(root: String, candidates: List<String>): String =
        candidates.map { File(root, it).path }.firstOrNull { File(it).isDirectory }
            ?: File(root, candidates.first()).path

    fun build(preset: Preset, storageRoot: String): AutomationRule {
        val id = UUID.randomUUID().toString()
        return when (preset) {
            // Cópia + Pular: idempotente (rodar de novo não duplica) e não
            // quebra a mídia dentro do app de origem.
            Preset.TELEGRAM_GALLERY -> AutomationRule(
                id = id,
                name = label(preset),
                sourceDir = firstExisting(
                    storageRoot,
                    listOf(
                        "Android/media/org.telegram.messenger/Telegram/Telegram Images",
                        "Telegram/Telegram Images",
                        "Pictures/Telegram",
                    ),
                ),
                extensions = MEDIA_EXTENSIONS,
                action = RuleAction.COPY,
                destDir = File(storageRoot, "Pictures/Telegram").path,
                conflict = ConflictPolicy.SKIP,
            )
            Preset.WHATSAPP_GALLERY -> AutomationRule(
                id = id,
                name = label(preset),
                sourceDir = firstExisting(
                    storageRoot,
                    listOf(
                        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images",
                        "WhatsApp/Media/WhatsApp Images",
                    ),
                ),
                extensions = MEDIA_EXTENSIONS,
                action = RuleAction.COPY,
                destDir = File(storageRoot, "Pictures/WhatsApp").path,
                conflict = ConflictPolicy.SKIP,
            )
            // Vai para a Lixeira (reversível), só APKs com mais de 1 dia.
            Preset.CLEAN_DOWNLOAD_APKS -> AutomationRule(
                id = id,
                name = label(preset),
                sourceDir = File(storageRoot, "Download").path,
                extensions = listOf("apk", "apks", "xapk", "apkm"),
                minAgeHours = 24,
                action = RuleAction.TRASH,
            )
        }
    }
}
