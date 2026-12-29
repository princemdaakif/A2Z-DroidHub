package com.example.feature.tvremote.wifi

import com.example.feature.tvremote.SavedTvProfile
import com.example.feature.tvremote.TvCommand
import com.example.feature.tvremote.TvCommandResult
import com.example.feature.tvremote.TvConnectionState
import com.example.feature.tvremote.TvDeepLinkRequest
import com.example.feature.tvremote.TvProtocol
import com.example.feature.tvremote.TvQuickApp
import com.example.feature.tvremote.adb.WifiAdbAdapter
import com.example.feature.tvremote.adb.WifiAdbClient
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Priority 2 Wi-Fi Smart TV engine coordinating active protocol adapter lifecycle,
 * Wi-Fi network binding, reconnect, app launch, pairing PIN, and clean teardown.
 */
@Singleton
class WifiTvEngine @Inject constructor(
    private val discoveryEngine: TvDiscoveryEngine,
    private val wifiAdbClient: WifiAdbClient
) {
    private var activeAdapter: WifiTvAdapter? = null
    private var activeProfileId: String? = null

    suspend fun connect(
        profile: SavedTvProfile,
        savedToken: String?,
        onStateChanged: (TvConnectionState, String) -> Unit,
        onTokenIssued: (String) -> Unit
    ): TvCommandResult {
        disconnect()
        if (!TvDiscoveryEngine.isPrivateLanIp(profile.hostIp)) {
            onStateChanged(TvConnectionState.ERROR, "Invalid local TV IP address.")
            return TvCommandResult(false, "Please use a private local Wi-Fi IP address (e.g. 192.168.x.x).")
        }
        val wifiNet = discoveryEngine.getActiveWifiNetwork()
        val client = OkHttpClient.Builder()
            .apply { wifiNet?.socketFactory?.let { socketFactory(it) } }
            .connectTimeout(3500L, TimeUnit.MILLISECONDS)
            .readTimeout(15_000L, TimeUnit.MILLISECONDS)
            .writeTimeout(3500L, TimeUnit.MILLISECONDS)
            .pingInterval(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        val adapter = when (profile.protocol) {
            TvProtocol.WIFI_ROKU_ECP -> RokuEcpAdapter(client, profile)
            TvProtocol.WIFI_SAMSUNG_TIZEN -> SamsungTizenAdapter(client, profile, savedToken)
            TvProtocol.WIFI_LG_WEBOS -> LgWebOsAdapter(client, profile, savedToken)
            TvProtocol.WIFI_SONY_BRAVIA -> SonyBraviaAdapter(client, profile, savedToken)
            TvProtocol.WIFI_XIAOMI_MITV -> XiaomiMiTvAdapter(client, profile)
            TvProtocol.WIFI_ANDROID_TV -> AndroidTvRemoteV2Adapter(profile, savedToken, wifiNet?.socketFactory)
            TvProtocol.WIFI_ADB, TvProtocol.WIFI_FIRE_TV -> WifiAdbAdapter(wifiAdbClient, profile, wifiNet)
            else -> UnverifiedSmartTvAdapter(profile)
        }
        activeAdapter = adapter
        activeProfileId = profile.id
        return adapter.connect(onStateChanged, onTokenIssued)
    }

    suspend fun submitPairingPin(pin: String): TvCommandResult {
        val adapter = activeAdapter
            ?: return TvCommandResult(false, "Start pairing first by tapping Reconnect.")
        return adapter.submitPairingPin(pin)
    }

    suspend fun launchApp(app: TvQuickApp): TvCommandResult {
        val adapter = activeAdapter
            ?: return TvCommandResult(false, "Connect to your Smart TV first.", requiresPairing = true)
        return adapter.launchApp(app)
    }

    suspend fun launchDeepLink(request: TvDeepLinkRequest): TvCommandResult {
        val adapter = activeAdapter
            ?: return TvCommandResult(false, "Connect to your Smart TV first.", requiresPairing = true)
        return adapter.launchDeepLink(request)
    }

    fun getVerifiedCertFingerprint(): String? = activeAdapter?.getVerifiedCertFingerprint()

    suspend fun sendCommand(command: TvCommand): TvCommandResult {
        val adapter = activeAdapter
            ?: return TvCommandResult(false, "Wi-Fi TV is not connected.", requiresPairing = true)
        return adapter.sendCommand(command)
    }

    suspend fun sendText(text: String): TvCommandResult {
        val adapter = activeAdapter
            ?: return TvCommandResult(false, "Wi-Fi TV is not connected.")
        return adapter.sendText(text)
    }

    suspend fun sendPointerMove(dx: Float, dy: Float): TvCommandResult {
        val adapter = activeAdapter
            ?: return TvCommandResult(false, "Wi-Fi TV is not connected.")
        return adapter.sendPointerMove(dx, dy)
    }

    suspend fun sendPointerClick(): TvCommandResult {
        val adapter = activeAdapter
            ?: return TvCommandResult(false, "Wi-Fi TV is not connected.")
        return adapter.sendPointerClick()
    }

    fun isConnectedTo(profileId: String): Boolean = activeAdapter != null && activeProfileId == profileId

    fun disconnect() {
        activeAdapter?.disconnect()
        activeAdapter = null
        activeProfileId = null
    }
}
