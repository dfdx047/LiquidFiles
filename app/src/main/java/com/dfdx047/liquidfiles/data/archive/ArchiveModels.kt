// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.archive

import java.io.File
import java.util.Locale

// ---------------------------------------------------------------------------
// Etapa 4 — Motor de Compressão e Descompactação Avançado
// 4A: contratos do motor + planejamento de espaço (sem implementação ainda).
// ---------------------------------------------------------------------------

/** Formatos suportados pelo motor do LiquidFiles. */
enum class ArchiveFormat(
    /** Extensões de arquivo que identificam o formato (minúsculas, sem ponto). */
    val extensions: List<String>,
    /** Rótulo exibido na UI (ex.: menus de compactação). */
    val label: String,
) {
    ZIP(listOf("zip"), "ZIP"),
    SEVEN_Z(listOf("7z"), "7Z"),
    TAR(listOf("tar"), "TAR"),
    TAR_GZ(listOf("tar.gz", "tgz"), "TAR.GZ"),
    TAR_BZ2(listOf("tar.bz2", "tbz2", "tbz"), "TAR.BZ2"),
    TAR_XZ(listOf("tar.xz", "txz"), "TAR.XZ"),
    TAR_ZST(listOf("tar.zst", "tzst"), "TAR.ZST"),
    TAR_LZ4(listOf("tar.lz4", "tlz4"), "TAR.LZ4"),
    RAR(listOf("rar"), "RAR"),
    /** Arquivo único comprimido (não-TAR): `foto.png.gz` → `foto.png`. */
    GZ(listOf("gz"), "GZ"),
    BZ2(listOf("bz2"), "BZ2"),
    XZ(listOf("xz"), "XZ"),
    ;

    /** Formatos de fluxo único (um arquivo comprimido, sem catálogo de entradas). */
    val isSingleStream: Boolean get() = this == GZ || this == BZ2 || this == XZ

    companion object {

        /** Volumes divididos de ZIP: `.zip` + `.z01`, `.z02` … (multi-volume PKWARE). */
        private val SPLIT_ZIP_SUFFIX = Regex("""\.z\d{2,}$""", RegexOption.IGNORE_CASE)

        /** Extensões indexadas da mais longa para a mais curta (`.tar.gz` vence `.gz`). */
        private val extensionIndex: List<Pair<ArchiveFormat, String>> by lazy {
            entries
                .flatMap { format -> format.extensions.map { format to it } }
                .sortedByDescending { it.second.length }
        }

        /** Detecta o formato pela extensão do nome de arquivo; `null` se desconhecido. */
        fun fromFileName(fileName: String): ArchiveFormat? {
            val lower = fileName.lowercase(Locale.ROOT)
            extensionIndex
                .firstOrNull { (_, ext) -> lower.endsWith(".$ext") }
                ?.let { (format, _) -> return format }
            // ZIP dividido: `.z01`, `.z02` … pertencem ao formato ZIP.
            if (SPLIT_ZIP_SUFFIX.containsMatchIn(lower)) return ZIP
            return null
        }

        /** Detecta o formato pelo caminho do arquivo. */
        fun fromPath(path: String): ArchiveFormat? = fromFileName(File(path).name)
    }
}

/**
 * Intensidade de compressão. [STORE] grava sem comprimir; as demais são
 * mapeadas para os níveis nativos de cada formato (deflate/LZMA2/ZSTD/LZ4)
 * pela implementação do motor (Etapa 4B).
 */
enum class CompressionLevel(val label: String) {
    STORE("Sem compressão (somente armazenamento)"),
    FAST("Rápida"),
    NORMAL("Normal"),
    MAXIMUM("Máxima"),
    ULTRA("Ultra (compressão máxima, mais lenta)"),
}

