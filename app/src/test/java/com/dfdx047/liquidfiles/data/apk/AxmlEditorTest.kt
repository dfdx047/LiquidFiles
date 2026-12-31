// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.apk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class AxmlEditorTest {

    @Test
    fun cloneInjectDocProviderRepackAndSignEndToEnd() {
        // Fixture opcional: um APK do próprio LiquidFiles (o release recém-gerado
        // ou a cópia histórica). Sem nenhum, o teste é pulado em vez de falhar.
        val apkFile = listOf(
            "build/outputs/apk/release/app-release.apk",
            "app/build/outputs/apk/release/app-release.apk",
            "../APK/versao-jogavel/LiquidFiles-v0.5.1-beta-release.apk",
            "APK/versao-jogavel/LiquidFiles-v0.5.1-beta-release.apk",
        ).map(::File).firstOrNull { it.isFile }
        assumeTrue("Nenhum APK do LiquidFiles disponível para o teste de clonagem", apkFile != null)
        apkFile!!

        val dexFile = File("src/main/assets/docprovider/liquid_doc_provider.dex")
            .takeIf { it.isFile }
            ?: File("app/src/main/assets/docprovider/liquid_doc_provider.dex")
        assertTrue("Injected DEX missing at ${dexFile.absolutePath}", dexFile.isFile)
        val dexBytes = dexFile.readBytes()

        var rawManifest: ByteArray
        var nextDexName: String
        ZipFile(apkFile).use { zf ->
            rawManifest = zf.getInputStream(zf.getEntry("AndroidManifest.xml")).use { it.readBytes() }
            var maxIndex = 1
            val en = zf.entries()
            while (en.hasMoreElements()) {
                val name = en.nextElement().name
                if (name.startsWith("classes") && name.endsWith(".dex")) {
                    val n = name.removePrefix("classes").removeSuffix(".dex").toIntOrNull()
                    if (n != null && n > maxIndex) maxIndex = n
                }
            }
            nextDexName = "classes${maxIndex + 1}.dex"
        }
        assertEquals("com.dfdx047.liquidfiles", AxmlEditor.readPackageName(rawManifest))

        val clonedBytes = AxmlEditor.patchForClone(
            axmlBytes = rawManifest,
            newPackageName = "com.dfdx047.liquidfiles.clonetest",
            newLabel = "LiquidFiles CloneTest",
        )
        assertEquals("com.dfdx047.liquidfiles.clonetest", AxmlEditor.readPackageName(clonedBytes))
        assertEquals("LiquidFiles CloneTest", AxmlEditor.readApplicationLabel(clonedBytes))

        val (injectedBytes, authority) = AxmlEditor.injectDocumentsProvider(clonedBytes)
        assertEquals("com.dfdx047.liquidfiles.clonetest", AxmlEditor.readPackageName(injectedBytes))
        assertEquals("com.dfdx047.liquidfiles.clonetest.liquidfiles.documents", authority)

        val outDir = File("build/apk-smoke").apply { mkdirs() }
        val tempAligned = File(outDir, "unsigned_aligned.apk")
        val finalApk = File(outDir, "test_cloned_injected.apk")
        val keysDir = File(outDir, "keys")

        ApkPatcher.repackAlignedApk(
            inputApk = apkFile,
            outputApk = tempAligned,
            overrideEntries = mapOf(
                "AndroidManifest.xml" to injectedBytes,
                nextDexName to dexBytes,
            ),
        )
        ApkSignerEngine.signApkWithKeyDir(keysDir, tempAligned, finalApk)
        tempAligned.delete()
        assertTrue(finalApk.isFile && finalApk.length() > 1_000_000L)
    }
}
