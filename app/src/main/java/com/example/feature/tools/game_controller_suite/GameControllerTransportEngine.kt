package com.example.feature.tools.game_controller_suite

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

object GameQrCodec {
    fun buildRoomInvitePayload(
        hostIp: String,
        roomPort: Int,
        pin: String,
        roomName: String,
        pcHost: String,
        pcPort: Int,
        splitMode: Boolean,
        relayUrl: String = ""
    ): String {
        val builder = Uri.Builder()
            .scheme("a2zgame")
            .authority("join")
            .appendQueryParameter("host", hostIp.ifBlank { "192.168.1.1" })
            .appendQueryParameter("port", roomPort.toString())
            .appendQueryParameter("pin", pin)
            .appendQueryParameter("room", roomName)
            .appendQueryParameter("split", if (splitMode) "1" else "0")
        if (pcHost.isNotBlank()) {
            builder.appendQueryParameter("pc", pcHost)
            builder.appendQueryParameter("pcPort", pcPort.toString())
        }
        if (relayUrl.isNotBlank()) {
            builder.appendQueryParameter("relay", relayUrl.trim())
        }
        return builder.build().toString()
    }

    data class ParsedInvite(
        val hostIp: String,
        val port: Int,
        val pin: String,
        val roomName: String,
        val pcHost: String,
        val pcPort: Int,
        val splitMode: Boolean,
        val relayUrl: String = ""
    )

    fun parseInvitePayload(raw: String): ParsedInvite? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("a2zpc://", ignoreCase = true)) {
            return runCatching {
                val uri = Uri.parse(trimmed)
                val host = uri.getQueryParameter("host").orEmpty().trim()
                if (host.isBlank()) return null
                ParsedInvite(
                    hostIp = host,
                    port = DEFAULT_UDP_PORT_SAFE,
                    pin = "",
                    roomName = uri.getQueryParameter("name").orEmpty().ifBlank { host },
                    pcHost = host,
                    pcPort = DEFAULT_UDP_PORT_SAFE,
                    splitMode = false
                )
            }.getOrNull()
        }
        if (trimmed.startsWith("a2zgame://", ignoreCase = true)) {
            return runCatching {
                val uri = Uri.parse(trimmed)
                val host = uri.getQueryParameter("host").orEmpty()
                val pin = uri.getQueryParameter("pin").orEmpty()
                val relay = uri.getQueryParameter("relay").orEmpty()
                if (host.isBlank() && pin.isBlank() && relay.isBlank()) return null
                ParsedInvite(
                    hostIp = host,
                    port = uri.getQueryParameter("port")?.toIntOrNull() ?: GameControllerTransportEngine.ROOM_RELAY_PORT,
                    pin = pin,
                    roomName = uri.getQueryParameter("room").orEmpty().ifBlank { host.ifBlank { "Online 1v1" } },
                    pcHost = uri.getQueryParameter("pc").orEmpty(),
                    pcPort = uri.getQueryParameter("pcPort")?.toIntOrNull() ?: GameControllerTransportEngine.DEFAULT_UDP_PORT,
                    splitMode = uri.getQueryParameter("split") == "1",
                    relayUrl = relay
                )
            }.getOrNull()
        }
        if (trimmed.startsWith("ws://", ignoreCase = true) || trimmed.startsWith("wss://", ignoreCase = true)) {
            val hashPin = trimmed.substringAfter('#', "").takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
            val cleanUrl = trimmed.substringBefore('#')
            return ParsedInvite(
                hostIp = "",
                port = GameControllerTransportEngine.ROOM_RELAY_PORT,
                pin = hashPin,
                roomName = "Online Relay Room",
                pcHost = "",
                pcPort = GameControllerTransportEngine.DEFAULT_UDP_PORT,
                splitMode = false,
                relayUrl = cleanUrl
            )
        }
        // Check plain 4-digit PIN
        if (trimmed.length == 4 && trimmed.all { it.isDigit() }) {
            return ParsedInvite(
                hostIp = "",
                port = GameControllerTransportEngine.ROOM_RELAY_PORT,
                pin = trimmed,
                roomName = "1v1 Room $trimmed",
                pcHost = "",
                pcPort = GameControllerTransportEngine.DEFAULT_UDP_PORT,
                splitMode = false
            )
        }
        // Check IP:Port
        val parts = trimmed.split(":")
        val hostOnly = parts.firstOrNull().orEmpty()
        if (hostOnly.count { it == '.' } == 3 || hostOnly.equals("localhost", ignoreCase = true)) {
            val port = parts.getOrNull(1)?.toIntOrNull() ?: GameControllerTransportEngine.DEFAULT_UDP_PORT
            return ParsedInvite(
                hostIp = hostOnly,
                port = port,
                pin = "",
                roomName = hostOnly,
                pcHost = hostOnly,
                pcPort = port,
                splitMode = false
            )
        }
        return null
    }

    fun generateQrBitmap(payload: String, sizePx: Int = 360): Bitmap? {
        if (payload.isBlank()) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1
            )
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val dark = Color.parseColor("#0B0F1A")
            val light = Color.parseColor("#F3F6FC")
            for (y in 0 until sizePx) {
                for (x in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix.get(x, y)) dark else light)
                }
            }
            bmp
        }.getOrNull()
    }

    private const val DEFAULT_UDP_PORT_SAFE = 42100
}

/**
 * Unified, self-contained 3-protocol transport engine inside `game_controller_suite/`:
 * 1) Wi-Fi UDP (16-byte unbuffered binary packets) + automatic WebSocket fallback + 1v1 LAN Room Relay
 * 2) Native Bluetooth HID Gamepad + Keyboard + Mouse + Consumer Combo
 * 3) Wireless ADB (Android TV / Fire TV / Google TV fast keyevent & ADB handshake)
 */
