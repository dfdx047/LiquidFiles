package com.dfdx047.liquidfiles.data.archive

import android.os.StatFs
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

    /** Limite de tamanho de arquivo do FAT32 (4 GiB). */
    const val FAT32_MAX_FILE_SIZE = 4L * 1024L * 1024L * 1024L

    private const val MB = 1024L * 1024L

    /**
     * Crédito conservador para extração no local: metade do tamanho do
     * arquivo pode ser liberada conforme o motor o consome (encolhimento
     * progressivo / remoção de volumes divididos já processados). O restante
     * precisa caber no volume de destino.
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

        val archiveSize = archiveFile.takeIf { it.isFile }?.length()?.coerceAtLeast(0L) ?: 0L

        val requiredNormalBytes = totalUncompressed
        // No local, o arquivo já vive no volume de destino; conforme a
        // extração progride, parte dele é liberada (encolhimento progressivo).
        val requiredInPlaceBytes = max(
            0L,
            totalUncompressed - archiveSize / INPLACE_SHRINK_CREDIT_DIVISOR,
        )

        val usable = availableBytes - keepFreeBytes
        val canExtractNormal = usable >= requiredNormalBytes
        val canExtractInPlace = usable >= requiredInPlaceBytes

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
            parts += "Há arquivos com mais de 4 GB: mídias FAT32 não aceitam esse tamanho. " +
                "Use exFAT/NTFS ou o armazenamento interno."
        }
        when {
            !canExtractNormal && !canExtractInPlace ->
                parts += "Espaço insuficiente: libere espaço ou escolha outro destino antes de extrair."
            !canExtractNormal && canExtractInPlace ->
                parts += "Sem espaço para extração normal; apenas no local (mesma pasta do arquivo) há espaço suficiente."
        }
        if (isCrossVolume) {
            parts += "O arquivo de origem e o destino estão em volumes diferentes."
        }
        return parts.joinToString(" ").ifEmpty { null }
    }
}