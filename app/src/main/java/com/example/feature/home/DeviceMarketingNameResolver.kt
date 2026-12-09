package com.example.feature.home

import android.content.Context
import android.os.Build
import android.provider.Settings
import java.util.Locale

data class SocSpecInfo(
    val marketingName: String,
    val processNode: String? = null,
    val cpuArchitecture: String? = null
)

/**
 * Lightweight offline lookup & unified storage/RAM formatting helper for My Device.
 * Resolves raw Android model codes and SoC IDs (Snapdragon, Dimensity, Exynos, Tensor, Kirin)
 * into clean marketing names while falling back gracefully to OEM/system values.
 */
object DeviceMarketingNameResolver {

    private val socLookup: Map<String, SocSpecInfo> = mapOf(
        // Qualcomm Snapdragon Flagship & Upper-Mid
        "SM8750" to SocSpecInfo("Qualcomm Snapdragon 8 Elite", "3 nm (TSMC N3E)", "2× Oryon Prime + 6× Oryon Perf"),
        "SM8650" to SocSpecInfo("Qualcomm Snapdragon 8 Gen 3", "4 nm (TSMC N4P)", "1× Cortex-X4 + 5× A720 + 2× A520"),
        "SM8635" to SocSpecInfo("Qualcomm Snapdragon 8s Gen 3", "4 nm (TSMC N4P)", "1× Cortex-X4 + 4× A720 + 3× A520"),
        "SM8550" to SocSpecInfo("Qualcomm Snapdragon 8 Gen 2", "4 nm (TSMC N4)", "1× Cortex-X3 + 4× A715/A710 + 3× A510"),
        "SM8475" to SocSpecInfo("Qualcomm Snapdragon 8+ Gen 1", "4 nm (TSMC N4)", "1× Cortex-X2 + 3× A710 + 4× A510"),
        "SM8450" to SocSpecInfo("Qualcomm Snapdragon 8 Gen 1", "4 nm (Samsung)", "1× Cortex-X2 + 3× A710 + 4× A510"),
        "SM8350" to SocSpecInfo("Qualcomm Snapdragon 888", "5 nm", "1× Cortex-X1 + 3× A78 + 4× A55"),
        "SM8250" to SocSpecInfo("Qualcomm Snapdragon 865 / 870", "7 nm (TSMC N7P)", "1× Cortex-A77 + 3× A77 + 4× A55"),
        "SM7675" to SocSpecInfo("Qualcomm Snapdragon 7+ Gen 3", "4 nm (TSMC)", "1× Cortex-X4 + 4× A720 + 3× A520"),
        "SM7635" to SocSpecInfo("Qualcomm Snapdragon 7s Gen 3", "4 nm (TSMC)", "1× Cortex-A720 + 3× A720 + 4× A520"),
        "SM7550" to SocSpecInfo("Qualcomm Snapdragon 7 Gen 3", "4 nm (TSMC)", "1× Cortex-A715 + 3× A715 + 4× A510"),
        "SM7475" to SocSpecInfo("Qualcomm Snapdragon 7+ Gen 2", "4 nm (TSMC)", "1× Cortex-X2 + 3× A710 + 4× A510"),
        "SM7450" to SocSpecInfo("Qualcomm Snapdragon 7 Gen 1", "4 nm", "1× Cortex-A710 + 3× A710 + 4× A510"),
        "SM7435" to SocSpecInfo("Qualcomm Snapdragon 7s Gen 2", "4 nm (Samsung)", "4× Cortex-A78 + 4× A55"),
        "SM7325" to SocSpecInfo("Qualcomm Snapdragon 778G", "6 nm (TSMC)", "4× Cortex-A78 + 4× A55"),
        "SM6450" to SocSpecInfo("Qualcomm Snapdragon 6 Gen 1", "4 nm (Samsung)", "4× Cortex-A78 + 4× A55"),
        "SM6375" to SocSpecInfo("Qualcomm Snapdragon 695 5G", "6 nm (TSMC)", "2× Cortex-A78 + 6× A55"),
        "SM6225" to SocSpecInfo("Qualcomm Snapdragon 680 / 685", "6 nm (TSMC)", "4× Cortex-A73 + 4× A53"),
        "SM4450" to SocSpecInfo("Qualcomm Snapdragon 4 Gen 2", "4 nm (Samsung)", "2× Cortex-A78 + 6× A55"),
        "SM4375" to SocSpecInfo("Qualcomm Snapdragon 4 Gen 1", "6 nm (TSMC)", "2× Cortex-A78 + 6× A55"),

        // MediaTek Dimensity & Helio
        "MT6991" to SocSpecInfo("MediaTek Dimensity 9400", "3 nm (TSMC N3E)", "1× Cortex-X925 + 3× X4 + 4× A720"),
        "MT6989" to SocSpecInfo("MediaTek Dimensity 9300 / 9300+", "4 nm (TSMC N4P)", "4× Cortex-X4 + 4× A720"),
        "MT6985" to SocSpecInfo("MediaTek Dimensity 9200 / 9200+", "4 nm (TSMC N4P)", "1× Cortex-X3 + 3× A715 + 4× A510"),
        "MT6983" to SocSpecInfo("MediaTek Dimensity 9000 / 9000+", "4 nm (TSMC N4)", "1× Cortex-X2 + 3× A710 + 4× A510"),
        "MT6897" to SocSpecInfo("MediaTek Dimensity 8300 / 8350", "4 nm (TSMC)", "4× Cortex-A715 + 4× A510"),
        "MT6896" to SocSpecInfo("MediaTek Dimensity 8200", "4 nm (TSMC)", "4× Cortex-A78 + 4× A55"),
        "MT6895" to SocSpecInfo("MediaTek Dimensity 8100 / 8200", "5 nm / 4 nm (TSMC)", "4× Cortex-A78 + 4× A55"),
        "MT6893" to SocSpecInfo("MediaTek Dimensity 1200 / 1300", "6 nm (TSMC)", "4× Cortex-A78 + 4× A55"),
        "MT6886" to SocSpecInfo("MediaTek Dimensity 7200", "4 nm (TSMC N4)", "2× Cortex-A715 + 6× A510"),
        "MT6878" to SocSpecInfo("MediaTek Dimensity 7300 / 7300X", "4 nm (TSMC)", "4× Cortex-A78 + 4× A55"),
        "MT6877" to SocSpecInfo("MediaTek Dimensity 900 / 1080 / 7050", "6 nm (TSMC)", "2× Cortex-A78 + 6× A55"),
        "MT6855" to SocSpecInfo("MediaTek Dimensity 930 / 7020", "6 nm (TSMC)", "2× Cortex-A78 + 6× A55"),
        "MT6835" to SocSpecInfo("MediaTek Dimensity 6100+ / 6300", "6 nm (TSMC)", "2× Cortex-A76 + 6× A55"),
        "MT6833" to SocSpecInfo("MediaTek Dimensity 700 / 6020", "7 nm (TSMC)", "2× Cortex-A76 + 6× A55"),
        "MT6789" to SocSpecInfo("MediaTek Helio G99 / G100", "6 nm (TSMC)", "2× Cortex-A76 + 6× A55"),
        "MT6785" to SocSpecInfo("MediaTek Helio G90T / G95", "12 nm", "2× Cortex-A76 + 6× A55"),
        "MT6781" to SocSpecInfo("MediaTek Helio G96", "12 nm", "2× Cortex-A76 + 6× A55"),
        "MT6768" to SocSpecInfo("MediaTek Helio G85 / G88", "12 nm", "2× Cortex-A75 + 6× A55"),

        // Google Tensor
        "TENSOR G4" to SocSpecInfo("Google Tensor G4", "4 nm (Samsung)", "1× Cortex-X4 + 3× A720 + 4× A520"),
        "ZUMA PRO" to SocSpecInfo("Google Tensor G4", "4 nm (Samsung)", "1× Cortex-X4 + 3× A720 + 4× A520"),
        "TENSOR G3" to SocSpecInfo("Google Tensor G3", "4 nm (Samsung)", "1× Cortex-X3 + 4× A715 + 4× A510"),
        "ZUMA" to SocSpecInfo("Google Tensor G3", "4 nm (Samsung)", "1× Cortex-X3 + 4× A715 + 4× A510"),
        "GS201" to SocSpecInfo("Google Tensor G2", "5 nm (Samsung)", "2× Cortex-X1 + 2× A78 + 4× A55"),
        "GS101" to SocSpecInfo("Google Tensor", "5 nm (Samsung)", "2× Cortex-X1 + 2× A76 + 4× A55"),

        // Samsung Exynos
        "S5E9945" to SocSpecInfo("Samsung Exynos 2400", "4 nm (Samsung 4LPP+)", "1× Cortex-X4 + 5× A720 + 4× A520"),
        "S5E9925" to SocSpecInfo("Samsung Exynos 2200", "4 nm (Samsung)", "1× Cortex-X2 + 3× A710 + 4× A510"),
        "S5E8845" to SocSpecInfo("Samsung Exynos 1480", "4 nm (Samsung)", "4× Cortex-A78 + 4× A55"),
        "S5E8835" to SocSpecInfo("Samsung Exynos 1380", "5 nm (Samsung)", "4× Cortex-A78 + 4× A55"),
        "S5E8825" to SocSpecInfo("Samsung Exynos 1280", "5 nm (Samsung)", "2× Cortex-A78 + 6× A55"),
        "EXYNOS2400" to SocSpecInfo("Samsung Exynos 2400", "4 nm (Samsung 4LPP+)", "1× Cortex-X4 + 5× A720 + 4× A520"),
        "EXYNOS1480" to SocSpecInfo("Samsung Exynos 1480", "4 nm (Samsung)", "4× Cortex-A78 + 4× A55"),
        "EXYNOS1380" to SocSpecInfo("Samsung Exynos 1380", "5 nm (Samsung)", "4× Cortex-A78 + 4× A55"),

        // HiSilicon Kirin
        "KIRIN9010" to SocSpecInfo("HiSilicon Kirin 9010", "7 nm", "2× Taishan Big + 6× Mid + 4× Little"),
        "KIRIN9000S" to SocSpecInfo("HiSilicon Kirin 9000S", "7 nm", "2× Taishan Big + 6× Mid + 4× Little"),
        "KIRIN9000" to SocSpecInfo("HiSilicon Kirin 9000", "5 nm (TSMC)", "1× Cortex-A77 + 3× A77 + 4× A55")
    )

