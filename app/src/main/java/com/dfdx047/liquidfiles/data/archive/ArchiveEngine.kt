// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.archive

/**
 * Contrato do motor de arquivos compactados (Etapa 4).
 *
 * A Etapa 4A define apenas o contrato; a implementação JVM (zip4j para ZIP
 * com Split-ZIP e AES-256; commons-compress + xz para 7z/TAR/GZIP/BZIP2;
 * lz4-java para `.tar.lz4`) chega na Etapa 4B. RAR e formatos futuros serão
 * delegados a [NativeArchiveBridge] (motor em Rust, `.so`).
 *
 * Regras para implementações:
 * - Todas as operações são bloqueantes e devem ser chamadas dentro de
 *   `withContext(Dispatchers.IO)` (ou equivalente); nunca na main thread.
 * - [onProgress] é opcional e pode ser chamado de qualquer thread; a UI
 *   cuidará do marshalling.
 * - Falhas de senha/integridade devem resultar em exceção, não em retorno
 *   silencioso.
 */
interface ArchiveEngine {

    /** Formatos que esta implementação consegue ler/escrever. */
    val supportedFormats: Set<ArchiveFormat>

    /**
     * Lista as entradas do arquivo sem extrair nada.
     *
     * @param archivePath caminho absoluto do arquivo compactado.
     * @param password senha quando o arquivo é criptografado; `null` caso contrário.
     * @throws SecurityException quando a senha é necessária/inválida.
     * @throws java.io.IOException quando o arquivo não pode ser lido.
     */
    suspend fun listEntries(
        archivePath: String,
        password: String? = null,
    ): List<ArchiveEntryInfo>

    /**
     * Verifica a integridade (CRC/checksum) do arquivo sem gravar nada.
     *
     * @return `true` quando o arquivo está íntegro.
     * @throws SecurityException quando a senha é necessária/inválida.
     */
    suspend fun verifyArchive(
        archivePath: String,
        password: String? = null,
        onProgress: ArchiveProgressListener? = null,
    ): Boolean

    /**
     * Extrai o arquivo conforme [options].
     *
     * - [ExtractOptions.inPlace] extrai na pasta do próprio arquivo.
     * - [ExtractOptions.verifyFirst] verifica integridade antes de gravar.
     * - [ExtractOptions.resumeFromJournal] retoma extração interrompida.
     *
     * @throws SecurityException quando a senha é necessária/inválida.
     * @throws java.io.IOException em falha de E/S ou espaço insuficiente.
     */
    suspend fun extract(
        archivePath: String,
        options: ExtractOptions,
        onProgress: ArchiveProgressListener? = null,
    )

    /**
     * Compacta [sourcePaths] (arquivos e/ou pastas) em [outputPath] conforme
     * [options]. Quando `separateArchivePerItem`, um arquivo é criado por
     * item (sufixos `.001`, `.002`… ou nome do item + extensão).
     *
     * @throws IllegalArgumentException quando [options.format] não é suportado.
     * @throws java.io.IOException em falha de E/S.
     */
    suspend fun compress(
        sourcePaths: List<String>,
        outputPath: String,
        options: CompressOptions,
        onProgress: ArchiveProgressListener? = null,
    )
}