package com.example.feature.tvremote.wifi

import android.util.Base64
import com.example.feature.tvremote.SavedTvProfile
import com.example.feature.tvremote.TvCommand
import com.example.feature.tvremote.TvCommandResult
import com.example.feature.tvremote.TvConnectionState
import com.example.feature.tvremote.TvProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicInteger

interface WifiTvAdapter {
    suspend fun connect(
        onStateChanged: (TvConnectionState, String) -> Unit,
        onTokenIssued: (String) -> Unit
    ): TvCommandResult

    suspend fun sendCommand(command: TvCommand): TvCommandResult
    suspend fun sendText(text: String): TvCommandResult
    suspend fun sendPointerMove(dx: Float, dy: Float): TvCommandResult
    suspend fun sendPointerClick(): TvCommandResult
    fun disconnect()
}

/**
 * Roku External Control Protocol (ECP) — verified HTTP API on port 8060.
 */
class RokuEcpAdapter(
    private val client: OkHttpClient,
    private val profile: SavedTvProfile
) : WifiTvAdapter {
    private val port = if (profile.port > 0) profile.port else 8060
    private val baseUrl = "http://${profile.hostIp}:$port"

    override suspend fun connect(
        onStateChanged: (TvConnectionState, String) -> Unit,
        onTokenIssued: (String) -> Unit
    ): TvCommandResult = withContext(Dispatchers.IO) {
        onStateChanged(TvConnectionState.CONNECTING, "Connecting to Roku at ${profile.hostIp}...")
        val start = System.currentTimeMillis()
        val req = Request.Builder().url("$baseUrl/query/device-info").get().build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@use TvCommandResult(false, "Roku returned HTTP ${resp.code}")
                }
                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                onStateChanged(TvConnectionState.CONNECTED, "Connected to ${profile.name}")
                TvCommandResult(true, "Connected to Roku ECP", latencyMs = elapsed)
            }
        }.getOrElse { err ->
            onStateChanged(TvConnectionState.ERROR, "Unable to reach Roku TV")
            TvCommandResult(false, "Roku unreachable: ${err.message ?: "network error"}")
        }
    }

    override suspend fun sendCommand(command: TvCommand): TvCommandResult = withContext(Dispatchers.IO) {
        val key = rokuKeyFor(command)
            ?: return@withContext TvCommandResult(false, "${command.label} is not supported by Roku ECP", isUnsupported = true)
        val start = System.currentTimeMillis()
        val req = Request.Builder()
            .url("$baseUrl/keypress/$key")
            .post("".toRequestBody(null))
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                if (resp.isSuccessful) {
                    TvCommandResult(true, "Sent ${command.label}", latencyMs = elapsed)
                } else {
                    TvCommandResult(false, "Roku rejected ${command.label} (HTTP ${resp.code})", latencyMs = elapsed)
                }
            }
        }.getOrElse { err ->
            TvCommandResult(false, "Send failed: ${err.message ?: "network error"}")
        }
    }

    override suspend fun sendText(text: String): TvCommandResult = withContext(Dispatchers.IO) {
        if (text.isEmpty()) return@withContext TvCommandResult(false, "Enter text to send.")
        val start = System.currentTimeMillis()
        for (ch in text.take(120)) {
            val encoded = encodeLitChar(ch)
            val req = Request.Builder()
                .url("$baseUrl/keypress/Lit_$encoded")
                .post("".toRequestBody(null))
                .build()
            val ok = runCatching { client.newCall(req).execute().use { it.isSuccessful } }.getOrDefault(false)
            if (!ok) return@withContext TvCommandResult(false, "Failed while sending text to Roku.")
        }
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        TvCommandResult(true, "Typed ${text.length} chars on Roku", latencyMs = elapsed)
    }

    override suspend fun sendPointerMove(dx: Float, dy: Float): TvCommandResult =
        TvCommandResult(false, "Touchpad pointer is not supported on Roku ECP.", isUnsupported = true)

    override suspend fun sendPointerClick(): TvCommandResult = sendCommand(TvCommand.OK)

    override fun disconnect() {}

    companion object {
        fun rokuKeyFor(command: TvCommand): String? = when (command) {
            TvCommand.POWER, TvCommand.POWER_OFF -> "PowerOff"
            TvCommand.POWER_ON -> "PowerOn"
            TvCommand.VOLUME_UP -> "VolumeUp"
            TvCommand.VOLUME_DOWN -> "VolumeDown"
            TvCommand.MUTE -> "VolumeMute"
            TvCommand.CHANNEL_UP -> "ChannelUp"
            TvCommand.CHANNEL_DOWN -> "ChannelDown"
            TvCommand.UP -> "Up"
            TvCommand.DOWN -> "Down"
            TvCommand.LEFT -> "Left"
            TvCommand.RIGHT -> "Right"
            TvCommand.OK -> "Select"
            TvCommand.BACK -> "Back"
            TvCommand.HOME -> "Home"
            TvCommand.MENU -> "Info"
            TvCommand.INFO -> "Info"
            TvCommand.SOURCE -> "InputTuner"
            TvCommand.PLAY_PAUSE, TvCommand.PLAY, TvCommand.PAUSE -> "Play"
            TvCommand.REWIND -> "Rev"
            TvCommand.FAST_FORWARD -> "Fwd"
            TvCommand.NUM_0 -> "Lit_0"
            TvCommand.NUM_1 -> "Lit_1"
            TvCommand.NUM_2 -> "Lit_2"
            TvCommand.NUM_3 -> "Lit_3"
            TvCommand.NUM_4 -> "Lit_4"
            TvCommand.NUM_5 -> "Lit_5"
            TvCommand.NUM_6 -> "Lit_6"
            TvCommand.NUM_7 -> "Lit_7"
            TvCommand.NUM_8 -> "Lit_8"
            TvCommand.NUM_9 -> "Lit_9"
        }

        fun encodeLitChar(ch: Char): String =
            URLEncoder.encode(ch.toString(), "UTF-8").replace("+", "%20")
    }
}

