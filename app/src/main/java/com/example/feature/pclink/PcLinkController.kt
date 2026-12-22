package com.example.feature.pclink

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.core.network.LanServerRegistry
import com.example.feature.transfer.TransferCrypto
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicLong

object PcLinkController {
    private val ioScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )
    private val mainHandler = Handler(Looper.getMainLooper())
    private val idSeq = AtomicLong(1L)

    @Volatile
    private var httpServer: PcLinkHttpServer? = null

    @Volatile
    private var ftpServer: LocalFtpServer? = null

    @Volatile
    private var nsdManager: NsdManager? = null

    @Volatile
    private var nsdRegListener: NsdManager.RegistrationListener? = null

    @Volatile
    private var initializedFromPrefs = false

    private val _state = MutableStateFlow(PcLinkState())
    val state: StateFlow<PcLinkState> = _state.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (initializedFromPrefs) return
        initializedFromPrefs = true
        val snap = PcLinkPrefs.read(context)
        val (_, label) = PcLinkLogic.resolveRootDirectory(context, snap.rootPreset, snap.customRootPath)
        _state.update {
            it.copy(
                pinLockEnabled = snap.pinLockEnabled,
                ftpEnabled = snap.ftpEnabled,
                readOnlyEnabled = snap.readOnlyEnabled,
                idleTimeoutMinutes = snap.idleTimeoutMinutes,
                rootPreset = snap.rootPreset,
                customRootPath = snap.customRootPath,
                rootLabel = label
            )
        }
        refreshPhoneClipboard(context)
    }

    fun hasStorageAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val readOk = ContextCompat.checkSelfPermission(
                context, Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val writeOk = ContextCompat.checkSelfPermission(
                context, Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            readOk && writeOk
        }
    }

    fun buildManageAllFilesIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun setPinLockPreference(context: Context, enabled: Boolean) {
        PcLinkPrefs.write(context, pinLockEnabled = enabled)
        _state.update { it.copy(pinLockEnabled = enabled) }
    }

    fun toggleReadOnly(context: Context, enabled: Boolean) {
        PcLinkPrefs.write(context, readOnlyEnabled = enabled)
        httpServer?.readOnly = enabled
        ftpServer?.readOnly = enabled
        _state.update { it.copy(readOnlyEnabled = enabled) }
        appendActivity("mode", if (enabled) "Switched to Read-Only mode" else "Switched to Read & Write mode")
        if (_state.value.isRunning) {
            PcLinkForegroundService.refreshNotification(context)
        }
    }

    fun setIdleTimeoutMinutes(context: Context, minutes: Int) {
        PcLinkPrefs.write(context, idleTimeoutMinutes = minutes)
        val now = System.currentTimeMillis()
        _state.update { st ->
            val last = if (st.lastClientActivityMs > 0L) st.lastClientActivityMs else now
            st.copy(
                idleTimeoutMinutes = minutes,
                idleRemainingSeconds = if (st.isRunning) {
                    PcLinkLogic.computeIdleRemainingSeconds(last, now, minutes)
                } else 0
            )
        }
        if (_state.value.isRunning) {
            PcLinkForegroundService.refreshNotification(context)
        }
    }

    fun setRootPreset(context: Context, preset: PcLinkRootPreset) {
        PcLinkPrefs.write(context, rootPreset = preset)
        val (dir, label) = PcLinkLogic.resolveRootDirectory(context, preset, _state.value.customRootPath)
        _state.update {
            it.copy(
                rootPreset = preset,
                rootPath = dir.absolutePath,
                rootLabel = label
            )
        }
    }

    fun setCustomRootPath(context: Context, path: String) {
        val clean = path.trim()
        PcLinkPrefs.write(
            context,
            rootPreset = PcLinkRootPreset.CUSTOM,
            customRootPath = clean
        )
        val (dir, label) = PcLinkLogic.resolveRootDirectory(context, PcLinkRootPreset.CUSTOM, clean)
        _state.update {
            it.copy(
                rootPreset = PcLinkRootPreset.CUSTOM,
                customRootPath = clean,
                rootPath = dir.absolutePath,
                rootLabel = label
            )
        }
    }

    fun refreshPhoneClipboard(context: Context): String {
        val text = runCatching {
            val cm = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        }.getOrDefault("")
        _state.update { it.copy(currentPhoneClipboard = text) }
        return text
    }

    fun pushPhoneClipboardToPc(context: Context, overrideText: String? = null): Boolean {
        val text = (overrideText ?: refreshPhoneClipboard(context)).trim()
        if (text.isBlank()) return false
        setAndroidClipboard(context, text)
        recordClipboardItem("Phone", text)
        _state.update { it.copy(currentPhoneClipboard = text) }
        appendActivity("clipboard", "Shared clipboard text to PC")
        return true
    }

    private fun setAndroidClipboard(context: Context, text: String) {
        mainHandler.post {
            runCatching {
                val cm = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("PC Link Clipboard", text))
            }
        }
    }

    fun removeClipboardItem(id: Long) {
        _state.update { st -> st.copy(clipboardHistory = st.clipboardHistory.filterNot { it.id == id }) }
    }

    fun clearClipboardHistory() {
        _state.update { it.copy(clipboardHistory = emptyList()) }
    }

    fun clearActivityLog() {
        _state.update { it.copy(activityLog = emptyList()) }
    }

    private fun recordClipboardItem(source: String, text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val item = PcLinkClipboardItem(
            id = idSeq.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            source = source,
            text = clean
        )
        _state.update { st ->
            val dedup = st.clipboardHistory.filterNot { it.text == clean }
            st.copy(
                currentPhoneClipboard = clean,
                clipboardHistory = (listOf(item) + dedup).take(PcLinkLogic.MAX_CLIPBOARD_HISTORY)
            )
        }
    }

    private fun appendActivity(kind: String, message: String) {
        val now = System.currentTimeMillis()
        val entry = PcLinkActivityItem(
            id = idSeq.getAndIncrement(),
            timestampMs = now,
            kind = kind,
            message = message
        )
        _state.update { st ->
            st.copy(
                lastClientActivityMs = now,
                idleRemainingSeconds = if (st.isRunning) {
                    PcLinkLogic.computeIdleRemainingSeconds(now, now, st.idleTimeoutMinutes)
                } else 0,
                transferEventsCount = st.transferEventsCount + 1,
                lastActivity = message,
                activityLog = (listOf(entry) + st.activityLog).take(30)
            )
        }
    }

    fun tickIdleTimerAndCheckExpired(): Boolean {
        val st = _state.value
        if (!st.isRunning) return false
        val now = System.currentTimeMillis()
        val last = if (st.lastClientActivityMs > 0L) st.lastClientActivityMs else st.startedAtMs.takeIf { it > 0L } ?: now
        val remaining = PcLinkLogic.computeIdleRemainingSeconds(last, now, st.idleTimeoutMinutes)
        _state.update { it.copy(idleRemainingSeconds = remaining) }
        return PcLinkLogic.isIdleExpired(last, now, st.idleTimeoutMinutes)
    }

    fun start(
        context: Context,
        enableFtp: Boolean,
        enablePin: Boolean = true,
        readOnly: Boolean = _state.value.readOnlyEnabled
    ) {
        ensureLoaded(context)
        PcLinkPrefs.write(
            context,
            ftpEnabled = enableFtp,
            pinLockEnabled = enablePin,
            readOnlyEnabled = readOnly
        )
        try {
            _state.update {
                it.copy(
                    isStarting = true,
                    ftpEnabled = enableFtp,
                    pinLockEnabled = enablePin,
                    readOnlyEnabled = readOnly,
                    errorMessage = null
                )
            }
            PcLinkQuickTileService.requestSync(context)
            val svcResult = PcLinkForegroundService.startWithServer(
                context.applicationContext,
                enableFtp = enableFtp,
                enablePin = enablePin,
                readOnly = readOnly
            )
            svcResult.onFailure { svcErr ->
                ioScope.launch {
                    val fallback = startServerInternal(context.applicationContext, enableFtp, enablePin, readOnly)
                    fallback.onFailure { err ->
                        _state.update {
                            it.copy(
                                isRunning = false,
                                isStarting = false,
                                errorMessage = "${svcErr.message ?: "Service unavailable"} (${err.message ?: "error"})"
                            )
                        }
                        PcLinkQuickTileService.requestSync(context)
                    }
                }
            }
        } catch (t: Throwable) {
            _state.update {
                it.copy(
                    isRunning = false,
                    isStarting = false,
                    errorMessage = t.message ?: t.javaClass.simpleName
                )
            }
            PcLinkQuickTileService.requestSync(context)
        }
    }

    internal fun startServerInternal(
        context: Context,
        enableFtp: Boolean,
        enablePin: Boolean = true,
        readOnly: Boolean = false
    ): Result<PcLinkState> = runCatching {
        stopServersOnly(context)
        val appCtx = context.applicationContext
        val prefs = PcLinkPrefs.read(appCtx)
        val resolver = LanServerRegistry.getOrCreateResolver(appCtx)
        val snap = resolver.refresh()
        val usbPlugged = LanServerRegistry.isUsbCableConnected(appCtx)
        val lanIp = snap.preferred?.ipAddress
        val isUsbOnly = lanIp == null && usbPlugged
        val hostIp = lanIp ?: if (usbPlugged) "127.0.0.1"
            else throw IllegalStateException("Connect to Wi-Fi, turn on Hotspot, or plug in a USB cable first.")
        val (rootDir, rootLabel) = PcLinkLogic.resolveRootDirectory(appCtx, prefs.rootPreset, prefs.customRootPath)
        val pin = TransferCrypto.generateFourDigitCode()
        val now = System.currentTimeMillis()

        var startedHttp: PcLinkHttpServer? = null
        var boundHttpPort = -1
        var lastBindError: Throwable? = null
        for (candidatePort in LanServerRegistry.SAFE_HTTP_PORT_RANGE) {
            if (!isPortAvailable(candidatePort)) continue
            val server = PcLinkHttpServer(
                context = appCtx,
                port = candidatePort,
                rootDir = rootDir,
                rootLabel = rootLabel,
                pin4 = pin,
                requirePin = enablePin,
                readOnly = readOnly,
                onGetClipboard = {
                    val cur = refreshPhoneClipboard(appCtx).ifBlank { _state.value.currentPhoneClipboard }
                    cur to _state.value.clipboardHistory
                },
                onSetClipboardFromPc = { text ->
                    setAndroidClipboard(appCtx, text)
                    recordClipboardItem("PC", text)
                },
                onActivity = { kind, msg ->
                    appendActivity(kind, msg)
                }
            )
            val attempt = runCatching { server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false) }
            if (attempt.isSuccess) {
                startedHttp = server
                boundHttpPort = candidatePort
                break
            } else {
                lastBindError = attempt.exceptionOrNull()
                runCatching { server.stop() }
            }
        }
        if (startedHttp == null || boundHttpPort !in LanServerRegistry.SAFE_HTTP_PORT_RANGE) {
            throw IllegalStateException(
                "Could not bind PC Link web server on ports 8080–8099${lastBindError?.message?.let { ": $it" } ?: "."}"
            )
        }
        httpServer = startedHttp

        LanServerRegistry.registerServerStarted(
            context = appCtx,
            serviceId = LanServerRegistry.SERVICE_PC_LINK,
            serviceLabel = "PC Link",
            port = boundHttpPort,
            preferredIp = hostIp
        )

        val mdnsName = registerMdns(appCtx, boundHttpPort)

        var ftpUrl = ""
        var boundFtpPort = 2121
        if (enableFtp) {
            boundFtpPort = findAvailableFtpPort()
            val ftp = LocalFtpServer(
                context = appCtx,
                hostIp = hostIp,
                port = boundFtpPort,
                rootDir = rootDir,
                pin4 = pin,
                readOnly = readOnly,
                onClientsChanged = { count ->
                    _state.update { it.copy(ftpActiveClients = count) }
                },
                onActivity = { msg -> appendActivity("ftp", msg) }
            )
            ftp.start()
            ftpServer = ftp
            ftpUrl = "ftp://$hostIp:$boundFtpPort"
        }

        val httpUrl = if (isUsbOnly) {
            PcLinkLogic.buildUsbLocalhostUrl(boundHttpPort, pin, enablePin)
        } else {
            "http://$hostIp:$boundHttpPort"
        }
        val idleSec = PcLinkLogic.computeIdleRemainingSeconds(now, now, prefs.idleTimeoutMinutes)
        val prev = _state.value
        val activeState = prev.copy(
            isRunning = true,
            isStarting = false,
            httpUrl = httpUrl,
            httpPort = boundHttpPort,
            ftpEnabled = enableFtp,
            ftpUrl = ftpUrl,
            ftpPort = boundFtpPort,
            ftpActiveClients = 0,
            pinLockEnabled = enablePin,
            readOnlyEnabled = readOnly,
            pin4 = pin,
            hostIp = hostIp,
            isUsbConnected = usbPlugged,
            isUsbOnlyMode = isUsbOnly,
            mDnsServiceName = mdnsName,
            selfCheckOk = null,
            selfCheckSummary = "",
            rootPreset = prefs.rootPreset,
            customRootPath = prefs.customRootPath,
            rootPath = rootDir.absolutePath,
            rootLabel = rootLabel,
            idleTimeoutMinutes = prefs.idleTimeoutMinutes,
            idleRemainingSeconds = idleSec,
            startedAtMs = now,
            lastClientActivityMs = now,
            errorMessage = null
        )
        _state.value = activeState
        appendActivity("server", "Started PC Link ($rootLabel) on $httpUrl")
        PcLinkQuickTileService.requestSync(appCtx)

        // Immediately verify local socket loopback & active host reachability
        ioScope.launch {
            val loopbackProbe = LanServerRegistry.performHttpHealthProbe("http://127.0.0.1:$boundHttpPort/health")
            val lanProbe = if (!isUsbOnly) {
                LanServerRegistry.performHttpHealthProbe("http://$hostIp:$boundHttpPort/health")
            } else loopbackProbe
            val ok = loopbackProbe.first && lanProbe.first
            val detail = if (ok) lanProbe.second else "${loopbackProbe.second} / ${lanProbe.second}"
            LanServerRegistry.recordSelfCheckResult(LanServerRegistry.SERVICE_PC_LINK, ok, detail)
            _state.update { st ->
                if (st.isRunning && st.httpPort == boundHttpPort) {
                    st.copy(selfCheckOk = ok, selfCheckSummary = detail)
                } else st
            }
        }

        activeState
    }.onFailure { err ->
        stopServersOnly(context)
        _state.update {
            it.copy(
                isRunning = false,
                isStarting = false,
                errorMessage = err.message ?: err.javaClass.simpleName
            )
        }
        PcLinkQuickTileService.requestSync(context)
    }

    fun refreshInterfaces(context: Context) {
        val appCtx = context.applicationContext
        val snap = LanServerRegistry.refreshNetworkSnapshot(appCtx)
        val usbPlugged = LanServerRegistry.isUsbCableConnected(appCtx)
        _state.update { st ->
            if (!st.isRunning || st.httpPort <= 0) {
                st.copy(isUsbConnected = usbPlugged)
            } else {
                val selectedFromRegistry = LanServerRegistry.toolStatuses.value[LanServerRegistry.SERVICE_PC_LINK]
                    ?.selectedIp?.takeIf { it.isNotBlank() }
                val newHostIp = selectedFromRegistry ?: snap.preferred?.ipAddress ?: st.hostIp
                val usbOnly = snap.preferred == null && usbPlugged && newHostIp == "127.0.0.1"
                val newHttpUrl = if (usbOnly) {
                    PcLinkLogic.buildUsbLocalhostUrl(st.httpPort, st.pin4, st.pinLockEnabled)
                } else {
                    "http://$newHostIp:${st.httpPort}"
                }
                val newFtpUrl = if (st.ftpEnabled && newHostIp.isNotBlank()) "ftp://$newHostIp:${st.ftpPort}" else st.ftpUrl
                st.copy(
                    hostIp = newHostIp,
                    httpUrl = newHttpUrl,
                    ftpUrl = newFtpUrl,
                    isUsbConnected = usbPlugged,
                    isUsbOnlyMode = usbOnly
                )
            }
        }
    }

    internal fun reportError(message: String) {
        _state.update { it.copy(isRunning = false, isStarting = false, errorMessage = message) }
    }

    fun toggleFtp(context: Context, enable: Boolean) {
        PcLinkPrefs.write(context, ftpEnabled = enable)
        val cur = _state.value
        if (!cur.isRunning) {
            _state.update { it.copy(ftpEnabled = enable) }
            return
        }
        ioScope.launch {
            runCatching { ftpServer?.stop() }
            ftpServer = null
            if (enable) {
                val activeIp = LanServerRegistry.toolStatuses.value[LanServerRegistry.SERVICE_PC_LINK]
                    ?.selectedIp?.ifBlank { cur.hostIp } ?: cur.hostIp
                if (activeIp.isNotBlank()) {
                    runCatching {
                        val (dir, _) = PcLinkLogic.resolveRootDirectory(context, cur.rootPreset, cur.customRootPath)
                        val rootDir = File(cur.rootPath).takeIf { it.exists() && it.isDirectory } ?: dir
                        val ftpPort = findAvailableFtpPort()
                        val ftp = LocalFtpServer(
                            context = context.applicationContext,
                            hostIp = activeIp,
                            port = ftpPort,
                            rootDir = rootDir,
                            pin4 = cur.pin4,
                            readOnly = cur.readOnlyEnabled,
                            onClientsChanged = { count ->
                                _state.update { it.copy(ftpActiveClients = count) }
                            },
                            onActivity = { msg -> appendActivity("ftp", msg) }
                        )
                        ftp.start()
                        ftpServer = ftp
                        _state.update {
                            it.copy(
                                ftpEnabled = true,
                                ftpPort = ftpPort,
                                ftpUrl = "ftp://$activeIp:$ftpPort",
                                errorMessage = null
                            )
                        }
                        appendActivity("ftp", "FTP server enabled on port $ftpPort")
                        PcLinkForegroundService.refreshNotification(context)
                    }.onFailure { err ->
                        _state.update {
                            it.copy(
                                ftpEnabled = false,
                                ftpUrl = "",
                                errorMessage = err.message ?: err.javaClass.simpleName
                            )
                        }
                    }
                }
            } else {
                _state.update { it.copy(ftpEnabled = false, ftpUrl = "", ftpActiveClients = 0) }
                appendActivity("ftp", "FTP server stopped")
                PcLinkForegroundService.refreshNotification(context)
            }
        }
    }

    fun stop(context: Context) {
        stopServersOnly(context)
        PcLinkForegroundService.stop(context)
        _state.update {
            it.copy(
                isRunning = false,
                isStarting = false,
                ftpActiveClients = 0,
                idleRemainingSeconds = 0,
                errorMessage = null
            )
        }
        PcLinkQuickTileService.requestSync(context)
    }

    internal fun stopFromService(context: Context) {
        stopServersOnly(context)
        _state.update {
            it.copy(
                isRunning = false,
                isStarting = false,
                ftpActiveClients = 0,
                idleRemainingSeconds = 0
            )
        }
        appendActivity("server", "Stopped PC Link")
        PcLinkQuickTileService.requestSync(context)
    }

    internal fun stopDueToIdle(context: Context) {
        stopServersOnly(context)
        _state.update {
            it.copy(
                isRunning = false,
                isStarting = false,
                ftpActiveClients = 0,
                idleRemainingSeconds = 0
            )
        }
        appendActivity("server", "Auto-stopped after idle timeout to save battery")
        PcLinkQuickTileService.requestSync(context)
    }

    private fun registerMdns(context: Context, port: Int): String {
        unregisterMdns()
        return runCatching {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return ""
            val info = NsdServiceInfo().apply {
                serviceName = "A2Z-DroidHub-PCLink"
                serviceType = "_http._tcp."
                setPort(port)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    val regName = serviceInfo.serviceName.orEmpty()
                    _state.update { it.copy(mDnsServiceName = regName) }
                }
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            nsdManager = mgr
            nsdRegListener = listener
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            info.serviceName
        }.getOrDefault("")
    }

    private fun unregisterMdns() {
        val mgr = nsdManager
        val listener = nsdRegListener
        nsdManager = null
        nsdRegListener = null
        if (mgr != null && listener != null) {
            runCatching { mgr.unregisterService(listener) }
        }
    }

    private fun stopServersOnly(context: Context) {
        unregisterMdns()
        runCatching { httpServer?.stop() }
        runCatching { ftpServer?.stop() }
        httpServer = null
        ftpServer = null
        LanServerRegistry.registerServerStopped(context, LanServerRegistry.SERVICE_PC_LINK)
    }

    private fun isPortAvailable(port: Int): Boolean =
        runCatching {
            ServerSocket().use { ss ->
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), port), 1)
                true
            }
        }.getOrDefault(false)

    private fun findAvailableFtpPort(): Int {
        for (p in 2121..2131) {
            if (isPortAvailable(p)) return p
        }
        return 2121
    }
}
