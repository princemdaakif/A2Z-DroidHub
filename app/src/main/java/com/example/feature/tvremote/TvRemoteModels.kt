package com.example.feature.tvremote

import androidx.compose.runtime.Immutable

enum class TvTransport(val label: String, val priority: Int) {
    IR("IR Blaster", 1),
    WIFI("Wi-Fi", 2),
    BLUETOOTH("Bluetooth", 3)
}

enum class TvProtocol(
    val displayName: String,
    val transport: TvTransport,
    val supportsText: Boolean = false,
    val supportsTouchpad: Boolean = false,
    val supportsPowerOn: Boolean = false
) {
    IR_NEC("IR (NEC 38kHz)", TvTransport.IR, supportsPowerOn = true),
    IR_SAMSUNG("IR (Samsung32)", TvTransport.IR, supportsPowerOn = true),
    IR_SONY_SIRC("IR (Sony SIRC)", TvTransport.IR, supportsPowerOn = true),
    IR_RC5("IR (Philips RC5)", TvTransport.IR, supportsPowerOn = true),
    IR_RC6("IR (RC6)", TvTransport.IR, supportsPowerOn = true),
    WIFI_ROKU_ECP("Roku ECP", TvTransport.WIFI, supportsText = true, supportsPowerOn = false),
    WIFI_SAMSUNG_TIZEN("Samsung Tizen WS", TvTransport.WIFI, supportsText = true, supportsPowerOn = false),
    WIFI_LG_WEBOS("LG webOS SSAP", TvTransport.WIFI, supportsText = true, supportsTouchpad = true, supportsPowerOn = false),
    WIFI_SONY_BRAVIA("Sony Bravia IRCC", TvTransport.WIFI, supportsText = false, supportsPowerOn = true),
    WIFI_XIAOMI_MITV("Xiaomi Mi TV HTTP", TvTransport.WIFI, supportsText = false, supportsPowerOn = false),
    WIFI_ANDROID_TV("Android / Google TV v2", TvTransport.WIFI, supportsText = false, supportsPowerOn = true),
    WIFI_ADB("Wi-Fi ADB TV", TvTransport.WIFI, supportsText = true, supportsPowerOn = true),
    WIFI_HISENSE_VIDAA("Hisense / VIDAA", TvTransport.WIFI, supportsText = false, supportsPowerOn = false),
    WIFI_FIRE_TV("Amazon Fire TV (Wi-Fi)", TvTransport.WIFI, supportsText = true, supportsPowerOn = true),
    WIFI_UNKNOWN("Smart TV (Unverified)", TvTransport.WIFI, supportsText = false, supportsPowerOn = false),
    BT_HID("Bluetooth HID Remote", TvTransport.BLUETOOTH, supportsText = true, supportsTouchpad = true, supportsPowerOn = false);

    val supportsAppLaunch: Boolean
        get() = this == WIFI_ROKU_ECP ||
            this == WIFI_SAMSUNG_TIZEN ||
            this == WIFI_LG_WEBOS ||
            this == WIFI_SONY_BRAVIA ||
            this == WIFI_ANDROID_TV ||
            this == WIFI_ADB ||
            this == WIFI_FIRE_TV
}