/**
 * Samsung Tizen Smart TV WebSocket adapter (ws://{ip}:8001/api/v2/channels/samsung.remote.control).
 * Persists pairing token via onTokenIssued without ever logging the raw token.
 */
class SamsungTizenAdapter(
    private val client: OkHttpClient,
    private val profile: SavedTvProfile,
    private val savedToken: String?
) : WifiTvAdapter {
    private var ws: WebSocket? = null
    @Volatile
    private var connected: Boolean = false

    override suspend fun connect(
        onStateChanged: (TvConnectionState, String) -> Unit,
        onTokenIssued: (String) -> Unit
    ): TvCommandResult {
        disconnect()
        onStateChanged(TvConnectionState.CONNECTING, "Connecting to Samsung TV...")
        val encodedApp = Base64.encodeToString("A2Z TV Remote".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val port = if (profile.port > 0) profile.port else 8001
        val tokenParam = if (!savedToken.isNullOrBlank()) "&token=${URLEncoder.encode(savedToken, "UTF-8")}" else ""
        val url = "ws://${profile.hostIp}:$port/api/v2/channels/samsung.remote.control?name=$encodedApp$tokenParam"
        val deferred = CompletableDeferred<TvCommandResult>()
        val start = System.currentTimeMillis()

        ws = client.newWebSocket(
            Request.Builder().url(url).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    onStateChanged(TvConnectionState.PAIRING, "Approve A2Z TV Remote on your Samsung TV")
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val obj = runCatching { JSONObject(text) }.getOrNull() ?: return
                    val event = obj.optString("event")
                    if (event == "ms.channel.connect") {
                        val token = obj.optJSONObject("data")?.optString("token").orEmpty()
                        if (token.isNotBlank()) onTokenIssued(token)
                        connected = true
                        onStateChanged(TvConnectionState.CONNECTED, "Connected to ${profile.name}")
                        if (!deferred.isCompleted) {
                            deferred.complete(
                                TvCommandResult(true, "Connected to Samsung Tizen", latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L))
                            )
                        }
                    } else if (event == "ms.channel.unauthorized") {
                        onStateChanged(TvConnectionState.ERROR, "Denied on Samsung TV")
                        if (!deferred.isCompleted) {
                            deferred.complete(TvCommandResult(false, "TV denied remote access. Re-try and select Allow on screen.", requiresPairing = true))
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    connected = false
                    onStateChanged(TvConnectionState.ERROR, "Samsung TV disconnected")
                    if (!deferred.isCompleted) {
                        deferred.complete(TvCommandResult(false, "Samsung WebSocket error: ${t.message ?: "connection refused"}"))
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    connected = false
                }
            }
        )

        return withTimeoutOrNull(12_000L) { deferred.await() }
            ?: TvCommandResult(
                success = false,
                message = "Waiting for approval timed out. Look at your Samsung TV and tap Allow.",
                requiresPairing = true
            )
    }

    override suspend fun sendCommand(command: TvCommand): TvCommandResult {
        val socket = ws
        if (!connected || socket == null) {
            return TvCommandResult(false, "Samsung TV is not connected.", requiresPairing = true)
        }
        val key = samsungKeyFor(command)
            ?: return TvCommandResult(false, "${command.label} is not supported on Samsung Tizen.", isUnsupported = true)
        val start = System.currentTimeMillis()
        val ok = socket.send(buildKeyPayload(key))
        return TvCommandResult(ok, if (ok) "Sent ${command.label}" else "Failed to send ${command.label}", latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L))
    }

    override suspend fun sendText(text: String): TvCommandResult {
        val socket = ws
        if (!connected || socket == null) return TvCommandResult(false, "Samsung TV is not connected.")
        val b64 = Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val payload = JSONObject().apply {
            put("method", "ms.remote.control")
            put(
                "params",
                JSONObject().apply {
                    put("Cmd", b64)
                    put("DataOfCmd", "base64")
                    put("TypeOfRemote", "SendInputString")
                }
            )
        }.toString()
        val ok = socket.send(payload)
        return TvCommandResult(ok, if (ok) "Sent text to Samsung TV" else "Failed to send text")
    }

    override suspend fun sendPointerMove(dx: Float, dy: Float): TvCommandResult =
        TvCommandResult(false, "Use D-pad or Bluetooth mode for pointer movement on Samsung TV.", isUnsupported = true)

    override suspend fun sendPointerClick(): TvCommandResult = sendCommand(TvCommand.OK)

    override fun disconnect() {
        connected = false
        runCatching { ws?.close(1000, "closed") }
        ws = null
    }

    companion object {
        fun buildKeyPayload(key: String): String = JSONObject().apply {
            put("method", "ms.remote.control")
            put(
                "params",
                JSONObject().apply {
                    put("Cmd", "Click")
                    put("DataOfCmd", key)
                    put("Option", "false")
                    put("TypeOfRemote", "SendRemoteKey")
                }
            )
        }.toString()

        fun samsungKeyFor(command: TvCommand): String? = when (command) {
            TvCommand.POWER, TvCommand.POWER_OFF -> "KEY_POWER"
            TvCommand.POWER_ON -> "KEY_POWERON"
            TvCommand.VOLUME_UP -> "KEY_VOLUP"
            TvCommand.VOLUME_DOWN -> "KEY_VOLDOWN"
            TvCommand.MUTE -> "KEY_MUTE"
            TvCommand.CHANNEL_UP -> "KEY_CHUP"
            TvCommand.CHANNEL_DOWN -> "KEY_CHDOWN"
            TvCommand.UP -> "KEY_UP"
            TvCommand.DOWN -> "KEY_DOWN"
            TvCommand.LEFT -> "KEY_LEFT"
            TvCommand.RIGHT -> "KEY_RIGHT"
            TvCommand.OK -> "KEY_ENTER"
            TvCommand.BACK -> "KEY_RETURN"
            TvCommand.HOME -> "KEY_HOME"
            TvCommand.MENU -> "KEY_MENU"
            TvCommand.SOURCE -> "KEY_SOURCE"
            TvCommand.INFO -> "KEY_INFO"
            TvCommand.PLAY_PAUSE -> "KEY_PLAY"
            TvCommand.PLAY -> "KEY_PLAY"
            TvCommand.PAUSE -> "KEY_PAUSE"
            TvCommand.REWIND -> "KEY_REWIND"
            TvCommand.FAST_FORWARD -> "KEY_FF"
            TvCommand.NUM_0 -> "KEY_0"
            TvCommand.NUM_1 -> "KEY_1"
            TvCommand.NUM_2 -> "KEY_2"
            TvCommand.NUM_3 -> "KEY_3"
            TvCommand.NUM_4 -> "KEY_4"
            TvCommand.NUM_5 -> "KEY_5"
            TvCommand.NUM_6 -> "KEY_6"
            TvCommand.NUM_7 -> "KEY_7"
            TvCommand.NUM_8 -> "KEY_8"
            TvCommand.NUM_9 -> "KEY_9"
        }
    }
}

