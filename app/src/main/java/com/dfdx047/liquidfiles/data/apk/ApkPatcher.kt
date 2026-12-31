// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.apk

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ApkPatchResult(
    val outputFile: File,
    val packageName: String,
    val authority: String? = null,
)

/**
 * Ferramentas completas para manipulação de APKs no dispositivo:
 *  - Ler informações de `AndroidManifest.xml`
 *  - Assinar APK (re-alinhado zipalign 4B / 16KB + v1/v2/v3 via `apksig`)
 *  - Clonar APK (novo `package`, `authorities`, permissões e rótulo)
 *  - Injetar `InjectedDocumentsProvider` (DEX extra + declaração no manifesto + assinatura)
 */
object ApkPatcher {

    private const val ASSET_DOC_PROVIDER_DEX = "docprovider/liquid_doc_provider.dex"

    /** Sugestão de package para o clone (sempre válido para o PackageManager). */
    fun suggestClonePackage(original: String?): String {
        val base = original?.trim().orEmpty().ifBlank { "com.liquidfiles.app" }
        return "$base.clone"
    }

    suspend fun readManifestPackage(apkFile: File): Pair<String?, String?> = withContext(Dispatchers.IO) {
        runCatching {
            ZipFile(apkFile).use { zf ->
                val manifest = zf.getEntry("AndroidManifest.xml") ?: return@use null to null
                val bytes = zf.getInputStream(manifest).use { it.readBytes() }
                AxmlEditor.readPackageName(bytes) to AxmlEditor.readApplicationLabel(bytes)
            }
        }.getOrDefault(null to null)
    }

    suspend fun signApk(
        context: Context,
        inputApk: File,
        outputApk: File,
        customKeystore: KeystoreConfig? = null,
    ): ApkPatchResult = withContext(Dispatchers.IO) {
        val tempAligned = File.createTempFile("lf_sign_", ".apk", context.cacheDir)
        try {
            repackAlignedApk(inputApk, tempAligned)
            ApkSignerEngine.signApk(context, tempAligned, outputApk, customKeystore)
            val pkg = readManifestPackage(outputApk).first.orEmpty()
            ApkPatchResult(outputApk, pkg)
        } finally {
            tempAligned.delete()
        }
    }

    suspend fun cloneApk(
        context: Context,
        inputApk: File,
        outputApk: File,
        newPackageName: String,
        newLabel: String?,
        customKeystore: KeystoreConfig? = null,
    ): ApkPatchResult = withContext(Dispatchers.IO) {
        val tempAligned = File.createTempFile("lf_clone_", ".apk", context.cacheDir)
        try {
            var patchedManifest: ByteArray? = null
            ZipFile(inputApk).use { zf ->
                val manifestEntry = zf.getEntry("AndroidManifest.xml")
                    ?: error("AndroidManifest.xml not found in APK")
                val rawManifest = zf.getInputStream(manifestEntry).use { it.readBytes() }
                patchedManifest = AxmlEditor.patchForClone(rawManifest, newPackageName, newLabel)
            }
            repackAlignedApk(
                inputApk = inputApk,
                outputApk = tempAligned,
                overrideEntries = mapOf("AndroidManifest.xml" to patchedManifest!!),
            )
            ApkSignerEngine.signApk(context, tempAligned, outputApk, customKeystore)
            ApkPatchResult(outputApk, newPackageName.trim())
        } finally {
            tempAligned.delete()
        }
    }

    suspend fun injectDocumentsProvider(
        context: Context,
        inputApk: File,
        outputApk: File,
        customKeystore: KeystoreConfig? = null,
    ): ApkPatchResult = withContext(Dispatchers.IO) {
        val tempAligned = File.createTempFile("lf_docp_", ".apk", context.cacheDir)
        try {
            val dexBytes = context.assets.open(ASSET_DOC_PROVIDER_DEX).use { it.readBytes() }
            var patchedManifest: ByteArray
            var authority: String
            var nextDexName: String

            ZipFile(inputApk).use { zf ->
                val manifestEntry = zf.getEntry("AndroidManifest.xml")
                    ?: error("AndroidManifest.xml not found in APK")
                val rawManifest = zf.getInputStream(manifestEntry).use { it.readBytes() }
                val res = AxmlEditor.injectDocumentsProvider(rawManifest)
                patchedManifest = res.first
                authority = res.second

                // Descobre o próximo classesN.dex livre
                var maxIndex = 1
                val en = zf.entries()
                while (en.hasMoreElements()) {
                    val name = en.nextElement().name
                    if (name == "classes.dex") {
                        maxIndex = maxOf(maxIndex, 1)
                    } else if (name.startsWith("classes") && name.endsWith(".dex")) {
                        val n = name.removePrefix("classes").removeSuffix(".dex").toIntOrNull()
                        if (n != null && n > maxIndex) maxIndex = n
                    }
                }
                nextDexName = if (maxIndex <= 1) "classes2.dex" else "classes${maxIndex + 1}.dex"
            }

            repackAlignedApk(
                inputApk = inputApk,
                outputApk = tempAligned,
                overrideEntries = mapOf(
                    "AndroidManifest.xml" to patchedManifest,
                    nextDexName to dexBytes,
                ),
            )
            ApkSignerEngine.signApk(context, tempAligned, outputApk, customKeystore)
            val pkg = readManifestPackage(outputApk).first.orEmpty()
            ApkPatchResult(outputApk, pkg, authority)
        } finally {
            tempAligned.delete()
        }
    }

