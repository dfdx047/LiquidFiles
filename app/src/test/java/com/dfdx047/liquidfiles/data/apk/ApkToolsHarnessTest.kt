// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.apk

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

/**
 * Harness de bancada (só roda com `-Dlf.apk.dir=<pasta>`): aplica o pipeline
 * REAL de Assinar e Clonar em cada `.apk` da pasta e grava os resultados em
 * `<pasta>/../apk-out/`, para validar com `apksigner verify` + `adb install`.
 *
 *   ./gradlew :app:testDebugUnitTest --tests '*ApkToolsHarnessTest*' -Dlf.apk.dir=$PWD/build/lab/apk-in
 */
class ApkToolsHarnessTest {

    @Test
    fun signAndCloneEveryApkInLabFolder() {
        val dirPath = System.getProperty("lf.apk.dir")
        assumeTrue("lf.apk.dir não definido — harness ignorado", !dirPath.isNullOrBlank())
        val inDir = File(dirPath!!)
        val outDir = File(inDir.parentFile, "apk-out").apply { mkdirs() }
        val keysDir = File(outDir, "keys")
        val inputs = inDir.listFiles { f -> f.extension == "apk" }.orEmpty().sortedBy { it.name }
        assumeTrue(inputs.isNotEmpty())

        for (apk in inputs) {
            val base = apk.nameWithoutExtension
            val signed = File(outDir, "$base-signed.apk")
            val aligned = File(outDir, "$base-aligned.tmp")
            ApkPatcher.repackAlignedApk(apk, aligned)
            ApkSignerEngine.signApkWithKeyDir(keysDir, aligned, signed)
            aligned.delete()

            val raw = ZipFile(apk).use { zf ->
                zf.getInputStream(zf.getEntry("AndroidManifest.xml")).use { it.readBytes() }
            }
            val oldPkg = AxmlEditor.readPackageName(raw)!!
            val newPkg = ApkPatcher.suggestClonePackage(oldPkg)
            val patched = AxmlEditor.patchForClone(raw, newPkg, "$base Clone")
            val cloneAligned = File(outDir, "$base-clone-aligned.tmp")
            ApkPatcher.repackAlignedApk(apk, cloneAligned, mapOf("AndroidManifest.xml" to patched))
            val clone = File(outDir, "$base-clone.apk")
            ApkSignerEngine.signApkWithKeyDir(keysDir, cloneAligned, clone)
            cloneAligned.delete()
            println("HARNESS $base: $oldPkg -> $newPkg | signed=${signed.length()} clone=${clone.length()}")
        }
    }

    /** Keystores reais geradas pelo `keytool` (JKS legado e PKCS12) assinam via [KeystoreConfig]. */
    @Test
    fun customJksAndPkcs12KeystoresSign() {
        val dirPath = System.getProperty("lf.apk.dir")
        assumeTrue(!dirPath.isNullOrBlank())
        val inDir = File(dirPath!!)
        val ksDir = File(inDir.parentFile, "keystores")
        val apk = inDir.listFiles { f -> f.extension == "apk" }.orEmpty().minByOrNull { it.length() }
        assumeTrue(apk != null && ksDir.isDirectory)
        for (ks in ksDir.listFiles { f -> f.extension in setOf("jks", "p12") }.orEmpty()) {
            val out = File(inDir.parentFile, "apk-out/custom-${ks.name}.apk")
            val aligned = File(out.path + ".tmp")
            ApkPatcher.repackAlignedApk(apk!!, aligned)
            ApkSignerEngine.signApkWithKeyDir(
                File(out.parentFile, "keys"), aligned, out,
                KeystoreConfig(ks, "storepass1", "mykey", "keypass12"),
            )
            aligned.delete()
            println("HARNESS custom ${ks.name}: ${out.length()} bytes")
        }
    }
}