/**
 * LG webOS SSAP WebSocket adapter (ws://{ip}:3000) with client-key pairing,
 * IME text input, and optional pointer input socket for touchpad gestures.
 */
class LgWebOsAdapter(
    private val client: OkHttpClient,
    private val profile: SavedTvProfile,
    private val savedClientKey: String?
) : WifiTvAdapter {
    private var mainWs: WebSocket? = null
    private var pointerWs: WebSocket? = null
    private val msgCounter = AtomicInteger(1)
    @Volatile
    private var connected: Boolean = false

    override suspend fun connect(
        onStateChanged: (TvConnectionState, String) -> Unit,
        onTokenIssued: (String) -> Unit
    ): TvCommandResult {
        disconnect()
        onStateChanged(TvConnectionState.CONNECTING, "Connecting to LG webOS TV...")
        val url = "ws://${profile.hostIp}:${if (profile.port > 0) profile.port else 3000}"
        val deferred = CompletableDeferred<TvCommandResult>()
        val start = System.currentTimeMillis()

        mainWs = client.newWebSocket(
            Request.Builder().url(url).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    onStateChanged(TvConnectionState.PAIRING, "Approve pairing prompt on LG TV")
                    webSocket.send(buildRegisterPayload(savedClientKey))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val obj = runCatching { JSONObject(text) }.getOrNull() ?: return
                    val type = obj.optString("type")
                    val id = obj.optString("id")
                    if (type == "registered") {
                        val key = obj.optJSONObject("payload")?.optString("client-key").orEmpty()
                        if (key.isNotBlank()) onTokenIssued(key)
                        connected = true
                        onStateChanged(TvConnectionState.CONNECTED, "Connected to ${profile.name}")
                        requestPointerSocket(webSocket)
                        if (!deferred.isCompleted) {
                            deferred.complete(
                                TvCommandResult(true, "Connected to LG webOS", latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L))
                            )
                        }
                    } else if (id == "ptr_sock" && type == "response") {
                        val sockPath = obj.optJSONObject("payload")?.optString("socketPath").orEmpty()
                        if (sockPath.startsWith("ws://") || sockPath.startsWith("wss://")) {
                            connectPointerSocket(sockPath)
                        }
                    } else if (type == "error" && !deferred.isCompleted) {
                        val errMsg = obj.optString("error", "LG TV rejected pairing")
                        deferred.complete(TvCommandResult(false, errMsg, requiresPairing = true))
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    connected = false
                    onStateChanged(TvConnectionState.ERROR, "LG TV disconnected")
                    if (!deferred.isCompleted) {
                        deferred.complete(TvCommandResult(false, "LG webOS error: ${t.message ?: "connection refused"}"))
                    }
                }
            }
        )

        return withTimeoutOrNull(14_000L) { deferred.await() }
            ?: TvCommandResult(false, "Approve the prompt on your LG TV and try again.", requiresPairing = true)
    }

    private fun requestPointerSocket(ws: WebSocket) {
        val req = JSONObject().apply {
            put("id", "ptr_sock")
            put("type", "request")
            put("uri", "ssap://com.webos.service.networkinput/getPointerInputSocket")
        }.toString()
        ws.send(req)
    }

    private fun connectPointerSocket(socketUrl: String) {
        runCatching { pointerWs?.close(1000, "reconnect") }
        pointerWs = client.newWebSocket(
            Request.Builder().url(socketUrl).build(),
            object : WebSocketListener() {}
        )
    }

    override suspend fun sendCommand(command: TvCommand): TvCommandResult {
        val socket = mainWs
        if (!connected || socket == null) return TvCommandResult(false, "LG TV is not connected.", requiresPairing = true)
        val ptrBtn = pointerButtonNameFor(command)
        val ptr = pointerWs
        if (ptrBtn != null && ptr != null) {
            val ok = ptr.send("type:button\nname:$ptrBtn\n\n")
            if (ok) return TvCommandResult(true, "Sent ${command.label}")
        }
        val uri = ssapUriFor(command)
            ?: return TvCommandResult(false, "${command.label} requires LG pointer socket.", isUnsupported = true)
        val req = JSONObject().apply {
            put("id", "cmd_${msgCounter.incrementAndGet()}")
            put("type", "request")
            put("uri", uri)
        }.toString()
        val ok = socket.send(req)
        return TvCommandResult(ok, if (ok) "Sent ${command.label}" else "Failed to send ${command.label}")
    }

    override suspend fun sendText(text: String): TvCommandResult {
        val socket = mainWs
        if (!connected || socket == null) return TvCommandResult(false, "LG TV is not connected.")
        val req = JSONObject().apply {
            put("id", "txt_${msgCounter.incrementAndGet()}")
            put("type", "request")
            put("uri", "ssap://com.webos.service.ime/insertText")
            put("payload", JSONObject().apply {
                put("text", text)
                put("replace", 0)
            })
        }.toString()
        val ok = socket.send(req)
        return TvCommandResult(ok, if (ok) "Sent text to LG TV" else "Failed to send text")
    }

    override suspend fun sendPointerMove(dx: Float, dy: Float): TvCommandResult {
        val ptr = pointerWs ?: return TvCommandResult(false, "LG pointer socket not ready yet.", isUnsupported = true)
        val ix = dx.toInt().coerceIn(-80, 80)
        val iy = dy.toInt().coerceIn(-80, 80)
        val ok = ptr.send("type:move\ndx:$ix\ndy:$iy\ndown:0\n\n")
        return TvCommandResult(ok, if (ok) "Pointer moved" else "Pointer send failed")
    }

    override suspend fun sendPointerClick(): TvCommandResult {
        val ptr = pointerWs ?: return sendCommand(TvCommand.OK)
        val ok = ptr.send("type:click\n\n")
        return TvCommandResult(ok, if (ok) "Clicked" else "Click failed")
    }

    override fun disconnect() {
        connected = false
        runCatching { pointerWs?.close(1000, "closed") }
        runCatching { mainWs?.close(1000, "closed") }
        pointerWs = null
        mainWs = null
    }

    companion object {
        fun buildRegisterPayload(clientKey: String?): String = JSONObject().apply {
            put("type", "register")
            put("id", "register_0")
            put(
                "payload",
                JSONObject().apply {
                    put("pairingType", "PROMPT")
                    if (!clientKey.isNullOrBlank()) {
                        put("client-key", clientKey)
                    }
                    put(
                        "manifest",
                        JSONObject().apply {
                            put("manifestVersion", 1)
                            put("appVersion", "1.0.0")
                            put(
                                "permissions",
                                JSONArray(
                                    listOf(
                                        "CONTROL_AUDIO",
                                        "CONTROL_DISPLAY",
                                        "CONTROL_INPUT_JOYSTICK",
                                        "CONTROL_INPUT_MEDIA_PLAYBACK",
                                        "CONTROL_INPUT_TEXT",
                                        "CONTROL_INPUT_TV",
                                        "CONTROL_MOUSE_AND_KEYBOARD",
                                        "CONTROL_POWER",
                                        "READ_RUNNING_APPS"
                                    )
                                )
                            )
                        }
                    )
                }
            )
        }.toString()

        fun ssapUriFor(command: TvCommand): String? = when (command) {
            TvCommand.POWER, TvCommand.POWER_OFF -> "ssap://system/turnOff"
            TvCommand.VOLUME_UP -> "ssap://audio/volumeUp"
            TvCommand.VOLUME_DOWN -> "ssap://audio/volumeDown"
            TvCommand.MUTE -> "ssap://audio/setMute"
            TvCommand.CHANNEL_UP -> "ssap://tv/channelUp"
            TvCommand.CHANNEL_DOWN -> "ssap://tv/channelDown"
            TvCommand.PLAY_PAUSE, TvCommand.PLAY -> "ssap://media.controls/play"
            TvCommand.PAUSE -> "ssap://media.controls/pause"
            TvCommand.REWIND -> "ssap://media.controls/rewind"
            TvCommand.FAST_FORWARD -> "ssap://media.controls/fastForward"
            else -> null
        }

        fun pointerButtonNameFor(command: TvCommand): String? = when (command) {
            TvCommand.UP -> "UP"
            TvCommand.DOWN -> "DOWN"
            TvCommand.LEFT -> "LEFT"
            TvCommand.RIGHT -> "RIGHT"
            TvCommand.OK -> "ENTER"
            TvCommand.BACK -> "BACK"
            TvCommand.HOME -> "HOME"
            TvCommand.MENU -> "MENU"
            TvCommand.INFO -> "INFO"
            TvCommand.SOURCE -> "MENU"
            TvCommand.NUM_0 -> "0"
            TvCommand.NUM_1 -> "1"
            TvCommand.NUM_2 -> "2"
            TvCommand.NUM_3 -> "3"
            TvCommand.NUM_4 -> "4"
            TvCommand.NUM_5 -> "5"
            TvCommand.NUM_6 -> "6"
            TvCommand.NUM_7 -> "7"
            TvCommand.NUM_8 -> "8"
            TvCommand.NUM_9 -> "9"
            else -> null
        }
    }
}

