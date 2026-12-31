// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.apk

import android.content.Context
import com.android.apksig.ApkSigner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/** Configuração opcional de keystore informada pelo usuário para assinar APKs. */
data class KeystoreConfig(
    val keystoreFile: File,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
)

/**
 * Motor oficial de assinatura v1 (JAR) + v2 + v3 usando `com.android.apksig.ApkSigner`.
 * Gera automaticamente uma keystore PKCS#12 RSA-2048 local na primeira utilização quando o
 * usuário optar pela assinatura em 1 toque ("Chave LiquidFiles").
 */
object ApkSignerEngine {

    private const val BUILTIN_ALIAS = "liquidfiles"
    private const val BUILTIN_PASS = "liquidfiles_v2v3"

    fun signApk(
        context: Context,
        inputApk: File,
        outputApk: File,
        customKeystore: KeystoreConfig? = null,
    ) {
        signApkWithKeyDir(File(context.filesDir, "keys"), inputApk, outputApk, customKeystore)
    }

    internal fun signApkWithKeyDir(
        keysDir: File,
        inputApk: File,
        outputApk: File,
        customKeystore: KeystoreConfig? = null,
    ) {
        val (privateKey, certs) = if (customKeystore != null) {
            loadCustomKeystore(customKeystore)
        } else {
            loadOrCreateBuiltinKeystore(keysDir)
        }

        outputApk.parentFile?.mkdirs()
        val signerConfig = ApkSigner.SignerConfig.Builder(
            customKeystore?.keyAlias ?: BUILTIN_ALIAS,
            privateKey,
            certs,
        ).build()

        fun builder(minSdkOverride: Int?) = ApkSigner.Builder(listOf(signerConfig))
            .setInputApk(inputApk)
            .setOutputApk(outputApk)
            .setV1SigningEnabled(true)
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(true)
            .apply { if (minSdkOverride != null) setMinSdkVersion(minSdkOverride) }
            .build()

        // Sem setMinSdkVersion: o apksig lê o minSdk real do manifesto e escolhe
        // os digests do v1 (SHA-1 p/ minSdk < 18). Forçar 21 gerava v1 inválido
        // em APKs antigos (ex.: ZArchiver, minSdk 14).
        try {
            builder(null).sign()
        } catch (e: java.security.InvalidKeyException) {
            // Chave EC/ECDSA em APK com minSdk < 18: o v1 só é possível a partir do API 18.
            if (e.message?.contains("minSdkVersion 18", ignoreCase = true) != true) throw e
            outputApk.delete()
            builder(18).sign()
        }
    }

    private fun loadCustomKeystore(cfg: KeystoreConfig): Pair<PrivateKey, List<X509Certificate>> {
        val storePass = cfg.storePassword.toCharArray()
        val keyPass = cfg.keyPassword.ifEmpty { cfg.storePassword }.toCharArray()
        require(cfg.keystoreFile.isFile) { "Keystore not found: ${cfg.keystoreFile.absolutePath}" }
        // .jks legado (0xFEEDFEED): o Android não tem provedor "JKS" — leitor próprio.
        if (JksReader.isJks(cfg.keystoreFile)) {
            return runCatching { JksReader.load(cfg.keystoreFile, cfg.keyAlias.trim(), keyPass) }
                .getOrElse { JksReader.load(cfg.keystoreFile, cfg.keyAlias.trim(), storePass) }
        }
        val types = listOf("PKCS12", "BKS", KeyStore.getDefaultType()).distinct()
        var lastErr: Throwable? = null

        for (type in types) {
            try {
                val ks = KeyStore.getInstance(type)
                FileInputStream(cfg.keystoreFile).use { ks.load(it, storePass) }
                val alias = cfg.keyAlias.ifBlank { ks.aliases().toList().firstOrNull().orEmpty() }
                require(alias.isNotBlank()) { "Key alias not found" }
                // PKCS12 do keytool usa a mesma senha p/ store e chave: tenta as duas.
                val key = (runCatching { ks.getKey(alias, keyPass) }.getOrNull()
                    ?: ks.getKey(alias, storePass)) as? PrivateKey
                    ?: error("PrivateKey missing for alias $alias")
                val chain = ks.getCertificateChain(alias)?.mapNotNull { it as? X509Certificate }
                    ?: listOfNotNull(ks.getCertificate(alias) as? X509Certificate)
                require(chain.isNotEmpty()) { "Certificate chain empty for alias $alias" }
                return key to chain
            } catch (t: Throwable) {
                lastErr = t
            }
        }
        throw IllegalArgumentException(lastErr?.message ?: "Failed to load keystore")
    }