    private val modelLookup: Map<String, String> = mapOf(
        // vivo / iQOO
        "V2321" to "vivo T2 Pro 5G",
        "V2334" to "vivo T3 5G",
        "V2404" to "vivo T3 Pro 5G",
        "V2410" to "vivo T3 Ultra",
        "V2303" to "vivo V29 5G",
        "V2318" to "vivo V30 5G",
        "V2319" to "vivo V30 Pro 5G",
        "V2348" to "vivo V40 5G",
        "V2347" to "vivo V40 Pro 5G",
        "V2309" to "vivo X100 5G",
        "V2308" to "vivo X100 Pro",
        "V2405" to "vivo X200",
        "V2413" to "vivo X200 Pro",
        "I2217" to "iQOO Z7 Pro 5G",
        "I2302" to "iQOO Z9 5G",
        "I2305" to "iQOO Z9x 5G",
        "I2220" to "iQOO Neo 9 Pro",
        "I2301" to "iQOO 12 5G",
        "I2401" to "iQOO 13 5G",

        // Samsung Galaxy
        "SM-S938B" to "Samsung Galaxy S25 Ultra",
        "SM-S938U" to "Samsung Galaxy S25 Ultra",
        "SM-S936B" to "Samsung Galaxy S25+",
        "SM-S931B" to "Samsung Galaxy S25",
        "SM-S928B" to "Samsung Galaxy S24 Ultra",
        "SM-S928U" to "Samsung Galaxy S24 Ultra",
        "SM-S926B" to "Samsung Galaxy S24+",
        "SM-S921B" to "Samsung Galaxy S24",
        "SM-S918B" to "Samsung Galaxy S23 Ultra",
        "SM-S916B" to "Samsung Galaxy S23+",
        "SM-S911B" to "Samsung Galaxy S23",
        "SM-A556E" to "Samsung Galaxy A55 5G",
        "SM-A556B" to "Samsung Galaxy A55 5G",
        "SM-A546E" to "Samsung Galaxy A54 5G",
        "SM-A546B" to "Samsung Galaxy A54 5G",
        "SM-A356E" to "Samsung Galaxy A35 5G",
        "SM-M356B" to "Samsung Galaxy M35 5G",

        // Google Pixel
        "PIXEL 9 PRO XL" to "Google Pixel 9 Pro XL",
        "PIXEL 9 PRO" to "Google Pixel 9 Pro",
        "PIXEL 9" to "Google Pixel 9",
        "PIXEL 8 PRO" to "Google Pixel 8 Pro",
        "PIXEL 8" to "Google Pixel 8",
        "PIXEL 8A" to "Google Pixel 8a",
        "PIXEL 7 PRO" to "Google Pixel 7 Pro",
        "PIXEL 7" to "Google Pixel 7",

        // OnePlus
        "CPH2653" to "OnePlus 13",
        "CPH2573" to "OnePlus 12",
        "CPH2581" to "OnePlus 12",
        "CPH2609" to "OnePlus 12R",
        "CPH2585" to "OnePlus 12R",
        "CPH2447" to "OnePlus 11 5G",
        "CPH2449" to "OnePlus 11 5G",
        "CPH2613" to "OnePlus Nord 4",
        "CPH2621" to "OnePlus Nord CE 4",
        "CPH2491" to "OnePlus Nord 3 5G",

        // Xiaomi / Redmi / POCO
        "24030PN60G" to "Xiaomi 14 Ultra",
        "23127PN0CG" to "Xiaomi 14",
        "2311DRK48I" to "POCO X6 Pro 5G",
        "2311DRK48G" to "POCO X6 Pro 5G",
        "23122PCD1I" to "POCO X6 5G",
        "24069PC21I" to "POCO F6 5G",
        "23090RA98I" to "Redmi Note 13 Pro+ 5G",
        "2312DRA50I" to "Redmi Note 13 Pro 5G",
        "23124RA7EO" to "Redmi Note 13 5G",

        // Nothing
        "A065" to "Nothing Phone (2)",
        "A142" to "Nothing Phone (2a)",
        "A142P" to "Nothing Phone (2a) Plus",
        "A063" to "Nothing Phone (1)",
        "A015" to "CMF Phone 1",

        // realme / Motorola
        "RMX3851" to "realme GT 6T",
        "RMX3800" to "realme GT 6",
        "RMX3840" to "realme 12 Pro+ 5G",
        "RMX3842" to "realme 12 Pro 5G",
        "XT2403-2" to "Motorola Edge 50 Pro",
        "XT2429-1" to "Motorola Edge 50 Fusion"
    )

