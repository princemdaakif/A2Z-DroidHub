package com.example.feature.transfer

import android.graphics.Bitmap
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class TransferPairingPayload(
    val host: String,
    val port: Int,
    val base64Key: String,
    val pinCode6: String,
    val transport: String, // WIFI_DIRECT, HOTSPOT, SAME_WIFI
    val ssid: String = "",
    val passphrase: String = "",
    val mode: String = "FILE_TRANSFER" // FILE_TRANSFER or PHONE_CLONE
) {
    fun toQrString(): String = listOf(
        "DROIDHUB_TX",
        host,
        port.toString(),
        base64Key,
        pinCode6,
        transport,
        ssid,
        passphrase,
        mode
    ).joinToString("|")

    companion object {
        fun parse(raw: String): TransferPairingPayload? {
            val parts = raw.trim().split("|")
            if (parts.size < 6 || parts[0] != "DROIDHUB_TX") return null
            val host = parts[1].trim()
            val port = parts[2].trim().toIntOrNull() ?: return null
            val b64Key = parts[3].trim()
            if (host.isBlank() || b64Key.isBlank() || port !in 1..65535) return null
            return TransferPairingPayload(
                host = host,
                port = port,
                base64Key = b64Key,
                pinCode6 = parts[4].trim(),
                transport = parts[5].trim(),
                ssid = parts.getOrNull(6).orEmpty(),
                passphrase = parts.getOrNull(7).orEmpty(),
                mode = parts.getOrNull(8).orEmpty().ifBlank { "FILE_TRANSFER" }
            )
        }
    }
}

/**
 * AES-256-GCM frame/stream encryption + SHA-256 file verification + QR pairing generator.
 */
object TransferCrypto {
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private val rng = SecureRandom()

    fun generateAes256Key(): SecretKey {
        val kg = KeyGenerator.getInstance("AES")
        kg.init(256, rng)
        return kg.generateKey()
    }

    fun generateSixDigitCode(): String = (100000 + rng.nextInt(900000)).toString()

    fun generateFourDigitCode(): String = (1000 + rng.nextInt(9000)).toString()

    fun generateLaneToken(byteCount: Int = 16): String {
        val bytes = ByteArray(byteCount).also { rng.nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun deriveKeyFromPairingCode(code: String): SecretKey {
        val md = MessageDigest.getInstance("SHA-256")
        val raw = md.digest("A2Z_DROIDHUB_V2::$code".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(raw, "AES")
    }

    fun crc32(data: ByteArray, length: Int = data.size): Long {
        val crc = java.util.zip.CRC32()
        crc.update(data, 0, length)
        return crc.value
    }

    fun keyToBase64(key: SecretKey): String =
        Base64.encodeToString(key.encoded, Base64.NO_WRAP)

    fun keyFromBase64(b64: String): SecretKey {
        val raw = Base64.decode(b64, Base64.NO_WRAP)
        return SecretKeySpec(raw, "AES")
    }

    /** Creates a thread-local AES/GCM/NoPadding Cipher instance to avoid per-chunk allocations. */
    fun newGcmCipher(): Cipher = Cipher.getInstance("AES/GCM/NoPadding")

    fun encryptChunk(
        plain: ByteArray,
        length: Int,
        key: SecretKey,
        cipher: Cipher = newGcmCipher()
    ): Pair<ByteArray, ByteArray> {
        val iv = ByteArray(GCM_IV_LEN).also { rng.nextBytes(it) }
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plain, 0, length)
        return iv to encrypted
    }

    fun decryptChunk(
        iv: ByteArray,
        cipherText: ByteArray,
        key: SecretKey,
        cipher: Cipher = newGcmCipher()
    ): ByteArray {
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherText)
    }

    fun writeEncryptedFrame(out: DataOutputStream, plain: ByteArray, length: Int, key: SecretKey) {
        writeEncryptedFrameWithCipher(out, plain, length, key, newGcmCipher())
    }

    fun writeEncryptedFrameWithCipher(
        out: DataOutputStream,
        plain: ByteArray,
        length: Int,
        key: SecretKey,
        cipher: Cipher
    ) {
        val (iv, enc) = encryptChunk(plain, length, key, cipher)
        out.writeInt(iv.size)
        out.write(iv)
        out.writeInt(enc.size)
        out.write(enc)
    }

    fun readEncryptedFrame(input: DataInputStream, key: SecretKey): ByteArray =
        readEncryptedFrameWithCipher(input, key, newGcmCipher())

    fun readEncryptedFrameWithCipher(
        input: DataInputStream,
        key: SecretKey,
        cipher: Cipher
    ): ByteArray {
        val ivLen = input.readInt()
        require(ivLen in 1..64) { "Invalid IV length" }
        val iv = ByteArray(ivLen)
        input.readFully(iv)
        val encLen = input.readInt()
        require(encLen in 0..(4 * 1024 * 1024)) { "Invalid frame length" }
        val enc = ByteArray(encLen)
        input.readFully(enc)
        return decryptChunk(iv, enc, key, cipher)
    }

    fun sha256Hex(md: MessageDigest): String =
        md.digest().joinToString("") { "%02x".format(it) }

    fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(64 * 1024)
            var n: Int
            while (fis.read(buf).also { n = it } > 0) md.update(buf, 0, n)
        }
        return sha256Hex(md)
    }

    fun generateQrBitmap(content: String, sizePx: Int = 540): Bitmap? = runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
        }
        bmp
    }.getOrNull()
}
