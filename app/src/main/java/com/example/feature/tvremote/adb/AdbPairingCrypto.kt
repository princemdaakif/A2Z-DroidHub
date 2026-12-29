package com.example.feature.tvremote.adb

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin BoringSSL-compatible SPAKE2 over Edwards25519 + HKDF-SHA256 + AES-128-GCM
 * + PeerInfo framing for Android 11+ Wireless Debugging (`_adb-tls-pairing._tcp`).
 */
object AdbPairingCrypto {

    const val PAIRING_PACKET_VERSION: Byte = 1
    const val PACKET_TYPE_SPAKE2_MSG: Byte = 0
    const val PACKET_TYPE_PEER_INFO: Byte = 1

    const val PEER_INFO_TYPE_RSA_PUB_KEY: Byte = 0
    const val PEER_INFO_TYPE_DEVICE_GUID: Byte = 1
    const val MAX_PEER_INFO_SIZE = 8192

    private val CLIENT_NAME = "adb pair client\u0000".toByteArray(Charsets.US_ASCII)
    private val SERVER_NAME = "adb pair server\u0000".toByteArray(Charsets.US_ASCII)
    private val HKDF_INFO = "adb pairing_auth aes-128-gcm key\u0000".toByteArray(Charsets.US_ASCII)

    private val P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val L: BigInteger = BigInteger.ONE.shiftLeft(252)
        .add(BigInteger("27742317777372353535851937790883648493"))
    private val D: BigInteger = BigInteger.valueOf(-121665L)
        .multiply(BigInteger.valueOf(121666L).modInverse(P))
        .mod(P)
    private val SQRT_M1: BigInteger = BigInteger.valueOf(2L)
        .modPow(P.subtract(BigInteger.ONE).shiftRight(2), P)

    private val M_BYTES = hexToBytes("d048032c6ea0b6d697ddc2e86bda85a33adac920f1bf18e1b0c6d166a5cecdaf")
    private val N_BYTES = hexToBytes("d3bfb518f44f3430f29d0c92af503865a1ed3281dc69b35dd868ba85f886c4ab")

    data class Point(val x: BigInteger, val y: BigInteger) {
        companion object {
            val IDENTITY = Point(BigInteger.ZERO, BigInteger.ONE)
        }
    }

    private val B_POINT: Point by lazy {
        val four = BigInteger.valueOf(4L)
        val fiveInv = BigInteger.valueOf(5L).modInverse(P)
        val by = four.multiply(fiveInv).mod(P)
        val bx = recoverX(by, 0) ?: error("Invalid base point")
        Point(bx, by)
    }

    private val M_POINT: Point by lazy { decodePoint(M_BYTES) ?: error("Invalid SPAKE2 M point") }
    private val N_POINT: Point by lazy { decodePoint(N_BYTES) ?: error("Invalid SPAKE2 N point") }

    class Spake2ClientSession(passwordAndKeyMaterial: ByteArray) {
        private val w: BigInteger
        private val wBytes: ByteArray
        private val x: BigInteger
        val myMsg: ByteArray

        init {
            val pwHash = MessageDigest.getInstance("SHA-512").digest(passwordAndKeyMaterial)
            w = decodeLittleEndian(pwHash).mod(L)
            wBytes = encodeScalar32Le(w)

            val randBytes = ByteArray(32).apply { SecureRandom().nextBytes(this) }
            x = decodeLittleEndian(randBytes).mod(L).max(BigInteger.ONE)

            val xB = scalarMul(B_POINT, x)
            val wM = scalarMul(M_POINT, w)
            val alicePoint = pointAdd(xB, wM)
            myMsg = encodePoint(alicePoint)
        }

        fun processServerMessage(serverMsg: ByteArray): ByteArray? {
            if (serverMsg.size != 32) return null
            val serverPoint = decodePoint(serverMsg) ?: return null
            val wN = scalarMul(N_POINT, w)
            val negWn = Point(P.subtract(wN.x).mod(P), wN.y)
            val unmasked = pointAdd(serverPoint, negWn)
            val kPoint = scalarMul(unmasked, x)
            val kBytes = encodePoint(kPoint)

            val transcript = MessageDigest.getInstance("SHA-512").apply {
                updateLenPrefixed(CLIENT_NAME)
                updateLenPrefixed(SERVER_NAME)
                updateLenPrefixed(myMsg)
                updateLenPrefixed(serverMsg)
                updateLenPrefixed(kBytes)
                updateLenPrefixed(wBytes)
            }.digest()

            return hkdfSha256(
                salt = ByteArray(32),
                ikm = transcript,
                info = HKDF_INFO,
                length = 16
            )
        }
    }

    class PairingCipher(private val aesKey16: ByteArray) {
        private var encSeq = 0L
        private var decSeq = 0L

