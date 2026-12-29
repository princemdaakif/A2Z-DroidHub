package com.example.feature.tvremote.adb

import android.net.Network
import com.example.feature.tvremote.SavedTvProfile
import com.example.feature.tvremote.TvCommand
import com.example.feature.tvremote.TvCommandResult
import com.example.feature.tvremote.TvConnectionState
import com.example.feature.tvremote.TvDeepLinkRequest
import com.example.feature.tvremote.TvQuickApp
import com.example.feature.tvremote.wifi.AndroidTvRemoteV2Adapter
import com.example.feature.tvremote.wifi.TvDeepLinkResolver
import com.example.feature.tvremote.wifi.WifiTvAdapter

/**
 * Controls Google TV, Android TV, Fire TV, Xiaomi TV, and XGIMI over Wi-Fi ADB
 * (port 5555 TCP or Android 11+ Wireless Debugging TLS) with zero Bluetooth required.
 */
class WifiAdbAdapter(
    private val adbClient: WifiAdbClient,
    private val profile: SavedTvProfile,
    private val wifiNetwork: Network?
) : WifiTvAdapter {

    override suspend fun connect(
        onStateChanged: (TvConnectionState, String) -> Unit,
        onTokenIssued: (String) -> Unit
    ): TvCommandResult {
        onStateChanged(TvConnectionState.CONNECTING, "Connecting to ${profile.name} over Wi-Fi ADB...")
        val useTls = profile.useAdbTls && profile.adbTlsPort > 0
        val targetPort = when {
            useTls -> profile.adbTlsPort
            profile.adbPort > 0 -> profile.adbPort
            profile.port > 0 -> profile.port
            else -> WifiAdbClient.DEFAULT_ADB_PORT
        }
        val res = adbClient.connect(
            host = profile.hostIp,
            port = targetPort,
            useTls = useTls,
            wifiNetwork = wifiNetwork
        )
        return if (res.success) {
            onStateChanged(TvConnectionState.CONNECTED, "Connected via Wi-Fi ADB (${profile.hostIp})")
            TvCommandResult(true, res.message, latencyMs = 15L)
        } else {
            val state = if (res.awaitingTvPrompt || res.needsTlsPairing) {
                TvConnectionState.PAIRING
            } else {
                TvConnectionState.ERROR
            }
            onStateChanged(state, res.message)
            TvCommandResult(false, res.message, requiresPairing = res.awaitingTvPrompt || res.needsTlsPairing)
        }
    }

    override suspend fun sendCommand(command: TvCommand): TvCommandResult {
        val keyCode = AndroidTvRemoteV2Adapter.androidKeyCodeFor(command)
            ?: return TvCommandResult(false, "${command.label} is not supported", isUnsupported = true)
        val start = System.currentTimeMillis()
        val res = adbClient.sendKeyEvent(keyCode)
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        return if (res.isSuccess) {
            TvCommandResult(true, "Sent ${command.label}", latencyMs = elapsed)
        } else {
            TvCommandResult(false, res.exceptionOrNull()?.message ?: "Reconnecting TV over Wi-Fi...", latencyMs = elapsed)
        }
    }

    override suspend fun sendText(text: String): TvCommandResult {
        if (text.isBlank()) return TvCommandResult(false, "Enter text to send.")
        val start = System.currentTimeMillis()
        val res = adbClient.sendInputText(text)
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        return if (res.isSuccess) {
            TvCommandResult(true, "Typed text on TV", latencyMs = elapsed)
        } else {
            TvCommandResult(false, res.exceptionOrNull()?.message ?: "Text input failed", latencyMs = elapsed)
        }
    }

    override suspend fun sendPointerMove(dx: Float, dy: Float): TvCommandResult =
        TvCommandResult(false, "Use D-pad navigation over Wi-Fi ADB.", isUnsupported = true)

    override suspend fun sendPointerClick(): TvCommandResult = sendCommand(TvCommand.OK)

    override suspend fun launchApp(app: TvQuickApp): TvCommandResult =
        launchDeepLink(TvDeepLinkRequest(app))

    override suspend fun launchDeepLink(request: TvDeepLinkRequest): TvCommandResult {
        val start = System.currentTimeMillis()
        val res = if (request.contentTarget.isNotBlank()) {
            val uri = TvDeepLinkResolver.androidTvDeepUri(request.app, request.contentTarget).replace("'", "")
            adbClient.runShell("am start -a android.intent.action.VIEW -d '$uri'", timeoutMs = 8_000L)
        } else {
            val pkg = tvPackageFor(request.app)
            if (pkg != null) {
                adbClient.runShell(
                    "monkey -p $pkg -c android.intent.category.LEANBACK_LAUNCHER 1 || monkey -p $pkg -c android.intent.category.LAUNCHER 1",
                    timeoutMs = 8_000L
                )
            } else {
                val uri = request.app.androidTvUri.replace("'", "")
                adbClient.runShell("am start -a android.intent.action.VIEW -d '$uri'", timeoutMs = 8_000L)
            }
        }
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        return if (res.isSuccess) {
            TvCommandResult(true, "Opening ${request.app.displayName} on TV", latencyMs = elapsed)
        } else {
            TvCommandResult(false, res.exceptionOrNull()?.message ?: "App launch failed", latencyMs = elapsed)
        }
    }

    override fun disconnect() {
        adbClient.disconnect()
    }

    companion object {
        fun tvPackageFor(app: TvQuickApp): String? = when (app) {
            TvQuickApp.YOUTUBE -> "com.google.android.youtube.tv"
            TvQuickApp.NETFLIX -> "com.netflix.ninja"
            TvQuickApp.PRIME_VIDEO -> "com.amazon.amazonvideo.livingroom"
            TvQuickApp.DISNEY_PLUS -> "com.disney.disneyplus"
            TvQuickApp.SPOTIFY -> "com.spotify.tv.android"
            TvQuickApp.APPLE_TV -> "com.apple.atve.androidtv.appletv"
            TvQuickApp.PLEX -> "com.plexapp.android"
            TvQuickApp.BROWSER -> null
        }
    }
}
