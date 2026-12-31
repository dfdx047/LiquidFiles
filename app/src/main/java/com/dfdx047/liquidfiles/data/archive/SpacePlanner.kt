// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.archive

import android.os.StatFs
import com.dfdx047.liquidfiles.ui.i18n.tr
import android.system.Os
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import java.io.File
import kotlin.math.max

/**
 * Planejador de espaço para compactação/extração (Etapa 4A).
 *
 * Consulta [StatFs] no volume de destino e a margem `keepFreeMb` de
 * [SettingsRepository] para decidir se a extração cabe no disco, se pode ser
 * feita no local (in-place) e se há riscos associados (volume diferente,
 * limite de 4 GB do FAT32 em mídia externa/OTG).
 */
object SpacePlanner {

    /** Limite máximo de arquivo do FAT32 (4 GiB - 1 byte). */
    const val FAT32_MAX_FILE_SIZE = 0xFFFFFFFFL

    private const val MB = 1024L * 1024L

    /**
     * Crédito conservador para extração no local: parte do espaço ocupado pelo
     * arquivo compactado é liberada conforme o original é truncado/removido no
     * modo In-Place. O maior item individual ainda precisa caber inteiro.
     */
    private const val INPLACE_SHRINK_CREDIT_DIVISOR = 2L

    /**
     * Monta o [SpacePlan] para extrair [entries] de [archivePath] em [destDir].
     *
     * Não lança exceção por falta de espaço — isso é exatamente o que o plano
     * comunica. Falhas de E/S ao consultar StatFs resultam em valores 0 e em
     * avisos no [SpacePlan.warningMessage].
     */
    fun planExtraction(
        archivePath: String,
        destDir: String,
        entries: List<ArchiveEntryInfo>,
    ): SpacePlan {
        val archiveFile = File(archivePath)
        val destFile = File(destDir)

        // O StatFs precisa de um caminho existente: usamos o ancestral mais
        // próximo de destDir (o destino pode ainda não ter sido criado).
        val statBase = nearestExistingAncestor(destFile)
        val destStats = runCatching { StatFs(statBase.path) }.getOrNull()
        val availableBytes = destStats?.let { it.blockSizeLong * it.availableBlocksLong } ?: 0L

        val keepFreeBytes = SettingsRepository.settings.value.keepFreeMb
            .coerceAtLeast(0) * MB

        val totalUncompressed = entries.asSequence()
            .filter { !it.isDirectory }
            .sumOf { it.sizeBytes.coerceAtLeast(0L) }

        val archiveParent = archiveFile.parentFile ?: archiveFile
        val archiveStats = runCatching { StatFs(nearestExistingAncestor(archiveParent).path) }.getOrNull()
        val archiveAvailableBytes = archiveStats?.let { it.blockSizeLong * it.availableBlocksLong } ?: 0L

        val archiveTotalSize = totalArchiveDiskSize(archiveFile)
        val largestEntry = entries.asSequence()
            .filter { !it.isDirectory }
            .maxOfOrNull { it.sizeBytes.coerceAtLeast(0L) } ?: 0L

        val requiredNormalBytes = totalUncompressed
        val requiredInPlaceBytes = max(
            largestEntry,
            totalUncompressed - archiveTotalSize / INPLACE_SHRINK_CREDIT_DIVISOR,
        ).coerceAtLeast(0L)

        val usableDest = availableBytes - keepFreeBytes
        val usableArchive = archiveAvailableBytes - keepFreeBytes
        val canExtractNormal = usableDest >= requiredNormalBytes
        val canExtractInPlace = usableArchive >= requiredInPlaceBytes

        val isCrossVolume = isCrossVolume(archiveFile, destFile, destStats)
        val fat32Risk = hasFat32LimitRisk(destFile, entries)

        return SpacePlan(
            availableBytes = availableBytes,
            requiredNormalBytes = requiredNormalBytes,
            requiredInPlaceBytes = requiredInPlaceBytes,
            keepFreeBytes = keepFreeBytes,
            canExtractNormal = canExtractNormal,
            canExtractInPlace = canExtractInPlace,
            isCrossVolume = isCrossVolume,
            hasFat32LimitRisk = fat32Risk,
            warningMessage = buildWarning(canExtractNormal, canExtractInPlace, isCrossVolume, fat32Risk),
        )
    }

    private fun totalArchiveDiskSize(archiveFile: File): Long {
        var total = archiveFile.takeIf { it.isFile }?.length()?.coerceAtLeast(0L) ?: 0L
        val parent = archiveFile.parentFile ?: return total
        val lowerName = archiveFile.name.lowercase()
        val isZipOrSplit = lowerName.endsWith(".zip") || Regex("""\.z\d{2,}$""").containsMatchIn(lowerName)
        if (!isZipOrSplit) return total
        val baseName = archiveFile.nameWithoutExtension
        val mainZip = File(parent, "$baseName.zip")
        if (mainZip.isFile && mainZip.absolutePath != archiveFile.absolutePath) {
            total += mainZip.length().coerceAtLeast(0L)
        }
        var index = 1
        while (index <= 99) {
            val part = File(parent, "$baseName.z%02d".format(index))
            if (!part.isFile) break
            if (part.absolutePath != archiveFile.absolutePath) {
                total += part.length().coerceAtLeast(0L)
            }
            index++
        }
        return total
    }

