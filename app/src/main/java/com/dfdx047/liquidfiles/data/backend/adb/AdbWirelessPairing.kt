// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.adb

import com.dfdx047.liquidfiles.ui.i18n.tr
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLSocket

/**
 * Cliente puro Kotlin para pareamento da **Depuração Sem Fio (Android 11+)** via
 * TLS 1.3 (`adb-label`), SPAKE2 sobre Ed25519 e troca de `PeerInfo` cifrada em
 * AES-128-GCM.
 */
object AdbWirelessPairing {

    private const val PACKET_VERSION = 1
    private const val TYPE_SPAKE2_MSG = 0
    private const val TYPE_PEER_INFO = 1
    private const val PEER_INFO_SIZE = 8192
    private const val MAX_PAYLOAD = 16384

    private val CLIENT_NAME = "adb pair client\u0000".toByteArray(StandardCharsets.US_ASCII)
    private val SERVER_NAME = "adb pair server\u0000".toByteArray(StandardCharsets.US_ASCII)
    private val HKDF_INFO = "adb pairing_auth aes-128-gcm key\u0000".toByteArray(StandardCharsets.US_ASCII)

    fun pair(
        host: String,
        port: Int,
        pairingCode: String,
        keys: AdbCryptoKeys,
        timeoutMs: Long = 15_000,
    ) {
        val cleanCode = pairingCode.trim()
        if (cleanCode.isEmpty()) {
            throw IllegalArgumentException(
                tr("Código de pareamento vazio", "Empty pairing code", "Código de emparejamiento vacío"),
            )
        }

        val rawSocket = Socket()
        rawSocket.connect(InetSocketAddress(host, port), 5_000)
        rawSocket.soTimeout = timeoutMs.toInt()
        val ssl = keys.createSslSocketFactory().createSocket(rawSocket, host, port, true) as SSLSocket
        ssl.useClientMode = true
        ssl.startHandshake()

        ssl.use { sock ->
            val exported = exportKeyingMaterial(sock)
            val password = cleanCode.toByteArray(StandardCharsets.UTF_8) + exported
            val spake = Ed25519Spake2Client(CLIENT_NAME, SERVER_NAME, password)

            val out = sock.outputStream
            val input = DataInputStream(sock.inputStream)

            // 1. Troca SPAKE2_MSG
            writePairingPacket(out, TYPE_SPAKE2_MSG, spake.myMsg)
            val serverSpake = readPairingPacket(input, TYPE_SPAKE2_MSG)
            val sharedSecret = spake.processPeerMsg(serverSpake)

            // 2. Chave AES-128-GCM via HKDF-SHA256
            val gcmKey = hkdfSha256(sharedSecret, HKDF_INFO, 16)
            val keySpec = SecretKeySpec(gcmKey, "AES")

            // 3. Envia PeerInfo com nossa chave pública ADB
            val peerInfo = ByteArray(PEER_INFO_SIZE)
            peerInfo[0] = 0x00 // PeerInfo.ADB_RSA_PUB_KEY
            val pubBytes = keys.adbPublicKeyBytes()
            val copyLen = minOf(pubBytes.size, PEER_INFO_SIZE - 1)
            System.arraycopy(pubBytes, 0, peerInfo, 1, copyLen)

            val encCipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(128, leNonce(0L)))
            }
            val encryptedPeer = encCipher.doFinal(peerInfo)
            writePairingPacket(out, TYPE_PEER_INFO, encryptedPeer)

