package com.example.feature.tvremote.wifi

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-Kotlin helpers for:
 * 1) Android TV Remote v2 minimal DER X.509v3 self-signed RSA certificate generation
 * 2) Minimal protobuf wire encoding/decoding for pairing (port 6467) & remote (port 6466)
 * 3) Pairing secret SHA-256 digest computation per Google's Polo/Remote v2 spec
 *
 * Zero external dependencies; works cleanly on Android API 28–36.
 */
object AndroidTvProtoCrypto {

    fun generateSelfSignedClientCert(commonName: String = "A2Z-TV-Remote"): Pair<PrivateKey, X509Certificate> {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val keyPair: KeyPair = kpg.generateKeyPair()
        val certDer = buildSelfSignedCertDer(keyPair, commonName)
        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(certDer.inputStream()) as X509Certificate
        return keyPair.private to cert
    }

    /**
     * Builds a minimal, valid RFC 5280 X.509v3 self-signed certificate signed with SHA256withRSA.
     */
    private fun buildSelfSignedCertDer(keyPair: KeyPair, cn: String): ByteArray {
        val sha256WithRsaAlgId = derSeq(
            derOid(byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B)),
            byteArrayOf(0x05, 0x00) // NULL
        )
        val version = derContextExplicit(0, derInteger(BigInteger.valueOf(2))) // v3
        val serial = derInteger(BigInteger.valueOf(System.currentTimeMillis() and 0x7FFFFFFFL).max(BigInteger.ONE))
        val name = derSeq(
            derSet(
                derSeq(
                    derOid(byteArrayOf(0x55, 0x04, 0x03)), // CN
                    derUtf8String(cn)
                )
            )
        )
        val now = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val notBefore = now.clone() as Calendar
        notBefore.add(Calendar.DAY_OF_YEAR, -1)
        val notAfter = now.clone() as Calendar
        notAfter.add(Calendar.YEAR, 10)
        val validity = derSeq(derUtcTime(notBefore), derUtcTime(notAfter))
        val spki = keyPair.public.encoded // already SubjectPublicKeyInfo DER

