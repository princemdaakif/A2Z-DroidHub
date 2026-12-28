package com.example.feature.tools.pcmonitor

import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.RSAPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure JVM/Android cryptography for PC Monitor:
 * 1) Key-stretched HMAC-SHA256 pairing secret bound to both nonces + server RSA public key.
 * 2) RSA-2048 OAEP (SHA-1/MGF1 matching .NET Framework RSACryptoServiceProvider.Decrypt(..., true))
 *    to transport fresh 32-byte AES + 32-byte HMAC session keys.
 * 3) AES-256-CBC + HMAC-SHA256 Encrypt-then-MAC frames with sequence counter anti-replay.
 */
object PcMonitorCrypto {

    private const val KDF_ROUNDS = 4096
    private val secureRandom = SecureRandom()

    data class SessionKeys(
        val aesKey: ByteArray,
        val macKey: ByteArray
    )

    fun generateSessionKeys(): SessionKeys {
        val aes = ByteArray(32)
        val mac = ByteArray(32)
        secureRandom.nextBytes(aes)
        secureRandom.nextBytes(mac)
        return SessionKeys(aes, mac)
    }

    fun generateNonce(length: Int = 16): ByteArray {
        val b = ByteArray(length)
        secureRandom.nextBytes(b)
        return b
    }

    fun rsaPublicKeyFromModulusExponent(modulus: ByteArray, exponent: ByteArray): PublicKey {
        val mod = BigInteger(1, modulus)
        val exp = BigInteger(1, exponent)
        val spec = RSAPublicKeySpec(mod, exp)
        return KeyFactory.getInstance("RSA").generatePublic(spec)
    }

    fun encryptSessionKeysWithRsaOaep(publicKey: PublicKey, keys: SessionKeys): ByteArray {
        val combined = ByteArray(64)
        System.arraycopy(keys.aesKey, 0, combined, 0, 32)
        System.arraycopy(keys.macKey, 0, combined, 32, 32)
        val cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, publicKey)
        return cipher.doFinal(combined)
    }

    /**
     * Derives a 32-byte authentication key from the 6-digit pairing code and both nonces
     * using HMAC-SHA256 stretching (matches PowerShell/.NET 4.8 byte-for-byte).
     */
    fun derivePairingAuthKey(
        pairingCode: String,
        serverNonce: ByteArray,
        clientNonce: ByteArray
    ): ByteArray {
        val codeBytes = pairingCode.trim().toByteArray(Charsets.UTF_8)
        val salt = ByteArray(serverNonce.size + clientNonce.size)
        System.arraycopy(serverNonce, 0, salt, 0, serverNonce.size)
        System.arraycopy(clientNonce, 0, salt, serverNonce.size, clientNonce.size)

        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(codeBytes, "HmacSHA256"))
        var current = mac.doFinal(salt)
        for (round in 1 until KDF_ROUNDS) {
            current = mac.doFinal(current)
        }
        return current
    }

    fun computeAuthProof(
        pairingCode: String,
        serverNonce: ByteArray,
        clientNonce: ByteArray,
        rsaModulus: ByteArray,
        rsaExponent: ByteArray
    ): ByteArray {
        val authKey = derivePairingAuthKey(pairingCode, serverNonce, clientNonce)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(authKey, "HmacSHA256"))
        mac.update(serverNonce)
        mac.update(clientNonce)
        mac.update(rsaModulus)
        mac.update(rsaExponent)
        return mac.doFinal()
    }

    /**
     * Encrypts [plaintext] into wire format:
     * `[seq(8B BE)] [iv(16B)] [ciphertextLen(4B BE)] [ciphertext] [hmacSha256(32B)]`
     * where HMAC covers `[seq || iv || ciphertextLen || ciphertext]`.
     */
    fun encryptFrame(
        keys: SessionKeys,
        seq: Long,
        plaintext: ByteArray
    ): ByteArray {
        val iv = ByteArray(16)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keys.aesKey, "AES"), IvParameterSpec(iv))
        val ciphertext = cipher.doFinal(plaintext)

        val headerAndBodyLen = 8 + 16 + 4 + ciphertext.size
        val body = ByteBuffer.allocate(headerAndBodyLen + 32).order(ByteOrder.BIG_ENDIAN)
        body.putLong(seq)
        body.put(iv)
        body.putInt(ciphertext.size)
        body.put(ciphertext)

        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keys.macKey, "HmacSHA256"))
        mac.update(body.array(), 0, headerAndBodyLen)
        val tag = mac.doFinal()
        body.put(tag)
        return body.array()
    }

    /**
     * Verifies HMAC-SHA256 tag (constant time), checks [expectedSeq], and decrypts AES-256-CBC payload.
     */
    fun decryptFrame(
        keys: SessionKeys,
        expectedSeq: Long,
        frameBytes: ByteArray
    ): ByteArray {
        if (frameBytes.size < 8 + 16 + 4 + 32) {
            throw SecurityException("Encrypted frame too short")
        }
        val tagStart = frameBytes.size - 32
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keys.macKey, "HmacSHA256"))
        mac.update(frameBytes, 0, tagStart)
        val expectedTag = mac.doFinal()
        val actualTag = frameBytes.copyOfRange(tagStart, frameBytes.size)
        if (!MessageDigest.isEqual(expectedTag, actualTag)) {
            throw SecurityException("Encrypted message authentication failed")
        }

        val buf = ByteBuffer.wrap(frameBytes, 0, tagStart).order(ByteOrder.BIG_ENDIAN)
        val seq = buf.long
        if (seq != expectedSeq) {
            throw SecurityException("Unexpected frame sequence $seq (expected $expectedSeq)")
        }
        val iv = ByteArray(16)
        buf.get(iv)
        val cipherLen = buf.int
        if (cipherLen <= 0 || cipherLen != tagStart - (8 + 16 + 4)) {
            throw SecurityException("Malformed ciphertext length")
        }
        val ciphertext = ByteArray(cipherLen)
        buf.get(ciphertext)

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keys.aesKey, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(ciphertext)
    }
}