class GameControllerTransportEngine(
    private val context: Context,
    private val onHostConnectionChanged: (
        connected: Boolean,
        hostName: String,
        hostAddr: String,
        protocol: ConnectionProtocol,
        isWsFallback: Boolean,
        statusText: String
    ) -> Unit,
    private val onLatencyUpdated: (Int) -> Unit,
    private val onHostsDiscovered: (List<DiscoveredHost>) -> Unit,
    private val onRoomPlayersUpdated: (List<ConnectedPlayerInfo>) -> Unit,
    private val onJoinedAsGuestSlot: (slot: Int, hostName: String, pcHost: String, pcPort: Int, splitMode: Boolean) -> Unit,
    private val onBluetoothStateChanged: (supported: Boolean, registered: Boolean, discoverable: Boolean) -> Unit,
    private val onTransportNotice: (String) -> Unit,
    private val onOnlineRelayStateChanged: (Boolean) -> Unit = {},
    private val onBluetoothCompatChanged: (compatMode: Boolean, needsRepair: Boolean) -> Unit = { _, _ -> }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sendExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = ContextCompat.getMainExecutor(context)

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(3000, TimeUnit.MILLISECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(5, TimeUnit.SECONDS)
        .build()

    // --- Wi-Fi UDP + WebSocket state ---
    private var udpSocket: DatagramSocket? = null
    private var targetInetAddress: InetAddress? = null
    private var targetUdpPort: Int = DEFAULT_UDP_PORT
    private var activeWebSocket: WebSocket? = null
    private val wsFallbackActive = AtomicBoolean(false)
    private val connectedFlag = AtomicBoolean(false)
    private var activeProtocol = ConnectionProtocol.WIFI_UDP
    private var activeHostName = ""
    private var activeHostAddr = ""
    private var lastAutoReconnectHost: DiscoveredHost? = null
    private var pingJob: Job? = null
    private var lastPongAtMs = 0L

    // --- 1v1 Local + Online WebSocket Friend Room Relay ---
    private var roomRelaySocket: DatagramSocket? = null
    private var roomRelayJob: Job? = null
    private var hostedRoomPin: String = "4829"
    private val peerPlayers = ConcurrentHashMap<String, ConnectedPlayerInfo>()
    private val peerLastSeen = ConcurrentHashMap<String, Long>()
    private val nextPeerSlot = AtomicInteger(2)
    private var onlineRelayWebSocket: WebSocket? = null
    private val onlineRelayConnected = AtomicBoolean(false)
    private var onlineRelayIsHost = true
    private val latestRemoteFrames = ConcurrentHashMap<Int, GamepadInputState>()
    @Volatile private var hostedSplitMode: Boolean = false
    @Volatile private var lastLocalInputForBt: GamepadInputState = GamepadInputState()
    @Volatile private var lastBtSettings: ControllerSettings = ControllerSettings()
    @Volatile private var lastBtMouseToggle: Boolean = false
    @Volatile private var lastBtSplitBindings: Split1v1BindingsConfig = Split1v1BindingsConfig()
    @Volatile private var lastBtKeyMapConfig: KeyMapConfig = KeyMapConfig()
    private var lastBtMouseButtons: Int = 0
    private var lastBtKeyboardActive: Boolean = false
    private var lastBtKeyboardReport: ByteArray = ByteArray(8)
    private var lastBtGamepadReport: ByteArray? = null
    private var btConsecutiveSendFailures: Int = 0
    private var btSendFailureNotified: Boolean = false

    // Low-latency conflated dispatcher: preserves EVERY button/trigger edge, coalesces analog moves
    private data class DispatchFrame(
        val state: GamepadInputState,
        val pkt16: ByteArray,
        val settings: ControllerSettings,
        val mouseToggle: Boolean,
        val splitBindings: Split1v1BindingsConfig,
        val keyMapConfig: KeyMapConfig
    )
    private val pendingEdgeFrames = ConcurrentLinkedQueue<DispatchFrame>()
    private val pendingAnalogFrame = AtomicReference<DispatchFrame?>(null)
    private val drainScheduled = AtomicBoolean(false)
    @Volatile private var lastDispatchedButtonsMask: Int = 0
    @Volatile private var lastDispatchedTrigBits: Int = 0
    @Volatile private var lastDispatchedNavBits: Int = 0

    // --- NSD (mDNS) discovery ---
    private val nsdManager: NsdManager? = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private var nsdGameListener: NsdManager.DiscoveryListener? = null
    private var nsdAdbConnectListener: NsdManager.DiscoveryListener? = null
    private var nsdAdbPairListener: NsdManager.DiscoveryListener? = null
    private val discoveredMap = ConcurrentHashMap<String, DiscoveredHost>()

    // --- Bluetooth HID Gamepad state ---
    private val btManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val btAdapter: BluetoothAdapter? = btManager?.adapter
    @Volatile private var btHidDevice: BluetoothHidDevice? = null
    @Volatile private var btRegistered = false
    @Volatile private var btSupported = false
    @Volatile private var btDiscoverable = false
    @Volatile private var btConnectedDevice: BluetoothDevice? = null
    @Volatile private var pendingBtConnectHost: DiscoveredHost? = null
    @Volatile private var pendingBtReconnectHost: DiscoveredHost? = null
    @Volatile private var usingCompatDescriptor = false
    @Volatile private var btActiveProtocol: Byte = BluetoothHidDevice.PROTOCOL_REPORT_MODE
    @Volatile private var intentionalBtReregister = false
    @Volatile private var autoRetriedBtAddress: String? = null
    private var btProxyRequested = false
    private var btReceiverRegistered = false
    private var btRegisterTimeoutRunnable: Runnable? = null
    private var btConnectTimeoutRunnable: Runnable? = null
    private var btPollRunnable: Runnable? = null
    private var btReregisterRunnable: Runnable? = null
    private var btReregisterTimeoutRunnable: Runnable? = null
    private var btFastRetryRunnable: Runnable? = null
    private var btRetrySendRunnable: Runnable? = null

    // --- Wireless ADB state ---
    private var adbSocket: Socket? = null
    private var adbInput: InputStream? = null
    private var adbOutput: OutputStream? = null
    private val adbLocalIdCounter = AtomicInteger(1)
    private var adbConnectedFlag = false

    fun getLocalIpv4Address(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return ""
            var bestFallback = ""
            while (interfaces.hasMoreElements()) {
                val ni = interfaces.nextElement()
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    val addr = ia.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.")) return ip
                        if (bestFallback.isBlank()) bestFallback = ip
                    }
                }
            }
            bestFallback
        }.getOrDefault("")
    }

    fun hasBtConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasBtScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun initEngine(pin: String) {
        hostedRoomPin = pin
        startLocalRoomRelay(pin)
        initBluetoothHidProfile()
    }

    fun updateRoomPin(pin: String) {
        hostedRoomPin = pin
    }

    fun updateRoomSplitMode(splitMode: Boolean) {
        hostedSplitMode = splitMode
    }

    private fun pruneExpiredPeers(): Boolean {
        val now = System.currentTimeMillis()
        val stale = peerLastSeen.entries.filter { now - it.value > 15_000L }.map { it.key }
        if (stale.isEmpty()) return false
        stale.forEach { key ->
            peerLastSeen.remove(key)
            val removed = peerPlayers.remove(key)
            if (removed != null) {
                latestRemoteFrames.remove(removed.slot)
            }
        }
        return true
    }

    private fun allocatePeerSlot(peerKey: String, preferredSlot: Int? = null): Int {
        pruneExpiredPeers()
        peerPlayers[peerKey]?.let { existing ->
            if (existing.slot in 2..4) return existing.slot
        }
        val usedSlots = peerPlayers.values.map { it.slot }.toSet()
        if (preferredSlot != null && preferredSlot in 2..4 && preferredSlot !in usedSlots) {
            return preferredSlot
        }
        for (candidate in 2..4) {
            if (candidate !in usedSlots) return candidate
        }
        val wrapped = nextPeerSlot.getAndIncrement()
        val fallback = ((wrapped - 2) and 0x7FFFFFFF) % 3 + 2
        return fallback.coerceIn(2, 4)
    }

    private fun hasFreshRemotePlayers(): Boolean {
        val pruned = pruneExpiredPeers()
        if (pruned) emitPlayersUpdate()
        return latestRemoteFrames.isNotEmpty()
    }

    private fun advertisedPcHostForRelay(): String {
        return if (
            activeProtocol == ConnectionProtocol.WIFI_UDP &&
            connectedFlag.get() &&
            activeHostAddr.isNotBlank() &&
            !isBluetoothMac(activeHostAddr)
        ) {
            activeHostAddr
        } else {
            ""
        }
    }

    fun getCurrentLocalPlayerSlotPing(): List<ConnectedPlayerInfo> {
        pruneExpiredPeers()
        return peerPlayers.values.sortedBy { it.slot }
    }

    private fun startLocalRoomRelay(pin: String) {
        if (roomRelayJob?.isActive == true) return
        hostedRoomPin = pin
        roomRelayJob = scope.launch {
            runCatching {
                val sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(ROOM_RELAY_PORT))
                    soTimeout = 1000
                }
                roomRelaySocket = sock
                val buf = ByteArray(1024)
                while (isActive) {
                    try {
                        val pkt = DatagramPacket(buf, buf.size)
                        sock.receive(pkt)
                        val senderAddr = pkt.address ?: continue
                        val senderIp = senderAddr.hostAddress ?: continue

                        // Binary packet from joined friend phone? Forward directly to PC/TV or merge into P1 Bluetooth HID!
                        if (pkt.length == 16 && buf[0] == 0xA2.toByte() && buf[1] == 0x47.toByte()) {
                            handleIncomingRemotePlayerPacket(senderIp, buf.copyOf(16), protocolLabel = "Wi-Fi UDP")
                            continue
                        }

                        val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
                        when {
                            msg.startsWith("ROOM_PROBE|") -> {
                                val askPin = msg.substringAfter("ROOM_PROBE|").trim()
                                if (askPin == hostedRoomPin || askPin == "*") {
                                    val pcHost = advertisedPcHostForRelay()
                                    val reply = "ROOM_OFFER|${Build.MODEL ?: "Host Phone"}|${getLocalIpv4Address()}|$ROOM_RELAY_PORT|$hostedRoomPin|$pcHost|$targetUdpPort"
                                    val bytes = reply.toByteArray(Charsets.UTF_8)
                                    sock.send(DatagramPacket(bytes, bytes.size, senderAddr, pkt.port))
                                }
                            }
                            msg.startsWith("ROOM_HELLO|") -> {
                                val parts = msg.split("|")
                                val reqPin = parts.getOrNull(1)?.trim().orEmpty()
                                val phoneName = parts.getOrNull(2)?.trim().orEmpty().ifBlank { "Friend Phone" }
                                if (reqPin == hostedRoomPin || reqPin.isEmpty()) {
                                    val assignedSlot = allocatePeerSlot(senderIp)
                                    val info = ConnectedPlayerInfo(
                                        slot = assignedSlot,
                                        displayName = phoneName,
                                        isSelf = false,
                                        isHost = false,
                                        pingMs = 4,
                                        signalBars = 4,
                                        protocolLabel = "Wi-Fi UDP"
                                    )
                                    peerPlayers[senderIp] = info
                                    peerLastSeen[senderIp] = System.currentTimeMillis()
                                    val pcHost = advertisedPcHostForRelay()
                                    val splitFlag = if (hostedSplitMode || peerPlayers.isNotEmpty()) "1" else "0"
                                    val reply = "ROOM_JOINED|$assignedSlot|${Build.MODEL ?: "Host"}|$pcHost|$targetUdpPort|$splitFlag"
                                    val bytes = reply.toByteArray(Charsets.UTF_8)
                                    sock.send(DatagramPacket(bytes, bytes.size, senderAddr, pkt.port))
                                    emitPlayersUpdate()
                                }
                            }
                            msg.startsWith("ROOM_PING|") -> {
                                peerLastSeen[senderIp] = System.currentTimeMillis()
                                val ts = msg.substringAfter("ROOM_PING|")
                                val reply = "ROOM_PONG|$ts".toByteArray(Charsets.UTF_8)
                                sock.send(DatagramPacket(reply, reply.size, senderAddr, pkt.port))
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                        // Release any expired peer's held keys cleanly
                        if (pruneExpiredPeers()) {
                            emitPlayersUpdate()
                            if (connectedFlag.get() && activeProtocol == ConnectionProtocol.BLUETOOTH) {
                                sendExecutor.execute {
                                    sendBluetoothState(
                                        state = lastLocalInputForBt,
                                        settings = lastBtSettings,
                                        mouseToggle = lastBtMouseToggle,
                                        splitBindings = lastBtSplitBindings,
                                        keyMapConfig = lastBtKeyMapConfig
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun handleIncomingRemotePlayerPacket(
        peerKey: String,
        pkt16: ByteArray,
        protocolLabel: String
    ) {
        if (pkt16.size != 16 || pkt16[0] != 0xA2.toByte() || pkt16[1] != 0x47.toByte()) return
        val rawSlot = (pkt16[2].toInt() and 0x0F).coerceIn(1, 4)
        // Always assign remote guests to slots 2..4 so they NEVER collide with Host P1
        val assignedSlot = allocatePeerSlot(peerKey, preferredSlot = rawSlot.takeIf { it in 2..4 })
        val normalizedPkt = pkt16.copyOf(16)
        normalizedPkt[2] = ((pkt16[2].toInt() and 0xF0) or 0x10 or (assignedSlot and 0x0F)).toByte()

        peerLastSeen[peerKey] = System.currentTimeMillis()
        if (!peerPlayers.containsKey(peerKey)) {
            peerPlayers[peerKey] = ConnectedPlayerInfo(
                slot = assignedSlot,
                displayName = "Player $assignedSlot",
                isSelf = false,
                isHost = false,
                pingMs = if (protocolLabel == "Online WS") 24 else 4,
                signalBars = 4,
                protocolLabel = protocolLabel
            )
            emitPlayersUpdate()
        }
        val decoded = decodeBinaryPacket16Bytes(normalizedPkt).copy(playerSlot = assignedSlot)
        latestRemoteFrames[assignedSlot] = decoded

        if (connectedFlag.get()) {
            when (activeProtocol) {
                ConnectionProtocol.WIFI_UDP -> {
                    targetInetAddress?.let { pcAddr ->
                        runCatching { udpSocket?.send(DatagramPacket(normalizedPkt, normalizedPkt.size, pcAddr, targetUdpPort)) }
                    }
                    if (wsFallbackActive.get()) {
                        activeWebSocket?.send(normalizedPkt.toByteString())
                    }
                }
                ConnectionProtocol.BLUETOOTH -> {
                    sendExecutor.execute {
                        sendBluetoothState(
                            state = lastLocalInputForBt,
                            settings = lastBtSettings,
                            mouseToggle = lastBtMouseToggle,
                            splitBindings = lastBtSplitBindings,
                            keyMapConfig = lastBtKeyMapConfig
                        )
                    }
                }
                ConnectionProtocol.WIRELESS_ADB -> Unit
            }
        }
    }

    fun connectOnlineRelay(
        relayUrl: String,
        roomPin: String,
        isHost: Boolean,
        myPhoneName: String,
        splitMode: Boolean
    ) {
        val cleanUrl = relayUrl.trim()
        if (!cleanUrl.startsWith("ws://", ignoreCase = true) && !cleanUrl.startsWith("wss://", ignoreCase = true)) {
            postNotice("Enter a valid ws:// or wss:// Online Relay URL.")
            return
        }
        disconnectOnlineRelay()
        onlineRelayIsHost = isHost
        val targetUrl = if (cleanUrl.contains("?")) {
            "$cleanUrl&room=$roomPin&role=${if (isHost) "host" else "guest"}"
        } else {
            "$cleanUrl?room=$roomPin&role=${if (isHost) "host" else "guest"}"
        }
        val req = Request.Builder().url(targetUrl).build()
        runCatching {
            onlineRelayWebSocket = okHttp.newWebSocket(req, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    onlineRelayConnected.set(true)
                    webSocket.send("ROOM_HELLO|$roomPin|$myPhoneName|${if (isHost) "1" else "2"}|${if (splitMode) "1" else "0"}")
                    mainHandler.post { onOnlineRelayStateChanged(true) }
                    if (!isHost) {
                        connectedFlag.set(true)
                        mainHandler.post {
                            onJoinedAsGuestSlot(2, "Online Room $roomPin", "", DEFAULT_UDP_PORT, splitMode)
                        }
                    } else {
                        postNotice("Online Multiplayer Relay active (Room $roomPin)")
                    }
                }

                override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                    val data = bytes.toByteArray()
                    if (onlineRelayIsHost && data.size == 16 && data[0] == 0xA2.toByte() && data[1] == 0x47.toByte()) {
                        val slot = (data[2].toInt() and 0x0F).coerceIn(2, 4)
                        handleIncomingRemotePlayerPacket("ws_p$slot", data, protocolLabel = "Online WS")
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val msg = text.trim()
                    if (msg.startsWith("ROOM_HELLO|") && onlineRelayIsHost) {
                        val parts = msg.split("|")
                        val pin = parts.getOrNull(1).orEmpty()
                        val name = parts.getOrNull(2).orEmpty().ifBlank { "Online Player" }
                        if (pin.isBlank() || pin == hostedRoomPin) {
                            val peerKey = "ws_$name"
                            val assignedSlot = allocatePeerSlot(peerKey)
                            peerPlayers[peerKey] = ConnectedPlayerInfo(
                                slot = assignedSlot,
                                displayName = name,
                                isSelf = false,
                                isHost = false,
                                pingMs = 24,
                                signalBars = 4,
                                protocolLabel = "Online WS"
                            )
                            peerLastSeen[peerKey] = System.currentTimeMillis()
                            webSocket.send("ROOM_JOINED|$assignedSlot|${Build.MODEL ?: "Host"}||$DEFAULT_UDP_PORT|1")
                            emitPlayersUpdate()
                        }
                    } else if (msg.startsWith("ROOM_JOINED|") && !onlineRelayIsHost) {
                        val parts = msg.split("|")
                        val slot = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(2, 4) ?: 2
                        val hostName = parts.getOrNull(2).orEmpty().ifBlank { "Online Host" }
                        mainHandler.post {
                            onJoinedAsGuestSlot(slot, hostName, "", DEFAULT_UDP_PORT, splitMode)
                        }
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    onlineRelayConnected.set(false)
                    mainHandler.post { onOnlineRelayStateChanged(false) }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    onlineRelayConnected.set(false)
                    mainHandler.post { onOnlineRelayStateChanged(false) }
                    postNotice("Online Relay unavailable (${t.message ?: "check URL"})")
                }
            })
        }
    }

    fun disconnectOnlineRelay() {
        onlineRelayConnected.set(false)
        runCatching { onlineRelayWebSocket?.close(1000, "Closed") }
        onlineRelayWebSocket = null
        mainHandler.post { onOnlineRelayStateChanged(false) }
    }

    private fun emitPlayersUpdate() {
        val list = peerPlayers.values.sortedBy { it.slot }
        mainHandler.post { onRoomPlayersUpdated(list) }
    }

    fun joinFriendRoom(invite: GameQrCodec.ParsedInvite, myPhoneName: String) {
        if (invite.relayUrl.isNotBlank() && invite.hostIp.isBlank()) {
            connectOnlineRelay(
                relayUrl = invite.relayUrl,
                roomPin = invite.pin.ifBlank { hostedRoomPin },
                isHost = false,
                myPhoneName = myPhoneName,
                splitMode = invite.splitMode
            )
            return
        }
        scope.launch {
            var hostIp = invite.hostIp
            var roomPort = invite.port
            if (hostIp.isBlank() && invite.pin.isNotBlank()) {
                // Discover LAN host matching PIN via UDP broadcast
                runCatching {
                    DatagramSocket().use { probeSock ->
                        probeSock.broadcast = true
                        probeSock.soTimeout = 700
                        val probeBytes = "ROOM_PROBE|${invite.pin}".toByteArray(Charsets.UTF_8)
                        collectBroadcastAddresses().forEach { bcast ->
                            runCatching {
                                probeSock.send(
                                    DatagramPacket(probeBytes, probeBytes.size, InetAddress.getByName(bcast), ROOM_RELAY_PORT)
                                )
                            }
                        }
                        val buf = ByteArray(512)
                        val replyPkt = DatagramPacket(buf, buf.size)
                        probeSock.receive(replyPkt)
                        val reply = String(replyPkt.data, 0, replyPkt.length, Charsets.UTF_8)
                        val parts = reply.split("|")
                        if (parts.firstOrNull() == "ROOM_OFFER") {
                            hostIp = parts.getOrNull(2)?.ifBlank { replyPkt.address.hostAddress.orEmpty() }.orEmpty()
                            roomPort = parts.getOrNull(3)?.toIntOrNull() ?: ROOM_RELAY_PORT
                        }
                    }
                }
            }
            if (hostIp.isBlank()) {
                if (invite.relayUrl.isNotBlank()) {
                    connectOnlineRelay(
                        relayUrl = invite.relayUrl,
                        roomPin = invite.pin.ifBlank { hostedRoomPin },
                        isHost = false,
                        myPhoneName = myPhoneName,
                        splitMode = invite.splitMode
                    )
                } else {
                    postNotice("No active 1v1 room found on Wi-Fi for PIN ${invite.pin}")
                }
                return@launch
            }
            runCatching {
                val sock = DatagramSocket().apply { soTimeout = 1600 }
                val hello = "ROOM_HELLO|${invite.pin}|$myPhoneName".toByteArray(Charsets.UTF_8)
                val hostAddr = InetAddress.getByName(hostIp)
                sock.send(DatagramPacket(hello, hello.size, hostAddr, roomPort))
                val buf = ByteArray(512)
                val replyPkt = DatagramPacket(buf, buf.size)
                sock.receive(replyPkt)
                val reply = String(replyPkt.data, 0, replyPkt.length, Charsets.UTF_8)
                sock.close()
                val parts = reply.split("|")
                if (parts.firstOrNull() == "ROOM_JOINED") {
                    val slot = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(2, 4) ?: 2
                    val hostName = parts.getOrNull(2).orEmpty().ifBlank { invite.roomName }
                    val rawPcHost = parts.getOrNull(3).orEmpty().trim()
                    val validPcHost = rawPcHost.takeIf { it.isNotBlank() && !isBluetoothMac(it) }
                        ?: invite.pcHost.takeIf { it.isNotBlank() && !isBluetoothMac(it) }.orEmpty()
                    val pcPort = parts.getOrNull(4)?.toIntOrNull() ?: invite.pcPort
                    val hostSplitFlag = parts.getOrNull(5)?.let { it == "1" } ?: true
                    // Connect UDP target to PC host if reachable IP, otherwise relay through Host phone IP:ROOM_RELAY_PORT
                    val targetHost = if (validPcHost.isNotBlank()) validPcHost else hostIp
                    val targetPort = if (validPcHost.isNotBlank()) pcPort else roomPort
                    activeProtocol = ConnectionProtocol.WIFI_UDP
                    activeHostName = hostName
                    activeHostAddr = targetHost
                    connectWifiUdpInternal(
                        host = DiscoveredHost(
                            id = "room_$hostIp",
                            name = hostName,
                            address = targetHost,
                            port = targetPort,
                            wsPort = targetPort + 1,
                            protocol = ConnectionProtocol.WIFI_UDP
                        ),
                        silent = true,
                        suppressHostCallback = true
                    )
                    mainHandler.post {
                        onJoinedAsGuestSlot(slot, hostName, validPcHost, pcPort, invite.splitMode || hostSplitFlag)
                    }
                } else {
                    postNotice("Room PIN did not match.")
                }
            }.onFailure {
                if (invite.relayUrl.isNotBlank()) {
                    connectOnlineRelay(
                        relayUrl = invite.relayUrl,
                        roomPin = invite.pin.ifBlank { hostedRoomPin },
                        isHost = false,
                        myPhoneName = myPhoneName,
                        splitMode = invite.splitMode
                    )
                } else {
                    postNotice("Could not reach host phone at $hostIp:$roomPort")
                }
            }
        }
    }

    // =========================================================================
    // Discovery across Wi-Fi UDP, NsdManager (mDNS), Bluetooth, and Wireless ADB
    // =========================================================================

    fun scanForHosts(protocol: ConnectionProtocol) {
        discoveredMap.clear()
        when (protocol) {
            ConnectionProtocol.WIFI_UDP -> scanWifiHosts()
            ConnectionProtocol.BLUETOOTH -> scanBluetoothHosts()
            ConnectionProtocol.WIRELESS_ADB -> scanWirelessAdbHosts()
        }
    }

    private fun scanWifiHosts() {
        startNsdDiscovery(
            serviceType = "_a2zgamepad._udp.",
            protocol = ConnectionProtocol.WIFI_UDP
        )
        scope.launch {
            runCatching {
                DatagramSocket().use { sock ->
                    sock.broadcast = true
                    sock.soTimeout = 320
                    val payload = DISCOVER_REQUEST.toByteArray(Charsets.US_ASCII)
                    collectBroadcastAddresses().forEach { bcast ->
                        runCatching {
                            val addr = InetAddress.getByName(bcast)
                            sock.send(DatagramPacket(payload, payload.size, addr, DEFAULT_DISCOVERY_PORT))
                        }
                    }
                    val buf = ByteArray(512)
                    val deadline = System.currentTimeMillis() + 1800L
                    while (System.currentTimeMillis() < deadline) {
                        try {
                            val pkt = DatagramPacket(buf, buf.size)
                            sock.receive(pkt)
                            val ip = pkt.address?.hostAddress ?: continue
                            val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                            parseWifiDiscoveryReply(text, ip)?.let { host ->
                                discoveredMap[host.id] = host
                                emitDiscoveredHosts()
                            }
                        } catch (_: SocketTimeoutException) {
                        }
                    }
                }
            }
            emitDiscoveredHosts()
        }
    }

    private fun parseWifiDiscoveryReply(text: String, fallbackIp: String): DiscoveredHost? {
        val parts = text.trim().split("|")
        if (parts.firstOrNull() != "A2Z_GAMECTRL_HOST") return null
        val name = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: fallbackIp
        val ip = parts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: fallbackIp
        val udpPort = parts.getOrNull(3)?.toIntOrNull() ?: DEFAULT_UDP_PORT
        val wsPort = parts.getOrNull(4)?.toIntOrNull() ?: DEFAULT_WS_PORT
        val platform = if (parts.getOrNull(5).equals("TV", ignoreCase = true)) {
            TargetPlatformMode.SMART_TV
        } else {
            TargetPlatformMode.PC
        }
        return DiscoveredHost(
            id = "wifi_$ip",
            name = name,
            address = ip,
            port = udpPort,
            wsPort = wsPort,
            protocol = ConnectionProtocol.WIFI_UDP,
            platform = platform,
            pingMs = 3
        )
    }

    private fun scanWirelessAdbHosts() {
        startNsdDiscovery(
            serviceType = "_adb-tls-connect._tcp.",
            protocol = ConnectionProtocol.WIRELESS_ADB
        )
        startNsdDiscovery(
            serviceType = "_adb-tls-pairing._tcp.",
            protocol = ConnectionProtocol.WIRELESS_ADB,
            requiresPairing = true
        )
        // Also probe common local subnet hosts on default ADB port 5555 quickly
        scope.launch {
            val localIp = getLocalIpv4Address()
            val prefix = localIp.substringBeforeLast('.', "")
            if (prefix.isNotBlank()) {
                val quickProbes = listOf(1, 2, 100, 101, 102, 105, 110, 150, 200)
                quickProbes.forEach { octet ->
                    val candidate = "$prefix.$octet"
                    if (candidate != localIp) {
                        runCatching {
                            Socket().use { s ->
                                s.connect(InetSocketAddress(candidate, DEFAULT_ADB_PORT), 120)
                                discoveredMap["adb_$candidate:$DEFAULT_ADB_PORT"] = DiscoveredHost(
                                    id = "adb_$candidate:$DEFAULT_ADB_PORT",
                                    name = "Android TV ($candidate)",
                                    address = candidate,
                                    port = DEFAULT_ADB_PORT,
                                    wsPort = DEFAULT_ADB_PORT,
                                    protocol = ConnectionProtocol.WIRELESS_ADB,
                                    platform = TargetPlatformMode.SMART_TV,
                                    pingMs = 5
                                )
                                emitDiscoveredHosts()
                            }
                        }
                    }
                }
            }
            emitDiscoveredHosts()
        }
    }

    @SuppressLint("MissingPermission")
    private fun scanBluetoothHosts() {
        val adapter = btAdapter
        if (adapter == null) {
            onBluetoothStateChanged(false, false, false)
            emitDiscoveredHosts()
            return
        }
        initBluetoothHidProfile()
        if (hasBtConnectPermission()) {
            runCatching {
                adapter.bondedDevices.orEmpty().forEach { dev ->
                    val name = dev.name.orEmpty().ifBlank { dev.address }
                    val category = GameHidGamepadDescriptor.classifyBluetoothDevice(
                        name = name,
                        majorClass = dev.bluetoothClass?.majorDeviceClass,
                        deviceClass = dev.bluetoothClass?.deviceClass
                    )
                    val isAccessory = category == GameHidGamepadDescriptor.BtDeviceCategory.OTHER_ACCESSORY
                    val platform = if (category == GameHidGamepadDescriptor.BtDeviceCategory.TV) {
                        TargetPlatformMode.SMART_TV
                    } else {
                        TargetPlatformMode.PC
                    }
                    discoveredMap["bt_${dev.address}"] = DiscoveredHost(
                        id = "bt_${dev.address}",
                        name = name,
                        address = dev.address,
                        port = 0,
                        wsPort = 0,
                        protocol = ConnectionProtocol.BLUETOOTH,
                        platform = platform,
                        pingMs = 7,
                        isPaired = true,
                        isAccessory = isAccessory
                    )
                }
            }
        }
        if (hasBtScanPermission() && adapter.isEnabled) {
            runCatching {
                if (adapter.isDiscovering) adapter.cancelDiscovery()
                adapter.startDiscovery()
            }
        }
        emitDiscoveredHosts()
    }

    private fun startNsdDiscovery(
        serviceType: String,
        protocol: ConnectionProtocol,
        requiresPairing: Boolean = false
    ) {
        val mgr = nsdManager ?: return
        stopNsdListener(protocol, requiresPairing)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
            override fun onDiscoveryStarted(serviceType: String?) = Unit
            override fun onDiscoveryStopped(serviceType: String?) = Unit
            override fun onServiceLost(serviceInfo: NsdServiceInfo?) = Unit

            @Suppress("DEPRECATION")
            override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                val info = serviceInfo ?: return
                runCatching {
                    mgr.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
                        override fun onServiceResolved(resolved: NsdServiceInfo?) {
                            val r = resolved ?: return
                            val ip = r.host?.hostAddress ?: return
                            val port = r.port.takeIf { it > 0 } ?: if (protocol == ConnectionProtocol.WIRELESS_ADB) DEFAULT_ADB_PORT else DEFAULT_UDP_PORT
                            val name = r.serviceName?.takeIf { it.isNotBlank() } ?: ip
                            val key = "${protocol.name}_${ip}_$port"
                            discoveredMap[key] = DiscoveredHost(
                                id = key,
                                name = name,
                                address = ip,
                                port = port,
                                wsPort = port + 1,
                                protocol = protocol,
                                platform = if (protocol == ConnectionProtocol.WIRELESS_ADB) TargetPlatformMode.SMART_TV else TargetPlatformMode.PC,
                                pingMs = 4,
                                requiresPairingCode = requiresPairing
                            )
                            emitDiscoveredHosts()
                        }
                    })
                }
            }
        }
        runCatching {
            mgr.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
            when {
                protocol == ConnectionProtocol.WIFI_UDP -> nsdGameListener = listener
                requiresPairing -> nsdAdbPairListener = listener
                else -> nsdAdbConnectListener = listener
            }
        }
    }

    private fun stopNsdListener(protocol: ConnectionProtocol, requiresPairing: Boolean) {
        val mgr = nsdManager ?: return
        when {
            protocol == ConnectionProtocol.WIFI_UDP -> {
                nsdGameListener?.let { l -> runCatching { mgr.stopServiceDiscovery(l) } }
                nsdGameListener = null
            }
            requiresPairing -> {
                nsdAdbPairListener?.let { l -> runCatching { mgr.stopServiceDiscovery(l) } }
                nsdAdbPairListener = null
            }
            else -> {
                nsdAdbConnectListener?.let { l -> runCatching { mgr.stopServiceDiscovery(l) } }
                nsdAdbConnectListener = null
            }
        }
    }

    private fun stopNsdListeners(protocol: ConnectionProtocol) {
        if (protocol == ConnectionProtocol.WIFI_UDP) {
            stopNsdListener(ConnectionProtocol.WIFI_UDP, false)
        } else {
            stopNsdListener(ConnectionProtocol.WIRELESS_ADB, false)
            stopNsdListener(ConnectionProtocol.WIRELESS_ADB, true)
        }
    }

    private fun emitDiscoveredHosts() {
        val list = discoveredMap.values.sortedWith(
            compareBy<DiscoveredHost> { it.isAccessory }
                .thenByDescending { it.isPaired }
                .thenBy { it.name.lowercase() }
        )
        mainHandler.post { onHostsDiscovered(list) }
    }

    // =========================================================================
    // Unified Connect / Disconnect
    // =========================================================================

    private fun isBluetoothMac(value: String): Boolean =
        value.trim().matches(Regex("^[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}$"))

    fun connect(
        host: DiscoveredHost,
        pairingCode: String = "",
        pairingPort: Int = 0,
        silent: Boolean = false
    ) {
        if (host.protocol != ConnectionProtocol.BLUETOOTH && isBluetoothMac(host.address)) {
            if (!silent) {
                postNotice("Bluetooth MAC address cannot be used for ${host.protocol.label}. Select a local IP or scan hosts.")
            }
            return
        }
        disconnect(silent = true)
        lastAutoReconnectHost = host
        activeProtocol = host.protocol
        activeHostName = host.name
        activeHostAddr = host.address
        when (host.protocol) {
            ConnectionProtocol.WIFI_UDP -> scope.launch { connectWifiUdpInternal(host, silent = silent) }
            ConnectionProtocol.BLUETOOTH -> connectBluetoothHid(host, silent = silent)
            ConnectionProtocol.WIRELESS_ADB -> scope.launch { connectWirelessAdb(host, pairingCode, pairingPort, silent = silent) }
        }
    }

    private suspend fun connectWifiUdpInternal(
        host: DiscoveredHost,
        silent: Boolean,
        suppressHostCallback: Boolean = false
    ) {
        runCatching {
            val inet = InetAddress.getByName(host.address)
            val sock = DatagramSocket().apply {
                soTimeout = 420
                sendBufferSize = 4096
            }
            udpSocket = sock
            targetInetAddress = inet
            targetUdpPort = host.port.takeIf { it > 0 } ?: DEFAULT_UDP_PORT

            // Measure live UDP RTT handshake; fall back cleanly to WebSocket if UDP blocked
            // (Skip A2Z_PING probe when relaying through another phone's ROOM_RELAY_PORT)
            val isPhoneRelay = targetUdpPort == ROOM_RELAY_PORT && suppressHostCallback
            val t0 = System.nanoTime()
            var gotUdpPong = isPhoneRelay
            if (!isPhoneRelay) {
                val helloBytes = "A2Z_PING|$t0".toByteArray(Charsets.UTF_8)
                sock.send(DatagramPacket(helloBytes, helloBytes.size, inet, targetUdpPort))
                runCatching {
                    val buf = ByteArray(128)
                    val reply = DatagramPacket(buf, buf.size)
                    sock.receive(reply)
                    gotUdpPong = true
                }
            }
            val rtt = if (isPhoneRelay) 4 else (((System.nanoTime() - t0) / 1_000_000L).toInt()).coerceIn(1, 99)

            if (!gotUdpPong) {
                // Probe WebSocket fallback before declaring live connection
                tryOpenWebSocketFallback(host)
                val wsDeadline = System.currentTimeMillis() + 1400L
                while (!wsFallbackActive.get() && System.currentTimeMillis() < wsDeadline) {
                    delay(80L)
                }
                if (!wsFallbackActive.get()) {
                    connectedFlag.set(false)
                    if (!silent) {
                        postNotice("No response from ${host.address}:$targetUdpPort. Run the PC receiver script or switch to Bluetooth.")
                    }
                    if (!suppressHostCallback) {
                        mainHandler.post {
                            onHostConnectionChanged(
                                false,
                                host.name,
                                host.address,
                                ConnectionProtocol.WIFI_UDP,
                                false,
                                "Wi-Fi UDP • No PC reply"
                            )
                        }
                    }
                    return@runCatching
                }
            } else {
                wsFallbackActive.set(false)
            }

            connectedFlag.set(true)
            lastPongAtMs = System.currentTimeMillis()
            val status = if (wsFallbackActive.get()) {
                "Wi-Fi WS • ${rtt}ms"
            } else {
                "Wi-Fi UDP • ${rtt}ms"
            }
            mainHandler.post {
                onLatencyUpdated(rtt)
                if (!suppressHostCallback) {
                    onHostConnectionChanged(
                        true,
                        host.name,
                        host.address,
                        ConnectionProtocol.WIFI_UDP,
                        wsFallbackActive.get(),
                        status
                    )
                }
            }
            if (!isPhoneRelay) {
                startPingHeartbeat()
            }
        }.onFailure { err ->
            if (!silent) {
                postNotice("Wi-Fi UDP connect failed: ${err.message ?: host.address}")
            }
            if (!suppressHostCallback) {
                mainHandler.post {
                    onHostConnectionChanged(false, host.name, host.address, ConnectionProtocol.WIFI_UDP, false, "Wi-Fi UDP • Disconnected")
                }
            }
        }
    }

    private fun tryOpenWebSocketFallback(host: DiscoveredHost) {
        val wsPort = host.wsPort.takeIf { it > 0 } ?: DEFAULT_WS_PORT
        val req = Request.Builder()
            .url("ws://${host.address}:$wsPort/gamepad")
            .build()
        runCatching {
            activeWebSocket = okHttp.newWebSocket(req, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    wsFallbackActive.set(true)
                    mainHandler.post {
                        onHostConnectionChanged(
                            true,
                            host.name,
                            host.address,
                            ConnectionProtocol.WIFI_UDP,
                            true,
                            "Wi-Fi WebSocket • Active"
                        )
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    wsFallbackActive.set(false)
                }
            })
        }
    }

    private fun startPingHeartbeat() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive && connectedFlag.get() && activeProtocol == ConnectionProtocol.WIFI_UDP) {
                val t0 = System.nanoTime()
                runCatching {
                    val sock = udpSocket ?: return@runCatching
                    val addr = targetInetAddress ?: return@runCatching
                    val pingBytes = "A2Z_PING|$t0".toByteArray(Charsets.UTF_8)
                    sock.send(DatagramPacket(pingBytes, pingBytes.size, addr, targetUdpPort))
                    val buf = ByteArray(128)
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val ms = (((System.nanoTime() - t0) / 1_000_000L).toInt()).coerceIn(1, 150)
                    lastPongAtMs = System.currentTimeMillis()
                    mainHandler.post { onLatencyUpdated(ms) }
                }.onFailure {
                    // Silent auto-reconnect on brief Wi-Fi drops
                    if (System.currentTimeMillis() - lastPongAtMs > 6_000L) {
                        lastAutoReconnectHost?.let { host ->
                            runCatching {
                                targetInetAddress = InetAddress.getByName(host.address)
                            }
                        }
                    }
                }
                delay(1800L)
            }
        }
    }

    // =========================================================================
    // Bluetooth Native HID Gamepad
    // =========================================================================

    private val btReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (dev != null && hasBtConnectPermission()) {
                        val addr = dev.address ?: return
                        val name = runCatching { dev.name }.getOrNull().orEmpty().ifBlank { addr }
                        val category = GameHidGamepadDescriptor.classifyBluetoothDevice(
                            name = name,
                            majorClass = dev.bluetoothClass?.majorDeviceClass,
                            deviceClass = dev.bluetoothClass?.deviceClass
                        )
                        val isAccessory = category == GameHidGamepadDescriptor.BtDeviceCategory.OTHER_ACCESSORY
                        val platform = if (category == GameHidGamepadDescriptor.BtDeviceCategory.TV) {
                            TargetPlatformMode.SMART_TV
                        } else TargetPlatformMode.PC
                        discoveredMap["bt_$addr"] = DiscoveredHost(
                            id = "bt_$addr",
                            name = name,
                            address = addr,
                            port = 0,
                            wsPort = 0,
                            protocol = ConnectionProtocol.BLUETOOTH,
                            platform = platform,
                            pingMs = 7,
                            isPaired = dev.bondState == BluetoothDevice.BOND_BONDED,
                            isAccessory = isAccessory
                        )
                        emitDiscoveredHosts()
                    }
                }
                BluetoothDevice.ACTION_PAIRING_REQUEST -> {
                    val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val variant = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1)
                    if (dev != null && hasBtConnectPermission()) {
                        when (variant) {
                            BluetoothDevice.PAIRING_VARIANT_PASSKEY_CONFIRMATION, 3 -> {
                                runCatching { dev.setPairingConfirmation(true) }
                            }
                            BluetoothDevice.PAIRING_VARIANT_PIN -> {
                                runCatching { dev.setPin("0000".toByteArray()) }
                            }
                        }
                    }
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val btState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (btState == BluetoothAdapter.STATE_ON) {
                        initBluetoothHidProfile()
                    } else if (btState == BluetoothAdapter.STATE_OFF) {
                        btRegistered = false
                        btConnectedDevice = null
                        connectedFlag.set(false)
                        cancelBtTimers()
                        mainHandler.post { onBluetoothStateChanged(btSupported, false, false) }
                    }
                }
                BluetoothAdapter.ACTION_SCAN_MODE_CHANGED -> {
                    val mode = intent.getIntExtra(BluetoothAdapter.EXTRA_SCAN_MODE, BluetoothAdapter.SCAN_MODE_NONE)
                    btDiscoverable = mode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
                    mainHandler.post { onBluetoothStateChanged(btSupported, btRegistered, btDiscoverable) }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val bond = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    val prev = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.BOND_NONE)
                    val pending = pendingBtConnectHost
                    if (dev != null && pending != null && dev.address == pending.address) {
                        when (bond) {
                            BluetoothDevice.BOND_BONDED -> {
                                runCatching { dev.fetchUuidsWithSdp() }
                                mainHandler.postDelayed({ connectBluetoothHid(pending) }, 450L)
                            }
                            BluetoothDevice.BOND_NONE -> if (prev == BluetoothDevice.BOND_BONDING) {
                                pendingBtConnectHost = null
                                postNotice("Bluetooth pairing with ${pending.name} was cancelled or declined.")
                                mainHandler.post { onBluetoothCompatChanged(usingCompatDescriptor, true) }
                                emitBtDisconnected(pending)
                            }
                        }
                    }
                }
                BluetoothHidDevice.ACTION_CONNECTION_STATE_CHANGED -> {
                    val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val pState = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                    handleBtHidConnectionState(dev, pState)
                }
            }
        }
    }

    private fun initBluetoothHidProfile() {
        val adapter = btAdapter
        val hasFeature = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
        if (adapter == null || !hasFeature) {
            btSupported = false
            mainHandler.post { onBluetoothStateChanged(false, false, false) }
            return
        }
        btSupported = true
        if (!btReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                addAction(BluetoothAdapter.ACTION_SCAN_MODE_CHANGED)
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
                addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                addAction(BluetoothHidDevice.ACTION_CONNECTION_STATE_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(btReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(btReceiver, filter)
            }
            btReceiverRegistered = true
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            btSupported = false
            mainHandler.post { onBluetoothStateChanged(false, false, btDiscoverable) }
            return
        }
        if (!hasBtConnectPermission() || !adapter.isEnabled) {
            mainHandler.post { onBluetoothStateChanged(btSupported, btRegistered, btDiscoverable) }
            return
        }
        val existingHid = btHidDevice
        if (existingHid != null) {
            if (!btRegistered) {
                registerGamepadHidApp(existingHid)
            } else {
                mainHandler.post { onBluetoothStateChanged(true, true, btDiscoverable) }
            }
            return
        }
        if (!btProxyRequested) {
            btProxyRequested = true
            val proxyOk = runCatching {
                adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                    @SuppressLint("MissingPermission")
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                        if (profile != BluetoothProfile.HID_DEVICE) return
                        btProxyRequested = false
                        val hid = proxy as? BluetoothHidDevice
                        if (hid == null) {
                            btSupported = false
                            mainHandler.post { onBluetoothStateChanged(false, false, btDiscoverable) }
                            return
                        }
                        btHidDevice = hid
                        registerGamepadHidApp(hid)
                    }

                    override fun onServiceDisconnected(profile: Int) {
                        if (profile != BluetoothProfile.HID_DEVICE) return
                        btProxyRequested = false
                        btHidDevice = null
                        btRegistered = false
                        cancelBtTimers()
                        mainHandler.post { onBluetoothStateChanged(btSupported, false, btDiscoverable) }
                    }
                }, BluetoothProfile.HID_DEVICE)
            }.getOrDefault(false)
            if (!proxyOk) {
                btProxyRequested = false
                btSupported = false
                mainHandler.post { onBluetoothStateChanged(false, false, btDiscoverable) }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun localPhoneBtName(): String {
        val btName = if (hasBtConnectPermission()) {
            runCatching { btAdapter?.name }.getOrNull()
        } else null
        return btName?.takeIf { it.isNotBlank() } ?: Build.MODEL?.takeIf { it.isNotBlank() } ?: "DroidHub"
    }

    @SuppressLint("MissingPermission")
    private fun registerGamepadHidApp(
        hid: BluetoothHidDevice,
        compatMode: Boolean = usingCompatDescriptor
    ) {
        if (!hasBtConnectPermission()) return
        val sdp = BluetoothHidDeviceAppSdpSettings(
            GameHidGamepadDescriptor.buildUniqueSdpName(localPhoneBtName()),
            if (compatMode) "Wireless Keyboard & Mouse" else "Wireless Gamepad + Keyboard",
            "A2Z DroidHub",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            if (compatMode) GameHidGamepadDescriptor.COMPAT_COMBO_DESCRIPTOR else GameHidGamepadDescriptor.DESCRIPTOR
        )
        val callback = object : BluetoothHidDevice.Callback() {
            override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                btRegistered = registered
                if (registered) {
                    intentionalBtReregister = false
                    btRegisterTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                    btRegisterTimeoutRunnable = null
                    mainHandler.post {
                        onBluetoothStateChanged(true, true, btDiscoverable)
                        onBluetoothCompatChanged(usingCompatDescriptor, false)
                    }

                    val connectedList = runCatching {
                        hid.getDevicesMatchingConnectionStates(intArrayOf(BluetoothProfile.STATE_CONNECTED))
                    }.getOrDefault(emptyList())
                    val already = pluggedDevice?.takeIf {
                        runCatching { hid.getConnectionState(it) }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED) == BluetoothProfile.STATE_CONNECTED
                    } ?: connectedList.firstOrNull()
                    if (already != null) {
                        handleBtHidConnectionState(already, BluetoothProfile.STATE_CONNECTED)
                        return
                    }

                    val retryHost = pendingBtReconnectHost
                    if (retryHost != null) {
                        pendingBtReconnectHost = null
                        mainHandler.postDelayed({
                            if (!connectedFlag.get() && btRegistered) {
                                connectBluetoothHid(retryHost, silent = false, isCompatRetry = true)
                            }
                        }, postRegisterDelayMs())
                        return
                    }

                    val pending = pendingBtConnectHost
                    if (pending != null) {
                        mainHandler.postDelayed({ connectBluetoothHid(pending) }, 260L)
                    }
                } else {
                    if (intentionalBtReregister) return
                    mainHandler.post { onBluetoothStateChanged(btSupported, false, btDiscoverable) }
                }
            }

            override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
                handleBtHidConnectionState(device, state)
            }

            override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
                if (device == null || !hasBtConnectPermission()) return
                val report = if (usingCompatDescriptor) {
                    when (id.toInt()) {
                        GameHidGamepadDescriptor.COMPAT_REPORT_ID_MOUSE -> ByteArray(4)
                        else -> ByteArray(8)
                    }
                } else {
                    when (id.toInt()) {
                        GameHidGamepadDescriptor.REPORT_ID_KEYBOARD -> ByteArray(8)
                        GameHidGamepadDescriptor.REPORT_ID_MOUSE -> ByteArray(4)
                        GameHidGamepadDescriptor.REPORT_ID_CONSUMER -> ByteArray(2)
                        GameHidGamepadDescriptor.REPORT_ID_GAMEPAD -> ByteArray(9)
                        else -> ByteArray(8)
                    }
                }
                val safe = if (bufferSize in 1 until report.size) report.copyOf(bufferSize) else report
                runCatching { hid.replyReport(device, type, id, safe) }
            }

            override fun onSetProtocol(device: BluetoothDevice?, protocol: Byte) {
                btActiveProtocol = protocol
            }
            override fun onSetReport(device: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) = Unit
            override fun onVirtualCableUnplug(device: BluetoothDevice?) {
                handleBtHidConnectionState(device, BluetoothProfile.STATE_DISCONNECTED)
            }
        }
        val ok = runCatching { hid.registerApp(sdp, null, null, mainExecutor, callback) }.getOrDefault(false)
        if (!ok) {
            // Unregister any prior HID app (e.g. PC Remote / TV Remote), then wait 280ms for async BT stack teardown
            intentionalBtReregister = true
            runCatching { hid.unregisterApp() }
            mainHandler.postDelayed({
                if (btHidDevice === hid && !btRegistered && hasBtConnectPermission()) {
                    val retryOk = runCatching { hid.registerApp(sdp, null, null, mainExecutor, callback) }.getOrDefault(false)
                    if (!retryOk) {
                        intentionalBtReregister = false
                        btRegistered = false
                        mainHandler.post { onBluetoothStateChanged(btSupported, false, btDiscoverable) }
                        pendingBtConnectHost?.let { host ->
                            pendingBtConnectHost = null
                            postNotice("Phone could not start Bluetooth HID mode. Toggle Bluetooth off/on or use Wi-Fi UDP.")
                            emitBtDisconnected(host)
                        }
                    }
                }
            }, 280L)
        }
    }

    @SuppressLint("MissingPermission")
    private fun triggerCompatDescriptorReconnect(
        hid: BluetoothHidDevice,
        device: BluetoothDevice,
        host: DiscoveredHost
    ) {
        cancelBtTimers()
        usingCompatDescriptor = true
        intentionalBtReregister = true
        pendingBtConnectHost = host
        pendingBtReconnectHost = host
        postNotice("Switching to Windows-safe HID mode for ${host.name}...")
        mainHandler.post { onBluetoothCompatChanged(true, false) }
        runCatching { if (btAdapter?.isDiscovering == true) btAdapter.cancelDiscovery() }
        runCatching { hid.disconnect(device) }
        runCatching { hid.unregisterApp() }
        val r = Runnable {
            if (pendingBtReconnectHost?.address == host.address && !connectedFlag.get()) {
                registerGamepadHidApp(hid, compatMode = true)
            }
        }
        btReregisterRunnable = r
        mainHandler.postDelayed(r, unregisterTeardownDelayMs())

        // Safety watchdog: never leave Bluetooth HID stuck if re-register callback never fires
        val watchdog = Runnable {
            if (pendingBtReconnectHost?.address == host.address && !connectedFlag.get()) {
                intentionalBtReregister = false
                usingCompatDescriptor = false
                autoRetriedBtAddress = null
                pendingBtReconnectHost = null
                pendingBtConnectHost = null
                mainHandler.post { onBluetoothCompatChanged(false, true) }
                postNotice("Bluetooth HID restart timed out for ${host.name}. Tap Connect again or use Wi-Fi UDP.")
                emitBtDisconnected(host)
            }
        }
        btReregisterTimeoutRunnable = watchdog
        mainHandler.postDelayed(watchdog, if (isLegacyBtStack()) 6500L else 4500L)
    }

    @SuppressLint("MissingPermission")
    fun removeBond(address: String): Boolean {
        val adapter = btAdapter ?: return false
        if (!hasBtConnectPermission()) return false
        val dev = runCatching { adapter.bondedDevices?.firstOrNull { it.address == address } }.getOrNull() ?: return false
        return runCatching {
            val method = dev.javaClass.getMethod("removeBond")
            method.invoke(dev) as? Boolean ?: false
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    private fun handleBtHidConnectionState(device: BluetoothDevice?, state: Int) {
        when (state) {
            BluetoothProfile.STATE_CONNECTED -> {
                cancelBtTimers()
                val wasPending = pendingBtConnectHost
                pendingBtConnectHost = null
                pendingBtReconnectHost = null
                autoRetriedBtAddress = null
                lastBtMouseButtons = 0
                lastBtKeyboardActive = false
                lastBtKeyboardReport = ByteArray(8)
                lastBtGamepadReport = null
                btConsecutiveSendFailures = 0
                btSendFailureNotified = false
                lastDispatchedButtonsMask = 0
                lastDispatchedTrigBits = 0
                lastDispatchedNavBits = 0
                btActiveProtocol = BluetoothHidDevice.PROTOCOL_REPORT_MODE
                btConnectedDevice = device
                connectedFlag.set(true)
                if (device != null && usingCompatDescriptor && hasBtConnectPermission()) {
                    // Brief Left-Shift press/release verifies L2CAP interrupt channel without typing any character
                    runCatching {
                        btHidDevice?.sendReport(
                            device,
                            GameHidGamepadDescriptor.COMPAT_REPORT_ID_KEYBOARD,
                            byteArrayOf(0x02, 0, 0, 0, 0, 0, 0, 0)
                        )
                        btHidDevice?.sendReport(
                            device,
                            GameHidGamepadDescriptor.COMPAT_REPORT_ID_KEYBOARD,
                            ByteArray(8)
                        )
                    }
                }
                val devName = if (hasBtConnectPermission()) {
                    runCatching { device?.name }.getOrNull().orEmpty().ifBlank { wasPending?.name ?: activeHostName }
                } else wasPending?.name ?: activeHostName
                val statusText = if (usingCompatDescriptor) "Bluetooth • 7ms (Compat)" else "Bluetooth • 7ms"
                mainHandler.post {
                    onBluetoothCompatChanged(usingCompatDescriptor, false)
                    onLatencyUpdated(7)
                    onHostConnectionChanged(
                        true,
                        devName,
                        device?.address.orEmpty(),
                        ConnectionProtocol.BLUETOOTH,
                        false,
                        statusText
                    )
                }
            }
            BluetoothProfile.STATE_DISCONNECTED -> {
                if (intentionalBtReregister) {
                    // Ignore expected DISCONNECTED from our own disconnect/unregisterApp() during compat switch
                    return
                }
                val pending = pendingBtConnectHost
                val samePending = pending != null && device?.address == pending.address
                if (activeProtocol == ConnectionProtocol.BLUETOOTH && (btConnectedDevice?.address == device?.address || samePending)) {
                    val hid = btHidDevice
                    // Try ONE automatic Windows-safe Keyboard+Mouse compat fallback before giving up
                    if (samePending && pending != null && device != null && hid != null &&
                        autoRetriedBtAddress != device.address && !usingCompatDescriptor && hasBtConnectPermission()
                    ) {
                        autoRetriedBtAddress = device.address
                        triggerCompatDescriptorReconnect(hid, device, pending)
                        return
                    }
                    cancelBtTimers()
                    btConnectedDevice = null
                    connectedFlag.set(false)
                    if (samePending) {
                        pendingBtConnectHost = null
                        pendingBtReconnectHost = null
                        autoRetriedBtAddress = null
                        val targetName = pending?.name ?: activeHostName
                        mainHandler.post { onBluetoothCompatChanged(usingCompatDescriptor, true) }
                        postNotice("$targetName declined Bluetooth HID. Tap 'Fix & Re-pair' to refresh Windows cache, or use Wi-Fi UDP.")
                    }
                    mainHandler.post {
                        onHostConnectionChanged(
                            false,
                            activeHostName,
                            activeHostAddr,
                            ConnectionProtocol.BLUETOOTH,
                            false,
                            "Bluetooth • Disconnected"
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectBluetoothHid(
        host: DiscoveredHost,
        silent: Boolean = false,
        isCompatRetry: Boolean = false
    ) {
        if (!hasBtConnectPermission()) {
            if (!silent) postNotice("Grant Bluetooth permission to connect HID Gamepad.")
            emitBtDisconnected(host)
            return
        }
        val adapter = btAdapter ?: run {
            if (!silent) postNotice("Bluetooth adapter unavailable.")
            emitBtDisconnected(host)
            return
        }
        if (!adapter.isEnabled) {
            if (!silent) postNotice("Turn on Bluetooth on your phone first.")
            emitBtDisconnected(host)
            return
        }
        val device = runCatching { adapter.getRemoteDevice(host.address) }.getOrNull() ?: run {
            if (!silent) postNotice("Invalid Bluetooth device address.")
            emitBtDisconnected(host)
            return
        }

        if (!isCompatRetry) {
            autoRetriedBtAddress = null
            mainHandler.post { onBluetoothCompatChanged(usingCompatDescriptor, false) }
        }
        pendingBtConnectHost = host
        initBluetoothHidProfile()

        if (device.bondState != BluetoothDevice.BOND_BONDED) {
            if (silent) {
                pendingBtConnectHost = null
                emitBtDisconnected(host)
                return
            }
            runCatching { if (adapter.isDiscovering) adapter.cancelDiscovery() }
            runCatching { device.createBond() }
            postNotice("Accept pairing prompt on phone & ${host.name} to link HID Gamepad.")
            emitBtDisconnected(host)
            return
        }

        val hid = btHidDevice
        if (hid == null || !btRegistered) {
            btRegisterTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            val timeout = Runnable {
                if (!btRegistered && pendingBtConnectHost?.address == host.address) {
                    pendingBtConnectHost = null
                    if (!silent) postNotice("Bluetooth HID profile did not respond. Toggle Bluetooth off/on or use Wi-Fi UDP.")
                    emitBtDisconnected(host)
                }
            }
            btRegisterTimeoutRunnable = timeout
            mainHandler.postDelayed(timeout, 4500L)
            return
        }

        val currentState = runCatching { hid.getConnectionState(device) }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
        if (currentState == BluetoothProfile.STATE_CONNECTED) {
            handleBtHidConnectionState(device, BluetoothProfile.STATE_CONNECTED)
            return
        }
        if (currentState == BluetoothProfile.STATE_CONNECTING) {
            scheduleBtConnectTimeout(hid, device, host)
            return
        }
        if (currentState == BluetoothProfile.STATE_DISCONNECTING) {
            btFastRetryRunnable?.let { mainHandler.removeCallbacks(it) }
            val retry = Runnable {
                if (pendingBtConnectHost?.address == host.address && !connectedFlag.get()) {
                    connectBluetoothHid(host, silent = silent, isCompatRetry = isCompatRetry)
                }
            }
            btFastRetryRunnable = retry
            mainHandler.postDelayed(retry, 400L)
            return
        }

        // Disconnect any other active HID link first so single-slot BT stacks don't stall
        btConnectedDevice?.let { prev ->
            if (prev.address != device.address) {
                runCatching { hid.disconnect(prev) }
                btConnectedDevice = null
            }
        }

        runCatching { if (adapter.isDiscovering) adapter.cancelDiscovery() }
        val started = runCatching { hid.connect(device) }.getOrDefault(false)
        if (!started) {
            if (!isCompatRetry && !usingCompatDescriptor && autoRetriedBtAddress != device.address) {
                // Retry once with the same descriptor before falling back to Windows-safe compat mode
                autoRetriedBtAddress = device.address
                btFastRetryRunnable?.let { mainHandler.removeCallbacks(it) }
                val retry = Runnable {
                    if (pendingBtConnectHost?.address == host.address && !connectedFlag.get()) {
                        val again = runCatching { hid.connect(device) }.getOrDefault(false)
                        if (again) {
                            scheduleBtConnectTimeout(hid, device, host)
                        } else {
                            triggerCompatDescriptorReconnect(hid, device, host)
                        }
                    }
                }
                btFastRetryRunnable = retry
                mainHandler.postDelayed(retry, 350L)
                return
            }
            pendingBtConnectHost = null
            mainHandler.post { onBluetoothCompatChanged(usingCompatDescriptor, true) }
            if (!silent) postNotice("${host.name} refused HID link. Tap 'Fix & Re-pair' or use Wi-Fi UDP.")
            emitBtDisconnected(host)
            return
        }

        scheduleBtConnectTimeout(hid, device, host)
    }

    @SuppressLint("MissingPermission")
    private fun scheduleBtConnectTimeout(hid: BluetoothHidDevice, device: BluetoothDevice, host: DiscoveredHost) {
        cancelBtTimers()
        val poller = object : Runnable {
            override fun run() {
                if (pendingBtConnectHost?.address != host.address || connectedFlag.get()) return
                val actual = runCatching { hid.getConnectionState(device) }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
                if (actual == BluetoothProfile.STATE_CONNECTED) {
                    handleBtHidConnectionState(device, BluetoothProfile.STATE_CONNECTED)
                    return
                }
                mainHandler.postDelayed(this, 650L)
            }
        }
        btPollRunnable = poller
        mainHandler.postDelayed(poller, 650L)

        val timeout = Runnable {
            if (pendingBtConnectHost?.address == host.address && !connectedFlag.get()) {
                val actual = runCatching { hid.getConnectionState(device) }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
                if (actual == BluetoothProfile.STATE_CONNECTED) {
                    handleBtHidConnectionState(device, BluetoothProfile.STATE_CONNECTED)
                    return@Runnable
                }
                // Auto-switch to Windows-safe Keyboard+Mouse compat descriptor before failing
                if (!usingCompatDescriptor && autoRetriedBtAddress != device.address) {
                    autoRetriedBtAddress = device.address
                    triggerCompatDescriptorReconnect(hid, device, host)
                    return@Runnable
                }
                pendingBtConnectHost = null
                pendingBtReconnectHost = null
                autoRetriedBtAddress = null
                runCatching { hid.disconnect(device) }
                mainHandler.post { onBluetoothCompatChanged(usingCompatDescriptor, true) }
                postNotice("Windows cached an old Bluetooth profile for ${host.name}. Tap 'Fix & Re-pair' (or Forget phone on PC), or use Wi-Fi UDP.")
                emitBtDisconnected(host)
            }
        }
        btConnectTimeoutRunnable = timeout
        mainHandler.postDelayed(timeout, if (usingCompatDescriptor) 5500L else 5000L)
    }

    private fun emitBtDisconnected(host: DiscoveredHost) {
        mainHandler.post {
            onHostConnectionChanged(
                false,
                host.name,
                host.address,
                ConnectionProtocol.BLUETOOTH,
                false,
                "Bluetooth • Ready"
            )
        }
    }

    private fun cancelBtTimers() {
        btRegisterTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        btRegisterTimeoutRunnable = null
        btConnectTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        btConnectTimeoutRunnable = null
        btPollRunnable?.let { mainHandler.removeCallbacks(it) }
        btPollRunnable = null
        btReregisterRunnable?.let { mainHandler.removeCallbacks(it) }
        btReregisterRunnable = null
        btReregisterTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        btReregisterTimeoutRunnable = null
        btFastRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        btFastRetryRunnable = null
        btRetrySendRunnable?.let { mainHandler.removeCallbacks(it) }
        btRetrySendRunnable = null
    }

    // =========================================================================
    // Wireless ADB (Android TV / Google TV / Fire TV)
    // =========================================================================

    private suspend fun connectWirelessAdb(
        host: DiscoveredHost,
        pairingCode: String,
        pairingPort: Int,
        silent: Boolean = false
    ) {
        val port = host.port.takeIf { it > 0 } ?: DEFAULT_ADB_PORT
        if (pairingCode.isNotBlank() && pairingPort > 0) {
            // Probe TLS pairing endpoint so user gets immediate feedback
            val pairReachable = runCatching {
                Socket().use { it.connect(InetSocketAddress(host.address, pairingPort), 1400) }
                true
            }.getOrDefault(false)
            if (!pairReachable) {
                if (!silent) postNotice("Wireless debugging pairing port $pairingPort unreachable on ${host.address}")
                return
            }
            postNotice("Pairing port reachable — establish trust on TV, then connect on port $port")
        }

        runCatching {
            val t0 = System.nanoTime()
            val sock = Socket()
            sock.tcpNoDelay = true
            sock.connect(InetSocketAddress(host.address, port), if (silent) 1200 else 2600)
            val input = sock.getInputStream()
            val output = sock.getOutputStream()

            // Send standard ADB CNXN packet (version 0x01000001, maxdata 64KB)
            val banner = "host::features=shell_v2,cmd\u0000".toByteArray(Charsets.UTF_8)
            val pkt = buildAdbPacket(
                command = ADB_CMD_CNXN,
                arg0 = 0x01000001,
                arg1 = 65536,
                payload = banner
            )
            output.write(pkt)
            output.flush()

            // Read ADB response header (24 bytes)
            sock.soTimeout = 1800
            val hdr = ByteArray(24)
            val readCount = input.read(hdr)
            val rtt = (((System.nanoTime() - t0) / 1_000_000L).toInt()).coerceIn(2, 120)

            adbSocket = sock
            adbInput = input
            adbOutput = output
            adbConnectedFlag = true
            connectedFlag.set(true)

            val respCmd = if (readCount == 24) ByteBuffer.wrap(hdr, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int else 0
            val statusMsg = if (respCmd == ADB_CMD_AUTH) {
                if (!silent) postNotice("Tap 'Always allow USB/Wireless debugging' on ${host.name}")
                "Wireless ADB • Auth Pending"
            } else {
                "Wireless ADB • ${rtt}ms"
            }

            mainHandler.post {
                onLatencyUpdated(rtt)
                onHostConnectionChanged(
                    true,
                    host.name,
                    host.address,
                    ConnectionProtocol.WIRELESS_ADB,
                    false,
                    statusMsg
                )
            }
        }.onFailure { err ->
            adbConnectedFlag = false
            if (!silent) {
                postNotice("Wireless ADB connect failed (${host.address}:$port): ${err.message}")
            }
            mainHandler.post {
                onHostConnectionChanged(false, host.name, host.address, ConnectionProtocol.WIRELESS_ADB, false, "Wireless ADB • Disconnected")
            }
        }
    }

    private fun buildAdbPacket(command: Int, arg0: Int, arg1: Int, payload: ByteArray): ByteArray {
        val checksum = payload.sumOf { (it.toInt() and 0xFF) }
        val buf = ByteBuffer.allocate(24 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(command)
        buf.putInt(arg0)
        buf.putInt(arg1)
        buf.putInt(payload.size)
        buf.putInt(checksum)
        buf.putInt(command xor -1)
        buf.put(payload)
        return buf.array()
    }

    // =========================================================================
    // Real-time 120Hz/144Hz Input Dispatch
    // =========================================================================

    fun sendActiveGenreMode(profile: GameInputProfile) {
        val code = when (profile) {
            GameInputProfile.BROWSER_RACING -> "RACE"
            GameInputProfile.BROWSER_FIGHTING -> "FIGHT"
            GameInputProfile.BROWSER_WASD_MOUSE -> "WEB"
            GameInputProfile.FPS_GYRO_AIM -> "FPS"
            GameInputProfile.TV_TABLET_NAV -> "TV"
            GameInputProfile.GAMEPAD_STANDARD,
            GameInputProfile.BROWSER_1V1_SPLIT -> "PAD"
        }
        if (!connectedFlag.get() || activeProtocol != ConnectionProtocol.WIFI_UDP) return
        sendExecutor.execute {
            val payload = "A2Z_MODE|$code".toByteArray(Charsets.UTF_8)
            runCatching {
                val sock = udpSocket ?: return@runCatching
                val addr = targetInetAddress ?: return@runCatching
                sock.send(DatagramPacket(payload, payload.size, addr, targetUdpPort))
            }
            activeWebSocket?.send("A2Z_MODE|$code")
        }
    }

    fun sendGamepadState(
        state: GamepadInputState,
        settings: ControllerSettings,
        mouseToggle: Boolean,
        splitBindings: Split1v1BindingsConfig,
        keyMapConfig: KeyMapConfig
    ) {
        lastLocalInputForBt = state
        lastBtSettings = settings
        lastBtMouseToggle = mouseToggle
        lastBtSplitBindings = splitBindings
        lastBtKeyMapConfig = keyMapConfig

        val isKeyboardProfile = settings.unsupportedGameKeyMap ||
            settings.gameInputProfile == GameInputProfile.BROWSER_RACING ||
            settings.gameInputProfile == GameInputProfile.BROWSER_FIGHTING ||
            (settings.gameInputProfile == GameInputProfile.BROWSER_WASD_MOUSE && !mouseToggle)
        val hasRemotePeers = hasFreshRemotePlayers()
        val effectiveSplitFlag = settings.local1v1InputSplit || hasRemotePeers || (state.playerSlot >= 2 && isKeyboardProfile)
        val pkt16 = state.toBinaryPacket16Bytes(
            splitKeyboardMode = effectiveSplitFlag,
            mouseToggleMode = mouseToggle,
            keyMapMode = isKeyboardProfile,
            isTvTarget = activeHostName.contains("TV", ignoreCase = true)
        )

        // Forward guest frame through Online Relay if joined as guest
        if (!onlineRelayIsHost && onlineRelayConnected.get()) {
            onlineRelayWebSocket?.send(pkt16.toByteString())
        }

        if (!connectedFlag.get()) return

        val trigBits = (if (state.lt >= settings.triggerThreshold) 1 else 0) or
            (if (state.rt >= settings.triggerThreshold) 2 else 0)
        val navBits = (if (state.leftX < -0.24f) 1 else 0) or
            (if (state.leftX > 0.24f) 2 else 0) or
            (if (state.leftY < -0.24f) 4 else 0) or
            (if (state.leftY > 0.24f) 8 else 0)
        val isEdge = state.buttonsMask != lastDispatchedButtonsMask ||
            trigBits != lastDispatchedTrigBits ||
            navBits != lastDispatchedNavBits
        lastDispatchedButtonsMask = state.buttonsMask
        lastDispatchedTrigBits = trigBits
        lastDispatchedNavBits = navBits

        val frame = DispatchFrame(state, pkt16, settings, mouseToggle, splitBindings, keyMapConfig)
        if (isEdge) {
            if (pendingEdgeFrames.size < 24) {
                pendingEdgeFrames.offer(frame)
            } else {
                pendingEdgeFrames.poll()
                pendingEdgeFrames.offer(frame)
            }
        } else {
            pendingAnalogFrame.set(frame)
        }
        scheduleDrain()
    }

    private fun scheduleDrain() {
        if (!drainScheduled.compareAndSet(false, true)) return
        sendExecutor.execute {
            try {
                while (connectedFlag.get()) {
                    val nextEdge = pendingEdgeFrames.poll()
                    val next = nextEdge ?: pendingAnalogFrame.getAndSet(null) ?: break
                    dispatchFrameNow(next)
                }
            } finally {
                drainScheduled.set(false)
                if (connectedFlag.get() && (!pendingEdgeFrames.isEmpty() || pendingAnalogFrame.get() != null)) {
                    scheduleDrain()
                }
            }
        }
    }

    private fun dispatchFrameNow(frame: DispatchFrame) {
        when (activeProtocol) {
            ConnectionProtocol.WIFI_UDP -> {
                val sentUdp = runCatching {
                    val sock = udpSocket ?: return@runCatching false
                    val addr = targetInetAddress ?: return@runCatching false
                    sock.send(DatagramPacket(frame.pkt16, frame.pkt16.size, addr, targetUdpPort))
                    true
                }.getOrDefault(false)
                if (!sentUdp || wsFallbackActive.get()) {
                    activeWebSocket?.send(frame.pkt16.toByteString())
                }
            }
            ConnectionProtocol.BLUETOOTH -> sendBluetoothState(
                frame.state, frame.settings, frame.mouseToggle, frame.splitBindings, frame.keyMapConfig
            )
            ConnectionProtocol.WIRELESS_ADB -> sendAdbState(frame.state)
        }
    }

    @SuppressLint("MissingPermission")
    private fun sendHidReportChecked(
        hid: BluetoothHidDevice,
        dev: BluetoothDevice,
        reportId: Int,
        payload: ByteArray
    ): Boolean {
        val ok = runCatching { hid.sendReport(dev, reportId, payload) }.getOrDefault(false)
        if (ok) {
            btConsecutiveSendFailures = 0
        } else {
            btConsecutiveSendFailures++
            scheduleBtRetrySend()
            if (btConsecutiveSendFailures >= 12 && !btSendFailureNotified) {
                btSendFailureNotified = true
                postNotice("PC rejected Bluetooth HID reports. Reconnect PC or switch to Wi-Fi UDP.")
            }
        }
        return ok
    }

    private fun scheduleBtRetrySend() {
        if (!connectedFlag.get() || activeProtocol != ConnectionProtocol.BLUETOOTH) return
        if (btRetrySendRunnable != null) return
        val r = Runnable {
            btRetrySendRunnable = null
            if (!connectedFlag.get() || activeProtocol != ConnectionProtocol.BLUETOOTH) return@Runnable
            sendExecutor.execute {
                if (connectedFlag.get() && activeProtocol == ConnectionProtocol.BLUETOOTH) {
                    sendBluetoothState(
                        lastLocalInputForBt,
                        lastBtSettings,
                        lastBtMouseToggle,
                        lastBtSplitBindings,
                        lastBtKeyMapConfig
                    )
                }
            }
        }
        btRetrySendRunnable = r
        mainHandler.postDelayed(r, 16L)
    }

    @SuppressLint("MissingPermission")
    private fun sendBluetoothState(
        state: GamepadInputState,
        settings: ControllerSettings,
        mouseToggle: Boolean,
        splitBindings: Split1v1BindingsConfig,
        keyMapConfig: KeyMapConfig
    ) {
        val hid = btHidDevice ?: return
        val dev = btConnectedDevice ?: return
        if (!btRegistered || !hasBtConnectPermission()) return

        val profile = settings.gameInputProfile
        val isRacingMode = profile == GameInputProfile.BROWSER_RACING
        val isFightingMode = profile == GameInputProfile.BROWSER_FIGHTING
        val isBrowserUniversal = profile == GameInputProfile.BROWSER_WASD_MOUSE && !mouseToggle

        val kbReportId = when {
            btActiveProtocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE -> 0
            usingCompatDescriptor -> GameHidGamepadDescriptor.COMPAT_REPORT_ID_KEYBOARD
            else -> GameHidGamepadDescriptor.REPORT_ID_KEYBOARD
        }
        val mouseReportId = when {
            btActiveProtocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE -> 0
            usingCompatDescriptor -> GameHidGamepadDescriptor.COMPAT_REPORT_ID_MOUSE
            else -> GameHidGamepadDescriptor.REPORT_ID_MOUSE
        }

        // Only emit Mouse movement & clicks when the user EXPLICITLY enables Mouse toggle!
        if (mouseToggle) {
            val dx = (state.rightX * 18f).toInt().coerceIn(-127, 127)
            val dy = (state.rightY * 18f).toInt().coerceIn(-127, 127)
            var mBtns = 0
            if (state.rt >= settings.triggerThreshold) mBtns = mBtns or 0x01
            if (state.lt >= settings.triggerThreshold) mBtns = mBtns or 0x02
            if (dx != 0 || dy != 0 || mBtns != lastBtMouseButtons) {
                val report = GameHidGamepadDescriptor.buildMouseReport(mBtns, dx, dy)
                if (sendHidReportChecked(hid, dev, mouseReportId, report)) {
                    lastBtMouseButtons = mBtns
                }
            }
        } else if (lastBtMouseButtons != 0) {
            if (sendHidReportChecked(hid, dev, mouseReportId, GameHidGamepadDescriptor.buildMouseReport(0, 0, 0))) {
                lastBtMouseButtons = 0
            }
        }

        val hasActiveRemote = hasFreshRemotePlayers()
        val effectiveSplitMode = settings.local1v1InputSplit || hasActiveRemote
        val isolateSlot: Int? = if (effectiveSplitMode || state.playerSlot >= 2) {
            state.playerSlot.coerceIn(1, 4)
        } else {
            null
        }

        val useKeyboardReport = usingCompatDescriptor ||
            effectiveSplitMode ||
            settings.unsupportedGameKeyMap ||
            isRacingMode ||
            isFightingMode ||
            isBrowserUniversal

        if (useKeyboardReport) {
            val kReport = when {
                hasActiveRemote -> {
                    val allPlayers = buildList {
                        add(state.copy(playerSlot = state.playerSlot.coerceIn(1, 4)))
                        latestRemoteFrames.values.forEach { remote ->
                            if (remote.playerSlot != state.playerSlot) {
                                add(remote)
                            }
                        }
                    }
                    GameHidGamepadDescriptor.buildMergedSplit1v1KeyboardReport(
                        players = allPlayers,
                        splitBindings = splitBindings,
                        triggerThreshold = settings.triggerThreshold,
                        profile = profile
                    )
                }
                isFightingMode -> GameHidGamepadDescriptor.buildFightingKeyboardReport(
                    state = state,
                    triggerThreshold = settings.triggerThreshold,
                    splitPlayerSlot = isolateSlot
                )
                isRacingMode -> GameHidGamepadDescriptor.buildRacingKeyboardReport(
                    state = state,
                    triggerThreshold = settings.triggerThreshold,
                    splitPlayerSlot = isolateSlot
                )
                settings.local1v1InputSplit -> {
                    GameHidGamepadDescriptor.buildMergedSplit1v1KeyboardReport(
                        players = listOf(state.copy(playerSlot = state.playerSlot.coerceIn(1, 4))),
                        splitBindings = splitBindings,
                        triggerThreshold = settings.triggerThreshold,
                        profile = profile
                    )
                }
                else -> GameHidGamepadDescriptor.buildUniversalBrowserKeyboardReport(
                    state = state,
                    triggerThreshold = settings.triggerThreshold,
                    keyMapConfig = keyMapConfig,
                    splitPlayerSlot = isolateSlot
                )
            }
            if (!usingCompatDescriptor) {
                val prevGp = lastBtGamepadReport
                if (prevGp != null && prevGp.any { it.toInt() != 0 }) {
                    val zeroGp = ByteArray(9)
                    if (sendHidReportChecked(hid, dev, GameHidGamepadDescriptor.REPORT_ID_GAMEPAD, zeroGp)) {
                        lastBtGamepadReport = zeroGp
                    }
                }
            }
            if (!lastBtKeyboardActive || !kReport.contentEquals(lastBtKeyboardReport)) {
                if (sendHidReportChecked(hid, dev, kbReportId, kReport)) {
                    lastBtKeyboardActive = true
                    lastBtKeyboardReport = kReport
                }
            }
            return
        }

        if (lastBtKeyboardActive) {
            val zeroKb = ByteArray(8)
            if (sendHidReportChecked(hid, dev, kbReportId, zeroKb)) {
                lastBtKeyboardActive = false
                lastBtKeyboardReport = zeroKb
            }
        }

        val gpReport = GameHidGamepadDescriptor.buildGamepadReport(state)
        if (lastBtGamepadReport == null || !gpReport.contentEquals(lastBtGamepadReport)) {
            if (sendHidReportChecked(hid, dev, GameHidGamepadDescriptor.REPORT_ID_GAMEPAD, gpReport)) {
                lastBtGamepadReport = gpReport
            }
        }
    }

    private var lastAdbButtonsMask = 0
    private var lastAdbStickDir = 0
    private var lastAdbStickAtMs = 0L
    private var lastAdbTriggerMask = 0

    private fun sendAdbState(state: GamepadInputState) {
        if (!adbConnectedFlag) return
        val now = System.currentTimeMillis()
        val changed = state.buttonsMask xor lastAdbButtonsMask
        if (changed != 0) {
            val pressedNow = changed and state.buttonsMask
            lastAdbButtonsMask = state.buttonsMask
            val keyCode = when {
                (pressedNow and GamepadInputState.BTN_DPAD_UP) != 0 -> KeyEvent.KEYCODE_DPAD_UP
                (pressedNow and GamepadInputState.BTN_DPAD_DOWN) != 0 -> KeyEvent.KEYCODE_DPAD_DOWN
                (pressedNow and GamepadInputState.BTN_DPAD_LEFT) != 0 -> KeyEvent.KEYCODE_DPAD_LEFT
                (pressedNow and GamepadInputState.BTN_DPAD_RIGHT) != 0 -> KeyEvent.KEYCODE_DPAD_RIGHT
                (pressedNow and GamepadInputState.BTN_A) != 0 -> KeyEvent.KEYCODE_BUTTON_A
                (pressedNow and GamepadInputState.BTN_B) != 0 -> KeyEvent.KEYCODE_BACK
                (pressedNow and GamepadInputState.BTN_X) != 0 -> KeyEvent.KEYCODE_BUTTON_X
                (pressedNow and GamepadInputState.BTN_Y) != 0 -> KeyEvent.KEYCODE_BUTTON_Y
                (pressedNow and GamepadInputState.BTN_LB) != 0 -> KeyEvent.KEYCODE_BUTTON_L1
                (pressedNow and GamepadInputState.BTN_RB) != 0 -> KeyEvent.KEYCODE_BUTTON_R1
                (pressedNow and GamepadInputState.BTN_L3) != 0 -> KeyEvent.KEYCODE_BUTTON_THUMBL
                (pressedNow and GamepadInputState.BTN_R3) != 0 -> KeyEvent.KEYCODE_BUTTON_THUMBR
                (pressedNow and GamepadInputState.BTN_VIEW) != 0 -> KeyEvent.KEYCODE_BACK
                (pressedNow and GamepadInputState.BTN_GUIDE) != 0 -> KeyEvent.KEYCODE_HOME
                (pressedNow and GamepadInputState.BTN_MENU) != 0 -> KeyEvent.KEYCODE_MENU
                else -> 0
            }
            if (keyCode != 0) sendAdbShellCommand("input keyevent $keyCode")
        }

        // Left Stick D-Pad navigation with crisp 180ms repeat debounce for Android TV / Tablet games
        val stickDir = when {
            state.leftY < -0.50f -> KeyEvent.KEYCODE_DPAD_UP
            state.leftY > 0.50f -> KeyEvent.KEYCODE_DPAD_DOWN
            state.leftX < -0.50f -> KeyEvent.KEYCODE_DPAD_LEFT
            state.leftX > 0.50f -> KeyEvent.KEYCODE_DPAD_RIGHT
            else -> 0
        }
        if (stickDir != 0 && (stickDir != lastAdbStickDir || now - lastAdbStickAtMs >= 180L)) {
            lastAdbStickDir = stickDir
            lastAdbStickAtMs = now
            sendAdbShellCommand("input keyevent $stickDir")
        } else if (stickDir == 0) {
            lastAdbStickDir = 0
        }

        // Triggers LT/RT
        var trigMask = 0
        if (state.lt > 0.55f) trigMask = trigMask or 1
        if (state.rt > 0.55f) trigMask = trigMask or 2
        val trigNew = (trigMask xor lastAdbTriggerMask) and trigMask
        lastAdbTriggerMask = trigMask
        if ((trigNew and 1) != 0) sendAdbShellCommand("input keyevent ${KeyEvent.KEYCODE_BUTTON_L2}")
        if ((trigNew and 2) != 0) sendAdbShellCommand("input keyevent ${KeyEvent.KEYCODE_DPAD_CENTER}")
    }

    @SuppressLint("MissingPermission")
    fun sendUtilityCommand(command: String) {
        if (!connectedFlag.get()) return
        sendExecutor.execute {
            when (activeProtocol) {
                ConnectionProtocol.WIFI_UDP -> {
                    val bytes = "A2Z_UTIL|$command".toByteArray(Charsets.UTF_8)
                    runCatching {
                        val sock = udpSocket ?: return@runCatching
                        val addr = targetInetAddress ?: return@runCatching
                        sock.send(DatagramPacket(bytes, bytes.size, addr, targetUdpPort))
                    }
                    activeWebSocket?.send("A2Z_UTIL|$command")
                }
                ConnectionProtocol.BLUETOOTH -> {
                    val hid = btHidDevice ?: return@execute
                    val dev = btConnectedDevice ?: return@execute
                    if (!btRegistered || !hasBtConnectPermission()) return@execute
                    if (command.startsWith("MACRO|")) {
                        val macroCmd = command.substringAfter("MACRO|")
                        val (mod, keys) = GameHidGamepadDescriptor.parseMacroSequence(macroCmd)
                        val kbId = when {
                            btActiveProtocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE -> 0
                            usingCompatDescriptor -> GameHidGamepadDescriptor.COMPAT_REPORT_ID_KEYBOARD
                            else -> GameHidGamepadDescriptor.REPORT_ID_KEYBOARD
                        }
                        if (mod != 0 || keys.isNotEmpty()) {
                            runCatching {
                                hid.sendReport(dev, kbId, GameHidGamepadDescriptor.buildKeyboardReport(mod, keys))
                                hid.sendReport(dev, kbId, ByteArray(8))
                            }
                        }
                        return@execute
                    }
                    if (usingCompatDescriptor) return@execute
                    val mediaCode = when (command) {
                        "VOL_UP" -> GameHidGamepadDescriptor.MEDIA_VOLUME_UP
                        "VOL_DOWN" -> GameHidGamepadDescriptor.MEDIA_VOLUME_DOWN
                        "MIC_MUTE" -> GameHidGamepadDescriptor.MEDIA_MUTE
                        else -> 0
                    }
                    if (mediaCode != 0) {
                        runCatching {
                            hid.sendReport(dev, GameHidGamepadDescriptor.REPORT_ID_CONSUMER, GameHidGamepadDescriptor.buildConsumerReport(mediaCode))
                            hid.sendReport(dev, GameHidGamepadDescriptor.REPORT_ID_CONSUMER, byteArrayOf(0, 0))
                        }
                    }
                }
                ConnectionProtocol.WIRELESS_ADB -> {
                    val keyCode = when (command) {
                        "VOL_UP" -> KeyEvent.KEYCODE_VOLUME_UP
                        "VOL_DOWN" -> KeyEvent.KEYCODE_VOLUME_DOWN
                        "MIC_MUTE" -> KeyEvent.KEYCODE_VOLUME_MUTE
                        "CAPTURE" -> KeyEvent.KEYCODE_SYSRQ
                        else -> return@execute
                    }
                    sendAdbShellCommand("input keyevent $keyCode")
                }
            }
        }
    }

    private fun decodeBinaryPacket16Bytes(buf: ByteArray): GamepadInputState {
        val slot = (buf[2].toInt() and 0x0F).coerceIn(1, 4)
        val seq = buf[3].toInt() and 0xFF
        val mask = (buf[4].toInt() and 0xFF) or ((buf[5].toInt() and 0xFF) shl 8)
        fun readInt16(off: Int): Float {
            val raw = (buf[off].toInt() and 0xFF) or (buf[off + 1].toInt() shl 8)
            return (raw.toFloat() / 32767f).coerceIn(-1f, 1f)
        }
        return GamepadInputState(
            buttonsMask = mask,
            leftX = readInt16(6),
            leftY = readInt16(8),
            rightX = readInt16(10),
            rightY = readInt16(12),
            lt = ((buf[14].toInt() and 0xFF) / 255f).coerceIn(0f, 1f),
            rt = ((buf[15].toInt() and 0xFF) / 255f).coerceIn(0f, 1f),
            playerSlot = slot,
            seq = seq
        )
    }

    private fun sendAdbShellCommand(shellCmd: String) {
        val out = adbOutput ?: return
        runCatching {
            val localId = adbLocalIdCounter.getAndIncrement()
            val openPayload = "shell:$shellCmd\u0000".toByteArray(Charsets.UTF_8)
            out.write(buildAdbPacket(ADB_CMD_OPEN, localId, 0, openPayload))
            out.flush()
        }.onFailure {
            adbConnectedFlag = false
        }
    }

    fun disconnect(silent: Boolean = false) {
        pingJob?.cancel()
        pingJob = null
        cancelBtTimers()
        pendingBtConnectHost = null
        connectedFlag.set(false)
        wsFallbackActive.set(false)
        runCatching { udpSocket?.close() }
        udpSocket = null
        targetInetAddress = null
        runCatching { activeWebSocket?.close(1000, "Client disconnect") }
        activeWebSocket = null

        adbConnectedFlag = false
        runCatching { adbSocket?.close() }
        adbSocket = null
        adbInput = null
        adbOutput = null

        if (btHidDevice != null && btConnectedDevice != null && hasBtConnectPermission()) {
            runCatching {
                if (usingCompatDescriptor) {
                    btHidDevice?.sendReport(btConnectedDevice, GameHidGamepadDescriptor.COMPAT_REPORT_ID_KEYBOARD, ByteArray(8))
                    btHidDevice?.sendReport(btConnectedDevice, GameHidGamepadDescriptor.COMPAT_REPORT_ID_MOUSE, ByteArray(4))
                } else {
                    btHidDevice?.sendReport(btConnectedDevice, GameHidGamepadDescriptor.REPORT_ID_GAMEPAD, ByteArray(9))
                    btHidDevice?.sendReport(btConnectedDevice, GameHidGamepadDescriptor.REPORT_ID_KEYBOARD, ByteArray(8))
                    btHidDevice?.sendReport(btConnectedDevice, GameHidGamepadDescriptor.REPORT_ID_MOUSE, ByteArray(4))
                }
                btHidDevice?.disconnect(btConnectedDevice)
            }
        }
        pendingEdgeFrames.clear()
        pendingAnalogFrame.set(null)
        latestRemoteFrames.clear()
        lastDispatchedButtonsMask = 0
        lastDispatchedTrigBits = 0
        lastDispatchedNavBits = 0
        lastBtMouseButtons = 0
        lastBtKeyboardActive = false
        lastBtKeyboardReport = ByteArray(8)
        lastBtGamepadReport = null
        btConsecutiveSendFailures = 0
        btSendFailureNotified = false
        btActiveProtocol = BluetoothHidDevice.PROTOCOL_REPORT_MODE
        btConnectedDevice = null

        if (!silent) {
            mainHandler.post {
                onHostConnectionChanged(
                    false,
                    "No Host • Standalone Ready",
                    "",
                    activeProtocol,
                    false,
                    "${activeProtocol.label} • Ready"
                )
            }
        }
    }

    fun release() {
        disconnect(silent = true)
        disconnectOnlineRelay()
        stopNsdListeners(ConnectionProtocol.WIFI_UDP)
        stopNsdListeners(ConnectionProtocol.WIRELESS_ADB)
        roomRelayJob?.cancel()
        runCatching { roomRelaySocket?.close() }
        if (btReceiverRegistered) {
            runCatching { context.unregisterReceiver(btReceiver) }
            btReceiverRegistered = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && btHidDevice != null) {
            runCatching {
                btHidDevice?.unregisterApp()
                btAdapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, btHidDevice)
            }
        }
        sendExecutor.shutdownNow()
        scope.cancel()
    }

    private fun collectBroadcastAddresses(): List<String> = runCatching {
        val list = linkedSetOf("255.255.255.255")
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return list.toList()
        while (interfaces.hasMoreElements()) {
            val ni = interfaces.nextElement()
            if (!ni.isUp || ni.isLoopback) continue
            for (ia in ni.interfaceAddresses) {
                ia.broadcast?.hostAddress?.let { list.add(it) }
            }
        }
        list.toList()
    }.getOrDefault(listOf("255.255.255.255"))

    private fun postNotice(msg: String) {
        mainHandler.post { onTransportNotice(msg) }
    }

    companion object {
        const val DEFAULT_DISCOVERY_PORT = 42110
        const val DEFAULT_UDP_PORT = 42100
        const val DEFAULT_WS_PORT = 42101
        const val ROOM_RELAY_PORT = 42112
        const val DEFAULT_ADB_PORT = 5555
        private const val DISCOVER_REQUEST = "A2Z_GAMECTRL_DISCOVER_V1"

        private const val ADB_CMD_CNXN = 0x4E584E43 // "CNXN"
        private const val ADB_CMD_OPEN = 0x4E45504F // "OPEN"
        private const val ADB_CMD_AUTH = 0x48545541 // "AUTH"

        private fun isLegacyBtStack(): Boolean {
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S) return true
            val m = Build.MANUFACTURER.orEmpty().lowercase()
            val b = Build.BRAND.orEmpty().lowercase()
            val hw = Build.HARDWARE.orEmpty().lowercase()
            return m.contains("xiaomi") || b.contains("redmi") || b.contains("poco") ||
                hw.contains("mt") || hw.contains("mediatek")
        }

        private fun unregisterTeardownDelayMs(): Long = if (isLegacyBtStack()) 850L else 480L
        private fun postRegisterDelayMs(): Long = if (isLegacyBtStack()) 650L else 380L
    }
}
