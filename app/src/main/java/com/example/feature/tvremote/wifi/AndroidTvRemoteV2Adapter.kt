package com.example.feature.tvremote.wifi

import android.util.Base64
import com.example.feature.tvremote.SavedTvProfile
import com.example.feature.tvremote.TvCommand
import com.example.feature.tvremote.TvCommandResult
import com.example.feature.tvremote.TvConnectionState
import com.example.feature.tvremote.TvDeepLinkRequest
import com.example.feature.tvremote.TvQuickApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import javax.net.SocketFactory
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Hardened Android TV / Google TV Remote v2 TLS adapter:
 * - Strict RSA X.509 certificate pinning: throws CertificateException inside X509TrustManager
 *   during TLS handshake if the TV's certificate SHA-256 fingerprint diverges from the pinned value.
 * - Uses bounded socket connect timeouts and binds to the active Wi-Fi network SocketFactory when available.
 * - Performs Polo TLS pairing on port 6467 and persists encrypted credentials via onTokenIssued.
 * - Automatically reconnects on port 6466 with bounded exponential backoff (1.5s -> 3s -> 6s -> 12s).
 * - Supports RemoteKeyInject and RemoteAppLinkLaunchRequest (including deep links).
 */
class AndroidTvRemoteV2Adapter(
    private val profile: SavedTvProfile,
    private val savedPairingJson: String?,
    private val wifiSocketFactory: SocketFactory? = null
) : WifiTvAdapter {

    private var remoteSocket: SSLSocket? = null
    private var remoteOut: OutputStream? = null
    private var readerJob: Job? = null
    private var reconnectJob: Job? = null
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var pairingSocket: SSLSocket? = null
    private var pairingOut: OutputStream? = null
    private var pairingIn: DataInputStream? = null
    private var pendingClientCert: X509Certificate? = null
    private var pendingClientKey: PrivateKey? = null
    private var pendingServerCert: X509Certificate? = null
    private var pendingStateCb: ((TvConnectionState, String) -> Unit)? = null
    private var pendingTokenCb: ((String) -> Unit)? = null

    private var activeClientKey: PrivateKey? = null
    private var activeClientCert: X509Certificate? = null
    private var pinnedServerFingerprint: String? = null

    @Volatile
    private var connected: Boolean = false

    @Volatile
    private var userDisconnected: Boolean = false

    override fun getVerifiedCertFingerprint(): String? = pinnedServerFingerprint

    override suspend fun connect(
        onStateChanged: (TvConnectionState, String) -> Unit,
        onTokenIssued: (String) -> Unit
    ): TvCommandResult = withContext(Dispatchers.IO) {
        disconnect()
        userDisconnected = false
        pendingStateCb = onStateChanged
        pendingTokenCb = onTokenIssued

        val restored = restoreCredentials(savedPairingJson)
        if (restored != null) {
            val (key, cert, fp) = restored
            if (fp.isNotBlank()) {
                activeClientKey = key
                activeClientCert = cert
                pinnedServerFingerprint = fp
                val remoteRes = connectRemotePort6466(key, cert, fp, onStateChanged)
                if (remoteRes.success) return@withContext remoteRes
                // Do not auto-bypass if certificate fingerprint explicitly mismatched
                if (remoteRes.message.contains("certificate changed", ignoreCase = true)) {
                    return@withContext remoteRes
                }
            }
        }

        return@withContext startPairingPort6467(onStateChanged)
    }

    private fun openTcpSocket(host: String, port: Int, connectTimeoutMs: Int): Socket {
        val raw = wifiSocketFactory?.createSocket() ?: Socket()
        raw.keepAlive = true
        raw.tcpNoDelay = true
        raw.connect(InetSocketAddress(host, port), connectTimeoutMs)
        return raw
    }

    private fun startPairingPort6467(
        onStateChanged: (TvConnectionState, String) -> Unit
    ): TvCommandResult {
        onStateChanged(TvConnectionState.CONNECTING, "Starting TLS pairing with ${profile.hostIp}:6467...")
        return runCatching {
            val (privKey, clientCert) = AndroidTvProtoCrypto.generateSelfSignedClientCert()
            var capturedServerCert: X509Certificate? = null
            val sslCtx = buildSslContext(
                privateKey = privKey,
                clientCert = clientCert,
                expectedServerFp = null,
                onServerChain = { chain ->
                    val leaf = chain.firstOrNull()
                        ?: throw CertificateException("TV presented an empty certificate chain.")
                    val rsa = leaf.publicKey as? RSAPublicKey
                        ?: throw CertificateException("TV certificate does not use RSA public key.")
                    if (rsa.modulus.bitLength() < 1024) {
                        throw CertificateException("TV certificate key length is too weak.")
                    }
                    capturedServerCert = leaf
                }
            )
            val baseSocket = openTcpSocket(profile.hostIp, 6467, 4500)
            val socket = (sslCtx.socketFactory.createSocket(baseSocket, profile.hostIp, 6467, true) as SSLSocket).apply {
                soTimeout = 10_000
                enabledProtocols = supportedProtocols.filter { it.startsWith("TLSv1.2") || it.startsWith("TLSv1.3") }.toTypedArray()
                startHandshake()
            }
            val serverCert = capturedServerCert
                ?: (socket.session.peerCertificates.firstOrNull() as? X509Certificate)
                ?: return@runCatching TvCommandResult(false, "TV did not present a valid pairing certificate.")

            val input = DataInputStream(socket.inputStream)
            val output = socket.outputStream

            // Step 1: PairingRequest
            writePacket(output, AndroidTvProtoCrypto.buildPairingRequest())
            readPacket(input) ?: return@runCatching TvCommandResult(false, "TV closed pairing before acknowledging request.")

            // Step 2: PairingOption (6-hex input/output)
            writePacket(output, AndroidTvProtoCrypto.buildPairingOptionHex6())
            readPacket(input) ?: return@runCatching TvCommandResult(false, "TV rejected pairing encoding options.")

            // Step 3: PairingConfiguration
            writePacket(output, AndroidTvProtoCrypto.buildPairingConfigurationHex6())
            readPacket(input) ?: return@runCatching TvCommandResult(false, "TV failed to display pairing PIN.")

            val fp = AndroidTvProtoCrypto.certFingerprintSha256(serverCert)
            pairingSocket = socket
            pairingOut = output
            pairingIn = input
            pendingClientCert = clientCert
            pendingClientKey = privKey
            pendingServerCert = serverCert
            pinnedServerFingerprint = fp

            onStateChanged(
                TvConnectionState.PAIRING,
                "Verify TV cert ${AndroidTvProtoCrypto.shortFingerprint(fp)} & enter the 6-char code."
            )
            TvCommandResult(
                success = false,
                message = "Enter the 6-character pairing code shown on your TV.",
                requiresPairing = true
            )
        }.getOrElse { err ->
            closePairingSocket()
            onStateChanged(TvConnectionState.ERROR, "Android TV pairing failed")
            TvCommandResult(
                false,
                "Could not start Android TV pairing on port 6467: ${err.message ?: "connection refused"}"
            )
        }
    }

    override suspend fun submitPairingPin(pin: String): TvCommandResult = withContext(Dispatchers.IO) {
        val out = pairingOut
        val input = pairingIn
        val clientCert = pendingClientCert
        val clientKey = pendingClientKey
        val serverCert = pendingServerCert
        if (out == null || input == null || clientCert == null || clientKey == null || serverCert == null) {
            return@withContext TvCommandResult(false, "Pairing session expired. Tap Reconnect to get a new TV code.")
        }
        val secretBytes = AndroidTvProtoCrypto.parseHexPin(pin)
            ?: return@withContext TvCommandResult(false, "Enter a valid 6-character hex code (0–9, A–F).")

        val cPub = clientCert.publicKey as? RSAPublicKey
        val sPub = serverCert.publicKey as? RSAPublicKey
        if (cPub == null || sPub == null) {
            closePairingSocket()
            return@withContext TvCommandResult(false, "TV uses an unsupported non-RSA certificate. Use Bluetooth HID instead.")
        }

        val digest = AndroidTvProtoCrypto.computePairingDigest(
            clientModulus = cPub.modulus,
            clientExponent = cPub.publicExponent,
            serverModulus = sPub.modulus,
            serverExponent = sPub.publicExponent,
            codeSuffixBytes = secretBytes
        )

        return@withContext runCatching {
            writePacket(out, AndroidTvProtoCrypto.buildPairingSecret(digest))
            val ack = readPacket(input)
            closePairingSocket()
            if (ack == null) {
                return@runCatching TvCommandResult(false, "Incorrect PIN or TV cancelled pairing. Try again.", requiresPairing = true)
            }
            val fields = AndroidTvProtoCrypto.parseTopLevelFields(ack)
            val status = (fields[2]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Varint)?.value ?: 0L
            if (status != 200L) {
                return@runCatching TvCommandResult(false, "Pairing rejected by TV (status $status). Check the PIN and retry.", requiresPairing = true)
            }

            val fp = AndroidTvProtoCrypto.certFingerprintSha256(serverCert)
            val stored = AndroidTvProtoCrypto.buildStoredPairingMeta(
                certDerB64 = Base64.encodeToString(clientCert.encoded, Base64.NO_WRAP),
                keyPkcs8B64 = Base64.encodeToString(clientKey.encoded, Base64.NO_WRAP),
                serverFingerprint = fp
            )
            activeClientKey = clientKey
            activeClientCert = clientCert
            pinnedServerFingerprint = fp
            pendingTokenCb?.invoke(stored)
            val cb = pendingStateCb ?: { _, _ -> }
            connectRemotePort6466(clientKey, clientCert, fp, cb)
        }.getOrElse { err ->
            closePairingSocket()
            TvCommandResult(false, "Pairing verification failed: ${err.message ?: "network error"}")
        }
    }

    private fun connectRemotePort6466(
        clientKey: PrivateKey,
        clientCert: X509Certificate,
        expectedServerFp: String,
        onStateChanged: (TvConnectionState, String) -> Unit
    ): TvCommandResult {
        return runCatching {
            val sslCtx = buildSslContext(
                privateKey = clientKey,
                clientCert = clientCert,
                expectedServerFp = expectedServerFp,
                onServerChain = {}
            )
            val baseSocket = openTcpSocket(profile.hostIp, 6466, 4000)
            val socket = (sslCtx.socketFactory.createSocket(baseSocket, profile.hostIp, 6466, true) as SSLSocket).apply {
                soTimeout = 0
                enabledProtocols = supportedProtocols.filter { it.startsWith("TLSv1.2") || it.startsWith("TLSv1.3") }.toTypedArray()
                startHandshake()
            }

            val out = socket.outputStream
            val input = DataInputStream(socket.inputStream)
            writePacket(out, AndroidTvProtoCrypto.buildRemoteConfigure())
            writePacket(out, AndroidTvProtoCrypto.buildRemoteSetActive())

            remoteSocket = socket
            remoteOut = out
            connected = true
            onStateChanged(
                TvConnectionState.CONNECTED,
                "Connected to ${profile.name} (TLS pinned ${AndroidTvProtoCrypto.shortFingerprint(expectedServerFp)})"
            )

            startReaderLoop(input, out, onStateChanged)
            TvCommandResult(true, "Connected to Android TV (TLS certificate verified)")
        }.getOrElse { err ->
            connected = false
            val isCertError = err is CertificateException || err.cause is CertificateException ||
                (err.message?.contains("certificate", ignoreCase = true) == true)
            if (isCertError) {
                onStateChanged(TvConnectionState.ERROR, "TV certificate changed — re-pair required.")
                TvCommandResult(
                    false,
                    "Security alert: TV certificate changed. Re-pair to verify this TV.",
                    requiresPairing = true
                )
            } else {
                onStateChanged(TvConnectionState.ERROR, "Remote v2 port 6466 unreachable")
                TvCommandResult(false, "Remote v2 connection failed: ${err.message ?: "network error"}")
            }
        }
    }

    private fun startReaderLoop(
        input: DataInputStream,
        out: OutputStream,
        onStateChanged: (TvConnectionState, String) -> Unit
    ) {
        readerJob?.cancel()
        readerJob = ioScope.launch {
            var shouldReconnect = false
            runCatching {
                while (connected && !userDisconnected) {
                    val pkt = readPacket(input) ?: break
                    val fields = AndroidTvProtoCrypto.parseTopLevelFields(pkt)
                    // Reply to RemotePingRequest (field 8) with RemotePingResponse (field 9)
                    val pingBytes = (fields[8]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Bytes)?.data
                    if (pingBytes != null) {
                        val pingFields = AndroidTvProtoCrypto.parseTopLevelFields(pingBytes)
                        val val1 = (pingFields[1]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Varint)?.value ?: 0L
                        synchronized(this@AndroidTvRemoteV2Adapter) {
                            runCatching { writePacket(out, AndroidTvProtoCrypto.buildRemotePingResponse(val1)) }
                        }
                    }
                    // Detect explicit RemoteError (field 30) indicating pairing revoked
                    val errBytes = (fields[30]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Bytes)?.data
                    if (errBytes != null) {
                        connected = false
                        onStateChanged(TvConnectionState.PAIRING, "TV revoked pairing. Enter a new code.")
                        return@launch
                    }
                }
                shouldReconnect = !userDisconnected
            }.onFailure {
                shouldReconnect = !userDisconnected
            }
            connected = false
            runCatching { remoteSocket?.close() }
            remoteSocket = null
            remoteOut = null
            if (shouldReconnect) {
                scheduleAutoReconnect(onStateChanged)
            }
        }
    }

    private fun scheduleAutoReconnect(onStateChanged: (TvConnectionState, String) -> Unit) {
        val key = activeClientKey ?: return
        val cert = activeClientCert ?: return
        val fp = pinnedServerFingerprint ?: return
        if (userDisconnected) return

        reconnectJob?.cancel()
        reconnectJob = ioScope.launch {
            for ((idx, waitMs) in RECONNECT_BACKOFF_MS.withIndex()) {
                if (userDisconnected || connected) return@launch
                val attempt = idx + 1
                onStateChanged(
                    TvConnectionState.CONNECTING,
                    "Connection lost. Reconnecting ($attempt/${RECONNECT_BACKOFF_MS.size})..."
                )
                delay(waitMs)
                if (userDisconnected || connected) return@launch
                val res = connectRemotePort6466(key, cert, fp, onStateChanged)
                if (res.success) return@launch
                if (res.requiresPairing) return@launch
            }
            if (!userDisconnected && !connected) {
                onStateChanged(TvConnectionState.ERROR, "Auto-reconnect stopped. Tap Reconnect to retry.")
            }
        }
    }

    override suspend fun sendCommand(command: TvCommand): TvCommandResult = withContext(Dispatchers.IO) {
        val out = remoteOut
        if (!connected || out == null) {
            return@withContext TvCommandResult(false, "Android TV is not paired/connected.", requiresPairing = pinnedServerFingerprint == null)
        }
        val keyCode = androidKeyCodeFor(command)
            ?: return@withContext TvCommandResult(false, "${command.label} is not mapped for Android TV v2.", isUnsupported = true)
        val start = System.currentTimeMillis()
        runCatching {
            synchronized(this@AndroidTvRemoteV2Adapter) {
                writePacket(out, AndroidTvProtoCrypto.buildRemoteKeyInject(keyCode))
            }
            TvCommandResult(true, "Sent ${command.label}", latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L))
        }.getOrElse { err ->
            connected = false
            pendingStateCb?.let { scheduleAutoReconnect(it) }
            TvCommandResult(false, "Send failed: ${err.message ?: "connection dropped"}")
        }
    }

    override suspend fun launchApp(app: TvQuickApp): TvCommandResult =
        launchDeepLink(TvDeepLinkRequest(app))

    override suspend fun launchDeepLink(request: TvDeepLinkRequest): TvCommandResult = withContext(Dispatchers.IO) {
        val out = remoteOut
        if (!connected || out == null) {
            return@withContext TvCommandResult(false, "Android TV is not paired/connected.", requiresPairing = pinnedServerFingerprint == null)
        }
        val targetUri = TvDeepLinkResolver.androidTvDeepUri(request.app, request.contentTarget)
        val start = System.currentTimeMillis()
        runCatching {
            synchronized(this@AndroidTvRemoteV2Adapter) {
                writePacket(out, AndroidTvProtoCrypto.buildRemoteAppLinkLaunch(targetUri))
            }
            val suffix = if (request.contentTarget.isNotBlank()) " (deep link)" else ""
            TvCommandResult(true, "Opening ${request.app.displayName}$suffix", latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L))
        }.getOrElse { err ->
            TvCommandResult(false, "App launch failed: ${err.message ?: "network error"}")
        }
    }

    override suspend fun sendText(text: String): TvCommandResult =
        TvCommandResult(false, "Direct text typing is not supported on Remote v2 key inject. Use Bluetooth HID for keyboard.", isUnsupported = true)

    override suspend fun sendPointerMove(dx: Float, dy: Float): TvCommandResult =
        TvCommandResult(false, "Use D-pad or Bluetooth HID for touchpad pointer on Android TV.", isUnsupported = true)

    override suspend fun sendPointerClick(): TvCommandResult = sendCommand(TvCommand.OK)

    override fun disconnect() {
        userDisconnected = true
        connected = false
        reconnectJob?.cancel()
        reconnectJob = null
        readerJob?.cancel()
        readerJob = null
        closePairingSocket()
        runCatching { remoteSocket?.close() }
        remoteSocket = null
        remoteOut = null
    }

    private fun closePairingSocket() {
        runCatching { pairingSocket?.close() }
        pairingSocket = null
        pairingOut = null
        pairingIn = null
    }

    private fun writePacket(out: OutputStream, payload: ByteArray) {
        out.write(AndroidTvProtoCrypto.pbLengthDelimitedPacket(payload))
        out.flush()
    }

    private fun readPacket(input: DataInputStream): ByteArray? = runCatching {
        var length = 0
        var shift = 0
        while (shift < 32) {
            val b = input.readUnsignedByte()
            length = length or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
        }
        if (length <= 0 || length > 65_536) return null
        val buf = ByteArray(length)
        input.readFully(buf)
        buf
    }.getOrNull()

    private fun buildSslContext(
        privateKey: PrivateKey,
        clientCert: X509Certificate,
        expectedServerFp: String?,
        onServerChain: (Array<X509Certificate>) -> Unit
    ): SSLContext {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setKeyEntry("client", privateKey, charArrayOf(), arrayOf(clientCert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, charArrayOf())
        }
        val tm = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val leaf = chain.firstOrNull()
                    ?: throw CertificateException("TV certificate chain is empty.")
                if (!expectedServerFp.isNullOrBlank()) {
                    val actual = AndroidTvProtoCrypto.certFingerprintSha256(leaf)
                    if (!verifyPinnedFingerprint(expectedServerFp, actual)) {
                        throw CertificateException("TV certificate fingerprint mismatch.")
                    }
                }
                onServerChain(chain)
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        return SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, tm, SecureRandom())
        }
    }

    private fun restoreCredentials(jsonStr: String?): Triple<PrivateKey, X509Certificate, String>? {
        if (jsonStr.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(jsonStr)
            val certBytes = Base64.decode(obj.getString("cert"), Base64.NO_WRAP)
            val keyBytes = Base64.decode(obj.getString("key"), Base64.NO_WRAP)
            val fp = obj.optString("serverFp")
            val cert = CertificateFactory.getInstance("X.509")
                .generateCertificate(certBytes.inputStream()) as X509Certificate
            val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyBytes))
            Triple(key, cert, fp)
        }.getOrNull()
    }

    companion object {
        val RECONNECT_BACKOFF_MS: List<Long> = listOf(1500L, 3000L, 6000L, 12_000L)

        fun verifyPinnedFingerprint(expected: String, actual: String): Boolean {
            if (expected.isBlank() || actual.isBlank()) return false
            val eNorm = expected.trim().uppercase().replace(" ", "")
            val aNorm = actual.trim().uppercase().replace(" ", "")
            if (eNorm.length != aNorm.length) return false
            // Constant-time comparison
            var diff = 0
            for (i in eNorm.indices) {
                diff = diff or (eNorm[i].code xor aNorm[i].code)
            }
            return diff == 0
        }

        /** Verified Android KeyEvent integers used by Android TV Remote v2 protobuf. */
        fun androidKeyCodeFor(command: TvCommand): Int? = when (command) {
            TvCommand.POWER, TvCommand.POWER_OFF -> 26
            TvCommand.POWER_ON -> 224
            TvCommand.VOLUME_UP -> 24
            TvCommand.VOLUME_DOWN -> 25
            TvCommand.MUTE -> 164
            TvCommand.CHANNEL_UP -> 166
            TvCommand.CHANNEL_DOWN -> 167
            TvCommand.UP -> 19
            TvCommand.DOWN -> 20
            TvCommand.LEFT -> 21
            TvCommand.RIGHT -> 22
            TvCommand.OK -> 23
            TvCommand.BACK -> 4
            TvCommand.HOME -> 3
            TvCommand.MENU -> 82
            TvCommand.SOURCE -> 178
            TvCommand.INFO -> 165
            TvCommand.PLAY_PAUSE -> 85
            TvCommand.PLAY -> 126
            TvCommand.PAUSE -> 127
            TvCommand.REWIND -> 89
            TvCommand.FAST_FORWARD -> 90
            TvCommand.NUM_0 -> 7
            TvCommand.NUM_1 -> 8
            TvCommand.NUM_2 -> 9
            TvCommand.NUM_3 -> 10
            TvCommand.NUM_4 -> 11
            TvCommand.NUM_5 -> 12
            TvCommand.NUM_6 -> 13
            TvCommand.NUM_7 -> 14
            TvCommand.NUM_8 -> 15
            TvCommand.NUM_9 -> 16
        }
    }
}
