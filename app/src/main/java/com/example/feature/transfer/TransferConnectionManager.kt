package com.example.feature.transfer

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.app.NotificationCompat
import com.example.BuildConfig
import com.example.R
import com.example.core.network.LanServerRegistry
import dagger.hilt.android.qualifiers.ApplicationContext
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton

data class TransferItemDescriptor(
    val relativePath: String,
    val category: String,
    val file: File,
    val sizeBytes: Long = file.length()
)

data class LiveTransferProgress(
    val transferredBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val completedFiles: Int = 0,
    val totalFiles: Int = 0,
    val speedMbps: Double = 0.0,
    val etaSeconds: Long = 0L,
    val currentFileName: String = "",
    val currentCategory: String = "",
    val verifiedOk: Int = 0,
    val verificationFailed: Int = 0,
    val isVerifying: Boolean = false,
    val completedFileNames: List<String> = emptyList(),
    val queuedFileNames: List<String> = emptyList(),
    val completedCategories: Set<String> = emptySet()
)

data class NearbyTransferPeer(
    val id: String,
    val friendlyName: String,
    val role: String, // "SENDER" or "RECEIVER"
    val hostIp: String,
    val port: Int,
    val mode: String, // "FILE_TRANSFER" or "PHONE_CLONE"
    val pinCode6: String,
    val base64Key: String,
    val ssid: String = "",
    val passphrase: String = "",
    val transport: String = "SAME_WIFI",
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class IncomingTransferOffer(
    val senderName: String,
    val fileCount: Int,
    val totalBytes: Long,
    val mode: String,
    val freeSpaceBytes: Long,
    val hasEnoughSpace: Boolean,
    val verificationPin: String = ""
)

/**
 * Quick Share-grade offline transfer & Phone Clone engine:
 * - Dual-engine local discovery: Android NsdManager (mDNS _droidhub._tcp.) + UDP broadcast with WifiManager.MulticastLock
 * - Strictly filters Wi-Fi / P2P / AP interfaces (never leaks cellular rmnet or VPN tun IPs)
 * - True bidirectional Quick Share:
 *   (A) Quick Share Push: Receiver listens & advertises -> Sender taps Receiver -> Offer -> Accept -> Stream
 *   (B) Pull / QR / Direct Wi-Fi: Sender hosts & advertises (or creates Wi-Fi Direct / LocalOnlyHotspot) -> Receiver scans QR / taps Sender / enters 6-digit PIN -> Stream
 * - Reusable ephemeral-safe TCP sockets, bound-network SocketFactory for WifiNetworkSpecifier, AES-256-GCM + SHA-256 verification.
 */
@Singleton
class TransferConnectionManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val defaultChunkSize = 1024 * 1024 // 1 MB default chunk size
    private val minChunkSize = 256 * 1024      // 256 KB on slow links
    private val maxChunkSize = 2 * 1024 * 1024 // 2 MB on fast 5 GHz links
    private val bufferSize = defaultChunkSize
    private val parallelStreams = 3
    private val preferredPort = 49158
    private val discoveryPort = 49159
    private val nsdServiceType = "_a2zdrop._tcp."

    private var serverSocket: ServerSocket? = null
    private var p2pManager: WifiP2pManager? = null
    private var p2pChannel: WifiP2pManager.Channel? = null
    private var hotspotReservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var boundNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var boundNetwork: Network? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private var beaconBroadcastJob: Job? = null
    private var beaconListenJob: Job? = null
    private var udpListenSocket: DatagramSocket? = null

    private var nsdManager: NsdManager? = null
    private var nsdRegListener: NsdManager.RegistrationListener? = null
    private var nsdDiscListener: NsdManager.DiscoveryListener? = null
    private var registeredNsdName: String? = null
    private val nsdResolveMutex = Mutex()
    private var quickShareWebBridge: QuickShareHttpBridgeServer? = null

    val isPaused = AtomicBoolean(false)
    val isCancelled = AtomicBoolean(false)

    // Resume-after-disconnect ledger ("relativePath:size" -> verified SHA-256)
    private val completedLedger = ConcurrentHashMap<String, String>()

    fun resetControls(clearLedger: Boolean = false) {
        isPaused.set(false)
        isCancelled.set(false)
        if (clearLedger) completedLedger.clear()
    }

    fun pause() { isPaused.set(true) }
    fun resume() { isPaused.set(false) }

    fun cancel() {
        isCancelled.set(true)
        stopBeacons()
        closeServer()
        stopQuickShareWebBridge()
    }

    fun stopBeacons() {
        beaconBroadcastJob?.cancel()
        beaconBroadcastJob = null
        beaconListenJob?.cancel()
        beaconListenJob = null
        runCatching { udpListenSocket?.close() }
        udpListenSocket = null
        stopNsdAdvertising()
        stopNsdDiscovery()
        releaseMulticastLock()
    }

    fun closeServer() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        stopQuickShareWebBridge()
    }

    /**
     * Starts an embedded HTTP web bridge bound to 0.0.0.0 in ports 8080..8099 so any phone or PC browser
     * can open the Quick Share link directly, download shared files, or upload files to this device.
     */
    fun startQuickShareWebBridge(
        role: String,
        friendlyName: String,
        pin: String,
        itemsProvider: () -> List<TransferItemDescriptor>,
        saveDirProvider: () -> File,
        onFileReceived: (File) -> Unit = {}
    ): Int {
        stopQuickShareWebBridge()
        return runCatching {
            val port = LanServerRegistry.findAvailablePort(preferredPort = 8082)
            val bridge = QuickShareHttpBridgeServer(
                context = context,
                port = port,
                role = role,
                friendlyName = friendlyName,
                pin4 = pin,
                itemsProvider = itemsProvider,
                saveDirProvider = saveDirProvider,
                onFileReceived = onFileReceived
            )
            bridge.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            quickShareWebBridge = bridge
            LanServerRegistry.registerServerStarted(
                context = context,
                serviceId = LanServerRegistry.SERVICE_QUICK_SHARE,
                serviceLabel = "Quick Share over Wi-Fi",
                port = bridge.listeningPort
            )
            bridge.listeningPort
        }.getOrDefault(0)
    }

    fun stopQuickShareWebBridge() {
        runCatching { quickShareWebBridge?.stop() }
        quickShareWebBridge = null
        LanServerRegistry.registerServerStopped(context, LanServerRegistry.SERVICE_QUICK_SHARE)
    }

    /**
     * Opens a reusable TCP ServerSocket on preferredPort (or ephemeral port 0 if busy),
     * preventing BindException on rapid retries or Quick Share toggles.
     */
    fun openReusableServerSocket(preferred: Int = preferredPort): ServerSocket {
        closeServer()
        val server = runCatching {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(preferred))
            }
        }.getOrElse {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(0))
            }
        }
        serverSocket = server
        return server
    }

    /**
     * Releases all temporary transport resources (Wi-Fi Direct group, LocalOnlyHotspot,
     * ConnectivityManager network requests, NSD, MulticastLock).
     */
    @SuppressLint("MissingPermission")
    fun cleanupAfterTransfer(wifiWasOffBefore: Boolean) {
        stopBeacons()
        closeServer()
        runCatching {
            val mgr = p2pManager
            val ch = p2pChannel
            if (mgr != null && ch != null) {
                mgr.removeGroup(ch, null)
                mgr.stopPeerDiscovery(ch, null)
            }
        }
        p2pChannel = null
        runCatching { hotspotReservation?.close() }
        hotspotReservation = null

        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            boundNetworkCallback?.let { cb ->
                cm?.bindProcessToNetwork(null)
                cm?.unregisterNetworkCallback(cb)
            }
        }
        boundNetworkCallback = null
        boundNetwork = null

        if (wifiWasOffBefore) {
            postTurnOffWifiReminderNotification()
        }
    }

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) return
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            multicastLock = wm.createMulticastLock("DroidHubQuickShare").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
    }

    // ==================== Dual-Engine Discovery (mDNS NSD + UDP Broadcast) ====================

    /**
     * Advertises this phone over BOTH Android NsdManager (mDNS) and local UDP broadcast
     * so nearby DroidHub devices find each other reliably even on routers that filter one or the other.
     */
    fun startDiscoveryBeacon(
        scope: CoroutineScope,
        friendlyName: String,
        role: String,
        hostIp: String,
        port: Int,
        mode: String,
        pinCode6: String,
        base64Key: String,
        ssid: String,
        passphrase: String,
        transport: String
    ) {
        beaconBroadcastJob?.cancel()
        stopNsdAdvertising()

        // 1. Register mDNS / NSD service (works even when UDP broadcast is dropped by routers)
        registerNsdService(
            friendlyName = friendlyName,
            role = role,
            hostIp = hostIp,
            port = port,
            mode = mode,
            pinCode6 = pinCode6,
            base64Key = base64Key,
            ssid = ssid,
            passphrase = passphrase,
            transport = transport
        )

        // 2. Broadcast UDP discovery beacon every 1.1s
        beaconBroadcastJob = scope.launch(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("magic", "DROIDHUB_PEER_V3")
                put("name", friendlyName)
                put("role", role)
                put("host", hostIp)
                put("port", port)
                put("mode", mode)
                put("pin", pinCode6)
                put("key", base64Key)
                put("ssid", ssid)
                put("pass", passphrase)
                put("tx", transport)
            }.toString().toByteArray(Charsets.UTF_8)

            runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    while (isActive && !isCancelled.get()) {
                        val broadcastAddrs = resolveBroadcastAddresses()
                        for (addr in broadcastAddrs) {
                            runCatching {
                                val packet = DatagramPacket(payload, payload.size, addr, discoveryPort)
                                socket.send(packet)
                            }
                        }
                        delay(1100L)
                    }
                }
            }
        }
    }

    /**
     * Listens for nearby DroidHub phones via BOTH mDNS (NsdManager) and UDP broadcast
     * (with MulticastLock + SO_REUSEADDR). Passing expectedRole="" discovers both SENDER and RECEIVER peers.
     */
    @SuppressLint("MissingPermission")
    fun startListeningForPeers(
        scope: CoroutineScope,
        expectedRole: String,
        myPinToIgnore: String = "",
        onPeerDiscovered: (NearbyTransferPeer) -> Unit
    ) {
        beaconListenJob?.cancel()
        runCatching { udpListenSocket?.close() }
        udpListenSocket = null
        stopNsdDiscovery()

        acquireMulticastLock()

        // 1. Start mDNS / NSD discovery
        startNsdDiscovery(
            scope = scope,
            expectedRole = expectedRole,
            myPinToIgnore = myPinToIgnore,
            onPeerDiscovered = onPeerDiscovered
        )

        // 2. Start UDP broadcast listener with SO_REUSEADDR
        beaconListenJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(discoveryPort))
                    soTimeout = 1200
                }
                udpListenSocket = socket
                socket.use { sock ->
                    val buf = ByteArray(4096)
                    while (isActive && !isCancelled.get()) {
                        val packet = DatagramPacket(buf, buf.size)
                        val received = runCatching { sock.receive(packet); true }.getOrDefault(false)
                        if (!received) continue
                        val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: continue
                        val magic = obj.optString("magic")
                        if (magic != "DROIDHUB_PEER_V3" && magic != "DROIDHUB_PEER_V2") continue
                        val role = obj.optString("role")
                        if (expectedRole.isNotBlank() && role != expectedRole) continue
                        val pin = obj.optString("pin")
                        if (myPinToIgnore.isNotBlank() && pin == myPinToIgnore) continue
                        val packetIp = packet.address?.hostAddress.orEmpty()
                        val advertisedHost = obj.optString("host")
                        val host = when {
                            advertisedHost.isNotBlank() && TransferNetworkUtils.isPrivateIpv4(advertisedHost) -> advertisedHost
                            packetIp.isNotBlank() && !packetIp.startsWith("127.") -> packetIp
                            else -> advertisedHost
                        }
                        val myIp = resolveLocalIpv4()
                        if (host.isBlank() || (myIp != null && host == myIp)) continue
                        val peer = NearbyTransferPeer(
                            id = "${host}_${role}_${pin.ifBlank { obj.optInt("port").toString() }}",
                            friendlyName = obj.optString("name").ifBlank { "Nearby phone" },
                            role = role,
                            hostIp = host,
                            port = obj.optInt("port", preferredPort),
                            mode = obj.optString("mode", "FILE_TRANSFER"),
                            pinCode6 = pin,
                            base64Key = obj.optString("key"),
                            ssid = obj.optString("ssid"),
                            passphrase = obj.optString("pass"),
                            transport = obj.optString("tx", "SAME_WIFI"),
                            lastSeenMs = System.currentTimeMillis()
                        )
                        onPeerDiscovered(peer)
                    }
                }
            }
        }
    }

    private fun registerNsdService(
        friendlyName: String,
        role: String,
        hostIp: String,
        port: Int,
        mode: String,
        pinCode6: String,
        base64Key: String,
        ssid: String,
        passphrase: String,
        transport: String
    ) {
        runCatching {
            val mgr = (context.getSystemService(Context.NSD_SERVICE) as? NsdManager) ?: return
            nsdManager = mgr
            val safeName = "DH-${pinCode6.take(6)}-${friendlyName.replace(Regex("[^A-Za-z0-9 ]"), "").take(14)}"
            val info = NsdServiceInfo().apply {
                serviceName = safeName
                serviceType = nsdServiceType
                setPort(port.coerceAtLeast(1024))
                setAttribute("name", friendlyName.take(28))
                setAttribute("role", role)
                setAttribute("host", hostIp)
                setAttribute("mode", mode)
                setAttribute("pin", pinCode6)
                setAttribute("key", base64Key)
                setAttribute("tx", transport)
                if (ssid.isNotBlank()) setAttribute("ssid", ssid)
                if (passphrase.isNotBlank()) setAttribute("pass", passphrase)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    registeredNsdName = serviceInfo.serviceName
                }
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            nsdRegListener = listener
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun stopNsdAdvertising() {
        runCatching {
            val mgr = nsdManager
            val listener = nsdRegListener
            if (mgr != null && listener != null) {
                mgr.unregisterService(listener)
            }
        }
        nsdRegListener = null
        registeredNsdName = null
    }

    @Suppress("DEPRECATION")
    private fun startNsdDiscovery(
        scope: CoroutineScope,
        expectedRole: String,
        myPinToIgnore: String,
        onPeerDiscovered: (NearbyTransferPeer) -> Unit
    ) {
        runCatching {
            val mgr = (context.getSystemService(Context.NSD_SERVICE) as? NsdManager) ?: return
            nsdManager = mgr
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    if (!serviceInfo.serviceType.contains("_droidhub")) return
                    if (serviceInfo.serviceName == registeredNsdName) return
                    scope.launch(Dispatchers.IO) {
                        nsdResolveMutex.withLock {
                            val resolved = CompletableDeferred<NsdServiceInfo?>()
                            runCatching {
                                mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                                    override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) {
                                        if (!resolved.isCompleted) resolved.complete(null)
                                    }
                                    override fun onServiceResolved(si: NsdServiceInfo) {
                                        if (!resolved.isCompleted) resolved.complete(si)
                                    }
                                })
                            }.onFailure {
                                if (!resolved.isCompleted) resolved.complete(null)
                            }
                            val si = withTimeoutOrNull(4000L) { resolved.await() } ?: return@withLock
                            val attrs = si.attributes ?: emptyMap()
                            fun attr(k: String): String = attrs[k]?.let { String(it, Charsets.UTF_8) }.orEmpty()
                            val role = attr("role")
                            if (expectedRole.isNotBlank() && role != expectedRole) return@withLock
                            val pin = attr("pin")
                            if (myPinToIgnore.isNotBlank() && pin == myPinToIgnore) return@withLock
                            val resolvedHost = si.host?.hostAddress.orEmpty()
                            val host = attr("host").ifBlank { resolvedHost }
                            val myIp = resolveLocalIpv4()
                            if (host.isBlank() || (myIp != null && host == myIp)) return@withLock
                            val peer = NearbyTransferPeer(
                                id = "${host}_${role}_${pin.ifBlank { si.port.toString() }}",
                                friendlyName = attr("name").ifBlank { si.serviceName },
                                role = role.ifBlank { "RECEIVER" },
                                hostIp = host,
                                port = si.port.takeIf { it > 0 } ?: preferredPort,
                                mode = attr("mode").ifBlank { "FILE_TRANSFER" },
                                pinCode6 = pin,
                                base64Key = attr("key"),
                                ssid = attr("ssid"),
                                passphrase = attr("pass"),
                                transport = attr("tx").ifBlank { "SAME_WIFI" },
                                lastSeenMs = System.currentTimeMillis()
                            )
                            onPeerDiscovered(peer)
                        }
                    }
                }
                override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }
            nsdDiscListener = listener
            mgr.discoverServices(nsdServiceType, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun stopNsdDiscovery() {
        runCatching {
            val mgr = nsdManager
            val listener = nsdDiscListener
            if (mgr != null && listener != null) {
                mgr.stopServiceDiscovery(listener)
            }
        }
        nsdDiscListener = null
    }

    // ==================== Automatic & Direct Link Setup ====================

    /**
     * Automatically picks the fastest reliable local link:
     * 1) If connected to a real Wi-Fi LAN (wlan0/swlan/ap/p2p — NEVER cellular rmnet), uses SAME_WIFI immediately.
     * 2) Otherwise spins up a Wi-Fi Direct group (valid Android 10+ DIRECT-A2-DroidHub) or LocalOnlyHotspot!
     */
    @SuppressLint("MissingPermission")
    fun prepareAutomaticLink(
        forceDirectOffline: Boolean = false,
        onReady: (hostIp: String, actualTransport: String, ssid: String, pass: String) -> Unit
    ) {
        val wifiIp = resolveLocalIpv4()
        if (!forceDirectOffline && wifiIp != null) {
            onReady(wifiIp, "SAME_WIFI", "", "")
            return
        }
        val startedP2p = tryStartWifiDirect5Ghz { ip, tx, ssid, pass ->
            if (tx == "WIFI_DIRECT" && ssid.isNotBlank()) {
                onReady(ip, tx, ssid, pass)
            } else {
                val startedHotspot = tryStartLocalHotspot(onReady)
                if (!startedHotspot) onReady(wifiIp ?: ip, "SAME_WIFI", "", "")
            }
        }
        if (startedP2p) return

        val startedHotspot = tryStartLocalHotspot(onReady)
        if (startedHotspot) return

        onReady(wifiIp ?: "192.168.49.1", "SAME_WIFI", "", "")
    }

    /**
     * Joins a peer's temporary direct Wi-Fi Direct / LocalOnlyHotspot network on Android 10+
     * via WifiNetworkSpecifier and binds sockets to that exact Network.
     */
    suspend fun autoJoinPeerNetworkIfNeeded(
        ssid: String,
        passphrase: String
    ): Boolean {
        if (ssid.isBlank() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val deferred = CompletableDeferred<Boolean>()
        runCatching {
            val specBuilder = WifiNetworkSpecifier.Builder().setSsid(ssid)
            if (passphrase.length >= 8) {
                specBuilder.setWpa2Passphrase(passphrase)
            }
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(specBuilder.build())
                .build()

            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    boundNetwork = network
                    cm.bindProcessToNetwork(network)
                    if (!deferred.isCompleted) deferred.complete(true)
                }

                override fun onUnavailable() {
                    if (!deferred.isCompleted) deferred.complete(false)
                }
            }
            boundNetworkCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
            boundNetworkCallback = cb
            cm.requestNetwork(request, cb, 25_000)
        }.onFailure {
            if (!deferred.isCompleted) deferred.complete(false)
        }
        val joined = withTimeoutOrNull(26_000L) { deferred.await() } ?: false
        if (joined) {
            // Brief settle pause so Android finishes DHCP/ARP route setup on the new direct link
            delay(800L)
        }
        return joined
    }

    @SuppressLint("MissingPermission")
    private fun tryStartWifiDirect5Ghz(
        onReady: (String, String, String, String) -> Unit
    ): Boolean = runCatching {
        val mgr = context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager ?: return false
        val ch = mgr.initialize(context, Looper.getMainLooper(), null) ?: return false
        p2pManager = mgr
        p2pChannel = ch

        val mainHandler = Handler(Looper.getMainLooper())
        val fallbackSsid = "DIRECT-A2-DroidHub"
        val fallbackPass = "A2ZTransfer5G"

        fun fetchGroupDetailsAndFinish(defSsid: String, defPass: String) {
            mainHandler.postDelayed({
                runCatching {
                    mgr.requestGroupInfo(ch) { group ->
                        val realSsid = group?.networkName?.takeIf { it.isNotBlank() } ?: defSsid
                        val realPass = group?.passphrase?.takeIf { it.isNotBlank() } ?: defPass
                        val p2pIp = resolveP2pOrApIpv4() ?: "192.168.49.1"
                        onReady(p2pIp, "WIFI_DIRECT", realSsid, realPass)
                    }
                }.onFailure {
                    onReady(resolveP2pOrApIpv4() ?: "192.168.49.1", "WIFI_DIRECT", defSsid, defPass)
                }
            }, 600L)
        }

        fun createNow() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val config = WifiP2pConfig.Builder()
                    .setNetworkName(fallbackSsid)
                    .setPassphrase(fallbackPass)
                    .setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_AUTO)
                    .build()
                mgr.createGroup(ch, config, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        fetchGroupDetailsAndFinish(fallbackSsid, fallbackPass)
                    }
                    override fun onFailure(reason: Int) {
                        // Retry with system-generated group config (some OEMs reject custom networkName)
                        mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
                            override fun onSuccess() = fetchGroupDetailsAndFinish(fallbackSsid, fallbackPass)
                            override fun onFailure(r2: Int) {
                                onReady(resolveLocalIpv4() ?: "192.168.49.1", "SAME_WIFI", "", "")
                            }
                        })
                    }
                })
            } else {
                mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() = fetchGroupDetailsAndFinish(fallbackSsid, fallbackPass)
                    override fun onFailure(reason: Int) {
                        onReady(resolveLocalIpv4() ?: "192.168.49.1", "SAME_WIFI", "", "")
                    }
                })
            }
        }

        // Clean any stale P2P group first to avoid WifiP2pManager.BUSY
        mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                mainHandler.postDelayed({ createNow() }, 250L)
            }
            override fun onFailure(reason: Int) {
                createNow()
            }
        })
        true
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    private fun tryStartLocalHotspot(
        onReady: (String, String, String, String) -> Unit
    ): Boolean = runCatching {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return false
        wm.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
            override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation) {
                hotspotReservation = reservation
                val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    reservation.softApConfiguration.ssid.orEmpty()
                } else {
                    @Suppress("DEPRECATION")
                    reservation.wifiConfiguration?.SSID.orEmpty()
                }
                val pass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    reservation.softApConfiguration.passphrase.orEmpty()
                } else {
                    @Suppress("DEPRECATION")
                    reservation.wifiConfiguration?.preSharedKey.orEmpty()
                }
                Handler(Looper.getMainLooper()).postDelayed({
                    val ip = resolveP2pOrApIpv4() ?: resolveLocalIpv4() ?: "192.168.43.1"
                    onReady(ip, "HOTSPOT", ssid, pass)
                }, 500L)
            }

            override fun onFailed(reason: Int) {
                val ip = resolveLocalIpv4() ?: "192.168.43.1"
                onReady(ip, "SAME_WIFI", "", "")
            }
        }, Handler(Looper.getMainLooper()))
        true
    }.getOrDefault(false)

    // ==================== Socket Helper with Retries & Network Binding ====================

    private suspend fun openConnectedSocketWithRetries(host: String, port: Int): Socket {
        var lastError: Throwable? = null
        for (attempt in 1..4) {
            if (isCancelled.get()) throw IllegalStateException("CANCELLED")
            val result = runCatching {
                val sock = boundNetwork?.socketFactory?.createSocket() ?: Socket()
                sock.tcpNoDelay = true
                sock.connect(InetSocketAddress(host, port), 10_000)
                sock.soTimeout = 90_000
                sock.sendBufferSize = bufferSize
                sock.receiveBufferSize = bufferSize
                sock
            }
            if (result.isSuccess) return result.getOrThrow()
            lastError = result.exceptionOrNull()
            if (attempt < 4) delay(600L * attempt)
        }
        throw lastError ?: IllegalStateException("CONNECT_TIMEOUT")
    }

    // ==================== Shared Encrypted Stream Core (Bidirectional!) ====================

    private suspend fun runSenderStreamOnSocket(
        socket: Socket,
        key: SecretKey,
        senderFriendlyName: String,
        mode: String,
        verificationPin: String,
        items: List<TransferItemDescriptor>,
        onAwaitingApproval: () -> Unit,
        onTransferStarted: () -> Unit,
        onProgress: (LiveTransferProgress) -> Unit,
        onFileVerified: (relativePath: String, sizeBytes: Long, sha256: String) -> Unit = { _, _, _ -> }
    ): LiveTransferProgress {
        val pending = items.filter { item ->
            val ledgerKey = "${item.relativePath}:${item.sizeBytes}"
            !completedLedger.containsKey(ledgerKey) && item.file.exists() && item.file.canRead()
        }
        val totalBytes = pending.sumOf { it.sizeBytes }.coerceAtLeast(1L)
        val sentBytes = AtomicLong(0L)
        val completedCount = AtomicLong(0L)

        // Pre-hash all pending files in background across 3 parallel streams before streaming
        val hashesByPath = preHashParallel(pending.map { it.file })

        socket.use { sock ->
            sock.tcpNoDelay = true
            sock.sendBufferSize = defaultChunkSize
            sock.receiveBufferSize = defaultChunkSize

            onAwaitingApproval()

            val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream(), defaultChunkSize))
            val input = DataInputStream(BufferedInputStream(sock.getInputStream(), 16 * 1024))

            // 1. Send encrypted handshake + manifest summary (appVersion, deviceName, freeSpace, count, totalBytes)
            val offerJson = JSONObject().apply {
                put("appVersion", BuildConfig.VERSION_NAME)
                put("senderName", senderFriendlyName)
                put("deviceModel", Build.MODEL.orEmpty())
                put("freeSpaceBytes", getAvailableStorageBytes(context.filesDir))
                put("fileCount", pending.size)
                put("totalBytes", totalBytes)
                put("mode", mode)
                put("pin", verificationPin)
            }.toString()
            val offerBytes = offerJson.toByteArray(Charsets.UTF_8)
            TransferCrypto.writeEncryptedFrame(out, offerBytes, offerBytes.size, key)
            out.flush()

            // 2. Wait for receiver decision ("ACCEPT" or "DECLINE")
            val decisionBytes = TransferCrypto.readEncryptedFrame(input, key)
            val decision = String(decisionBytes, Charsets.UTF_8).trim()
            if (decision != "ACCEPT") {
                throw IllegalStateException("DECLINED")
            }

            onTransferStarted()
            val startNs = System.nanoTime()

            // 3. Stream manifest count + encrypted adaptive chunks (1 MB default, 256 KB..2 MB adaptive)
            out.writeInt(pending.size)
            out.writeLong(totalBytes)
            out.flush()

            var adaptiveChunkSize = defaultChunkSize
            var buf = ByteArray(adaptiveChunkSize)
            val allFileNames = pending.map { it.file.name }
            val doneFileNames = mutableListOf<String>()
            val doneCategories = mutableSetOf<String>()
            val remainingByCategory = pending.groupingBy { it.category }.eachCount().toMutableMap()

            for ((itemIndex, item) in pending.withIndex()) {
                if (isCancelled.get()) break
                while (isPaused.get() && !isCancelled.get()) delay(200L)
                if (isCancelled.get()) break

                val sha = hashesByPath[item.file.absolutePath] ?: TransferCrypto.sha256File(item.file)
                val headerJson = "${item.relativePath}\n${item.category}\n${item.sizeBytes}\n$sha"
                val headerBytes = headerJson.toByteArray(Charsets.UTF_8)
                TransferCrypto.writeEncryptedFrame(out, headerBytes, headerBytes.size, key)

                FileInputStream(item.file).use { fis ->
                    var read: Int
                    while (fis.read(buf, 0, adaptiveChunkSize).also { read = it } != -1) {
                        if (isCancelled.get()) break
                        while (isPaused.get() && !isCancelled.get()) delay(200L)
                        val chunkStartNs = System.nanoTime()
                        TransferCrypto.writeEncryptedFrame(out, buf, read, key)
                        val chunkElapsedMs = ((System.nanoTime() - chunkStartNs) / 1_000_000L).coerceAtLeast(1L)

                        // Adaptive chunk sizing: ramp up on fast 5 GHz links, scale down on slow links
                        val targetSize = when {
                            chunkElapsedMs < 40L && adaptiveChunkSize < maxChunkSize -> (adaptiveChunkSize * 2).coerceAtMost(maxChunkSize)
                            chunkElapsedMs > 450L && adaptiveChunkSize > minChunkSize -> (adaptiveChunkSize / 2).coerceAtLeast(minChunkSize)
                            else -> adaptiveChunkSize
                        }
                        if (targetSize != adaptiveChunkSize) {
                            adaptiveChunkSize = targetSize
                            if (buf.size < adaptiveChunkSize) buf = ByteArray(adaptiveChunkSize)
                        }

                        val curSent = sentBytes.addAndGet(read.toLong())
                        val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                        val mbps = (curSent / (1024.0 * 1024.0)) / elapsedSec
                        val remainingBytes = (totalBytes - curSent).coerceAtLeast(0L)
                        val eta = if (mbps > 0.05) ((remainingBytes / (1024.0 * 1024.0)) / mbps).toLong() else 0L
                        onProgress(
                            LiveTransferProgress(
                                transferredBytes = curSent,
                                totalBytes = totalBytes,
                                completedFiles = completedCount.toInt(),
                                totalFiles = pending.size,
                                speedMbps = mbps,
                                etaSeconds = eta,
                                currentFileName = item.file.name,
                                currentCategory = item.category,
                                verifiedOk = completedCount.toInt(),
                                isVerifying = false,
                                completedFileNames = doneFileNames.takeLast(16),
                                queuedFileNames = allFileNames.drop(itemIndex + 1).take(12),
                                completedCategories = doneCategories.toSet()
                            )
                        )
                    }
                }
                TransferCrypto.writeEncryptedFrame(out, ByteArray(0), 0, key)
                out.flush()
                completedLedger["${item.relativePath}:${item.sizeBytes}"] = sha
                completedCount.incrementAndGet()
                doneFileNames += item.file.name
                val remCat = (remainingByCategory[item.category] ?: 1) - 1
                remainingByCategory[item.category] = remCat
                if (remCat <= 0) doneCategories += item.category
                val elapsedNow = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                onProgress(
                    LiveTransferProgress(
                        transferredBytes = sentBytes.get(),
                        totalBytes = totalBytes,
                        completedFiles = completedCount.toInt(),
                        totalFiles = pending.size,
                        speedMbps = (sentBytes.get() / (1024.0 * 1024.0)) / elapsedNow,
                        etaSeconds = 0L,
                        currentFileName = item.file.name,
                        currentCategory = item.category,
                        verifiedOk = completedCount.toInt(),
                        isVerifying = completedCount.toInt() >= pending.size,
                        completedFileNames = doneFileNames.takeLast(16),
                        queuedFileNames = allFileNames.drop(itemIndex + 1).take(12),
                        completedCategories = doneCategories.toSet()
                    )
                )
                onFileVerified(item.relativePath, item.sizeBytes, sha)
            }

            runCatching { out.flush() }

            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            return LiveTransferProgress(
                transferredBytes = sentBytes.get(),
                totalBytes = totalBytes,
                completedFiles = completedCount.toInt(),
                totalFiles = pending.size,
                speedMbps = (sentBytes.get() / (1024.0 * 1024.0)) / elapsedSec,
                verifiedOk = completedCount.toInt(),
                isVerifying = false,
                completedFileNames = doneFileNames.takeLast(16),
                queuedFileNames = emptyList(),
                completedCategories = doneCategories.toSet()
            )
        }
    }

    private suspend fun runReceiverStreamOnSocket(
        socket: Socket,
        key: SecretKey,
        defaultMode: String,
        saveDirResolver: (offerMode: String) -> File,
        onAwaitApproval: suspend (IncomingTransferOffer) -> Boolean,
        onTransferStarted: () -> Unit,
        onProgress: (LiveTransferProgress) -> Unit,
        onFileVerified: (relativePath: String, sizeBytes: Long, sha256: String) -> Unit = { _, _, _ -> }
    ): Triple<List<File>, LiveTransferProgress, String> {
        val receivedFiles = mutableListOf<File>()
        val recvBytes = AtomicLong(0L)
        var verifiedOk = 0
        var verifiedFail = 0

        socket.use { sock ->
            sock.tcpNoDelay = true
            sock.receiveBufferSize = defaultChunkSize
            sock.sendBufferSize = defaultChunkSize

            val input = DataInputStream(BufferedInputStream(sock.getInputStream(), defaultChunkSize))
            val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream(), 16 * 1024))

            // 1. Read offer frame
            val offerRaw = String(TransferCrypto.readEncryptedFrame(input, key), Charsets.UTF_8)
            val offerObj = JSONObject(offerRaw)
            val offerMode = offerObj.optString("mode", defaultMode).ifBlank { defaultMode }
            val offerBytes = offerObj.optLong("totalBytes", 0L)
            val saveDir = saveDirResolver(offerMode)
            if (!saveDir.exists()) saveDir.mkdirs()

            val freeSpace = getAvailableStorageBytes(saveDir)
            val offer = IncomingTransferOffer(
                senderName = offerObj.optString("senderName").ifBlank { "Nearby phone" },
                fileCount = offerObj.optInt("fileCount", 0),
                totalBytes = offerBytes,
                mode = offerMode,
                freeSpaceBytes = freeSpace,
                hasEnoughSpace = freeSpace > offerBytes + (32L * 1024 * 1024),
                verificationPin = offerObj.optString("pin")
            )

            // 2. Ask UI for approval
            val approved = onAwaitApproval(offer)
            val replyBytes = (if (approved) "ACCEPT" else "DECLINE").toByteArray(Charsets.UTF_8)
            TransferCrypto.writeEncryptedFrame(out, replyBytes, replyBytes.size, key)
            out.flush()
            if (!approved) {
                throw IllegalStateException("DECLINED_BY_ME")
            }

            onTransferStarted()
            val startNs = System.nanoTime()

            // 3. Receive encrypted files into ".part" temporary files and rename atomically ONLY after SHA-256 matches
            val fileCount = input.readInt()
            val totalBytes = input.readLong().coerceAtLeast(1L)
            val doneFileNames = mutableListOf<String>()
            val seenCategories = mutableSetOf<String>()
            var lastCategory = ""

            for (idx in 0 until fileCount) {
                if (isCancelled.get()) break
                while (isPaused.get() && !isCancelled.get()) delay(200L)

                val headerBytes = TransferCrypto.readEncryptedFrame(input, key)
                val headerLines = String(headerBytes, Charsets.UTF_8).lines()
                val relPath = headerLines.getOrNull(0)?.trimStart('/') ?: "file_$idx"
                val category = headerLines.getOrNull(1) ?: "Files"
                val expectedSha = headerLines.getOrNull(3).orEmpty()
                if (lastCategory.isNotBlank() && lastCategory != category) {
                    seenCategories += lastCategory
                }
                lastCategory = category

                val outFile = resolveCategorizedSaveFile(saveDir, relPath, category, offerMode)
                outFile.parentFile?.mkdirs()
                val partFile = File(outFile.parentFile, "${outFile.name}.part")

                FileOutputStream(partFile).use { fos ->
                    while (true) {
                        val chunk = TransferCrypto.readEncryptedFrame(input, key)
                        if (chunk.isEmpty()) break
                        fos.write(chunk)
                        val curRecv = recvBytes.addAndGet(chunk.size.toLong())
                        val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                        val mbps = (curRecv / (1024.0 * 1024.0)) / elapsedSec
                        val remBytes = (totalBytes - curRecv).coerceAtLeast(0L)
                        val eta = if (mbps > 0.05) ((remBytes / (1024.0 * 1024.0)) / mbps).toLong() else 0L
                        onProgress(
                            LiveTransferProgress(
                                transferredBytes = curRecv,
                                totalBytes = totalBytes,
                                completedFiles = idx,
                                totalFiles = fileCount,
                                speedMbps = mbps,
                                etaSeconds = eta,
                                currentFileName = outFile.name,
                                currentCategory = category,
                                verifiedOk = verifiedOk,
                                verificationFailed = verifiedFail,
                                isVerifying = false,
                                completedFileNames = doneFileNames.takeLast(16),
                                completedCategories = seenCategories.toSet()
                            )
                        )
                    }
                    fos.flush()
                }

                // Notify verifying step while hashing SHA-256
                val elapsedPreVerify = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
                onProgress(
                    LiveTransferProgress(
                        transferredBytes = recvBytes.get(),
                        totalBytes = totalBytes,
                        completedFiles = idx,
                        totalFiles = fileCount,
                        speedMbps = (recvBytes.get() / (1024.0 * 1024.0)) / elapsedPreVerify,
                        etaSeconds = 0L,
                        currentFileName = outFile.name,
                        currentCategory = category,
                        verifiedOk = verifiedOk,
                        verificationFailed = verifiedFail,
                        isVerifying = true,
                        completedFileNames = doneFileNames.takeLast(16),
                        completedCategories = seenCategories.toSet()
                    )
                )

                val actualSha = TransferCrypto.sha256File(partFile)
                if (expectedSha.isBlank() || actualSha.equals(expectedSha, ignoreCase = true)) {
                    if (outFile.exists()) outFile.delete()
                    if (!partFile.renameTo(outFile)) {
                        partFile.copyTo(outFile, overwrite = true)
                        partFile.delete()
                    }
                    verifiedOk++
                    receivedFiles += outFile
                    doneFileNames += outFile.name
                    completedLedger["$relPath:${outFile.length()}"] = actualSha
                    onFileVerified(relPath, outFile.length(), actualSha)
                } else {
                    verifiedFail++
                    partFile.delete()
                }
            }
            if (lastCategory.isNotBlank()) seenCategories += lastCategory

            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            val summary = LiveTransferProgress(
                transferredBytes = recvBytes.get(),
                totalBytes = totalBytes,
                completedFiles = verifiedOk,
                totalFiles = fileCount,
                speedMbps = (recvBytes.get() / (1024.0 * 1024.0)) / elapsedSec,
                verifiedOk = verifiedOk,
                verificationFailed = verifiedFail,
                isVerifying = false,
                completedFileNames = doneFileNames.takeLast(16),
                completedCategories = seenCategories.toSet()
            )
            return Triple(receivedFiles, summary, offerMode)
        }
    }

    // ==================== 4 Entry Points: Both Quick Share Push & Pull/QR ====================

    /**
     * PULL MODE (Sender hosts): Used when Receiver taps Sender on radar, scans Sender's QR,
     * or connects via Sender's Wi-Fi Direct / LocalOnlyHotspot.
     */
    suspend fun hostEncryptedSendSession(
        server: ServerSocket,
        key: SecretKey,
        senderFriendlyName: String,
        mode: String,
        verificationPin: String,
        items: List<TransferItemDescriptor>,
        onPeerConnectedAwaitingApproval: () -> Unit = {},
        onTransferStarted: () -> Unit = {},
        onProgress: (LiveTransferProgress) -> Unit
    ): Result<LiveTransferProgress> = withContext(Dispatchers.IO) {
        runCatching {
            server.soTimeout = 300_000
            val socket = server.accept()
            runSenderStreamOnSocket(
                socket = socket,
                key = key,
                senderFriendlyName = senderFriendlyName,
                mode = mode,
                verificationPin = verificationPin,
                items = items,
                onAwaitingApproval = onPeerConnectedAwaitingApproval,
                onTransferStarted = onTransferStarted,
                onProgress = onProgress
            )
        }.also { closeServer() }
    }

    /**
     * QUICK SHARE PUSH MODE (Sender initiates): Sender taps a discovered Receiver phone on radar
     * and pushes files directly to Receiver's listening server!
     */
    suspend fun connectAndSendEncrypted(
        host: String,
        port: Int,
        key: SecretKey,
        senderFriendlyName: String,
        mode: String,
        verificationPin: String,
        items: List<TransferItemDescriptor>,
        onAwaitingApproval: () -> Unit = {},
        onTransferStarted: () -> Unit = {},
        onProgress: (LiveTransferProgress) -> Unit,
        onFileVerified: (relativePath: String, sizeBytes: Long, sha256: String) -> Unit = { _, _, _ -> }
    ): Result<LiveTransferProgress> = withContext(Dispatchers.IO) {
        var lastErr: Throwable? = null
        for (attempt in 1..3) {
            if (isCancelled.get()) break
            val res = runCatching {
                val socket = openConnectedSocketWithRetries(host, port)
                runSenderStreamOnSocket(
                    socket = socket,
                    key = key,
                    senderFriendlyName = senderFriendlyName,
                    mode = mode,
                    verificationPin = verificationPin,
                    items = items,
                    onAwaitingApproval = onAwaitingApproval,
                    onTransferStarted = onTransferStarted,
                    onProgress = onProgress,
                    onFileVerified = onFileVerified
                )
            }
            if (res.isSuccess) return@withContext res
            val err = res.exceptionOrNull()
            lastErr = err
            if (err?.message == "DECLINED" || err?.message == "CANCELLED") break
            if (attempt < 3) delay(1500L * attempt)
        }
        Result.failure(lastErr ?: IllegalStateException("SEND_FAILED"))
    }

    /**
     * QUICK SHARE RECEIVE SERVER (Receiver listens): Receiver opens ServerSocket & advertises availability.
     * Any nearby DroidHub Sender can tap this phone to push files immediately!
     */
    suspend fun hostEncryptedReceiveServer(
        server: ServerSocket,
        key: SecretKey,
        defaultMode: String,
        saveDirResolver: (offerMode: String) -> File,
        onAwaitApproval: suspend (IncomingTransferOffer) -> Boolean,
        onTransferStarted: () -> Unit = {},
        onProgress: (LiveTransferProgress) -> Unit,
        onFileVerified: (relativePath: String, sizeBytes: Long, sha256: String) -> Unit = { _, _, _ -> }
    ): Result<Triple<List<File>, LiveTransferProgress, String>> = withContext(Dispatchers.IO) {
        runCatching {
            server.soTimeout = 0 // Wait indefinitely while user keeps Receiver / Visible mode open
            val socket = server.accept()
            runReceiverStreamOnSocket(
                socket = socket,
                key = key,
                defaultMode = defaultMode,
                saveDirResolver = saveDirResolver,
                onAwaitApproval = onAwaitApproval,
                onTransferStarted = onTransferStarted,
                onProgress = onProgress,
                onFileVerified = onFileVerified
            )
        }.also { closeServer() }
    }

    /**
     * PULL RECEIVE MODE (Receiver connects to Sender): Used when Receiver taps a Sender on radar,
     * scans Sender's QR code, or enters Sender's 6-digit PIN. Auto-reconnects up to 3 times on drop.
     */
    suspend fun connectAndReceiveEncrypted(
        payload: TransferPairingPayload,
        saveDirResolver: (offerMode: String) -> File,
        onAwaitApproval: suspend (IncomingTransferOffer) -> Boolean,
        onTransferStarted: () -> Unit = {},
        onProgress: (LiveTransferProgress) -> Unit,
        onFileVerified: (relativePath: String, sizeBytes: Long, sha256: String) -> Unit = { _, _, _ -> }
    ): Result<Triple<List<File>, LiveTransferProgress, String>> = withContext(Dispatchers.IO) {
        val key = TransferCrypto.keyFromBase64(payload.base64Key)
        var lastErr: Throwable? = null
        for (attempt in 1..3) {
            if (isCancelled.get()) break
            val res = runCatching {
                val socket = openConnectedSocketWithRetries(payload.host, payload.port)
                runReceiverStreamOnSocket(
                    socket = socket,
                    key = key,
                    defaultMode = payload.mode,
                    saveDirResolver = saveDirResolver,
                    onAwaitApproval = onAwaitApproval,
                    onTransferStarted = onTransferStarted,
                    onProgress = onProgress,
                    onFileVerified = onFileVerified
                )
            }
            if (res.isSuccess) return@withContext res
            val err = res.exceptionOrNull()
            lastErr = err
            if (err?.message == "DECLINED_BY_ME" || err?.message == "CANCELLED") break
            if (attempt < 3) delay(1500L * attempt)
        }
        Result.failure(lastErr ?: IllegalStateException("RECEIVE_FAILED"))
    }

    private fun resolveCategorizedSaveFile(
        saveDir: File,
        relPath: String,
        category: String,
        mode: String
    ): File {
        if (mode == "PHONE_CLONE" || relPath.startsWith("clone_meta/") || relPath.startsWith("clone_apps/")) {
            return TransferNetworkUtils.resolveConfinedChildFile(saveDir, relPath)
        }
        val fileName = File(relPath).name.ifBlank { "file_${System.currentTimeMillis()}" }
        val folder = when {
            category.equals("Photos", true) || fileName.matches(Regex(".*\\.(jpg|jpeg|png|webp|gif|heic)$", RegexOption.IGNORE_CASE)) -> "Photos"
            category.equals("Videos", true) || fileName.matches(Regex(".*\\.(mp4|mkv|mov|avi|webm|3gp)$", RegexOption.IGNORE_CASE)) -> "Videos"
            category.equals("Music", true) || fileName.matches(Regex(".*\\.(mp3|m4a|aac|flac|wav|ogg|opus)$", RegexOption.IGNORE_CASE)) -> "Music"
            category.equals("Apps", true) || fileName.matches(Regex(".*\\.(apk|apks|xapk|apkm)$", RegexOption.IGNORE_CASE)) -> "Apps"
            else -> "Files"
        }
        val dir = File(saveDir, folder).apply { mkdirs() }
        return TransferNetworkUtils.makeUniqueFile(dir, fileName)
    }

    fun getAvailableStorageBytes(dir: File): Long = runCatching {
        val target = if (dir.exists()) dir else Environment.getExternalStorageDirectory()
        StatFs(target.absolutePath).availableBytes
    }.getOrDefault(Long.MAX_VALUE)

    private fun postTurnOffWifiReminderNotification() {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(
                    "a2z_transfer_done_channel",
                    "Transfer completed",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
            val wifiIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_WIFI)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            val pi = PendingIntent.getActivity(
                context,
                7199,
                wifiIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notif = NotificationCompat.Builder(context, "a2z_transfer_done_channel")
                .setSmallIcon(R.drawable.ic_stat_droidhub)
                .setContentTitle(context.getString(R.string.transfer_wifi_off_notif_title))
                .setContentText(context.getString(R.string.transfer_wifi_off_notif_body))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .addAction(0, context.getString(R.string.transfer_open_wifi_panel), pi)
                .build()
            nm.notify(7199, notif)
        }
    }

    suspend fun preHashParallel(files: List<File>): Map<String, String> = coroutineScope {
        val gate = Semaphore(parallelStreams)
        files.map { f ->
            async(Dispatchers.IO) {
                gate.withPermit { f.absolutePath to TransferCrypto.sha256File(f) }
            }
        }.awaitAll().toMap()
    }

    /**
     * Strictly resolves the device's reachable Wi-Fi / Hotspot / USB / P2P IPv4 address
     * using the unified NetworkAddressResolver (never leaks cellular rmnet or VPN tun IPs).
     */
    fun resolveLocalIpv4(): String? = runCatching {
        LanServerRegistry.refreshNetworkSnapshot(context).preferred?.ipAddress
    }.getOrNull()

    private fun resolveP2pOrApIpv4(): String? = runCatching {
        val entries = LanServerRegistry.refreshNetworkSnapshot(context).addresses
        entries.firstOrNull {
            val n = it.interfaceName.lowercase()
            n.startsWith("p2p") || n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("softap")
        }?.ipAddress
    }.getOrNull()

    private fun resolveBroadcastAddresses(): List<InetAddress> {
        val out = mutableListOf<InetAddress>()
        runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.filter { it.isUp && !it.isLoopback && TransferNetworkUtils.isWifiOrLocalInterface(it.name.orEmpty()) }
                ?.forEach { nif ->
                    nif.interfaceAddresses.forEach { ia ->
                        ia.broadcast?.let { out += it }
                    }
                }
        }
        runCatching { out += InetAddress.getByName("255.255.255.255") }
        return out.distinct()
    }
}