    // ------------------------------------------------------------------
    // Detecção de volumes
    // ------------------------------------------------------------------

    /**
     * Compara o dispositivo (`st_dev`) dos pontos de montagem mais próximos
     * de origem e destino. Sem `st_dev` disponível, cai no heuristic de
     * comparar o número total de blocos reportado pelo StatFs.
     */
    private fun isCrossVolume(archiveFile: File, destFile: File, destStats: StatFs?): Boolean {
        val archiveDevice = deviceOf(archiveFile)
        val destDevice = deviceOf(destFile)
        if (archiveDevice != null && destDevice != null) {
            return archiveDevice != destDevice
        }
        val archiveStats = runCatching { StatFs(nearestExistingAncestor(archiveFile).path) }.getOrNull()
            ?: return false
        return archiveStats.blockCountLong != (destStats?.blockCountLong ?: return false)
    }

    /** `st_dev` do ancestral existente mais próximo de [file]; `null` se não obtido. */
    private fun deviceOf(file: File): Long? {
        var candidate = file.absoluteFile
        while (true) {
            val stat = runCatching { Os.stat(candidate.path) }.getOrNull()
            if (stat != null) return stat.st_dev
            val parent = candidate.parentFile ?: return null
            candidate = parent
        }
    }

    /** Ancestral existente mais próximo (inclusive o próprio arquivo), a partir da raiz. */
    private fun nearestExistingAncestor(file: File): File {
        var candidate = file.absoluteFile
        while (!candidate.exists()) {
            val parent = candidate.parentFile ?: return candidate
            candidate = parent
        }
        return candidate
    }

    // ------------------------------------------------------------------
    // Risco FAT32 (limite de 4 GB por arquivo)
    // ------------------------------------------------------------------

    /**
     * Há risco quando o destino é mídia externa/OTG (heurística de caminho:
     * `/storage/<id>` exceto `/storage/emulated`, ou `/mnt/media_rw`) e alguma
     * entrada descomprimida passa de 4 GiB.
     */
    private fun hasFat32LimitRisk(destFile: File, entries: List<ArchiveEntryInfo>): Boolean {
        if (!isExternalStoragePath(destFile.absolutePath)) return false
        return entries.any { !it.isDirectory && it.sizeBytes > FAT32_MAX_FILE_SIZE }
    }

    private fun isExternalStoragePath(path: String): Boolean {
        return (path.startsWith("/storage/") && !path.startsWith("/storage/emulated")) ||
            path.startsWith("/mnt/media_rw/")
    }

    // ------------------------------------------------------------------
    // Avisos
    // ------------------------------------------------------------------

    private fun buildWarning(
        canExtractNormal: Boolean,
        canExtractInPlace: Boolean,
        isCrossVolume: Boolean,
        fat32Risk: Boolean,
    ): String? {
        val parts = mutableListOf<String>()
        if (fat32Risk) {
            parts += tr(
                "Há arquivos com mais de 4 GB: mídias FAT32 não aceitam esse tamanho. Use exFAT/NTFS ou o armazenamento interno.",
                "There are files larger than 4 GB: FAT32 media does not support this size. Use exFAT/NTFS or internal storage.",
                "Hay archivos mayores de 4 GB: los medios FAT32 no admiten ese tamaño. Usa exFAT/NTFS o el almacenamiento interno.",
            )
        }
        when {
            !canExtractNormal && !canExtractInPlace ->
                parts += tr(
                    "Espaço insuficiente: libere espaço ou escolha outro destino antes de extrair.",
                    "Insufficient space: free up space or choose another destination before extracting.",
                    "Espacio insuficiente: libera espacio o elige otro destino antes de extraer.",
                )
            !canExtractNormal && canExtractInPlace ->
                parts += tr(
                    "Sem espaço para extração normal; apenas no local (mesma pasta do arquivo) há espaço suficiente.",
                    "Not enough space for normal extraction; only in-place (same folder as archive) has enough space.",
                    "Sin espacio para extracción normal; solo in-place (misma carpeta del archivo) hay espacio suficiente.",
                )
        }
        if (isCrossVolume) {
            parts += tr(
                "O arquivo de origem e o destino estão em volumes diferentes.",
                "Source archive and destination are on different volumes.",
                "El archivo de origen y el destino están en volúmenes diferentes.",
            )
        }
        return parts.joinToString(" ").ifEmpty { null }
    }
}