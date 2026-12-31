package com.example.feature.tools.pchid

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Ultra-low-latency TCP_NODELAY + UDP client for controlling Windows PCs over
 * Wi-Fi, Phone Hotspot, or USB Tethering. Supports 5+ phones connected at once.
 *
 * Security: private LAN / loopback hosts only, fresh 4-digit PIN handshake,
 * per-session random token for UDP mouse datagrams, never logs PIN or typed text.
 */
class LanInputTransport(
    private val onConnected: (LanPcInfo) -> Unit,
    private val onDisconnected: (reason: String?) -> Unit,
    private val onLatencyMs: (Int?) -> Unit,
    private val onSwarmUpdated: (maxSlots: Int, devices: List<SwarmDeviceInfo>) -> Unit = { _, _ -> },
    private val onSyncEvent: (SwarmSyncEvent) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sendExecutor = Executors.newSingleThreadExecutor()
    private val isConnectedFlag = AtomicBoolean(false)

    private var tcpSocket: Socket? = null
    private var tcpWriter: BufferedWriter? = null
    private var udpSocket: DatagramSocket? = null
    private var remoteUdpAddress: InetAddress? = null
    private var remoteUdpPort: Int = LanProtocol.DEFAULT_UDP_PORT
    private val sessionToken = AtomicReference("")
    private var readerJob: Job? = null
    private var pingJob: Job? = null

    val isConnected: Boolean
        get() = isConnectedFlag.get()

    /**
     * Broadcasts UDP discovery packets across active private IPv4 subnets and 255.255.255.255.
     */
    suspend fun discoverPcs(timeoutMs: Long = 1_600L): List<LanPcInfo> {
        val found = linkedMapOf<String, LanPcInfo>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 280
                val payload = LanProtocol.DISCOVER_REQUEST.toByteArray(Charsets.US_ASCII)
                val targets = linkedSetOf("255.255.255.255")
                collectSubnetBroadcasts().forEach { targets.add(it) }

                targets.forEach { target ->
                    runCatching {
                        val addr = InetAddress.getByName(target)
                        val pkt = DatagramPacket(payload, payload.size, addr, LanProtocol.DEFAULT_DISCOVERY_PORT)
                        socket.send(pkt)
                    }
                }

                val buf = ByteArray(512)
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val reply = DatagramPacket(buf, buf.size)
                        socket.receive(reply)
                        val senderIp = reply.address?.hostAddress ?: continue
                        val text = String(reply.data, 0, reply.length, Charsets.US_ASCII)
                        val info = LanProtocol.parseDiscoveryReply(text, senderIp) ?: continue
                        found[info.host] = info
                    } catch (_: SocketTimeoutException) {
                        // Continue waiting until deadline so multiple PCs can reply
                    }
                }
            }
        }
        return found.values.toList()
    }

    private fun collectSubnetBroadcasts(): List<String> = runCatching {
        val list = mutableListOf<String>()
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
        while (interfaces.hasMoreElements()) {
            val ni = interfaces.nextElement()
            if (!ni.isUp || ni.isLoopback) continue
            for (ia in ni.interfaceAddresses) {
                val addr = ia.address
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    val host = addr.hostAddress ?: continue
                    if (LanProtocol.isAllowedPrivateHost(host)) {
                        LanProtocol.computeBroadcastAddress(addr, ia.networkPrefixLength)?.let { list += it }
                    }
                }
            }
        }
        list
    }.getOrDefault(emptyList())

    fun connect(
        host: String,
        pin: String,
        phoneName: String,
        tcpPort: Int = LanProtocol.DEFAULT_TCP_PORT,
        udpPort: Int = LanProtocol.DEFAULT_UDP_PORT,
        silent: Boolean = false,
        onError: (String) -> Unit
    ) {
        val cleanHost = host.trim()
        val cleanPin = pin.trim().filter { it.isDigit() }
        if (!LanProtocol.isAllowedPrivateHost(cleanHost)) {
            if (!silent) onError("Enter a local PC IP (e.g. 192.168.1.10).")
            return
        }
        if (cleanPin.length < 4) {
            if (!silent) onError("Enter the 4-digit PIN shown on your PC.")
            return
        }

        disconnect(notify = false)
        scope.launch {
            var socket: Socket? = null
            var udp: DatagramSocket? = null
            try {
                socket = Socket()
                socket.tcpNoDelay = true
                socket.trafficClass = 0x10 // IPTOS_LOWDELAY
                socket.connect(InetSocketAddress(cleanHost, tcpPort), if (silent) 1_400 else 3_000)
                socket.soTimeout = 4_000

                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.US_ASCII))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.US_ASCII))
                val safePhone = phoneName.replace("|", " ").replace("\n", "").trim().ifBlank { "Android phone" }.take(32)
                writer.write("HELLO|$cleanPin|$safePhone\n")
                writer.flush()

                val reply = reader.readLine()?.trim()
                    ?: throw IllegalStateException("PC closed the connection.")
                if (reply.startsWith("AUTH_FAIL")) {
                    val msg = when {
                        reply.contains("BAD_PIN") -> "Wrong PIN. Check the PC window."
                        reply.contains("SWARM_FULL") -> "Swarm is full (5/5 phones connected). Disconnect one first."
                        else -> "PC rejected connection."
                    }
                    if (!silent) onError(msg) else onError("")
                    runCatching { socket.close() }
                    return@launch
                }
                if (!reply.startsWith("AUTH_OK|")) {
                    if (!silent) onError("Unexpected reply from PC.") else onError("")
                    runCatching { socket.close() }
                    return@launch
                }

                val parts = reply.split("|")
                val pcName = parts.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() } ?: cleanHost
                val token = parts.getOrNull(2)?.trim().orEmpty()
                if (token.isEmpty()) {
                    if (!silent) onError("Missing session token from PC.") else onError("")
                    runCatching { socket.close() }
                    return@launch
                }

                udp = DatagramSocket().apply {
                    trafficClass = 0x10
                    sendBufferSize = 65_536
                }

                socket.soTimeout = 0 // Long-lived reader loop
                tcpSocket = socket
                tcpWriter = writer
                udpSocket = udp
                remoteUdpAddress = InetAddress.getByName(cleanHost)
                remoteUdpPort = udpPort
                sessionToken.set(token)
                isConnectedFlag.set(true)

                val connectedInfo = LanPcInfo(
                    name = pcName,
                    host = cleanHost,
                    tcpPort = tcpPort,
                    udpPort = udpPort,
                    isSaved = true,
                    savedPin = cleanPin
                )
                onConnected(connectedInfo)
                startReaderAndPing(reader)
            } catch (_: Throwable) {
                runCatching { socket?.close() }
                runCatching { udp?.close() }
                isConnectedFlag.set(false)
                if (!silent) {
                    onError("Couldn't reach $cleanHost. Start the PC file and check Wi-Fi / Hotspot.")
                } else {
                    onError("")
                }
            }
        }
    }

    private fun startReaderAndPing(reader: BufferedReader) {
        readerJob?.cancel()
        pingJob?.cancel()

        readerJob = scope.launch {
            try {
                while (isActive && isConnectedFlag.get()) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("Q|") -> {
                            val sentNs = line.removePrefix("Q|").trim().toLongOrNull()
                            if (sentNs != null) {
                                val rttMs = ((System.nanoTime() - sentNs) / 1_000_000L).coerceIn(1L, 999L).toInt()
                                onLatencyMs(rttMs)
                                sendTcpLine("R|$rttMs")
                            }
                        }
                        line.startsWith(LanProtocol.SWARM_PREFIX) -> {
                            LanProtocol.parseSwarmSnapshot(line)?.let { (maxSlots, devices) ->
                                onSwarmUpdated(maxSlots, devices)
                            }
                        }
                        line.startsWith(LanProtocol.SYNC_PREFIX) -> {
                            LanProtocol.parseSyncEvent(line)?.let { evt ->
                                onSyncEvent(evt)
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
                // Socket closed or lost network
            } finally {
                if (isConnectedFlag.getAndSet(false)) {
                    closeSockets()
                    onLatencyMs(null)
                    onSwarmUpdated(LanProtocol.MAX_SWARM_DEVICES, emptyList())
                    onDisconnected("Disconnected from PC.")
                }
            }
        }

        pingJob = scope.launch {
            while (isActive && isConnectedFlag.get()) {
                sendTcpLine("P|${System.nanoTime()}")
                delay(2_000L)
            }
        }
    }

    fun sendMouseReport(buttons: Int, dx: Int, dy: Int, wheel: Int = 0): Boolean {
        if (!isConnectedFlag.get()) return false
        val token = sessionToken.get()
        val addr = remoteUdpAddress ?: return false
        val socket = udpSocket ?: return false
        if (token.isEmpty()) return false
        sendExecutor.execute {
            runCatching {
                val bytes = LanProtocol.formatMouseDatagram(token, buttons, dx, dy, wheel)
                socket.send(DatagramPacket(bytes, bytes.size, addr, remoteUdpPort))
            }
        }
        return true
    }

    fun sendKeyboardReport(modifiers: Int, keyUsages: Collection<Int>): Boolean {
        if (!isConnectedFlag.get()) return false
        sendTcpLine(LanProtocol.formatKeyboardLine(modifiers, keyUsages))
        return true
    }

    fun sendConsumerReport(usageCode: Int): Boolean {
        if (!isConnectedFlag.get()) return false
        sendTcpLine(LanProtocol.formatConsumerLine(usageCode))
        return true
    }

    fun requestSwarmList() {
        if (!isConnectedFlag.get()) return
        sendTcpLine("SWARM_LIST")
    }

    fun setSwarmDevicePaused(id: String, paused: Boolean) {
        if (!isConnectedFlag.get()) return
        sendTcpLine(LanProtocol.formatSwarmPause(id, paused))
    }

    fun setSwarmAllPaused(paused: Boolean) {
        if (!isConnectedFlag.get()) return
        sendTcpLine(LanProtocol.formatSwarmPauseAll(paused))
    }

    fun kickSwarmDevice(id: String) {
        if (!isConnectedFlag.get()) return
        sendTcpLine(LanProtocol.formatSwarmKick(id))
    }

    fun sendSwarmSyncPulse(label: String) {
        if (!isConnectedFlag.get()) return
        sendTcpLine(LanProtocol.formatSwarmSyncPulse(label))
    }

    fun releaseAllInputs() {
        if (!isConnectedFlag.get()) return
        sendKeyboardReport(0, emptyList())
        sendMouseReport(0, 0, 0, 0)
        sendConsumerReport(0)
    }

    private fun sendTcpLine(line: String) {
        sendExecutor.execute {
            val w = tcpWriter ?: return@execute
            runCatching {
                w.write(line)
                w.write("\n")
                w.flush()
            }
        }
    }

    fun disconnect(notify: Boolean = true) {
        val wasConnected = isConnectedFlag.getAndSet(false)
        readerJob?.cancel()
        pingJob?.cancel()
        readerJob = null
        pingJob = null
        if (wasConnected) {
            runCatching {
                val w = tcpWriter
                if (w != null) {
                    sendExecutor.execute {
                        runCatching {
                            w.write("K|0|\nC|0\nBYE\n")
                            w.flush()
                        }
                    }
                }
            }
        }
        closeSockets()
        sessionToken.set("")
        onLatencyMs(null)
        if (notify && wasConnected) {
            onDisconnected(null)
        }
    }

    private fun closeSockets() {
        runCatching { tcpSocket?.close() }
        tcpSocket = null
        tcpWriter = null
        runCatching { udpSocket?.close() }
        udpSocket = null
        remoteUdpAddress = null
    }

    fun shutdown() {
        disconnect(notify = false)
        scope.cancel()
        sendExecutor.shutdownNow()
    }
}
