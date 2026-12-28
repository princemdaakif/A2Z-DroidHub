package com.example

import com.example.feature.tools.pcmonitor.PcMonitorClient
import com.example.feature.tools.pcmonitor.PcMonitorCrypto
import com.example.feature.tools.pcmonitor.PcTelemetrySnapshot
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import javax.crypto.Cipher

class PcMonitorTest {

    @Test
    fun pairingAuthProof_matchesValidCodeAndRejectsWrongCode() {
        val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val pair = kpg.generateKeyPair()
        val pub = pair.public as RSAPublicKey
        val mod = pub.modulus.toByteArray()
        val exp = pub.publicExponent.toByteArray()
        val serverNonce = PcMonitorCrypto.generateNonce(16)
        val clientNonce = PcMonitorCrypto.generateNonce(16)

        val proofGood = PcMonitorCrypto.computeAuthProof("482910", serverNonce, clientNonce, mod, exp)
        val proofSame = PcMonitorCrypto.computeAuthProof(" 482910 ", serverNonce, clientNonce, mod, exp)
        val proofWrong = PcMonitorCrypto.computeAuthProof("482911", serverNonce, clientNonce, mod, exp)

        assertArrayEquals(proofGood, proofSame)
        assertFalse(proofGood.contentEquals(proofWrong))

        // Verify RSA-OAEP session key transport round-trip
        val rebuiltPub = PcMonitorCrypto.rsaPublicKeyFromModulusExponent(mod, exp)
        val sessionKeys = PcMonitorCrypto.generateSessionKeys()
        val encrypted = PcMonitorCrypto.encryptSessionKeysWithRsaOaep(rebuiltPub, sessionKeys)

        val rsaDec = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding")
        rsaDec.init(Cipher.DECRYPT_MODE, pair.private)
        val rawKeys = rsaDec.doFinal(encrypted)
        assertEquals(64, rawKeys.size)
        assertArrayEquals(sessionKeys.aesKey, rawKeys.copyOfRange(0, 32))
        assertArrayEquals(sessionKeys.macKey, rawKeys.copyOfRange(32, 64))
    }

    @Test
    fun encryptedFrame_roundTripsAndRejectsTamperOrReplay() {
        val keys = PcMonitorCrypto.generateSessionKeys()
        val payload = """{"pcName":"Shop PC","cpuPercent":34}""".toByteArray(Charsets.UTF_8)
        val frame = PcMonitorCrypto.encryptFrame(keys, 1L, payload)

        val decrypted = PcMonitorCrypto.decryptFrame(keys, 1L, frame)
        assertArrayEquals(payload, decrypted)

        // Replay / out-of-order sequence must fail
        var replayFailed = false
        try {
            PcMonitorCrypto.decryptFrame(keys, 2L, frame)
        } catch (_: SecurityException) {
            replayFailed = true
        }
        assertTrue(replayFailed)

        // Bit flip inside ciphertext/header must fail HMAC verification
        val tampered = frame.clone()
        tampered[20] = (tampered[20].toInt() xor 0xFF).toByte()
        var tamperFailed = false
        try {
            PcMonitorCrypto.decryptFrame(keys, 1L, tampered)
        } catch (_: SecurityException) {
            tamperFailed = true
        }
        assertTrue(tamperFailed)
    }

    @Test
    fun discoveryAndTelemetryJson_parseValidAndNullTempCleanly() {
        val discovered = PcMonitorClient.parseDiscoveryReply("A2Z_PCMON_HERE|Shop PC|48720", "192.168.1.45", 1000L)
        assertNotNull(discovered)
        assertEquals("Shop PC", discovered!!.name)
        assertEquals("192.168.1.45", discovered.host)
        assertEquals(48720, discovered.port)

        assertNull(PcMonitorClient.parseDiscoveryReply("OTHER_PROTO|PC|48720", "192.168.1.45"))
        assertNull(PcMonitorClient.parseDiscoveryReply("A2Z_PCMON_HERE|PC|99999", "192.168.1.45"))

        val jsonWithNullTemp = """
            {
              "pcName": "Shop PC",
              "cpuPercent": 34,
              "ramPercent": 61,
              "ramDetail": "9.8 / 16.0 GB",
              "cpuTempCelsius": null,
              "cpuTempNote": "Run LibreHardwareMonitor or Admin for CPU temp",
              "diskUsedPercent": 70,
              "diskDetail": "350 / 500 GB",
              "netDownMBps": 4.2,
              "netUpMBps": 0.6
            }
        """.trimIndent()
        val snap = PcMonitorClient.parseTelemetryJson(jsonWithNullTemp, 2000L)
        assertEquals("Shop PC", snap.pcName)
        assertEquals(34, snap.cpuPercent)
        assertEquals(61, snap.ramPercent)
        assertNull(snap.cpuTempCelsius)
        assertTrue(snap.cpuTempNote!!.contains("LibreHardwareMonitor"))
        assertEquals(70, snap.diskUsedPercent)
        assertEquals("Down 4.2 MB/s, up 0.6 MB/s", snap.networkSummary)

        val fallbackSnap = PcTelemetrySnapshot(netDownMBps = 0.0, netUpMBps = 0.0)
        assertEquals("Down 0.0 MB/s, up 0.0 MB/s", fallbackSnap.networkSummary)

        val helloJson = """{"pcName":"WORKSTATION","modulus":"AQAB","exponent":"AQAB","serverNonce":"AQIDBA=="}"""
        val hello = PcMonitorClient.parseHelloJson(helloJson)
        assertEquals("WORKSTATION", hello.pcName)
        assertEquals("AQIDBA==", Base64.getEncoder().encodeToString(hello.serverNonce))
    }
}