enum class TvQuickApp(
    val displayName: String,
    val accentHex: Long,
    val rokuId: String,
    val samsungId: String,
    val lgId: String,
    val sonyUri: String,
    val androidTvUri: String
) {
    YOUTUBE(
        displayName = "YouTube",
        accentHex = 0xFFFF0033,
        rokuId = "837",
        samsungId = "111299001912",
        lgId = "youtube.leanback.v4",
        sonyUri = "com.sony.dtv.com.google.android.youtube.tv.com.google.android.apps.youtube.tv.activity.ShellActivity",
        androidTvUri = "https://www.youtube.com"
    ),
    NETFLIX(
        displayName = "Netflix",
        accentHex = 0xFFE50914,
        rokuId = "12",
        samsungId = "3201907018807",
        lgId = "netflix",
        sonyUri = "com.sony.dtv.com.netflix.ninja.com.netflix.ninja.MainActivity",
        androidTvUri = "https://www.netflix.com/title"
    ),
    PRIME_VIDEO(
        displayName = "Prime",
        accentHex = 0xFF00A8E1,
        rokuId = "13",
        samsungId = "3201910019365",
        lgId = "amazon",
        sonyUri = "com.sony.dtv.com.amazon.amazonvideo.livingroom.com.amazon.ignition.IgnitionActivity",
        androidTvUri = "https://app.primevideo.com"
    ),
    DISNEY_PLUS(
        displayName = "Disney+",
        accentHex = 0xFF1E40AF,
        rokuId = "291097",
        samsungId = "3201901017640",
        lgId = "com.disney.disneyplus-prod",
        sonyUri = "com.sony.dtv.com.disney.disneyplus.com.bamtechmedia.dominguez.main.MainActivity",
        androidTvUri = "https://www.disneyplus.com"
    ),
    SPOTIFY(
        displayName = "Spotify",
        accentHex = 0xFF1DB954,
        rokuId = "22297",
        samsungId = "3201606009684",
        lgId = "spotify-beehive",
        sonyUri = "com.sony.dtv.com.spotify.tv.android.com.spotify.tv.android.SpotifyTVActivity",
        androidTvUri = "https://open.spotify.com"
    ),
    APPLE_TV(
        displayName = "Apple TV",
        accentHex = 0xFF9CA3AF,
        rokuId = "551012",
        samsungId = "3201807016597",
        lgId = "com.apple.appletv",
        sonyUri = "com.sony.dtv.com.apple.atve.sony.appletv.MainActivity",
        androidTvUri = "https://tv.apple.com"
    ),
    PLEX(
        displayName = "Plex",
        accentHex = 0xFFE5A00D,
        rokuId = "13535",
        samsungId = "3201512006963",
        lgId = "cdp-30",
        sonyUri = "com.sony.dtv.com.plexapp.android.com.plexapp.plex.activities.SplashActivity",
        androidTvUri = "plex://"
    ),
    BROWSER(
        displayName = "Browser",
        accentHex = 0xFF38BDF8,
        rokuId = "",
        samsungId = "org.tizen.browser",
        lgId = "com.webos.app.browser",
        sonyUri = "com.sony.dtv.com.opera.sdk.example.com.opera.sdk.example.OperaBrowserActivity",
        androidTvUri = "https://www.google.com"
    )
}

enum class IrWizardStep {
    CONFIGURE,
    CYCLING,
    VERIFY
}

enum class IrCyclePace(val label: String, val intervalMs: Long) {
    FAST("Fast", 1200L),
    NORMAL("Normal", 1900L),
    SLOW("Slow", 2800L)
}

data class TvDeepLinkRequest(
    val app: TvQuickApp,
    val contentTarget: String = ""
)

enum class TvBrand(val displayName: String, val irProtocol: TvProtocol) {
    SAMSUNG("Samsung", TvProtocol.IR_SAMSUNG),
    LG("LG", TvProtocol.IR_NEC),
    SONY("Sony", TvProtocol.IR_SONY_SIRC),
    TCL("TCL", TvProtocol.IR_NEC),
    HISENSE("Hisense", TvProtocol.IR_NEC),
    XIAOMI("Xiaomi / Mi TV", TvProtocol.IR_NEC),
    PANASONIC("Panasonic", TvProtocol.IR_NEC),
    TOSHIBA("Toshiba", TvProtocol.IR_NEC),
    PHILIPS("Philips", TvProtocol.IR_RC5),
    SHARP("Sharp", TvProtocol.IR_NEC),
    VIZIO("Vizio", TvProtocol.IR_NEC),
    ROKU("Roku TV", TvProtocol.IR_NEC),
    ONEPLUS("OnePlus TV", TvProtocol.IR_NEC),
    REALME("Realme TV", TvProtocol.IR_NEC),
    VU("Vu TV", TvProtocol.IR_NEC),
    HAIER("Haier", TvProtocol.IR_NEC),
    SANSUI("Sansui", TvProtocol.IR_NEC),
    ONIDA("Onida", TvProtocol.IR_NEC),
    VIDEOCON("Videocon", TvProtocol.IR_NEC),
    GENERIC_NEC("Other (NEC Generic)", TvProtocol.IR_NEC)
}