        fun encrypt(plain: ByteArray): ByteArray {
            val nonce = sequenceNonce(encSeq++)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey16, "AES"), GCMParameterSpec(128, nonce))
            return cipher.doFinal(plain)
        }

        fun decrypt(cipherBytes: ByteArray): ByteArray {
            val nonce = sequenceNonce(decSeq++)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey16, "AES"), GCMParameterSpec(128, nonce))
            return cipher.doFinal(cipherBytes)
        }

        private fun sequenceNonce(seq: Long): ByteArray =
            ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putLong(seq).putInt(0).array()
    }

    fun buildPeerInfoRsaPayload(adbPublicKeyBytes: ByteArray): ByteArray {
        val out = ByteArray(MAX_PEER_INFO_SIZE)
        out[0] = PEER_INFO_TYPE_RSA_PUB_KEY
        val copyLen = minOf(adbPublicKeyBytes.size, MAX_PEER_INFO_SIZE - 1)
        System.arraycopy(adbPublicKeyBytes, 0, out, 1, copyLen)
        return out
    }

    fun writePairingPacket(out: DataOutputStream, type: Byte, payload: ByteArray) {
        out.writeByte(PAIRING_PACKET_VERSION.toInt())
        out.writeByte(type.toInt())
        out.writeInt(payload.size)
        out.write(payload)
        out.flush()
    }

    data class PairingPacket(val version: Byte, val type: Byte, val payload: ByteArray)

    fun readPairingPacket(input: DataInputStream): PairingPacket {
        val version = input.readByte()
        val type = input.readByte()
        val len = input.readInt()
        if (len < 0 || len > 1024 * 1024) {
            throw EOFException("Invalid pairing packet length: $len")
        }
        val payload = ByteArray(len)
        input.readFully(payload)
        return PairingPacket(version, type, payload)
    }

    fun pointAdd(p1: Point, p2: Point): Point {
        val x1 = p1.x
        val y1 = p1.y
        val x2 = p2.x
        val y2 = p2.y
        val x1x2 = x1.multiply(x2).mod(P)
        val y1y2 = y1.multiply(y2).mod(P)
        val t = D.multiply(x1x2).mod(P).multiply(y1y2).mod(P)

        val xNum = x1.multiply(y2).add(y1.multiply(x2)).mod(P)
        val xDen = BigInteger.ONE.add(t).mod(P)
        val yNum = y1y2.add(x1x2).mod(P)
        val yDen = BigInteger.ONE.subtract(t).mod(P)

        val x3 = xNum.multiply(xDen.modInverse(P)).mod(P)
        val y3 = yNum.multiply(yDen.modInverse(P)).mod(P)
        return Point(x3, y3)
    }

    fun scalarMul(point: Point, scalar: BigInteger): Point {
        var r = Point.IDENTITY
        var base = point
        var k = scalar
        while (k.signum() > 0) {
            if (k.testBit(0)) {
                r = pointAdd(r, base)
            }
            base = pointAdd(base, base)
            k = k.shiftRight(1)
        }
        return r
    }

    fun encodePoint(p: Point): ByteArray {
        val out = encodeScalar32Le(p.y.mod(P))
        if (p.x.testBit(0)) {
            out[31] = (out[31].toInt() or 0x80).toByte()
        }
        return out
    }

    fun decodePoint(bytes: ByteArray): Point? {
        if (bytes.size != 32) return null
        val copy = bytes.copyOf()
        val xSign = (copy[31].toInt() ushr 7) and 1
        copy[31] = (copy[31].toInt() and 0x7F).toByte()
        val y = decodeLittleEndian(copy)
        if (y >= P) return null
        val x = recoverX(y, xSign) ?: return null
        return Point(x, y)
    }

    private fun recoverX(y: BigInteger, sign: Int): BigInteger? {
        val y2 = y.multiply(y).mod(P)
        val u = y2.subtract(BigInteger.ONE).mod(P)
        val v = D.multiply(y2).add(BigInteger.ONE).mod(P)
        if (v.signum() == 0) return null
        val xx = u.multiply(v.modInverse(P)).mod(P)
        if (xx.signum() == 0) {
            return if (sign == 0) BigInteger.ZERO else null
        }
        var x = xx.modPow(P.add(BigInteger.valueOf(3L)).shiftRight(3), P)
        if (x.multiply(x).mod(P) != xx) {
            x = x.multiply(SQRT_M1).mod(P)
        }
        if (x.multiply(x).mod(P) != xx) return null
        if ((if (x.testBit(0)) 1 else 0) != sign) {
            x = P.subtract(x).mod(P)
        }
        return x
    }

    fun hkdfSha256(salt: ByteArray, ikm: ByteArray, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(if (salt.isEmpty()) ByteArray(32) else salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val bos = ByteArrayOutputStream()
        var t = ByteArray(0)
        var counter = 1
        while (bos.size() < length) {
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            bos.write(t)
            counter++
        }
        return bos.toByteArray().copyOf(length)
    }

    private fun MessageDigest.updateLenPrefixed(bytes: ByteArray) {
        val len = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(bytes.size.toLong()).array()
        update(len)
        update(bytes)
    }

    private fun decodeLittleEndian(le: ByteArray): BigInteger {
        val be = ByteArray(le.size + 1)
        for (i in le.indices) {
            be[be.size - 1 - i] = le[i]
        }
        return BigInteger(1, be)
    }

    private fun encodeScalar32Le(v: BigInteger): ByteArray {
        val be = v.toByteArray()
        val out = ByteArray(32)
        for (i in 0 until minOf(32, be.size)) {
            val b = be[be.size - 1 - i]
            out[i] = b
        }
        return out
    }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.replace(" ", "")
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
