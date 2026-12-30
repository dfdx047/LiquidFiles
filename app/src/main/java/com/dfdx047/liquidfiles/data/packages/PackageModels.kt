// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.packages

import android.graphics.Bitmap

/**
 * Formato de pacote Android suportado pelo inspetor, instalador e empacotador.
 */
enum class PackageKind {
    APK,
    XAPK,
    APKS,
    APKM,
    ;

    companion object {
        /** Identifica o [PackageKind] a partir da extensão do arquivo (case-insensitive). */
        fun fromPath(path: String): PackageKind? {
            val lower = path.lowercase()
            return when {
                lower.endsWith(".apk") -> APK
                lower.endsWith(".xapk") -> XAPK
                lower.endsWith(".apks") -> APKS
                lower.endsWith(".apkm") -> APKM
                else -> null
            }
        }
    }
}

/**
 * Categorias padronizadas de splits de um pacote Android.
 */
object SplitCategory {
    const val BASE = "BASE"
    const val ABI = "ABI"
    const val DPI = "DPI"
    const val LANG = "LANG"
    const val OTHER = "OTHER"
}

/**
 * Descreve um arquivo `.apk` (base ou split de configuração/recurso) dentro do pacote.
 */
data class SplitInfo(
    val fileName: String,
    val sizeBytes: Long,
    val category: String,
    val value: String,
    val isCompatible: Boolean,
    val entryPath: String = fileName,
)

/**
 * Descreve um arquivo de expansão `.obb` empacotado no XAPK/APKS/APKM.
 */
data class ObbInfo(
    val entryPath: String,
    val targetRelativePath: String,
    val sizeBytes: Long,
)

/**
 * Resultado consolidado da inspeção de um pacote Android (`.apk`, `.xapk`, `.apks`, `.apkm`).
 */
data class InspectedPackage(
    val sourcePath: String,
    val kind: PackageKind,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int?,
    val targetSdk: Int?,
    val iconBitmap: Bitmap?,
    val splits: List<SplitInfo>,
    val obbs: List<ObbInfo>,
    val unsupportedAbis: List<String>,
    val hasAbiConflict: Boolean,
)