enum class TvCommand(val label: String) {
    POWER("Power"),
    POWER_ON("Power On"),
    POWER_OFF("Power Off"),
    VOLUME_UP("Volume +"),
    VOLUME_DOWN("Volume -"),
    MUTE("Mute"),
    CHANNEL_UP("Channel +"),
    CHANNEL_DOWN("Channel -"),
    UP("Up"),
    DOWN("Down"),
    LEFT("Left"),
    RIGHT("Right"),
    OK("OK"),
    BACK("Back"),
    HOME("Home"),
    MENU("Menu"),
    SOURCE("Source"),
    INFO("Info"),
    PLAY_PAUSE("Play/Pause"),
    PLAY("Play"),
    PAUSE("Pause"),
    REWIND("Rewind"),
    FAST_FORWARD("Forward"),
    NUM_0("0"),
    NUM_1("1"),
    NUM_2("2"),
    NUM_3("3"),
    NUM_4("4"),
    NUM_5("5"),
    NUM_6("6"),
    NUM_7("7"),
    NUM_8("8"),
    NUM_9("9")
}

enum class TvConnectionState(val label: String) {
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting..."),
    PAIRING("Approve on TV..."),
    CONNECTED("Connected"),
    READY_IR("IR Ready"),
    UNSUPPORTED("Pairing / Driver Needed"),
    ERROR("Connection Error")
}

enum class TvRemoteTab(val title: String) {
    REMOTE("Remote"),
    HUB("TV Hub"),
    MONITOR("Monitor"),
    FILES("Files"),
    TWEAKS("Tweaks"),
    TOOLS("Tools"),
    SCAN("Add TV"),
    TEST("Test"),
    SAVED("TVs")
}

@Immutable
data class TvCapabilities(
    val power: Boolean = true,
    val volume: Boolean = true,
    val channel: Boolean = true,
    val dpad: Boolean = true,
    val media: Boolean = true,
    val keypad: Boolean = true,
    val sourceInput: Boolean = true,
    val touchpad: Boolean = false,
    val textInput: Boolean = false,
    val voiceInput: Boolean = false
)

@Immutable
data class IrHardwareStatus(
    val hasBuiltInIr: Boolean = false,
    val carrierRangesLabel: String = "",
    val externalUsbIrDevices: List<String> = emptyList()
) {
    val hasAnyDetectedIrHardware: Boolean
        get() = hasBuiltInIr || externalUsbIrDevices.isNotEmpty()
}

@Immutable
data class TvDeviceCandidate(
    val id: String,
    val name: String,
    val brand: TvBrand,
    val transport: TvTransport,
    val protocol: TvProtocol,
    val hostIp: String = "",
    val port: Int = 0,
    val btAddress: String = "",
    val modelHint: String = "",
    val codeSetIndex: Int = 0,
    val isVerifiedInteractive: Boolean = true,
    val note: String = "",
    val adbPort: Int = 5555,
    val adbTlsPort: Int = 0,
    val adbPairingPort: Int = 0,
    val useAdbTls: Boolean = false
)

