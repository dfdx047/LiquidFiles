package com.dfdx047.liquidfiles.data.archive

/**
 * Ponte JNI para o motor nativo futuro (Rust, empacotado como
 * `libliquidfiles_archive.so`).
 *
 * Etapa 4A: a biblioteca ainda NÃO está empacotada — chamadas aos métodos
 * [external] lançam [UnsatisfiedLinkError]. Por isso:
 *
 * 1. Sempre cheque [isNativeAvailable] antes de delegar ao nativo.
 * 2. Use os wrappers seguros (`listRarEntries`, `extractRar`, `compress`),
 *    que engolem [UnsatisfiedLinkError] e devolvem `null`/`false` em vez de
 *    derrubar o app.
 *
 * Responsabilidades previstas do motor Rust (Etapas futuras):
 * - Suporte a RAR/RAR5 (leitura e, se possível, escrita).
 * - Futuras migrações de formatos lentos na JVM para código nativo.
 */
object NativeArchiveBridge {

    /** Nome da biblioteca futura (será `libliquidfiles_archive.so`). */
    private const val NATIVE_LIB = "liquidfiles_archive"

    @Volatile
    private var loadAttempted = false

    @Volatile
    private var libraryLoaded = false

    /**
     * Tenta carregar a biblioteca Rust uma única vez (thread-safe) e informa
     * se o motor nativo está disponível.
     */
    @Synchronized
    fun isNativeAvailable(): Boolean {
        if (!loadAttempted) {
            loadAttempted = true
            libraryLoaded = runCatching { System.loadLibrary(NATIVE_LIB) }.isSuccess
        }
        return libraryLoaded
    }

    // -------------------------------------------------------------------------
    // Métodos nativos futuros (Rust).
    //
    // As assinaturas usam apenas tipos amigáveis ao JNI (String, primitivos e
    // arrays); conversões para modelos Kotlin acontecem nos wrappers abaixo.
    // Enquanto a `.so` não existir, TODAS lançam UnsatisfiedLinkError — os
    // wrappers cuidam disso.
    // -------------------------------------------------------------------------

    /**
     * Lista as entradas de um arquivo RAR/RAR5 via motor nativo.
     * Retorna entradas serializadas (uma String por entrada) ou `null` em erro.
     */
    external fun nativeListRarEntries(archivePath: String, password: String?): Array<String>?

    /**
     * Extrai um arquivo RAR via motor nativo.
     *
     * @return `true` quando a extração concluiu sem erros.
     */
    external fun nativeExtractRar(
        archivePath: String,
        destDir: String,
        password: String?,
        inPlace: Boolean,
        resumeFromJournal: Boolean,
    ): Boolean

    /**
     * Compacta usando um formato não coberto pelas bibliotecas JVM.
     *
     * @param format nome do formato (ex.: `"rar5"`).
     * @param level nome do nível de compressão (ex.: `"NORMAL"`).
     */
    external fun nativeCompress(
        sourcePaths: Array<String>,
        outputPath: String,
        format: String,
        level: String,
        password: String?,
        deleteSourceAfter: Boolean,
    ): Boolean

    // -------------------------------------------------------------------------
    // Wrappers seguros — nunca vazam UnsatisfiedLinkError para o chamador.
    // -------------------------------------------------------------------------

    /**
     * Lista entradas RAR via motor nativo.
     *
     * @return array de entradas serializadas, ou `null` quando a biblioteca
     *   nativa não está disponível ou a operação falhou.
     */
    fun listRarEntries(archivePath: String, password: String?): Array<String>? =
        runNative { nativeListRarEntries(archivePath, password) }

    /**
     * Extrai RAR via motor nativo.
     *
     * @return `true` apenas quando a biblioteca está disponível E a extração
     *   concluiu; `false` caso contrário.
     */
    fun extractRar(
        archivePath: String,
        destDir: String,
        password: String? = null,
        inPlace: Boolean = false,
        resumeFromJournal: Boolean = false,
    ): Boolean = runNative {
        nativeExtractRar(archivePath, destDir, password, inPlace, resumeFromJournal)
    } ?: false

    /**
     * Compacta via motor nativo.
     *
     * @return `true` apenas quando a biblioteca está disponível E a operação
     *   concluiu; `false` caso contrário.
     */
    fun compress(
        sourcePaths: List<String>,
        outputPath: String,
        format: String,
        level: CompressionLevel,
        password: String? = null,
        deleteSourceAfter: Boolean = false,
    ): Boolean = runNative {
        nativeCompress(
            sourcePaths.toTypedArray(),
            outputPath,
            format,
            level.name,
            password,
            deleteSourceAfter,
        )
    } ?: false

    /** Executa [block] somente com a biblioteca carregada; captura o erro de link. */
    private inline fun <T> runNative(block: () -> T): T? {
        if (!isNativeAvailable()) return null
        return try {
            block()
        } catch (_: UnsatisfiedLinkError) {
            // Biblioteca ausente/parcial: degradação silenciosa (o chamador
            // decide o fallback — ex.: pedir motor JVM ou avisar o usuário).
            null
        }
    }
}