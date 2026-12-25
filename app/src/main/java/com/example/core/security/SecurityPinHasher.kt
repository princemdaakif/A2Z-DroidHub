package com.example.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Industry-standard salted PBKDF2-HMAC-SHA256 PIN/passcode hasher with constant-time verification.
 * Format: pbkdf2_sha256$<iterations>$<base64Salt>$<base64Hash>
 */
object SecurityPinHasher {
    private const val PREFIX = "pbkdf2_sha256"
    private const val DEFAULT_ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val HASH_BITS = 256
    private val rng = SecureRandom()

    fun isHashed(stored: String): Boolean =
        stored.startsWith("$PREFIX$") && stored.split("$").size == 4

    fun hashPin(rawPin: String, iterations: Int = DEFAULT_ITERATIONS): String {
        val clean = rawPin.trim()
        require(clean.isNotEmpty()) { "PIN cannot be blank" }
        val salt = ByteArray(SALT_BYTES)
        rng.nextBytes(salt)
        val hash = pbkdf2(clean.toCharArray(), salt, iterations)
        val encoder = Base64.getEncoder().withoutPadding()
        return "$PREFIX$$iterations$${encoder.encodeToString(salt)}$${encoder.encodeToString(hash)}"
    }

    fun verifyPin(enteredPin: String, storedValue: String): Boolean {
        val cleanEntered = enteredPin.trim()
        if (cleanEntered.isEmpty() || storedValue.isBlank()) return false
        if (!isHashed(storedValue)) {
            // Backwards-compatible constant-time compare for legacy plaintext PINs prior to migration
            return constantTimeEquals(
                cleanEntered.toByteArray(Charsets.UTF_8),
                storedValue.trim().toByteArray(Charsets.UTF_8)
            )
        }
        val parts = storedValue.split("$")
        if (parts.size != 4) return false
        val iterations = parts[1].toIntOrNull()?.coerceIn(10_000, 500_000) ?: return false
        val decoder = Base64.getDecoder()
        val salt = runCatching { decoder.decode(parts[2]) }.getOrNull() ?: return false
        val expectedHash = runCatching { decoder.decode(parts[3]) }.getOrNull() ?: return false
        val candidateHash = pbkdf2(cleanEntered.toCharArray(), salt, iterations)
        return constantTimeEquals(candidateHash, expectedHash)
    }

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean =
        MessageDigest.isEqual(a, b)

    fun constantTimeStringEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private fun pbkdf2(chars: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(chars, salt, iterations, HASH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