@Immutable
data class SavedTvProfile(
    val id: String,
    val name: String,
    val brand: TvBrand,
    val transport: TvTransport,
    val protocol: TvProtocol,
    val hostIp: String = "",
    val port: Int = 0,
    val btAddress: String = "",
    val codeSetIndex: Int = 0,
    val lastConnectedMs: Long = 0L,
    val hasPairingToken: Boolean = false,
    val supportsText: Boolean = protocol.supportsText,
    val supportsTouchpad: Boolean = protocol.supportsTouchpad,
    val modelHint: String = "",
    val adbPort: Int = 5555,
    val adbTlsPort: Int = 0,
    val adbPairingPort: Int = 0,
    val useAdbTls: Boolean = false
)

@Immutable
data class TvAppShortcut(
    val packageName: String,
    val label: String,
    val accentHex: Long = 0xFF38BDF8L
)

data class TvCommandResult(
    val success: Boolean,
    val message: String,
    val latencyMs: Long = 0L,
    val requiresPairing: Boolean = false,
    val isUnsupported: Boolean = false
)

@Immutable
data class TvRemoteUiState(
    val activeTab: TvRemoteTab = TvRemoteTab.SCAN,
    val irHardware: IrHardwareStatus = IrHardwareStatus(),
    val isScanning: Boolean = false,
    val discoveredDevices: List<TvDeviceCandidate> = emptyList(),
    val savedProfiles: List<SavedTvProfile> = emptyList(),
    val activeProfile: SavedTvProfile? = null,
    val pendingTestCandidate: TvDeviceCandidate? = null,
    val connectionState: TvConnectionState = TvConnectionState.DISCONNECTED,
    val statusMessage: String = "Keep your phone and TV on the same Wi-Fi.",
    val lastCommandFeedback: String? = null,
    val lastCommandOk: Boolean = true,
    val lastLatencyMs: Long? = null,
    val capabilities: TvCapabilities = TvCapabilities(),
    val selectedIrBrand: TvBrand = TvBrand.SAMSUNG,
    val selectedIrCodeSet: Int = 0,
    val manualIpInput: String = "",
    val sonyPskInput: String = "",
    val textInputBuffer: String = "",
    val showKeypadSheet: Boolean = false,
    val showTouchpadSheet: Boolean = false,
    val showKeyboardSheet: Boolean = false,
    val isWifiConnected: Boolean = false,
    val isBluetoothAvailable: Boolean = false,
    val isBluetoothPermissionMissing: Boolean = false,
    val isSendingCommand: Boolean = false,
    val testResults: Map<TvCommand, Boolean> = emptyMap(),
    val needsPairingPin: Boolean = false,
    val pairingPinInput: String = "",
    val certFingerprintShort: String? = null,
    val isCertVerified: Boolean = false,
    val autoReconnectStatus: String? = null,
    val showDeepLinkPanel: Boolean = false,
    val deepLinkApp: TvQuickApp = TvQuickApp.YOUTUBE,
    val deepLinkInput: String = "",
    val isIrCycling: Boolean = false,
    val irWizardStep: IrWizardStep = IrWizardStep.CONFIGURE,
    val irCyclePaused: Boolean = false,
    val irCyclePace: IrCyclePace = IrCyclePace.NORMAL,
    val irCycleBrandFilter: TvBrand? = null,
    val irCycleIndex: Int = 0,
    val irCycleTotal: Int = 0,
    val irCycleLabel: String = "",
    val irCycleCommand: TvCommand = TvCommand.VOLUME_UP,
    val irWizardVerifyResults: Map<TvCommand, Boolean> = emptyMap(),
    val irWizardCustomName: String = "",
    // Guided Add your TV Wi-Fi onboarding
    val selectedTvPlatform: com.example.feature.tvremote.companion.TvPlatformType = com.example.feature.tvremote.companion.TvPlatformType.GOOGLE_TV,
    val step1DevUnlocked: Boolean = false,
    val step2DebuggingOn: Boolean = false,
    val expandedGuideStep: Int = 0,
    val showAddByIpDialog: Boolean = false,
    val showCantFindHelpDialog: Boolean = false,
    val showAdbPairDialog: Boolean = false,
    val adbPairHost: String = "",
    val adbPairPortInput: String = "",
    val adbPairCodeInput: String = "",
    val isAdbPairing: Boolean = false,
    // Wi-Fi ADB TV Companion (Cleaner, Sideload, Cast, Shortcuts, Screen Mirror)
    val isAdbConnected: Boolean = false,
    val adbConnecting: Boolean = false,
    val adbAwaitingTvApproval: Boolean = false,
    val adbTargetLabel: String = "",
    val tvDeviceSummary: String = "",
    val activeToolsSubTab: com.example.feature.tvremote.companion.TvToolsSubTab = com.example.feature.tvremote.companion.TvToolsSubTab.CLEAN,
    val tvPackages: List<com.example.feature.tvremote.companion.TvInstalledPackage> = emptyList(),
    val launchableTvApps: List<TvAppShortcut> = emptyList(),
    val pinnedTvShortcuts: List<TvAppShortcut> = emptyList(),
    val showAddShortcutSheet: Boolean = false,
    val shortcutSearchQuery: String = "",
    val showScreenMirrorSheet: Boolean = false,
    val isScreenMirrorActive: Boolean = false,
    val screenMirrorUrl: String? = null,
    val isLoadingTvPackages: Boolean = false,
    val tvPackageSearch: String = "",
    val tvPackageFilter: com.example.feature.tvremote.companion.TvPackageFilter = com.example.feature.tvremote.companion.TvPackageFilter.ADS_AND_JUNK,
    val busyPackageName: String? = null,
    val sideloadProgress: Float = 0f,
    val sideloadStatus: String? = null,
    val isSideloading: Boolean = false,
    val localApkChoices: List<com.example.feature.tvremote.companion.LocalApkChoice> = emptyList(),
    val castUrlInput: String = "",
    val castStatus: String? = null,
    val isCastingActive: Boolean = false,
    val castHostedLabel: String? = null,
    // First-Time Welcome Onboarding Guide (100% A2Z TV Hub styling)
    val hasCompletedOnboarding: Boolean = true,
    val showWelcomeOnboarding: Boolean = false,
    // Connected TV Overview Hub, Advanced Monitor, Interactive ADB Shell, File Manager & Tweaks
    val systemSnapshot: com.example.feature.tvremote.companion.TvSystemSnapshot = com.example.feature.tvremote.companion.TvSystemSnapshot(),
    val cpuHistory: List<Float> = emptyList(),
    val memHistory: List<Float> = emptyList(),
    val netHistoryKbps: List<Float> = emptyList(),
    val isLoadingTelemetry: Boolean = false,
    val monitorSubTab: com.example.feature.tvremote.companion.TvMonitorSubTab = com.example.feature.tvremote.companion.TvMonitorSubTab.THIS_TV,
    val showAdbShellDialog: Boolean = false,
    val shellCommandInput: String = "",
    val shellOutputLines: List<String> = emptyList(),
    val isRunningShellCmd: Boolean = false,
    val currentTvDir: String = "/sdcard",
    val tvFiles: List<com.example.feature.tvremote.companion.TvFileEntry> = emptyList(),
    val isLoadingTvFiles: Boolean = false,
    val tweaksState: com.example.feature.tvremote.companion.TvTweaksState = com.example.feature.tvremote.companion.TvTweaksState(),
    val tvHistoryEvents: List<com.example.feature.tvremote.companion.TvHistoryEvent> = emptyList(),
    val localAdbFingerprint: String = "",
    val showRenameTvDialog: Boolean = false,
    val renameTvInput: String = "",
    val showHistoryDialog: Boolean = false,
    val showAccessDialog: Boolean = false,
    val showResetTvDialog: Boolean = false,
    val showForgetTvDialog: Boolean = false
) {
    val isConnectedUi: Boolean
        get() = activeProfile != null && (
            connectionState == TvConnectionState.CONNECTED ||
                connectionState == TvConnectionState.READY_IR ||
                isAdbConnected
            )
}