    fun resolveSocInfo(rawSocModel: String?, boardPlatform: String? = null, cpuInfoHardware: String? = null): SocSpecInfo {
        val candidates = listOfNotNull(rawSocModel, boardPlatform, cpuInfoHardware)
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }

        for (candidate in candidates) {
            val upper = candidate.uppercase(Locale.US)
            // Exact match first
            socLookup[upper]?.let { return it }
            // Token / substring match (e.g., "MT6886V/CZA" -> "MT6886", "MediaTek MT6886" -> "MT6886")
            for ((key, info) in socLookup) {
                if (upper.contains(key)) return info
            }
        }

        // Clean fallback
        val fallbackRaw = candidates.firstOrNull() ?: Build.HARDWARE.uppercase(Locale.US)
        val mfg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MANUFACTURER.takeIf { !it.isNullOrBlank() && it != Build.UNKNOWN }
        } else null
        val displayName = when {
            mfg != null && !fallbackRaw.contains(mfg, ignoreCase = true) -> "$mfg $fallbackRaw"
            else -> fallbackRaw
        }
        return SocSpecInfo(marketingName = displayName)
    }

    fun resolveDeviceMarketingName(
        context: Context,
        readSystemProperty: (String) -> String?
    ): String {
        val rawModel = Build.MODEL.trim()
        val upperModel = rawModel.uppercase(Locale.US)

        // 1. Offline exact model lookup (handles V2321 -> vivo T2 Pro 5G, etc.)
        modelLookup[upperModel]?.let { return it }

        // 2. OEM marketing name system properties
        val propCandidates = listOf(
            "ro.vivo.market.name",
            "ro.product.marketname",
            "ro.product.vendor.marketname",
            "ro.config.marketing_name",
            "ro.oppo.market.name",
            "ro.vendor.oplus.market.name",
            "persist.sys.device_name"
        )
        for (prop in propCandidates) {
            val value = readSystemProperty(prop)?.trim()
            if (!value.isNullOrBlank() &&
                !value.equals(rawModel, ignoreCase = true) &&
                !value.equals("unknown", ignoreCase = true)
            ) {
                return value
            }
        }

        // 3. User/system device name from Settings
        val settingsName = runCatching {
            Settings.Global.getString(context.contentResolver, "device_name")
                ?.takeIf { it.isNotBlank() && !it.equals(rawModel, ignoreCase = true) }
        }.getOrNull()
        if (!settingsName.isNullOrBlank()) return settingsName

        // 4. Clean Brand + Model fallback without duplicating brand
        val brand = Build.BRAND.trim().replaceFirstChar { it.uppercase() }
        return if (rawModel.startsWith(brand, ignoreCase = true)) rawModel else "$brand $rawModel"
    }

    fun resolveOemSkin(readSystemProperty: (String) -> String?): String? {
        val checks = listOf(
            "ro.vivo.os.build.display.id" to "Funtouch OS",
            "ro.vivo.os.version" to "Funtouch OS",
            "ro.mi.os.version.incremental" to "HyperOS",
            "ro.miui.ui.version.name" to "MIUI",
            "ro.build.version.oneui" to "One UI",
            "ro.build.version.oplusrom" to "ColorOS / OxygenOS",
            "ro.rom.version" to "OxygenOS",
            "ro.nothing.version.id" to "Nothing OS",
            "ro.build.version.realmeui" to "realme UI",
            "ro.build.version.emui" to "EMUI",
            "ro.build.version.magic" to "MagicOS"
        )
        for ((prop, label) in checks) {
            val raw = readSystemProperty(prop)?.trim()
            if (!raw.isNullOrBlank()) {
                return when {
                    prop == "ro.build.version.oneui" -> {
                        val num = raw.toIntOrNull()
                        if (num != null && num >= 10000) {
                            val major = num / 10000
                            val minor = (num % 10000) / 100
                            "One UI $major.$minor"
                        } else "One UI $raw"
                    }
                    raw.contains(label, ignoreCase = true) -> raw
                    else -> "$label $raw"
                }
            }
        }
        return null
    }
}

/**
 * Single unified decimal GB/MB storage & memory formatter used consistently across
 * the Hero Device Card, Memory & Storage section, and Share Spec Card Image
 * so displayed numbers always match Android Settings and each other identically.
 */
fun formatUnifiedStorage(bytes: Long, decimals: Int = 1): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1_000.0
    val mb = 1_000_000.0
    val gb = 1_000_000_000.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.${decimals}f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

/**
 * Estimates marketed DRAM size (e.g., 4 / 6 / 8 / 12 / 16 / 24 GB) from usable bytes.
 */
fun advertisedRamGb(usableBytes: Long): Int {
    val gib = usableBytes / (1024.0 * 1024.0 * 1024.0)
    return when {
        gib <= 2.2 -> 2
        gib <= 3.3 -> 3
        gib <= 4.4 -> 4
        gib <= 6.5 -> 6
        gib <= 8.5 -> 8
        gib <= 12.5 -> 12
        gib <= 16.5 -> 16
        else -> 24
    }
}
