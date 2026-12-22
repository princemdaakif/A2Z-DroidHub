package com.example.feature.transfer

/**
 * Pure peer radar list state management for deduplication, transport preference, and stale-peer expiry.
 */
object PeerRadarStateHelper {
    const val DEFAULT_STALE_TIMEOUT_MS = 12_000L
    private const val TRANSPORT_STICKY_WINDOW_MS = 5_000L

    fun upsert(
        current: List<NearbyTransferPeer>,
        incoming: NearbyTransferPeer,
        nowMs: Long = System.currentTimeMillis(),
        staleTimeoutMs: Long = DEFAULT_STALE_TIMEOUT_MS
    ): List<NearbyTransferPeer> {
        var chosenIncoming = incoming.copy(lastSeenMs = nowMs)

        val fresh = current.filter { existing ->
            val isNearbyCluster = TransferAutoFlowHelper.isNearbyClusterPeer(existing)
            val notStale = isNearbyCluster || (nowMs - existing.lastSeenMs) < staleTimeoutMs
            if (!notStale) return@filter false

            val sameId = existing.id == incoming.id
            val sameHostAndRole = existing.hostIp == incoming.hostIp && existing.role == incoming.role
            val samePinAndRole = incoming.pinCode6.isNotBlank() &&
                existing.pinCode6 == incoming.pinCode6 &&
                existing.role == incoming.role

            if (sameId || sameHostAndRole || samePinAndRole) {
                // If the same peer is discovered over both Fast Wi-Fi and Nearby Bluetooth/Cluster,
                // keep the higher-priority transport while refreshing its lastSeenMs timestamp.
                val existingRecentlySeen = (nowMs - existing.lastSeenMs) <= TRANSPORT_STICKY_WINDOW_MS
                if (!sameId && existingRecentlySeen &&
                    TransferAutoFlowHelper.isBetterTransport(existing.transport, incoming.transport)
                ) {
                    chosenIncoming = existing.copy(
                        friendlyName = incoming.friendlyName.ifBlank { existing.friendlyName },
                        lastSeenMs = nowMs
                    )
                }
                false
            } else {
                true
            }
        }

        return (fresh + chosenIncoming).sortedWith(
            compareBy<NearbyTransferPeer> { TransferAutoFlowHelper.transportPriority(it.transport) }
                .thenByDescending { it.lastSeenMs }
                .thenBy { it.friendlyName.lowercase() }
        )
    }

    fun pruneStale(
        current: List<NearbyTransferPeer>,
        nowMs: Long = System.currentTimeMillis(),
        staleTimeoutMs: Long = DEFAULT_STALE_TIMEOUT_MS
    ): List<NearbyTransferPeer> = current.filter {
        TransferAutoFlowHelper.isNearbyClusterPeer(it) || (nowMs - it.lastSeenMs) < staleTimeoutMs
    }

    fun removeById(
        current: List<NearbyTransferPeer>,
        lostId: String
    ): List<NearbyTransferPeer> = current.filterNot { it.id == lostId }
}