/** Uma entrada (arquivo ou pasta) dentro de um arquivo compactado. */
data class ArchiveEntryInfo(
    /** Caminho completo da entrada dentro do arquivo (separado por `/`). */
    val path: String,
    /** Nome da entrada (último segmento de [path]). */
    val name: String,
    /** Tamanho descomprimido em bytes (tamanho real em disco). */
    val sizeBytes: Long,
    /** Tamanho ocupado dentro do arquivo (após compressão). */
    val compressedSizeBytes: Long,
    /** `true` quando a entrada é um diretório. */
    val isDirectory: Boolean,
    /** Última modificação (epoch millis; 0 quando desconhecida). */
    val lastModified: Long,
    /** `true` quando o conteúdo da entrada é criptografado (exige senha). */
    val isEncrypted: Boolean,
)

/** Opções para criação de um arquivo compactado. */
data class CompressOptions(
    /** Formato do arquivo gerado. */
    val format: ArchiveFormat,
    /** Intensidade de compressão. */
    val level: CompressionLevel = CompressionLevel.NORMAL,
    /** Senha para criptografar o conteúdo; `null` = sem senha. */
    val password: String? = null,
    /** Criptografar também os nomes das entradas (suportado por ZIP/7Z/RAR). */
    val encryptFileNames: Boolean = false,
    /** Criar um arquivo separado por item selecionado (em vez de um só). */
    val separateArchivePerItem: Boolean = false,
    /** Apagar os arquivos originais após compressão bem-sucedida. */
    val deleteSourceAfter: Boolean = false,
)

/** Opções para extração de um arquivo compactado. */
data class ExtractOptions(
    /** Diretório de destino (caminho absoluto); ignorado quando [inPlace]. */
    val destDir: String,
    /** Senha quando o arquivo é criptografado; `null` quando não há. */
    val password: String? = null,
    /** Extrair na própria pasta do arquivo em vez de [destDir]. */
    val inPlace: Boolean = false,
    /** Verificar a integridade (CRC) antes de gravar qualquer coisa. */
    val verifyFirst: Boolean = true,
    /** Retomar uma extração interrompida usando o arquivo de journal. */
    val resumeFromJournal: Boolean = false,
)

/** Progresso de uma operação longa do motor (listar/verificar/extrair/compactar). */
data class ArchiveProgress(
    /** Entrada atualmente em processamento (`null` quando desconhecida). */
    val currentFile: String?,
    /** Bytes já processados. */
    val bytesProcessed: Long,
    /** Total de bytes da operação (0 quando desconhecido). */
    val totalBytes: Long,
) {
    /** Fração concluída em [0f, 1f]; 0 quando o total é desconhecido. */
    val fraction: Float
        get() = if (totalBytes > 0L) {
            (bytesProcessed.toFloat() / totalBytes).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/** Notifica a UI (ou o chamador) sobre o progresso de operações longas. */
fun interface ArchiveProgressListener {
    fun onProgress(progress: ArchiveProgress)
}

/** Resultado do planejamento de espaço (ver `SpacePlanner`). */
data class SpacePlan(
    /** Espaço livre utilizável no volume de destino (bytes). */
    val availableBytes: Long,
    /** Espaço necessário para extração normal (soma dos tamanhos descomprimidos). */
    val requiredNormalBytes: Long,
    /** Espaço necessário reduzido para extração no local (encolhimento progressivo). */
    val requiredInPlaceBytes: Long,
    /** Margem de segurança configurada nas preferências (`keepFreeMb`, em bytes). */
    val keepFreeBytes: Long,
    /** `true` quando a extração normal cabe no espaço disponível. */
    val canExtractNormal: Boolean,
    /** `true` quando a extração no local cabe no espaço disponível. */
    val canExtractInPlace: Boolean,
    /** `true` quando origem e destino estão em volumes diferentes. */
    val isCrossVolume: Boolean,
    /** `true` quando há entradas acima de 4 GB em armazenamento externo/OTG (risco FAT32). */
    val hasFat32LimitRisk: Boolean,
    /** Aviso para exibir antes da extração; `null` quando não há nada a reportar. */
    val warningMessage: String?,
)