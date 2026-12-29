package com.example.feature.tvremote.adb

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.net.Socket
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/**
 * Manages the persistent RSA-2048 ADB keypair, Android's 524-byte RSAPublicKey struct,
 * SHA-1 AUTH token signatures, and self-signed X.509 certificate for TLS Wireless Debugging.
 */
@Singleton
class AdbKeyManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val keyLock = Any()

    @Volatile
    private var cachedMaterial: AdbKeyMaterial? = null

    data class AdbKeyMaterial(
        val keyPair: KeyPair,
        val certificate: X509Certificate
    )

    fun getOrCreateMaterial(): AdbKeyMaterial {
        cachedMaterial?.let { return it }
        synchronized(keyLock) {
            cachedMaterial?.let { return it }
            val dir = runCatching { File(context.filesDir, "tv_adb").apply { mkdirs() } }.getOrNull()
            val privFile = dir?.let { File(it, "adbkey.pkcs8") }
            val pubFile = dir?.let { File(it, "adbkey.x509") }
            val certFile = dir?.let { File(it, "adbcert.der") }

            val loaded: AdbKeyMaterial? = if (privFile?.exists() == true && pubFile?.exists() == true) {
                runCatching {
                    val kf = KeyFactory.getInstance("RSA")
                    val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                    val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                    val kp = KeyPair(pub, priv)
                    val cert = if (certFile?.exists() == true) {
                        CertificateFactory.getInstance("X.509")
                            .generateCertificate(ByteArrayInputStream(certFile.readBytes())) as X509Certificate
                    } else {
                        buildSelfSignedX509Cert(kp).also { c ->
                            runCatching { certFile?.writeBytes(c.encoded) }
                        }
                    }
                    AdbKeyMaterial(kp, cert)
                }.getOrNull()
            } else {
                null
            }

            val created = loaded ?: generateNewMaterial().also { mat ->
                runCatching {
                    privFile?.writeBytes(mat.keyPair.private.encoded)
                    pubFile?.writeBytes(mat.keyPair.public.encoded)
                    certFile?.writeBytes(mat.certificate.encoded)
                }
            }
            cachedMaterial = created
            return created
        }
    }

    fun signAuthToken(token: ByteArray): ByteArray {
        val mat = getOrCreateMaterial()
        return signAuthTokenWithKey(token, mat.keyPair.private)
    }

    fun getAdbPublicKeyPayload(label: String = "A2Z-DroidHub@android"): ByteArray {
        val mat = getOrCreateMaterial()
        return formatAdbPublicKeyPayload(mat.keyPair.public as RSAPublicKey, label)
    }

    fun getAdbKeyFingerprintSha256(): String {
        val payload = getAdbPublicKeyPayload()
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(payload)
        return digest.joinToString(":") { b -> "%02X".format(b.toInt() and 0xFF) }
    }

    fun createTlsContext(): SSLContext {
        val mat = getOrCreateMaterial()
        val alias = "a2z_adb_client"
        val keyManager = object : X509ExtendedKeyManager() {
            override fun getClientAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String> =
                arrayOf(alias)

            override fun chooseClientAlias(
                keyType: Array<out String>?,
                issuers: Array<out java.security.Principal>?,
                socket: Socket?
            ): String = alias

            override fun chooseEngineClientAlias(
                keyType: Array<out String>?,
                issuers: Array<out java.security.Principal>?,
                engine: SSLEngine?
            ): String = alias

            override fun getServerAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String>? = null
            override fun chooseServerAlias(keyType: String?, issuers: Array<out java.security.Principal>?, socket: Socket?): String? = null
            override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out java.security.Principal>?, engine: SSLEngine?): String? = null

            override fun getCertificateChain(aliasName: String?): Array<X509Certificate> =
                arrayOf(mat.certificate)

            override fun getPrivateKey(aliasName: String?): PrivateKey = mat.keyPair.private
        }

        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val ctx = runCatching { SSLContext.getInstance("TLSv1.3") }
            .getOrElse { SSLContext.getInstance("TLS") }
        ctx.init(arrayOf(keyManager), arrayOf<TrustManager>(trustAll), SecureRandom())
        return ctx
    }

    companion object {
        private const val RSA_KEY_WORDS = 64 // 2048 bits / 32 bits
        private val SHA1_DIGEST_INFO_PREFIX = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
            0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
        )

        fun generateNewMaterial(): AdbKeyMaterial {
            val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, SecureRandom()) }
            val kp = kpg.generateKeyPair()
            val cert = buildSelfSignedX509Cert(kp)
            return AdbKeyMaterial(kp, cert)
        }

        fun signAuthTokenWithKey(token: ByteArray, privateKey: PrivateKey): ByteArray {
            val padded = ByteArray(SHA1_DIGEST_INFO_PREFIX.size + token.size)
            System.arraycopy(SHA1_DIGEST_INFO_PREFIX, 0, padded, 0, SHA1_DIGEST_INFO_PREFIX.size)
            System.arraycopy(token, 0, padded, SHA1_DIGEST_INFO_PREFIX.size, token.size)
            val sig = Signature.getInstance("NONEwithRSA")
            sig.initSign(privateKey)
            sig.update(padded)
            return sig.sign()
        }

        /**
         * Encodes a 2048-bit RSA public key into Android's exact 524-byte little-endian
         * RSAPublicKey binary layout:
         * [len=64 (4B)] [n0inv (4B)] [n (256B)] [rr (256B)] [exponent (4B)]
         */
        fun encodeAndroidRsaPublicKey(publicKey: RSAPublicKey): ByteArray {
            val n = publicKey.modulus
            val wordMask = BigInteger.ONE.shiftLeft(32)
            val n0inv = n.mod(wordMask).modInverse(wordMask).negate().mod(wordMask).toInt()
            val rr = BigInteger.ONE.shiftLeft(2048).modPow(BigInteger.valueOf(2L), n)

            val buf = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(RSA_KEY_WORDS)
            buf.putInt(n0inv)

            val mask32 = BigInteger.valueOf(0xFFFF_FFFFL)
            for (i in 0 until RSA_KEY_WORDS) {
                buf.putInt(n.shiftRight(i * 32).and(mask32).toInt())
            }
            for (i in 0 until RSA_KEY_WORDS) {
                buf.putInt(rr.shiftRight(i * 32).and(mask32).toInt())
            }
            buf.putInt(publicKey.publicExponent.toInt())
            return buf.array()
        }

        fun formatAdbPublicKeyPayload(
            publicKey: RSAPublicKey,
            label: String = "A2Z-DroidHub@android",
            includeNullTerminator: Boolean = true
        ): ByteArray {
            val structBytes = encodeAndroidRsaPublicKey(publicKey)
            val b64 = Base64.getEncoder().encodeToString(structBytes)
            val text = if (includeNullTerminator) "$b64 $label\u0000" else "$b64 $label"
            return text.toByteArray(Charsets.UTF_8)
        }

        /**
         * Pure-Kotlin ASN.1 DER generator for a valid self-signed X.509 v3 certificate
         * using SHA256withRSA (works on Android API 28+ and pure JVM unit tests).
         */
        fun buildSelfSignedX509Cert(keyPair: KeyPair): X509Certificate {
            val now = Date(System.currentTimeMillis() - 86_400_000L)
            val expiry = Date(System.currentTimeMillis() + 3650L * 86_400_000L)
            val serial = BigInteger(63, SecureRandom()).abs().max(BigInteger.ONE)

            val sha256WithRsaAlgId = derSeq(
                derOid(byteArrayOf(0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 0x01, 0x01, 0x0b)),
                derNull()
            )
            val issuer = derSeq(
                derSet(
                    derSeq(
                        derOid(byteArrayOf(0x55, 0x04, 0x03)), // CN
                        derUtf8String("A2Z DroidHub")
                    )
                )
            )
            val validity = derSeq(derUtcTime(now), derUtcTime(expiry))
            val spki = keyPair.public.encoded

            val tbs = derSeq(
                derExplicit(0, derInteger(BigInteger.valueOf(2))), // v3
                derInteger(serial),
                sha256WithRsaAlgId,
                issuer,
                validity,
                issuer,
                spki
            )

            val sigEngine = Signature.getInstance("SHA256withRSA").apply {
                initSign(keyPair.private)
                update(tbs)
            }
            val signatureBytes = sigEngine.sign()
            val certDer = derSeq(tbs, sha256WithRsaAlgId, derBitString(signatureBytes))
            return CertificateFactory.getInstance("X.509")
                .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
        }

        private fun derTag(tag: Int, content: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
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
                    out.write((len ushr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
            }
            out.write(content)
            return out.toByteArray()
        }

        private fun derSeq(vararg parts: ByteArray): ByteArray {
            val bos = ByteArrayOutputStream()
            parts.forEach { bos.write(it) }
            return derTag(0x30, bos.toByteArray())
        }

        private fun derSet(part: ByteArray): ByteArray = derTag(0x31, part)
        private fun derOid(oidBytes: ByteArray): ByteArray = derTag(0x06, oidBytes)
        private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)
        private fun derInteger(v: BigInteger): ByteArray = derTag(0x02, v.toByteArray())
        private fun derUtf8String(text: String): ByteArray = derTag(0x0C, text.toByteArray(Charsets.UTF_8))
        private fun derExplicit(idx: Int, content: ByteArray): ByteArray = derTag(0xA0 or idx, content)
        private fun derBitString(bytes: ByteArray): ByteArray = derTag(0x03, byteArrayOf(0x00) + bytes)

        private fun derUtcTime(date: Date): ByteArray {
            val sdf = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return derTag(0x17, sdf.format(date).toByteArray(Charsets.US_ASCII))
        }
    }
}
