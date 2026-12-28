package com.example.feature.wififreedom.adapters

import com.example.feature.wififreedom.RouterProbeResult
import com.example.feature.wififreedom.RouterVendorId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Central modular registry combining open-protocol adapters (OpenWrt uBUS, MikroTik REST),
 * GPON Home Gateway WebView DOM adapter, UPnP/IGD hardware detection, and vendor signature profiles.
 */
@Singleton
class RouterAdapterRegistry @Inject constructor(
    val openWrtAdapter: OpenWrtLuciAdapter,
    val mikroTikAdapter: MikroTikRestAdapter,
    val gponGatewayAdapter: GponGatewayAdapter,
    val upnpIgdAdapter: UpnpIgdAdapter
) {
    val allAdapters: List<RouterAdapter> = buildList {
        add(openWrtAdapter)
        add(mikroTikAdapter)
        add(gponGatewayAdapter)
        add(upnpIgdAdapter)
        addAll(SignatureRouterProfiles.allSignatureAdapters())
    }

    fun resolveAdapter(probe: RouterProbeResult): RouterAdapter =
        RouterCompatibilityEngine.matchBestAdapter(probe, allAdapters)

    fun findByVendorId(vendorId: RouterVendorId): RouterAdapter =
        allAdapters.firstOrNull { it.vendorId == vendorId }
            ?: allAdapters.last { it.vendorId == RouterVendorId.GENERIC }
}
