// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.adb

import android.content.Context
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Gerencia e persiste o par RSA-2048 e certificado X.509 autoassinado do cliente
 * ADB embutido em `filesDir/adb_keys/`.
 */
class AdbCryptoKeys private constructor(
    val privateKey: PrivateKey,
    val publicKey: PublicKey,
    val certificate: X509Certificate,
) {

    /** Chave pública no formato binário `RSAPublicKey` (524 bytes LE + Base64) exigido pelo `adbd`. */
    fun adbPublicKeyBytes(): ByteArray {
        val rsa = publicKey as RSAPublicKey
        val n = rsa.modulus
        val e = rsa.publicExponent
        val modWords = 64 // 2048 bits / 32
        val base32 = BigInteger.ONE.shiftLeft(32)
        val n0 = n.mod(base32)
        val n0Inv = n0.modInverse(base32).negate().and(base32.subtract(BigInteger.ONE)).toLong().toInt()

        val rr = BigInteger.ONE.shiftLeft(4096).mod(n)

        val buf = ByteBuffer.allocate((1 + 1 + modWords + modWords + 1) * 4)
            .order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(modWords)
        buf.putInt(n0Inv)

        val mask32 = base32.subtract(BigInteger.ONE)
        for (i in 0 until modWords) {
            buf.putInt(n.shiftRight(i * 32).and(mask32).toLong().toInt())
        }
        for (i in 0 until modWords) {
            buf.putInt(rr.shiftRight(i * 32).and(mask32).toLong().toInt())
        }
        buf.putInt(e.toInt())

        val b64 = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
        return "$b64 liquidfiles@android\u0000".toByteArray(StandardCharsets.US_ASCII)
    }

    /** Assina o token SHA-1 de 20 bytes recebido no `AUTH_TOKEN` sem re-hashear. */
    fun signToken(token: ByteArray): ByteArray {
        val digestInfoPrefix = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
            0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14,
        )
        val sig = Signature.getInstance("NONEwithRSA")
        sig.initSign(privateKey)
        sig.update(digestInfoPrefix)
        sig.update(token)
        return sig.sign()
    }

    /** Fábrica TLS 1.3 com autenticação mútua do cliente e trust-all para certificado local do `adbd`. */
    fun createSslSocketFactory(): SSLSocketFactory {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        val pass = CharArray(0)
        ks.setKeyEntry("adb", privateKey, pass, arrayOf(certificate))

        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, pass)
        }
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        )
        val ctx = runCatching { SSLContext.getInstance("TLSv1.3") }
            .getOrElse { SSLContext.getInstance("TLS") }
        ctx.init(kmf.keyManagers, trustAll, SecureRandom())
        return ctx.socketFactory
    }

    companion object {
        @Volatile
        private var cached: AdbCryptoKeys? = null
        private val initLock = Any()

        fun getOrCreate(context: Context): AdbCryptoKeys {
            cached?.let { return it }
            return synchronized(initLock) {
                cached?.let { return@synchronized it }
                val dir = File(context.applicationContext.filesDir, "adb_keys").apply { mkdirs() }
                val privFile = File(dir, "adbkey.pkcs8")
                val pubFile = File(dir, "adbkey.x509")
                val certFile = File(dir, "adbkey.cert")

                val loaded = runCatching {
                    if (privFile.isFile && pubFile.isFile && certFile.isFile) {
                        val kf = KeyFactory.getInstance("RSA")
                        val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                        val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                        val cert = CertificateFactory.getInstance("X.509")
                            .generateCertificate(ByteArrayInputStream(certFile.readBytes())) as X509Certificate
                        AdbCryptoKeys(priv, pub, cert)
                    } else null
                }.getOrNull()

                if (loaded != null) {
                    cached = loaded
                    return@synchronized loaded
                }

                val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
                val pair = kpg.generateKeyPair()
                val certDer = buildSelfSignedCertDer(pair.private, pair.public)
                val cert = CertificateFactory.getInstance("X.509")
                    .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate

                privFile.writeBytes(pair.private.encoded)
                pubFile.writeBytes(pair.public.encoded)
                certFile.writeBytes(certDer)

                AdbCryptoKeys(pair.private, pair.public, cert).also { cached = it }
            }
        }

        // ------------------------- codificador DER mínimo para X.509 v3 autoassinado

        private fun buildSelfSignedCertDer(priv: PrivateKey, pub: PublicKey): ByteArray {
            val serialBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
            serialBytes[0] = (serialBytes[0].toInt() and 0x7F).toByte()
            if (serialBytes[0].toInt() == 0) serialBytes[0] = 0x01

            val sha256WithRsaAlg = derSeq(
                derOid(byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B)),
                byteArrayOf(0x05, 0x00), // NULL
            )
            // CN=LiquidFiles (OID 2.5.4.3 = 55 04 03)
            val dn = derSeq(
                derSet(
                    derSeq(
                        derOid(byteArrayOf(0x55, 0x04, 0x03)),
                        derUtf8("LiquidFiles"),
                    )
                )
            )
            val validity = derSeq(
                derUtcTime("250101000000Z"),
                derUtcTime("350101000000Z"),
            )
            val versionExplicit0 = derTagged(0xA0, derInteger(byteArrayOf(0x02)))
            val tbs = derSeq(
                versionExplicit0,
                derInteger(serialBytes),
                sha256WithRsaAlg,
                dn,
                validity,
                dn,
                pub.encoded,
            )

            val signer = Signature.getInstance("SHA256withRSA")
            signer.initSign(priv)
            signer.update(tbs)
            val signatureBytes = signer.sign()

            val bitString = ByteArrayOutputStream().apply {
                write(0x03)
                writeDerLength(signatureBytes.size + 1)
                write(0x00)
                write(signatureBytes)
            }.toByteArray()

            return derSeq(tbs, sha256WithRsaAlg, bitString)
        }

        private fun derSeq(vararg items: ByteArray): ByteArray = derWrap(0x30, items)
        private fun derSet(vararg items: ByteArray): ByteArray = derWrap(0x31, items)
        private fun derTagged(tag: Int, content: ByteArray): ByteArray = derWrap(tag, arrayOf(content))
        private fun derOid(bytes: ByteArray): ByteArray = derWrapBytes(0x06, bytes)
        private fun derUtf8(text: String): ByteArray = derWrapBytes(0x0C, text.toByteArray(StandardCharsets.UTF_8))
        private fun derUtcTime(text: String): ByteArray = derWrapBytes(0x17, text.toByteArray(StandardCharsets.US_ASCII))
        private fun derInteger(unsignedPositive: ByteArray): ByteArray = derWrapBytes(0x02, unsignedPositive)

        private fun derWrap(tag: Int, items: Array<out ByteArray>): ByteArray {
            val total = items.sumOf { it.size }
            return ByteArrayOutputStream(total + 6).apply {
                write(tag)
                writeDerLength(total)
                items.forEach { write(it) }
            }.toByteArray()
        }

        private fun derWrapBytes(tag: Int, content: ByteArray): ByteArray =
            ByteArrayOutputStream(content.size + 6).apply {
                write(tag)
                writeDerLength(content.size)
                write(content)
            }.toByteArray()

        private fun ByteArrayOutputStream.writeDerLength(len: Int) {
            when {
                len < 0x80 -> write(len)
                len <= 0xFF -> {
                    write(0x81)
                    write(len)
                }
                len <= 0xFFFF -> {
                    write(0x82)
                    write(len ushr 8)
                    write(len and 0xFF)
                }
                else -> {
                    write(0x83)
                    write(len ushr 16)
                    write((len ushr 8) and 0xFF)
                    write(len and 0xFF)
                }
            }
        }
    }
}