    /**
     * Reempacota o APK removendo assinaturas antigas (`META-INF/CERT.*`, `*.SF`, `*.RSA`,
     * `*.DSA`, `MANIFEST.MF`) e aplicando alinhamento zipalign:
     *  - `resources.arsc`: STORED alinhado em 4 bytes
     *  - `.so` originalmente STORED: STORED alinhado em 16 KB (compatível com páginas 4K e 16K)
     *  - Demais itens STORED: alinhados em 4 bytes
     */
    internal fun repackAlignedApk(
        inputApk: File,
        outputApk: File,
        overrideEntries: Map<String, ByteArray> = emptyMap(),
    ) {
        val counting = CountingOut(BufferedOutputStream(FileOutputStream(outputApk), 64 * 1024))
        val zos = ZipOutputStream(counting)
        val writtenNames = mutableSetOf<String>()
        val buf = ByteArray(64 * 1024)

        try {
            ZipFile(inputApk).use { zf ->
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val src = entries.nextElement()
                    val name = src.name
                    if (isSignatureFile(name)) continue
                    if (!writtenNames.add(name)) continue

                    val override = overrideEntries[name]
                    if (override != null) {
                        writeCompressedEntry(zos, name, override, src.time)
                        continue
                    }

                    val keepStored = name == "resources.arsc" || src.method == ZipEntry.STORED
                    if (keepStored && !src.isDirectory) {
                        val rawBytes = readAllBytes(zf, src, buf)
                        val align = if (name.endsWith(".so", ignoreCase = true)) 16384 else 4
                        writeAlignedStoredEntry(
                            zos = zos,
                            counting = counting,
                            name = name,
                            data = rawBytes,
                            timeMs = src.time,
                            alignment = align,
                        )
                    } else if (src.isDirectory) {
                        val dirEntry = ZipEntry(name).apply {
                            if (src.time > 0) time = src.time
                        }
                        zos.putNextEntry(dirEntry)
                        zos.closeEntry()
                    } else {
                        val outEntry = ZipEntry(name).apply {
                            method = ZipEntry.DEFLATED
                            if (src.time > 0) time = src.time
                        }
                        zos.putNextEntry(outEntry)
                        zf.getInputStream(src).use { inp ->
                            while (true) {
                                val r = inp.read(buf)
                                if (r < 0) break
                                zos.write(buf, 0, r)
                            }
                        }
                        zos.closeEntry()
                    }
                }
            }

            // Grava arquivos novos injetados (ex.: classes2.dex)
            val now = System.currentTimeMillis()
            for ((name, bytes) in overrideEntries) {
                if (name !in writtenNames) {
                    writeCompressedEntry(zos, name, bytes, now)
                }
            }
        } finally {
            zos.close()
        }
    }

    private fun writeCompressedEntry(zos: ZipOutputStream, name: String, data: ByteArray, timeMs: Long) {
        val entry = ZipEntry(name).apply {
            method = ZipEntry.DEFLATED
            if (timeMs > 0) time = timeMs
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun writeAlignedStoredEntry(
        zos: ZipOutputStream,
        counting: CountingOut,
        name: String,
        data: ByteArray,
        timeMs: Long,
        alignment: Int,
    ) {
        val crc = CRC32().apply { update(data) }.value
        val nameLen = name.toByteArray(StandardCharsets.UTF_8).size
        // Local File Header tem 30 bytes fixos + filename + extra
        val baseDataOffset = counting.bytesWritten + 30L + nameLen
        val rem = (baseDataOffset % alignment).toInt()
        val pad = if (rem == 0) 0 else alignment - rem

        val entry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = data.size.toLong()
            compressedSize = data.size.toLong()
            this.crc = crc
            if (timeMs > 0) time = timeMs
            if (pad > 0) extra = ByteArray(pad)
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun readAllBytes(zf: ZipFile, entry: ZipEntry, buf: ByteArray): ByteArray {
        val initCap = if (entry.size > 0 && entry.size < 32 * 1024 * 1024) entry.size.toInt() else 16 * 1024
        val out = ByteArrayOutputStream(initCap)
        zf.getInputStream(entry).use { inp ->
            while (true) {
                val r = inp.read(buf)
                if (r < 0) break
                out.write(buf, 0, r)
            }
        }
        return out.toByteArray()
    }

    private fun isSignatureFile(name: String): Boolean {
        val upper = name.uppercase()
        if (!upper.startsWith("META-INF/")) return false
        return upper == "META-INF/MANIFEST.MF" ||
            upper.endsWith(".SF") ||
            upper.endsWith(".RSA") ||
            upper.endsWith(".DSA") ||
            upper.endsWith(".EC")
    }

    private class CountingOut(out: OutputStream) : FilterOutputStream(out) {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            bytesWritten++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            bytesWritten += len
        }
    }
}