private class QuickShareHttpBridgeServer(
    private val context: Context,
    port: Int,
    private val role: String,
    private val friendlyName: String,
    private val pin4: String,
    private val itemsProvider: () -> List<TransferItemDescriptor>,
    private val saveDirProvider: () -> File,
    private val onFileReceived: (File) -> Unit
) : NanoHTTPD("0.0.0.0", port) {

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri.orEmpty().ifBlank { "/" }
        val methodName = session.method?.name ?: "GET"
        val clientIp = session.remoteIpAddress

        val response = when {
            uri == "/health" -> newFixedLengthResponse(
                Response.Status.OK,
                "application/json; charset=utf-8",
                LanServerRegistry.healthJsonResponse("Quick Share over Wi-Fi", listeningPort)
            )
            session.method == Method.GET && uri == "/" -> serveHomePage("")
            session.method == Method.GET && uri == "/download" -> handleDownload(session)
            session.method == Method.POST && uri == "/upload" -> handleUpload(session)
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
        }

        LanServerRegistry.recordIncomingRequest(
            serviceId = LanServerRegistry.SERVICE_QUICK_SHARE,
            serviceLabel = "Quick Share over Wi-Fi",
            clientIp = clientIp,
            method = methodName,
            path = uri,
            statusCode = response.status?.requestStatus ?: 200
        )
        return response
    }

    private fun handleDownload(session: IHTTPSession): Response {
        if (!role.equals("SENDER", ignoreCase = true)) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not sharing files right now")
        }
        val idx = session.parameters["idx"]?.firstOrNull()?.toIntOrNull()
        val items = itemsProvider()
        val item = idx?.let { items.getOrNull(it) }
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "File not found")
        val file = item.file
        if (!file.exists() || !file.canRead()) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "File unavailable")
        }
        val ext = file.extension.lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        val fis = FileInputStream(file)
        val resp = newFixedLengthResponse(Response.Status.OK, mime, fis, file.length())
        val safeHeaderName = file.name.replace("\"", "_")
        resp.addHeader("Content-Disposition", "attachment; filename=\"$safeHeaderName\"")
        resp.addHeader("Accept-Ranges", "bytes")
        return resp
    }

    private fun handleUpload(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        val parseOk = runCatching {
            session.parseBody(files)
            true
        }.getOrDefault(false)
        if (!parseOk) {
            return serveHomePage("Could not read uploaded file. Please try again.", isError = true)
        }
        val params = session.parameters
        val enteredPin = params["pin"]?.firstOrNull()?.trim().orEmpty()
        if (pin4.isNotBlank() && enteredPin != pin4) {
            return serveHomePage("Incorrect 4-digit pairing PIN.", isError = true)
        }
        val tempPath = files["file"] ?: return serveHomePage("Please choose a file first.", isError = true)
        val tempFile = File(tempPath)
        if (!tempFile.exists() || tempFile.length() <= 0L) {
            return serveHomePage("Uploaded file was empty.", isError = true)
        }
        val rawName = params["file"]?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "quickshare_${System.currentTimeMillis()}"
        val safeName = File(rawName.replace('\\', '/')).name
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .ifBlank { "file_${System.currentTimeMillis()}" }
        val dir = saveDirProvider().apply { mkdirs() }
        val target = TransferNetworkUtils.makeUniqueFile(dir, safeName)
        val saved = runCatching {
            tempFile.copyTo(target, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
            true
        }.getOrDefault(false)
        runCatching { tempFile.delete() }

        return if (saved) {
            onFileReceived(target)
            serveHomePage("Received \"${escapeHtml(target.name)}\"!")
        } else {
            serveHomePage("Could not save file on phone storage.", isError = true)
        }
    }

    private fun serveHomePage(statusMessage: String, isError: Boolean = false): Response {
        val isSender = role.equals("SENDER", ignoreCase = true)
        val statusHtml = if (statusMessage.isNotBlank()) {
            val bg = if (isError) "rgba(251,113,133,0.14)" else "rgba(52,211,153,0.14)"
            val fg = if (isError) "#FB7185" else "#34D399"
            val br = if (isError) "rgba(251,113,133,0.38)" else "rgba(52,211,153,0.38)"
            """<div style="padding:12px 14px;border-radius:12px;margin-bottom:14px;background:$bg;color:$fg;border:1px solid $br;font-weight:600;">${escapeHtml(statusMessage)}</div>"""
        } else ""

        val bodySection = if (isSender) {
            val items = itemsProvider()
            val listHtml = if (items.isEmpty()) {
                "<p style=\"color:#9CA3AF;\">Waiting for files to share…</p>"
            } else {
                items.mapIndexed { idx, item ->
                    val sizeKb = (item.sizeBytes / 1024L).coerceAtLeast(1L)
                    val sizeStr = if (sizeKb >= 1024L) String.format("%.1f MB", item.sizeBytes / (1024.0 * 1024.0)) else "$sizeKb KB"
                    """
                    <div class="row">
                      <div>
                        <div class="name">${escapeHtml(item.file.name)}</div>
                        <div class="sub">${escapeHtml(item.category)} · $sizeStr</div>
                      </div>
                      <a class="btn" href="/download?idx=$idx">Download</a>
                    </div>
                    """.trimIndent()
                }.joinToString("\n")
            }
            "<p>Files ready from <strong>${escapeHtml(friendlyName)}</strong> (tap Download on any item):</p>$listHtml"
        } else {
            """
            <p>Send any file straight to <strong>${escapeHtml(friendlyName)}</strong> over local Wi-Fi.</p>
            <form method="POST" action="/upload" enctype="multipart/form-data">
              ${if (pin4.isNotBlank()) """<label for="pin">4-digit PIN (shown on phone)</label><input id="pin" name="pin" type="text" inputmode="numeric" maxlength="4" placeholder="$pin4" required />""" else ""}
              <label for="file">Choose file</label>
              <input id="file" name="file" type="file" required />
              <button type="submit">Send to Phone</button>
            </form>
            """.trimIndent()
        }

        val html = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>A2Z DroidHub — Quick Share</title>
              <style>
                :root{color-scheme:dark}
                body{font-family:system-ui,-apple-system,sans-serif;background:#0B0C10;color:#F3F4F6;margin:0;padding:24px;display:flex;justify-content:center;}
                .card{background:#14161D;border:1px solid #222634;max-width:520px;width:100%;border-radius:20px;padding:22px;}
                h1{font-size:20px;margin:0 0 6px;}
                p{font-size:14px;color:#9CA3AF;margin:0 0 16px;}
                .row{display:flex;justify-content:space-between;align-items:center;gap:12px;padding:12px;border:1px solid #222634;border-radius:12px;margin-bottom:10px;background:#0B0C10;}
                .name{font-size:14px;font-weight:600;word-break:break-word;}
                .sub{font-size:12px;color:#9CA3AF;margin-top:2px;}
                .btn{padding:8px 14px;border-radius:10px;background:#38BDF8;color:#0B0C10;font-weight:700;font-size:13px;text-decoration:none;white-space:nowrap;}
                label{display:block;font-size:13px;font-weight:600;margin-bottom:6px;color:#D1D5DB;}
                input[type="text"],input[type="file"]{width:100%;box-sizing:border-box;padding:12px;background:#0B0C10;color:#F3F4F6;border:1px solid #222634;border-radius:12px;margin-bottom:14px;font-size:15px;}
                button{width:100%;padding:14px;border:none;border-radius:12px;background:#38BDF8;color:#0B0C10;font-size:16px;font-weight:700;cursor:pointer;}
                .meta{font-size:12px;color:#6B7280;margin-top:14px;text-align:center;}
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Quick Share over Wi-Fi</h1>
                $statusHtml
                $bodySection
                <div class="meta">Local LAN only · Bound to 0.0.0.0:${listeningPort}</div>
              </div>
            </body>
            </html>
        """.trimIndent()
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
    }

    private fun escapeHtml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