            // 4. Lê e valida PeerInfo do dispositivo
            val serverPeerEnc = readPairingPacket(input, TYPE_PEER_INFO)
            val decCipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(128, leNonce(0L)))
            }
            decCipher.doFinal(serverPeerEnc)
        }
    }

    private fun exportKeyingMaterial(ssl: SSLSocket): ByteArray {
        val label = "adb-label\u0000"
        val classes = listOfNotNull(
            runCatching { Class.forName("com.android.org.conscrypt.Conscrypt") }.getOrNull(),
            runCatching { Class.forName("org.conscrypt.Conscrypt") }.getOrNull(),
        )
        for (cls in classes) {
            val method = runCatching {
                cls.getMethod(
                    "exportKeyingMaterial",
                    SSLSocket::class.java,
                    String::class.java,
                    ByteArray::class.java,
                    Int::class.javaPrimitiveType,
                )
            }.getOrNull() ?: continue
            val res = runCatching { method.invoke(null, ssl, label, null, 64) as? ByteArray }.getOrNull()
            if (res != null && res.size == 64) return res
        }

        val socketMethod = runCatching {
            ssl.javaClass.getMethod(
                "exportKeyingMaterial",
                String::class.java,
                ByteArray::class.java,
                Int::class.javaPrimitiveType,
            )
        }.getOrNull()
        if (socketMethod != null) {
            val res = runCatching { socketMethod.invoke(ssl, label, null, 64) as? ByteArray }.getOrNull()
            if (res != null && res.size == 64) return res
        }

        throw IOException(
            tr(
                "O provedor Conscrypt TLS desta ROM bloqueou exportKeyingMaterial para pareamento sem fio. Use ADB Local (127.0.0.1:5555 via tcpip/LADB) ou Shizuku/Sui.",
                "This ROM's Conscrypt TLS provider blocked exportKeyingMaterial for wireless pairing. Use Local ADB (127.0.0.1:5555 via tcpip/LADB) or Shizuku/Sui.",
                "El proveedor Conscrypt TLS de esta ROM bloqueó exportKeyingMaterial para emparejamiento inalámbrico. Usa ADB Local (127.0.0.1:5555 vía tcpip/LADB) o Shizuku/Sui.",
            ),
        )
    }

    private fun writePairingPacket(out: OutputStream, type: Int, payload: ByteArray) {
        val header = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
        header.put(PACKET_VERSION.toByte())
        header.put(type.toByte())
        header.putInt(payload.size)
        out.write(header.array())
        out.write(payload)
        out.flush()
    }

    private fun readPairingPacket(input: DataInputStream, expectedType: Int): ByteArray {
        val header = ByteArray(6)
        input.readFully(header)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        val version = bb.get().toInt() and 0xFF
        val type = bb.get().toInt() and 0xFF
        val size = bb.int
        if (version != PACKET_VERSION || type != expectedType || size <= 0 || size > MAX_PAYLOAD) {
            throw IOException(
                tr(
                    "Pacote de pareamento inválido (v=$version, tipo=$type, tam=$size)",
                    "Invalid pairing packet (v=$version, type=$type, size=$size)",
                    "Paquete de emparejamiento inválido (v=$version, tipo=$type, tam=$size)",
                ),
            )
        }
        val payload = ByteArray(size)
        input.readFully(payload)
        return payload
    }

    private fun leNonce(seq: Long): ByteArray =
        ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putLong(seq).array()

    private fun hkdfSha256(ikm: ByteArray, info: ByteArray, outLen: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(ByteArray(32), "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(info)
        mac.update(0x01.toByte())
        return mac.doFinal().copyOf(outLen)
    }

    // ------------------------- Ed25519 + SPAKE2 (compatível com BoringSSL spake25519)

    private class Ed25519Spake2Client(
        private val myName: ByteArray,
        private val theirName: ByteArray,
        password: ByteArray,
    ) {
        private val passwordScalar: BigInteger
        private val privateScalar: BigInteger
        val myMsg: ByteArray

        init {
            val pwHash = MessageDigest.getInstance("SHA-512").digest(password)
            passwordScalar = fromLittleEndian(pwHash).mod(L)
            val rnd = ByteArray(64).also { SecureRandom().nextBytes(it) }
            privateScalar = fromLittleEndian(rnd).mod(L)

            val xB = EdPoint.BASE.mul(privateScalar)
            val wM = EdPoint.POINT_M.mul(passwordScalar)
            myMsg = xB.add(wM).encode()
        }

        fun processPeerMsg(peerBytes: ByteArray): ByteArray {
            if (peerBytes.size != 32) {
                throw IOException(tr("Mensagem SPAKE2 inválida", "Invalid SPAKE2 message", "Mensaje SPAKE2 inválido"))
            }
            val peerPoint = EdPoint.decode(peerBytes)
            val unmasked = peerPoint.add(EdPoint.POINT_N.mul(passwordScalar).negate())
            val z = unmasked.mul(privateScalar).encode()

            val md = MessageDigest.getInstance("SHA-512")
            updateLenPrefixed(md, myName)
            updateLenPrefixed(md, theirName)
            updateLenPrefixed(md, myMsg)
            updateLenPrefixed(md, peerBytes)
            updateLenPrefixed(md, z)
            updateLenPrefixed(md, passwordScalar.toLeBytes(32))
            return md.digest()
        }

        private fun updateLenPrefixed(md: MessageDigest, data: ByteArray) {
            val lenBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(data.size.toLong()).array()
            md.update(lenBuf)
            md.update(data)
        }

        private class EdPoint(
            val x: BigInteger,
            val y: BigInteger,
            val z: BigInteger,
            val t: BigInteger,
        ) {
            fun add(other: EdPoint): EdPoint {
                val a = y.subtract(x).multiply(other.y.subtract(other.x)).mod(P)
                val b = y.add(x).multiply(other.y.add(other.x)).mod(P)
                val c = BigInteger.valueOf(2).multiply(D).multiply(t).multiply(other.t).mod(P)
                val d = BigInteger.valueOf(2).multiply(z).multiply(other.z).mod(P)
                val e = b.subtract(a).mod(P)
                val f = d.subtract(c).mod(P)
                val g = d.add(c).mod(P)
                val h = b.add(a).mod(P)
                return EdPoint(
                    x = e.multiply(f).mod(P),
                    y = g.multiply(h).mod(P),
                    z = f.multiply(g).mod(P),
                    t = e.multiply(h).mod(P),
                )
            }

            fun negate(): EdPoint = EdPoint(P.subtract(x).mod(P), y, z, P.subtract(t).mod(P))

            fun mul(scalar: BigInteger): EdPoint {
                var res = IDENTITY
                var acc = this
                val k = scalar.mod(L)
                for (bit in 0 until k.bitLength()) {
                    if (k.testBit(bit)) res = res.add(acc)
                    acc = acc.add(acc)
                }
                return res
            }

            fun encode(): ByteArray {
                val zInv = z.modInverse(P)
                val ax = x.multiply(zInv).mod(P)
                val ay = y.multiply(zInv).mod(P)
                val out = ay.toLeBytes(32)
                if (ax.testBit(0)) out[31] = (out[31].toInt() or 0x80).toByte()
                return out
            }

            companion object {
                val IDENTITY = EdPoint(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)

                val BASE: EdPoint by lazy {
                    val by = BigInteger("4").multiply(BigInteger("5").modInverse(P)).mod(P)
                    val bx = recoverX(by, false)
                    fromAffine(bx, by)
                }

                // Pontos kM e kN do BoringSSL (spake25519.cc) usados pelo adbd do Android
                val POINT_M: EdPoint by lazy {
                    decode(hexToBytes("5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e"))
                }
                val POINT_N: EdPoint by lazy {
                    decode(hexToBytes("10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778"))
                }

                fun fromAffine(x: BigInteger, y: BigInteger): EdPoint =
                    EdPoint(x.mod(P), y.mod(P), BigInteger.ONE, x.multiply(y).mod(P))

                fun decode(encoded: ByteArray): EdPoint {
                    val copy = encoded.copyOf(32)
                    val sign = (copy[31].toInt() ushr 7) and 1 == 1
                    copy[31] = (copy[31].toInt() and 0x7F).toByte()
                    val y = fromLittleEndian(copy)
                    if (y >= P) throw IOException(
                        tr("Coordenada Ed25519 inválida", "Invalid Ed25519 coordinate", "Coordenada Ed25519 inválida"),
                    )
                    val x = recoverX(y, sign)
                    return fromAffine(x, y)
                }

                private fun recoverX(y: BigInteger, sign: Boolean): BigInteger {
                    val y2 = y.multiply(y).mod(P)
                    val u = y2.subtract(BigInteger.ONE).mod(P)
                    val v = D.multiply(y2).add(BigInteger.ONE).mod(P)
                    val v3 = v.pow(3).mod(P)
                    val v7 = v3.multiply(v3).multiply(v).mod(P)
                    var x = u.multiply(v3)
                        .multiply(u.multiply(v7).modPow(P_MINUS_5_DIV_8, P))
                        .mod(P)
                    if (v.multiply(x).multiply(x).subtract(u).mod(P) != BigInteger.ZERO) {
                        x = x.multiply(SQRT_MINUS_1).mod(P)
                    }
                    if (v.multiply(x).multiply(x).subtract(u).mod(P) != BigInteger.ZERO) {
                        throw IOException(
                            tr("Ponto fora da curva Ed25519", "Point not on Ed25519 curve", "Punto fuera de la curva Ed25519"),
                        )
                    }
                    if (x.testBit(0) != sign) x = P.subtract(x).mod(P)
                    return x
                }
            }
        }

        companion object {
            private val P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
            private val L = BigInteger.ONE.shiftLeft(252)
                .add(BigInteger("27742317777372353535851937790883648493"))
            private val D = BigInteger.valueOf(-121665)
                .multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P)
            private val P_MINUS_5_DIV_8 = P.subtract(BigInteger.valueOf(5)).shiftRight(3)
            private val SQRT_MINUS_1 = BigInteger.valueOf(2)
                .modPow(P.subtract(BigInteger.ONE).shiftRight(2), P)

            private fun fromLittleEndian(bytes: ByteArray): BigInteger {
                val be = ByteArray(bytes.size + 1)
                for (i in bytes.indices) be[be.size - 1 - i] = bytes[i]
                return BigInteger(1, be)
            }

            private fun BigInteger.toLeBytes(size: Int): ByteArray {
                val be = toByteArray()
                val out = ByteArray(size)
                var pos = 0
                for (i in be.lastIndex downTo 0) {
                    if (pos >= size) break
                    out[pos++] = be[i]
                }
                return out
            }

            private fun hexToBytes(hex: String): ByteArray = ByteArray(hex.length / 2) { idx ->
                hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }
    }
}