    @Synchronized
    private fun loadOrCreateBuiltinKeystore(keysDir: File): Pair<PrivateKey, List<X509Certificate>> {
        val dir = keysDir.apply { mkdirs() }
        val file = File(dir, "liquidfiles_signer.p12")
        val passChars = BUILTIN_PASS.toCharArray()

        if (file.isFile && file.length() > 0L) {
            runCatching {
                val ks = KeyStore.getInstance("PKCS12")
                FileInputStream(file).use { ks.load(it, passChars) }
                val key = ks.getKey(BUILTIN_ALIAS, passChars) as PrivateKey
                val chain = ks.getCertificateChain(BUILTIN_ALIAS).map { it as X509Certificate }
                return key to chain
            }
        }

        val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val kp = kpg.generateKeyPair()
        val cert = createSelfSignedCert(kp.public.encoded, kp.private)

        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null, passChars)
        ks.setKeyEntry(BUILTIN_ALIAS, kp.private, passChars, arrayOf(cert))
        FileOutputStream(file).use { ks.store(it, passChars) }
        return kp.private to listOf(cert)
    }

    /** Gera certificado X.509 v3 auto-assinado em ASN.1 DER puro (SHA256withRSA, 2025–2055). */
    private fun createSelfSignedCert(spkiDer: ByteArray, privateKey: PrivateKey): X509Certificate {
        val version = derTag(0xA0, derIntBytes(byteArrayOf(0x02))) // v3
        val serial = derIntBytes(byteArrayOf(0x4C, 0x46, 0x01, 0x02, 0x03, 0x04))
        val sha256RsaOid = derBytes(
            0x30,
            // OID 1.2.840.113549.1.1.11 + NULL
            byteArrayOf(
                0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B,
                0x05, 0x00,
            ),
        )
        // CN=LiquidFiles Signer
        val cnAttr = derSeq(
            byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03) +
                derUtf8("LiquidFiles Signer"),
        )
        val rdn = derTag(0x31, cnAttr)
        val name = derSeq(rdn)

        // Validity: 2025-01-01 to 2055-01-01 (GeneralizedTime for >=2050!)
        val validity = derSeq(
            derUtcTime("250101000000Z") + derGenTime("20550101000000Z"),
        )

        val tbsCert = derSeq(
            version + serial + sha256RsaOid + name + validity + name + spkiDer,
        )

        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update(tbsCert)
        }.sign()

        val bitStringSig = derBytes(0x03, byteArrayOf(0x00) + sig)
        val fullCert = derSeq(tbsCert + sha256RsaOid + bitStringSig)

        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(fullCert)) as X509Certificate
    }

    private fun derSeq(inner: ByteArray): ByteArray = derBytes(0x30, inner)
    private fun derTag(tag: Int, inner: ByteArray): ByteArray = derBytes(tag, inner)
    private fun derIntBytes(v: ByteArray): ByteArray = derBytes(0x02, v)
    private fun derUtf8(s: String): ByteArray = derBytes(0x0C, s.toByteArray(StandardCharsets.UTF_8))
    private fun derUtcTime(s: String): ByteArray = derBytes(0x17, s.toByteArray(StandardCharsets.US_ASCII))
    private fun derGenTime(s: String): ByteArray = derBytes(0x18, s.toByteArray(StandardCharsets.US_ASCII))

    private fun derBytes(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(content.size + 6)
        out.write(tag)
        val len = content.size
        when {
            len < 128 -> out.write(len)
            len < 256 -> {
                out.write(0x81)
                out.write(len)
            }
            else -> {
                out.write(0x82)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }
}
