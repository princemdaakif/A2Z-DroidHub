package com.example.feature.transfer

/**
 * Pure, JVM-testable policies for zero-PIN automatic transfer & Phone Clone flows.
 * Unifies Quick Share (Send/Receive) and Phone Clone (Old/New) under one identical
 * automatic nearby-scan -> 1-tap connect -> encrypted transfer pipeline.
 */
object TransferAutoFlowHelper {

    fun isNearbyClusterPeer(peer: NearbyTransferPeer): Boolean =
        peer.transport.equals("NEARBY_CLUSTER", ignoreCase = true) ||
            peer.id.startsWith("nearby_") ||
            peer.hostIp.startsWith("nearby://")

    fun transportPriority(transport: String): Int = when (transport.uppercase()) {
        "SAME_WIFI" -> 0
        "WIFI_DIRECT" -> 1
        "NEARBY_CLUSTER" -> 2
        "HOTSPOT" -> 3
        else -> 4
    }

    fun isBetterTransport(candidate: String, existing: String): Boolean =
        transportPriority(candidate) < transportPriority(existing)

    /**
     * Transfer & Phone Clone work via Nearby Connections (Bluetooth + BLE + Wi-Fi Direct)
     * even when the device is not connected to a Wi-Fi router, so we never block entry
     * behind a mandatory Wi-Fi router check.
     */
    fun computeConnectionReady(
        permissionsGranted: Boolean,
        locationRequired: Boolean,
        locationOn: Boolean
    ): Boolean = permissionsGranted && (!locationRequired || locationOn)

    /**
     * Automatic zero-PIN approval policy:
     * When the user explicitly opened Receive or Phone Clone (New Phone) and storage is sufficient,
     * incoming offers start immediately without asking for PIN confirmation or extra taps.
     */
    fun shouldAutoApproveIncoming(
        activeFlow: TransferFlowType,
        activeStage: TransferStage,
        hasEnoughSpace: Boolean
    ): Boolean {
        if (!hasEnoughSpace) return false
        val isExplicitReceiveMode = activeFlow == TransferFlowType.RECEIVE ||
            activeFlow == TransferFlowType.CLONE_NEW
        val isWaitingOnRadar = activeStage == TransferStage.Discovering ||
            activeStage == TransferStage.Connecting ||
            activeStage == TransferStage.GettingReady
        return isExplicitReceiveMode && isWaitingOnRadar
    }

    fun friendlyTransportBadge(transport: String): String = when (transport.uppercase()) {
        "SAME_WIFI" -> "Fast Wi-Fi"
        "WIFI_DIRECT" -> "Direct Wi-Fi"
        "NEARBY_CLUSTER" -> "Nearby Wireless"
        "HOTSPOT" -> "Direct Link"
        else -> "Nearby"
    }

    fun nearbyPeerActionLabel(peerRole: String, isClone: Boolean): String = when {
        peerRole == "RECEIVER" && isClone -> "Clone"
        peerRole == "RECEIVER" -> "Send"
        isClone -> "Restore"
        else -> "Receive"
    }
}