        val tbs = derSeq(version, serial, sha256WithRsaAlgId, name, validity, name, spki)
        val sig = Signature.getInstance("SHA256withRSA").run {
            initSign(keyPair.private)
            update(tbs)
            sign()
        }
        val sigBitString = derBitString(sig)
        return derSeq(tbs, sha256WithRsaAlgId, sigBitString)
    }

    /**
     * Computes Android TV Remote v2 Polo secret SHA-256 verification digest:
     * SHA-256(clientModulus || clientExponent || serverModulus || serverExponent || secretBytes)
     * Uses unsigned big-endian bytes without leading 0x00 sign padding.
     */
    fun computePairingDigest(
        clientModulus: BigInteger,
        clientExponent: BigInteger,
        serverModulus: BigInteger,
        serverExponent: BigInteger,
        codeSuffixBytes: ByteArray
    ): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(stripLeadingZero(clientModulus.toByteArray()))
        md.update(stripLeadingZero(clientExponent.toByteArray()))
        md.update(stripLeadingZero(serverModulus.toByteArray()))
        md.update(stripLeadingZero(serverExponent.toByteArray()))
        md.update(codeSuffixBytes)
        return md.digest()
    }

    fun parseHexPin(pin: String): ByteArray? {
        val clean = pin.trim().uppercase(Locale.US).replace(" ", "").replace("-", "")
        if (clean.length != 6) return null
        if (!clean.all { it in '0'..'9' || it in 'A'..'F' }) return null
        return ByteArray(3) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    fun stripLeadingZero(bytes: ByteArray): ByteArray =
        if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes

    fun certFingerprintSha256(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    // --- Minimal Protobuf Wire Codec ---

    fun encodeVarint(value: Long): ByteArray {
        var v = value
        val out = ByteArrayOutputStream()
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                return out.toByteArray()
            }
            out.write(((v.toInt() and 0x7F) or 0x80))
            v = v ushr 7
        }
    }

    fun pbFieldVarint(fieldNum: Int, value: Long): ByteArray =
        encodeVarint(((fieldNum shl 3) or 0).toLong()) + encodeVarint(value)

    fun pbFieldBytes(fieldNum: Int, data: ByteArray): ByteArray =
        encodeVarint(((fieldNum shl 3) or 2).toLong()) + encodeVarint(data.size.toLong()) + data

    fun pbFieldString(fieldNum: Int, text: String): ByteArray =
        pbFieldBytes(fieldNum, text.toByteArray(Charsets.UTF_8))

    fun pbLengthDelimitedPacket(payload: ByteArray): ByteArray =
        encodeVarint(payload.size.toLong()) + payload

    /** PairingMessage wrapper (protocol_version=2, status=OK(200), payload field). */
    fun buildPairingRequest(serviceName: String = "a2z_tv_remote", clientName: String = "A2Z DroidHub"): ByteArray {
        val inner = pbFieldString(1, serviceName) + pbFieldString(2, clientName)
        return pbFieldVarint(1, 2) + pbFieldVarint(2, 200) + pbFieldBytes(10, inner)
    }

    fun buildPairingOptionHex6(): ByteArray {
        val inputEnc = pbFieldVarint(1, 3) + pbFieldVarint(2, 6) // ENCODING_TYPE_HEXADECIMAL=3, length=6
        val outputEnc = pbFieldVarint(1, 3) + pbFieldVarint(2, 6)
        val inner = pbFieldBytes(1, inputEnc) + pbFieldBytes(2, outputEnc) + pbFieldVarint(3, 1) // ROLE_TYPE_INPUT=1
        return pbFieldVarint(1, 2) + pbFieldVarint(2, 200) + pbFieldBytes(20, inner)
    }

    fun buildPairingConfigurationHex6(): ByteArray {
        val enc = pbFieldVarint(1, 3) + pbFieldVarint(2, 6)
        val inner = pbFieldBytes(1, enc) + pbFieldVarint(2, 1) // client_role = INPUT
        return pbFieldVarint(1, 2) + pbFieldVarint(2, 200) + pbFieldBytes(30, inner)
    }

    fun buildPairingSecret(digest: ByteArray): ByteArray {
        val inner = pbFieldBytes(1, digest)
        return pbFieldVarint(1, 2) + pbFieldVarint(2, 200) + pbFieldBytes(40, inner)
    }

    /** RemoteMessage helpers (port 6466). */
    fun buildRemoteConfigure(model: String = "Android", vendor: String = "A2Z DroidHub"): ByteArray {
        val devInfo = pbFieldString(1, model) +
            pbFieldString(2, vendor) +
            pbFieldVarint(3, 1) +
            pbFieldString(4, "1") +
            pbFieldString(5, "com.deviceinfo.yfrxwb") +
            pbFieldString(6, "1.0")
        val cfg = pbFieldVarint(1, 622) + pbFieldBytes(2, devInfo)
        return pbFieldBytes(1, cfg)
    }

    fun buildRemoteSetActive(features: Long = 622): ByteArray =
        pbFieldBytes(2, pbFieldVarint(1, features))

    fun buildRemotePingResponse(val1: Long): ByteArray =
        pbFieldBytes(9, pbFieldVarint(1, val1))

    fun buildRemoteKeyInject(keyCode: Int, direction: Int = 3): ByteArray {
        // direction: 1=START_LONG, 2=END_LONG, 3=SHORT
        val inject = pbFieldVarint(1, keyCode.toLong()) + pbFieldVarint(2, direction.toLong())
        return pbFieldBytes(10, inject)
    }

    fun buildRemoteAppLinkLaunch(uri: String): ByteArray =
        pbFieldBytes(90, pbFieldString(1, uri))

    fun parseTopLevelFields(data: ByteArray): Map<Int, List<PbValue>> {
        val result = mutableMapOf<Int, MutableList<PbValue>>()
        var i = 0
        while (i < data.size) {
            val (tag, nextI) = readVarint(data, i) ?: break
            i = nextI
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 0x07L).toInt()
            val value = when (wireType) {
                0 -> {
                    val (v, n) = readVarint(data, i) ?: break
                    i = n
                    PbValue.Varint(v)
                }
                2 -> {
                    val (len, n) = readVarint(data, i) ?: break
                    i = n
                    val end = (i + len.toInt()).coerceAtMost(data.size)
                    val bytes = data.copyOfRange(i, end)
                    i = end
                    PbValue.Bytes(bytes)
                }
                else -> break
            }
            result.getOrPut(fieldNum) { mutableListOf() }.add(value)
        }
        return result
    }

    fun readVarint(data: ByteArray, offset: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var i = offset
        while (i < data.size && shift < 64) {
            val b = data[i++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return result to i
            shift += 7
        }
        return null
    }

    sealed class PbValue {
        data class Varint(val value: Long) : PbValue()
        data class Bytes(val data: ByteArray) : PbValue()
    }

    // --- ASN.1 DER primitives ---
    private fun derLen(length: Int): ByteArray {
        if (length < 128) return byteArrayOf(length.toByte())
        val out = ByteArrayOutputStream()
        var n = length
        val bytes = mutableListOf<Byte>()
        while (n > 0) {
            bytes.add(0, (n and 0xFF).toByte())
            n = n ushr 8
        }
        out.write(0x80 or bytes.size)
        bytes.forEach { out.write(it.toInt()) }
        return out.toByteArray()
    }

    private fun derTlv(tag: Int, content: ByteArray): ByteArray =
        byteArrayOf(tag.toByte()) + derLen(content.size) + content

    private fun derSeq(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return derTlv(0x30, out.toByteArray())
    }

    private fun derSet(vararg items: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        items.forEach { out.write(it) }
        return derTlv(0x31, out.toByteArray())
    }

    private fun derOid(oidBytes: ByteArray): ByteArray = derTlv(0x06, oidBytes)
    private fun derUtf8String(text: String): ByteArray = derTlv(0x0C, text.toByteArray(Charsets.UTF_8))
    private fun derInteger(value: BigInteger): ByteArray = derTlv(0x02, value.toByteArray())
    private fun derBitString(bytes: ByteArray): ByteArray = derTlv(0x03, byteArrayOf(0x00) + bytes)
    private fun derContextExplicit(tagNum: Int, content: ByteArray): ByteArray = derTlv(0xA0 or tagNum, content)
    private fun derUtcTime(cal: Calendar): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derTlv(0x17, fmt.format(cal.time).toByteArray(Charsets.US_ASCII))
    }

    fun shortFingerprint(fullFingerprint: String): String {
        val parts = fullFingerprint.split(":").filter { it.isNotBlank() }
        return if (parts.size >= 8) {
            parts.take(4).joinToString(":") + "…" + parts.takeLast(2).joinToString(":")
        } else {
            fullFingerprint
        }
    }

    /** Utility: Base64-safe serialization for client cert persistence in vault if needed later. */
    fun encodeCertB64(cert: X509Certificate): String = Base64.encodeToString(cert.encoded, Base64.NO_WRAP)

    /** Utility: keeps JSON pairing metadata compact & safe without logging raw keys. */
    fun buildStoredPairingMeta(certDerB64: String, keyPkcs8B64: String, serverFingerprint: String): String =
        JSONObject().apply {
            put("cert", certDerB64)
            put("key", keyPkcs8B64)
            put("serverFp", serverFingerprint)
        }.toString()

    /** Quick-launch and deep-link payload for Samsung Tizen WebSocket channel. */
    fun samsungAppLaunchPayload(appId: String, metaTag: String? = null): String = JSONObject().apply {
        put("method", "ms.channel.emit")
        put(
            "params",
            JSONObject().apply {
                put("event", "ed.apps.launch")
                put("to", "host")
                put(
                    "data",
                    JSONObject().apply {
                        put("appId", appId)
                        put("action_type", if (metaTag.isNullOrBlank()) "NATIVE_LAUNCH" else "DEEP_LINK")
                        if (!metaTag.isNullOrBlank()) {
                            put("metaTag", metaTag)
                        }
                    }
                )
            }
        )
    }.toString()

    /** Quick-launch and deep-link payload for LG webOS SSAP launcher. */
    fun lgLaunchPayload(
        id: String,
        appId: String,
        contentId: String? = null,
        params: JSONObject? = null
    ): String = JSONObject().apply {
        put("id", id)
        put("type", "request")
        put("uri", "ssap://system.launcher/launch")
        put(
            "payload",
            JSONObject().apply {
                put("id", appId)
                if (!contentId.isNullOrBlank()) put("contentId", contentId)
                if (params != null && params.length() > 0) put("params", params)
            }
        )
    }.toString()

    fun lgListLaunchPointsPayload(id: String): String = JSONObject().apply {
        put("id", id)
        put("type", "request")
        put("uri", "ssap://com.webos.applicationManager/listLaunchPoints")
    }.toString()

    fun sonyLaunchJson(appUri: String): String = JSONObject().apply {
        put("method", "setActiveApp")
        put("id", 5)
        put("version", "1.0")
        put("params", JSONArray().put(JSONObject().put("uri", appUri)))
    }.toString()
}
