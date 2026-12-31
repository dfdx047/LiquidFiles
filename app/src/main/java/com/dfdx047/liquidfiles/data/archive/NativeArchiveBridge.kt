// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.archive

/** Callback invocado na thread chamadora pelo motor nativo (`libliquidfiles_archive.so`). */
interface NativeProgressCallback {
    /** Retorna `false` para cancelar a operação imediatamente. */
    fun onProgress(currentFile: String?, bytesProcessed: Long, totalBytes: Long): Boolean
    fun onEntryDone(entryPath: String)
    fun onError(message: String)
}

/**
 * Ponte JNI para o motor nativo em C++ (`libliquidfiles_archive.so`) usando
 * `libdeflate` com detecção runtime de ARM64 NEON / ARMv8 CRC32 / PMULL e
 * paralelismo multi-core.
 *
 * Sempre cheque [isNativeAvailable] antes de delegar ao nativo; os wrappers
 * abaixo capturam [UnsatisfiedLinkError] para degradação segura ao motor JVM.
 */
object NativeArchiveBridge {

    private const val NATIVE_LIB = "liquidfiles_archive"

    const val RESULT_OK = 0
    const val RESULT_FALLBACK_JVM = 1
    const val RESULT_CANCELLED = 2
    const val RESULT_ERROR = -1

    @Volatile
    private var loadAttempted = false

    @Volatile
    private var libraryLoaded = false

    @Synchronized
    fun isNativeAvailable(): Boolean {
        if (!loadAttempted) {
            loadAttempted = true
            libraryLoaded = runCatching { System.loadLibrary(NATIVE_LIB) }.isSuccess
        }
        return libraryLoaded
    }

    // -------------------------------------------------------------------------
    // JNI C++ (NEON / Multi-core libdeflate + zlib)
    // -------------------------------------------------------------------------

    external fun nativeHardwareInfo(): String?

    external fun nativeExtractZip(
        archivePath: String,
        destDir: String,
        completedEntries: Array<String>?,
        callback: NativeProgressCallback?,
    ): Int

    external fun nativeVerifyZip(
        archivePath: String,
        callback: NativeProgressCallback?,
    ): Int

    external fun nativeCompressZip(
        sourcePaths: Array<String>,
        outputPath: String,
        levelIndex: Int,
        callback: NativeProgressCallback?,
    ): Int

    external fun nativeCrc32(data: ByteArray, len: Int, prevCrc: Long): Long

    external fun nativeCrc32Combine(crc1: Long, crc2: Long, len2: Long): Long

    external fun nativeDeflateBlock(
        input: ByteArray,
        len: Int,
        level: Int,
        isFinal: Boolean,
    ): ByteArray?

    // Legado RAR (ainda não empacotado nesta versão)
    external fun nativeListRarEntries(archivePath: String, password: String?): Array<String>?

    external fun nativeExtractRar(
        archivePath: String,
        destDir: String,
        password: String?,
        inPlace: Boolean,
        resumeFromJournal: Boolean,
    ): Boolean

    external fun nativeCompress(
        sourcePaths: Array<String>,
        outputPath: String,
        format: String,
        level: String,
        password: String?,
        deleteSourceAfter: Boolean,
    ): Boolean

    // -------------------------------------------------------------------------
    // Wrappers seguros
    // -------------------------------------------------------------------------

    fun hardwareInfo(): String? = runNative { nativeHardwareInfo() }

    fun extractZip(
        archivePath: String,
        destDir: String,
        completedEntries: Set<String>,
        callback: NativeProgressCallback,
    ): Int = runNative {
        nativeExtractZip(
            archivePath,
            destDir,
            if (completedEntries.isEmpty()) null else completedEntries.toTypedArray(),
            callback,
        )
    } ?: RESULT_FALLBACK_JVM

    fun verifyZip(
        archivePath: String,
        callback: NativeProgressCallback,
    ): Int = runNative {
        nativeVerifyZip(archivePath, callback)
    } ?: RESULT_FALLBACK_JVM

    fun compressZip(
        sourcePaths: List<String>,
        outputPath: String,
        level: CompressionLevel,
        callback: NativeProgressCallback,
    ): Int = runNative {
        val levelIdx = when (level) {
            CompressionLevel.STORE -> 0
            CompressionLevel.FAST -> 1
            CompressionLevel.NORMAL -> 2
            CompressionLevel.MAXIMUM -> 3
            CompressionLevel.ULTRA -> 4
        }
        nativeCompressZip(sourcePaths.toTypedArray(), outputPath, levelIdx, callback)
    } ?: RESULT_FALLBACK_JVM

    fun crc32(data: ByteArray, len: Int, prevCrc: Long = 0L): Long? =
        runNative { nativeCrc32(data, len, prevCrc) }

    fun crc32Combine(crc1: Long, crc2: Long, len2: Long): Long? =
        runNative { nativeCrc32Combine(crc1, crc2, len2) }

    fun deflateBlock(input: ByteArray, len: Int, level: Int, isFinal: Boolean): ByteArray? =
        runNative { nativeDeflateBlock(input, len, level, isFinal) }

    fun listRarEntries(archivePath: String, password: String?): Array<String>? =
        runNative { nativeListRarEntries(archivePath, password) }

    fun extractRar(
        archivePath: String,
        destDir: String,
        password: String? = null,
        inPlace: Boolean = false,
        resumeFromJournal: Boolean = false,
    ): Boolean = runNative {
        nativeExtractRar(archivePath, destDir, password, inPlace, resumeFromJournal)
    } ?: false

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

    private inline fun <T> runNative(block: () -> T): T? {
        if (!isNativeAvailable()) return null
        return try {
            block()
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }
}
