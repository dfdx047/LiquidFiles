// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.apk

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec

/**
 * Leitor mínimo de keystores **JKS legadas** (formato Sun `0xFEEDFEED`).
 *
 * O Android não oferece `KeyStore.getInstance("JKS")`, mas muitos
 * desenvolvedores ainda têm `.jks` antigas. A proteção da chave privada do JKS
 * é um fluxo XOR com SHA-1 (OID 1.3.6.1.4.1.42.2.17.1.1) — simples de decifrar
 * com a senha da chave, sem dependências extras.
 */
object JksReader {

    private const val MAGIC = 0xFEEDFEED.toInt()

    fun isJks(file: File): Boolean = runCatching {
        DataInputStream(file.inputStream().buffered()).use { it.readInt() == MAGIC }
    }.getOrDefault(false)

    /** Retorna (chave, cadeia) do [alias] (ou do primeiro alias com chave se vazio). */
    fun load(file: File, alias: String, keyPassword: CharArray): Pair<PrivateKey, List<X509Certificate>> {
        val cf = CertificateFactory.getInstance("X.509")
        DataInputStream(file.inputStream().buffered()).use { inp ->
            require(inp.readInt() == MAGIC) { "Not a JKS keystore" }
            val version = inp.readInt()
            require(version == 1 || version == 2) { "Unsupported JKS version $version" }
            val count = inp.readInt()
            repeat(count) {
                val tag = inp.readInt()
                val entryAlias = inp.readUTF()
                inp.readLong() // timestamp
                when (tag) {
                    1 -> {
                        val protectedKey = ByteArray(inp.readInt()).also { inp.readFully(it) }
                        val chainLen = inp.readInt()
                        val chain = (0 until chainLen).map {
                            if (version == 2) inp.readUTF()
                            val der = ByteArray(inp.readInt()).also { b -> inp.readFully(b) }
                            cf.generateCertificate(ByteArrayInputStream(der)) as X509Certificate
                        }
                        if (alias.isBlank() || alias.equals(entryAlias, ignoreCase = true)) {
                            val pkcs8 = decryptKey(protectedKey, keyPassword)
                            val algo = chain.firstOrNull()?.publicKey?.algorithm ?: "RSA"
                            val key = KeyFactory.getInstance(algo).generatePrivate(PKCS8EncodedKeySpec(pkcs8))
                            return key to chain
                        }
                    }
                    2 -> {
                        if (version == 2) inp.readUTF()
                        inp.skipBytes(inp.readInt())
                    }
                    else -> error("Corrupted JKS entry tag $tag")
                }
            }
        }
        error("Alias \"$alias\" not found in JKS")
    }

    /** Decifra o EncryptedPrivateKeyInfo do JKS → PKCS#8 DER. */
    internal fun decryptKey(encryptedPrivateKeyInfo: ByteArray, password: CharArray): ByteArray {
        val data = extractEncryptedData(encryptedPrivateKeyInfo)
        require(data.size > 40) { "JKS key blob too short" }
        val salt = data.copyOfRange(0, 20)
        val cipher = data.copyOfRange(20, data.size - 20)
        val check = data.copyOfRange(data.size - 20, data.size)
        val pwd = ByteArray(password.size * 2).also { b ->
            password.forEachIndexed { i, c ->
                b[i * 2] = (c.code shr 8).toByte()
                b[i * 2 + 1] = c.code.toByte()
            }
        }
        val sha = MessageDigest.getInstance("SHA-1")
        val plain = ByteArray(cipher.size)
        var digest = salt
        var pos = 0
        while (pos < cipher.size) {
            sha.reset(); sha.update(pwd); sha.update(digest)
            digest = sha.digest()
            for (i in digest.indices) {
                if (pos >= cipher.size) break
                plain[pos] = (cipher[pos].toInt() xor digest[i].toInt()).toByte()
                pos++
            }
        }
        sha.reset(); sha.update(pwd); sha.update(plain)
        require(sha.digest().contentEquals(check)) { "Wrong key password for JKS" }
        return plain
    }

    /** SEQUENCE { AlgorithmIdentifier, OCTET STRING } → conteúdo do OCTET STRING. */
    private fun extractEncryptedData(der: ByteArray): ByteArray {
        var p = 0
        fun readLen(): Int {
            val first = der[p++].toInt() and 0xFF
            if (first < 0x80) return first
            var len = 0
            repeat(first and 0x7F) { len = (len shl 8) or (der[p++].toInt() and 0xFF) }
            return len
        }
        require(der[p++].toInt() == 0x30) { "Bad EncryptedPrivateKeyInfo" }
        readLen()
        require(der[p++].toInt() == 0x30) { "Bad AlgorithmIdentifier" }
        val algLen = readLen()
        p += algLen
        require(der[p++].toInt() == 0x04) { "Bad encrypted data" }
        val len = readLen()
        return der.copyOfRange(p, p + len)
    }
}