/**
 * Sony Bravia SOAP IRCC adapter (http://{ip}/sony/ircc) with optional X-Auth-PSK header.
 */
class SonyBraviaAdapter(
    private val client: OkHttpClient,
    private val profile: SavedTvProfile,
    private val preSharedKey: String?
) : WifiTvAdapter {
    private val irccUrl = "http://${profile.hostIp}/sony/ircc"
    private val jsonMedia = "application/json".toMediaType()
    private val xmlMedia = "text/xml; charset=utf-8".toMediaType()

    override suspend fun connect(
        onStateChanged: (TvConnectionState, String) -> Unit,
        onTokenIssued: (String) -> Unit
    ): TvCommandResult = withContext(Dispatchers.IO) {
        onStateChanged(TvConnectionState.CONNECTING, "Connecting to Sony Bravia...")
        val body = """{"method":"getPowerStatus","params":[],"id":1,"version":"1.0"}""".toRequestBody(jsonMedia)
        val req = Request.Builder()
            .url("http://${profile.hostIp}/sony/system")
            .apply { if (!preSharedKey.isNullOrBlank()) header("X-Auth-PSK", preSharedKey) }
            .post(body)
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                when (resp.code) {
                    200 -> {
                        onStateChanged(TvConnectionState.CONNECTED, "Connected to ${profile.name}")
                        TvCommandResult(true, "Connected to Sony Bravia")
                    }
                    403 -> {
                        onStateChanged(TvConnectionState.ERROR, "Sony PSK required")
                        TvCommandResult(false, "Enter your Sony TV Pre-Shared Key (Settings → Network → IP Control).", requiresPairing = true)
                    }
                    else -> {
                        onStateChanged(TvConnectionState.ERROR, "Sony HTTP ${resp.code}")
                        TvCommandResult(false, "Sony TV returned HTTP ${resp.code}")
                    }
                }
            }
        }.getOrElse { err ->
            onStateChanged(TvConnectionState.ERROR, "Sony TV unreachable")
            TvCommandResult(false, "Sony Bravia unreachable: ${err.message ?: "network error"}")
        }
    }

    override suspend fun sendCommand(command: TvCommand): TvCommandResult = withContext(Dispatchers.IO) {
        val code = sonyIrccCodeFor(command)
            ?: return@withContext TvCommandResult(false, "${command.label} is not mapped for Sony IRCC.", isUnsupported = true)
        val envelope = """
            <?xml version="1.0"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:X_SendIRCC xmlns:u="urn:schemas-sony-com:service:IRCC:1">
                  <IRCCCode>$code</IRCCCode>
                </u:X_SendIRCC>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
        val req = Request.Builder()
            .url(irccUrl)
            .header("SOAPACTION", "\"urn:schemas-sony-com:service:IRCC:1#X_SendIRCC\"")
            .apply { if (!preSharedKey.isNullOrBlank()) header("X-Auth-PSK", preSharedKey) }
            .post(envelope.toRequestBody(xmlMedia))
            .build()
        val start = System.currentTimeMillis()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                if (resp.isSuccessful) {
                    TvCommandResult(true, "Sent ${command.label}", latencyMs = elapsed)
                } else {
                    TvCommandResult(false, "Sony rejected command (HTTP ${resp.code})", latencyMs = elapsed, requiresPairing = resp.code == 403)
                }
            }
        }.getOrElse { err ->
            TvCommandResult(false, "Sony send failed: ${err.message ?: "network error"}")
        }
    }

    override suspend fun sendText(text: String): TvCommandResult =
        TvCommandResult(false, "Text input is not supported over Sony IRCC.", isUnsupported = true)

    override suspend fun sendPointerMove(dx: Float, dy: Float): TvCommandResult =
        TvCommandResult(false, "Touchpad is not supported over Sony IRCC.", isUnsupported = true)

    override suspend fun sendPointerClick(): TvCommandResult = sendCommand(TvCommand.OK)
    override fun disconnect() {}

    companion object {
        fun sonyIrccCodeFor(command: TvCommand): String? = when (command) {
            TvCommand.POWER, TvCommand.POWER_OFF -> "AAAAAQAAAAEAAAAVAw=="
            TvCommand.POWER_ON -> "AAAAAQAAAAEAAAAuAw=="
            TvCommand.VOLUME_UP -> "AAAAAQAAAAEAAAASAw=="
            TvCommand.VOLUME_DOWN -> "AAAAAQAAAAEAAAATAw=="
            TvCommand.MUTE -> "AAAAAQAAAAEAAAAUAw=="
            TvCommand.CHANNEL_UP -> "AAAAAQAAAAEAAAAQAw=="
            TvCommand.CHANNEL_DOWN -> "AAAAAQAAAAEAAAARAw=="
            TvCommand.UP -> "AAAAAQAAAAEAAAB0Aw=="
            TvCommand.DOWN -> "AAAAAQAAAAEAAAB1Aw=="
            TvCommand.LEFT -> "AAAAAQAAAAEAAAA0Aw=="
            TvCommand.RIGHT -> "AAAAAQAAAAEAAAAzAw=="
            TvCommand.OK -> "AAAAAQAAAAEAAABlAw=="
            TvCommand.BACK -> "AAAAAgAAAJcAAAAjAw=="
            TvCommand.HOME -> "AAAAAQAAAAEAAABgAw=="
            TvCommand.MENU -> "AAAAAQAAAAEAAABgAw=="
            TvCommand.SOURCE -> "AAAAAQAAAAEAAAAlAw=="
            TvCommand.PLAY_PAUSE, TvCommand.PLAY -> "AAAAAgAAAJcAAAAaAw=="
            TvCommand.PAUSE -> "AAAAAgAAAJcAAAAZAw=="
            TvCommand.REWIND -> "AAAAAgAAAJcAAAAbAw=="
            TvCommand.FAST_FORWARD -> "AAAAAgAAAJcAAAAcAw=="
            TvCommand.NUM_0 -> "AAAAAQAAAAEAAAAJAw=="
            TvCommand.NUM_1 -> "AAAAAQAAAAEAAAAAAw=="
            TvCommand.NUM_2 -> "AAAAAQAAAAEAAAABAw=="
            TvCommand.NUM_3 -> "AAAAAQAAAAEAAAACAw=="
            TvCommand.NUM_4 -> "AAAAAQAAAAEAAAADAw=="
            TvCommand.NUM_5 -> "AAAAAQAAAAEAAAAEAw=="
            TvCommand.NUM_6 -> "AAAAAQAAAAEAAAAFAw=="
            TvCommand.NUM_7 -> "AAAAAQAAAAEAAAAGAw=="
            TvCommand.NUM_8 -> "AAAAAQAAAAEAAAAHAw=="
            TvCommand.NUM_9 -> "AAAAAQAAAAEAAAAIAw=="
            TvCommand.INFO -> "AAAAAQAAAAEAAAA6Aw=="
        }
    }
}

/**
 * Xiaomi Mi TV local HTTP controller (port 6095).
 */
class XiaomiMiTvAdapter(
    private val client: OkHttpClient,
    private val profile: SavedTvProfile
) : WifiTvAdapter {
    private val baseUrl = "http://${profile.hostIp}:${if (profile.port > 0) profile.port else 6095}"

    override suspend fun connect(
        onStateChanged: (TvConnectionState, String) -> Unit,
        onTokenIssued: (String) -> Unit
    ): TvCommandResult = withContext(Dispatchers.IO) {
        val reachable = runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(profile.hostIp, 6095), 900)
                true
            }
        }.getOrDefault(false)
        if (reachable) {
            onStateChanged(TvConnectionState.CONNECTED, "Connected to ${profile.name}")
            TvCommandResult(true, "Connected to Xiaomi Mi TV")
        } else {
            onStateChanged(TvConnectionState.ERROR, "Mi TV port 6095 unreachable")
            TvCommandResult(false, "Mi TV HTTP control is unreachable.")
        }
    }

    override suspend fun sendCommand(command: TvCommand): TvCommandResult = withContext(Dispatchers.IO) {
        val key = when (command) {
            TvCommand.POWER, TvCommand.POWER_OFF -> "power"
            TvCommand.VOLUME_UP -> "volumeup"
            TvCommand.VOLUME_DOWN -> "volumedown"
            TvCommand.UP -> "up"
            TvCommand.DOWN -> "down"
            TvCommand.LEFT -> "left"
            TvCommand.RIGHT -> "right"
            TvCommand.OK -> "enter"
            TvCommand.BACK -> "back"
            TvCommand.HOME -> "home"
            TvCommand.MENU -> "menu"
            else -> return@withContext TvCommandResult(false, "${command.label} is not supported on Mi TV HTTP.", isUnsupported = true)
        }
        val req = Request.Builder().url("$baseUrl/controller?action=keyevent&keycode=$key").get().build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) TvCommandResult(true, "Sent ${command.label}")
                else TvCommandResult(false, "Mi TV returned HTTP ${resp.code}")
            }
        }.getOrElse { err ->
            TvCommandResult(false, "Mi TV error: ${err.message ?: "network error"}")
        }
    }

    override suspend fun sendText(text: String): TvCommandResult =
        TvCommandResult(false, "Text input is not supported over Mi TV HTTP.", isUnsupported = true)

    override suspend fun sendPointerMove(dx: Float, dy: Float): TvCommandResult =
        TvCommandResult(false, "Touchpad is not supported over Mi TV HTTP.", isUnsupported = true)

    override suspend fun sendPointerClick(): TvCommandResult = sendCommand(TvCommand.OK)
    override fun disconnect() {}
}

/**
 * Honest adapter for protocols requiring TLS certificate pairing or vendor drivers
 * (Android TV Remote v2, Fire TV, Hisense VIDAA).
 */
class UnverifiedSmartTvAdapter(
    private val profile: SavedTvProfile
) : WifiTvAdapter {
    private val guidance: String = when (profile.protocol) {
        TvProtocol.WIFI_ANDROID_TV ->
            "Android TV / Google TV was detected on ${profile.hostIp}, which requires TLS certificate pairing. Pair your TV under the Bluetooth tab for instant full remote, touchpad, and keyboard control."
        TvProtocol.WIFI_FIRE_TV ->
            "Amazon Fire TV requires ADB or Bluetooth pairing. Pair your Fire TV under Bluetooth for direct remote control."
        TvProtocol.WIFI_HISENSE_VIDAA ->
            "Hisense / VIDAA requires encrypted MQTT pairing. Use IR blaster or Bluetooth HID for direct control."
        else -> "This TV protocol is not yet supported directly over Wi-Fi."
    }

    override suspend fun connect(
        onStateChanged: (TvConnectionState, String) -> Unit,
        onTokenIssued: (String) -> Unit
    ): TvCommandResult {
        onStateChanged(TvConnectionState.UNSUPPORTED, guidance)
        return TvCommandResult(false, guidance, isUnsupported = true)
    }

    override suspend fun sendCommand(command: TvCommand): TvCommandResult =
        TvCommandResult(false, guidance, isUnsupported = true)

    override suspend fun sendText(text: String): TvCommandResult =
        TvCommandResult(false, guidance, isUnsupported = true)

    override suspend fun sendPointerMove(dx: Float, dy: Float): TvCommandResult =
        TvCommandResult(false, guidance, isUnsupported = true)

    override suspend fun sendPointerClick(): TvCommandResult =
        TvCommandResult(false, guidance, isUnsupported = true)

    override fun disconnect() {}
}
