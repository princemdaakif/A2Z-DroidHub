package com.example.feature.transfer

/**
 * Pure peer radar list state management for deduplication, PIN matching, and stale-peer expiry.
 */
object PeerRadarStateHelper {
    const val DEFAULT_STALE_TIMEOUT_MS = 10_000L

    fun upsert(
        current: List<NearbyTransferPeer>,
        incoming: NearbyTransferPeer,
        nowMs: Long = System.currentTimeMillis(),
        staleTimeoutMs: Long = DEFAULT_STALE_TIMEOUT_MS
    ): List<NearbyTransferPeer> {
        val fresh = current.filter { existing ->
            val notStale = (nowMs - existing.lastSeenMs) < staleTimeoutMs
            val sameId = existing.id == incoming.id
            val sameHostAndRole = existing.hostIp == incoming.hostIp && existing.role == incoming.role
            val samePinAndRole = incoming.pinCode6.isNotBlank() &&
                existing.pinCode6 == incoming.pinCode6 &&
                existing.role == incoming.role
            notStale && !sameId && !sameHostAndRole && !samePinAndRole
        }
        return (fresh + incoming.copy(lastSeenMs = nowMs))
            .sortedWith(compareByDescending<NearbyTransferPeer> { it.lastSeenMs }.thenBy { it.friendlyName.lowercase() })
    }

    fun pruneStale(
        current: List<NearbyTransferPeer>,
        nowMs: Long = System.currentTimeMillis(),
        staleTimeoutMs: Long = DEFAULT_STALE_TIMEOUT_MS
    ): List<NearbyTransferPeer> = current.filter { (nowMs - it.lastSeenMs) < staleTimeoutMs }

    fun removeById(
        current: List<NearbyTransferPeer>,
        lostId: String
    ): List<NearbyTransferPeer> = current.filterNot { it.id == lostId }
}
