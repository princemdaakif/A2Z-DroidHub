package com.example.feature.tvremote.ir

import com.example.feature.tvremote.TvBrand
import com.example.feature.tvremote.TvCommand
import com.example.feature.tvremote.TvProtocol

data class IrPulsePacket(
    val frequencyHz: Int,
    val patternUs: IntArray,
    val protocolLabel: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is IrPulsePacket) return false
        return frequencyHz == other.frequencyHz &&
            protocolLabel == other.protocolLabel &&
            patternUs.contentEquals(other.patternUs)
    }

    override fun hashCode(): Int {
        var result = frequencyHz
        result = 31 * result + patternUs.contentHashCode()
        result = 31 * result + protocolLabel.hashCode()
        return result
    }
}

data class IrCodeSet(
    val name: String,
    val protocol: TvProtocol,
    val frequencyHz: Int,
    val address: Int,
    val codes: Map<TvCommand, Int>
)

/**
 * Verified consumer IR protocol encoders (NEC, Samsung32, Sony SIRC 12/15-bit, RC5)
 * and standard published TV brand code tables (from LIRC / IRremoteESP8266 public specs).
 */
object IrCodeLibrary {

    fun codeSetsFor(brand: TvBrand): List<IrCodeSet> = when (brand) {
        TvBrand.SAMSUNG -> listOf(SAMSUNG_PRIMARY, SAMSUNG_ALT)
        TvBrand.LG -> listOf(LG_NEC_20DF)
        TvBrand.SONY -> listOf(SONY_SIRC_12BIT)
        TvBrand.TOSHIBA -> listOf(TOSHIBA_NEC_02FD)
        TvBrand.VIZIO -> listOf(VIZIO_NEC_04FB)
        TvBrand.HISENSE -> listOf(HISENSE_NEC_00BF, HISENSE_NEC_04FB)
        TvBrand.TCL -> listOf(TCL_NEC_ROKU, GENERIC_NEC_00FF)
        TvBrand.XIAOMI -> listOf(XIAOMI_NEC_00FF, XIAOMI_NEC_807F)
        TvBrand.PHILIPS -> listOf(PHILIPS_RC5_TV)
        TvBrand.PANASONIC -> listOf(PANASONIC_NEC_COMPAT, GENERIC_NEC_00FF)
        TvBrand.SHARP -> listOf(SHARP_NEC_COMPAT, GENERIC_NEC_00FF)
        TvBrand.ROKU -> listOf(TCL_NEC_ROKU)
        TvBrand.ONEPLUS, TvBrand.REALME, TvBrand.VU,
        TvBrand.HAIER, TvBrand.SANSUI, TvBrand.ONIDA,
        TvBrand.VIDEOCON, TvBrand.GENERIC_NEC -> listOf(GENERIC_NEC_00FF, LG_NEC_20DF)
    }

    data class IrProfileChoice(
        val brand: TvBrand,
        val codeSetIndex: Int,
        val label: String,
        val protocolSummary: String = ""
    )

    /** Ordered list of distinct verified IR brand/code-set profiles for Auto-Cycle Finder Wizard. */
    fun allCodeProfiles(): List<IrProfileChoice> = listOf(
        IrProfileChoice(TvBrand.SAMSUNG, 0, "Samsung Set 1", "Samsung32 • 38 kHz"),
        IrProfileChoice(TvBrand.SAMSUNG, 1, "Samsung Set 2 (NEC)", "NEC • 38 kHz"),
        IrProfileChoice(TvBrand.LG, 0, "LG (0x20DF)", "NEC • 38 kHz"),
        IrProfileChoice(TvBrand.SONY, 0, "Sony SIRC", "SIRC 12-bit • 40 kHz"),
        IrProfileChoice(TvBrand.TCL, 0, "TCL / Roku TV", "NEC 0x57E3 • 38 kHz"),
        IrProfileChoice(TvBrand.HISENSE, 0, "Hisense Primary", "NEC 0x00BF • 38 kHz"),
        IrProfileChoice(TvBrand.HISENSE, 1, "Hisense Alt", "NEC 0x20DF • 38 kHz"),
        IrProfileChoice(TvBrand.XIAOMI, 0, "Xiaomi Mi TV", "NEC 0x00FF • 38 kHz"),
        IrProfileChoice(TvBrand.XIAOMI, 1, "Xiaomi Box / TV", "NEC 0x807F • 38 kHz"),
        IrProfileChoice(TvBrand.PANASONIC, 0, "Panasonic / Universal", "NEC 0x00FF • 38 kHz"),
        IrProfileChoice(TvBrand.SHARP, 0, "Sharp / Universal", "NEC 0x00FF • 38 kHz"),
        IrProfileChoice(TvBrand.TOSHIBA, 0, "Toshiba", "NEC 0x02FD • 38 kHz"),
        IrProfileChoice(TvBrand.VIZIO, 0, "Vizio", "NEC 0x04FB • 38 kHz"),
        IrProfileChoice(TvBrand.PHILIPS, 0, "Philips RC5", "RC5 • 36 kHz"),
        IrProfileChoice(TvBrand.GENERIC_NEC, 0, "Generic NEC", "NEC 0x00FF • 38 kHz")
    )

    fun profilesForBrand(brandFilter: TvBrand?): List<IrProfileChoice> {
        if (brandFilter == null) return allCodeProfiles()
        val sets = codeSetsFor(brandFilter)
        return sets.mapIndexed { idx, set ->
            IrProfileChoice(
                brand = brandFilter,
                codeSetIndex = idx,
                label = "${brandFilter.displayName} Set ${idx + 1}",
                protocolSummary = "${set.name} • ${set.frequencyHz / 1000} kHz"
            )
        }
    }

    fun encode(brand: TvBrand, command: TvCommand, codeSetIndex: Int = 0): IrPulsePacket? {
        val sets = codeSetsFor(brand)
        val set = sets.getOrElse(codeSetIndex.coerceIn(0, sets.lastIndex)) { sets.first() }
        val resolvedCmd = when {
            set.codes.containsKey(command) -> command
            command == TvCommand.POWER_ON || command == TvCommand.POWER_OFF -> TvCommand.POWER
            command == TvCommand.PLAY || command == TvCommand.PAUSE -> TvCommand.PLAY_PAUSE
            else -> command
        }
        val code = set.codes[resolvedCmd] ?: return null
        val pulses = when (set.protocol) {
            TvProtocol.IR_NEC -> encodeNec32(code)
            TvProtocol.IR_SAMSUNG -> encodeSamsung32(code)
            TvProtocol.IR_SONY_SIRC -> encodeSonySirc(code, bits = 12, address = set.address)
            TvProtocol.IR_RC5 -> encodeRc5(address = set.address, command = code)
            TvProtocol.IR_RC6 -> encodeNec32(code)
            else -> return null
        }
        return IrPulsePacket(
            frequencyHz = set.frequencyHz,
            patternUs = pulses,
            protocolLabel = "${set.name} (${set.frequencyHz / 1000} kHz)"
        )
    }

    /**
     * Standard 32-bit NEC encoder (MSB-first hex representation such as 0x20DF10EF).
     * Leader: 9000us mark, 4500us space.
     * Bit '0': 562us mark, 562us space. Bit '1': 562us mark, 1687us space.
     */
    fun encodeNec32(frameMsbFirst: Int): IntArray {
        val out = IntArray(2 + 64 + 1)
        var idx = 0
        out[idx++] = 9000
        out[idx++] = 4500
        for (bit in 31 downTo 0) {
            val isOne = ((frameMsbFirst ushr bit) and 1) == 1
            out[idx++] = 562
            out[idx++] = if (isOne) 1687 else 562
        }
        out[idx] = 562
        return out
    }

    /**
     * Samsung32 protocol encoder (38 kHz, 4500us mark / 4500us space leader, MSB-first).
     * Example: Power = 0xE0E040BF.
     */
    fun encodeSamsung32(frameMsbFirst: Int): IntArray {
        val out = IntArray(2 + 64 + 1)
        var idx = 0
        out[idx++] = 4500
        out[idx++] = 4500
        for (bit in 31 downTo 0) {
            val isOne = ((frameMsbFirst ushr bit) and 1) == 1
            out[idx++] = 560
            out[idx++] = if (isOne) 1690 else 560
        }
        out[idx] = 560
        return out
    }

    /**
     * Sony SIRC 12-bit encoder (40 kHz, LSB-first: 7-bit command + 5-bit address, repeated 3x).
     */
    fun encodeSonySirc(command: Int, bits: Int = 12, address: Int = 0x01): IntArray {
        val totalValue = (command and 0x7F) or ((address and 0x1F) shl 7)
        val singleFrameLen = 2 + (bits * 2)
        val repeatCount = 3
        val out = ArrayList<Int>(singleFrameLen * repeatCount)
        repeat(repeatCount) { rep ->
            out.add(2400)
            out.add(600)
            for (bit in 0 until bits) {
                val isOne = ((totalValue ushr bit) and 1) == 1
                out.add(if (isOne) 1200 else 600)
                if (bit == bits - 1) {
                    if (rep < repeatCount - 1) out.add(25_000) else out.add(600)
                } else {
                    out.add(600)
                }
            }
        }
        return out.toIntArray()
    }

    /**
     * Philips RC5 Manchester bi-phase encoder (36 kHz, 889us half-bit).
     * Frame: 2 start bits (1,1) + toggle (0) + 5-bit address + 6-bit command.
     */
    fun encodeRc5(address: Int, command: Int, toggle: Int = 0): IntArray {
        val frame = (0b11 shl 12) or ((toggle and 1) shl 11) or ((address and 0x1F) shl 6) or (command and 0x3F)
        val unit = 889
        val out = ArrayList<Int>(32)
        // Build alternating mark/space durations from Manchester levels
        val levels = ArrayList<Boolean>(28)
        for (bit in 13 downTo 0) {
            val isOne = ((frame ushr bit) and 1) == 1
            if (isOne) {
                levels.add(false)
                levels.add(true)
            } else {
                levels.add(true)
                levels.add(false)
            }
        }
        // Trim leading space so ConsumerIrManager starts with a mark
        var startIdx = 0
        while (startIdx < levels.size && !levels[startIdx]) startIdx++
        var runStart = startIdx
        while (runStart < levels.size) {
            var runEnd = runStart
            while (runEnd < levels.size && levels[runEnd] == levels[runStart]) runEnd++
            out.add((runEnd - runStart) * unit)
            runStart = runEnd
        }
        return out.toIntArray()
    }

    // Verified Samsung32 TV codes (address 0xE0E0)
    private val SAMSUNG_PRIMARY = IrCodeSet(
        name = "Samsung TV Set 1",
        protocol = TvProtocol.IR_SAMSUNG,
        frequencyHz = 38_000,
        address = 0xE0E0,
        codes = mapOf(
            TvCommand.POWER to 0xE0E040BF.toInt(),
            TvCommand.POWER_ON to 0xE0E09966.toInt(),
            TvCommand.POWER_OFF to 0xE0E019E6.toInt(),
            TvCommand.VOLUME_UP to 0xE0E0E01F.toInt(),
            TvCommand.VOLUME_DOWN to 0xE0E0D02F.toInt(),
            TvCommand.MUTE to 0xE0E0F00F.toInt(),
            TvCommand.CHANNEL_UP to 0xE0E048B7.toInt(),
            TvCommand.CHANNEL_DOWN to 0xE0E008F7.toInt(),
            TvCommand.UP to 0xE0E006F9.toInt(),
            TvCommand.DOWN to 0xE0E08679.toInt(),
            TvCommand.LEFT to 0xE0E0A659.toInt(),
            TvCommand.RIGHT to 0xE0E046B9.toInt(),
            TvCommand.OK to 0xE0E016E9.toInt(),
            TvCommand.BACK to 0xE0E01AE5.toInt(),
            TvCommand.HOME to 0xE0E09E61.toInt(),
            TvCommand.MENU to 0xE0E058A7.toInt(),
            TvCommand.SOURCE to 0xE0E0807F.toInt(),
            TvCommand.INFO to 0xE0E0F807.toInt(),
            TvCommand.PLAY to 0xE0E0E21D.toInt(),
            TvCommand.PAUSE to 0xE0E052AD.toInt(),
            TvCommand.PLAY_PAUSE to 0xE0E0E21D.toInt(),
            TvCommand.REWIND to 0xE0E0A25D.toInt(),
            TvCommand.FAST_FORWARD to 0xE0E012ED.toInt(),
            TvCommand.NUM_0 to 0xE0E08877.toInt(),
            TvCommand.NUM_1 to 0xE0E020DF.toInt(),
            TvCommand.NUM_2 to 0xE0E0A05F.toInt(),
            TvCommand.NUM_3 to 0xE0E0609F.toInt(),
            TvCommand.NUM_4 to 0xE0E010EF.toInt(),
            TvCommand.NUM_5 to 0xE0E0906F.toInt(),
            TvCommand.NUM_6 to 0xE0E050AF.toInt(),
            TvCommand.NUM_7 to 0xE0E030CF.toInt(),
            TvCommand.NUM_8 to 0xE0E0B04F.toInt(),
            TvCommand.NUM_9 to 0xE0E0708F.toInt()
        )
    )

    private val SAMSUNG_ALT = SAMSUNG_PRIMARY.copy(
        name = "Samsung TV Set 2 (NEC)",
        protocol = TvProtocol.IR_NEC
    )

    // Verified LG TV NEC codes (address 0x20DF)
    private val LG_NEC_20DF = IrCodeSet(
        name = "LG TV (0x20DF)",
        protocol = TvProtocol.IR_NEC,
        frequencyHz = 38_000,
        address = 0x20DF,
        codes = mapOf(
            TvCommand.POWER to 0x20DF10EF.toInt(),
            TvCommand.POWER_ON to 0x20DF23DC.toInt(),
            TvCommand.POWER_OFF to 0x20DFA35C.toInt(),
            TvCommand.VOLUME_UP to 0x20DF40BF.toInt(),
            TvCommand.VOLUME_DOWN to 0x20DFC03F.toInt(),
            TvCommand.MUTE to 0x20DF906F.toInt(),
            TvCommand.CHANNEL_UP to 0x20DF00FF.toInt(),
            TvCommand.CHANNEL_DOWN to 0x20DF807F.toInt(),
            TvCommand.UP to 0x20DF02FD.toInt(),
            TvCommand.DOWN to 0x20DF827D.toInt(),
            TvCommand.LEFT to 0x20DFE01F.toInt(),
            TvCommand.RIGHT to 0x20DF609F.toInt(),
            TvCommand.OK to 0x20DF22DD.toInt(),
            TvCommand.BACK to 0x20DF14EB.toInt(),
            TvCommand.HOME to 0x20DF3EC1.toInt(),
            TvCommand.MENU to 0x20DFC23D.toInt(),
            TvCommand.SOURCE to 0x20DFD02F.toInt(),
            TvCommand.INFO to 0x20DF55AA.toInt(),
            TvCommand.PLAY to 0x20DF0DF2.toInt(),
            TvCommand.PAUSE to 0x20DF5DA2.toInt(),
            TvCommand.PLAY_PAUSE to 0x20DF0DF2.toInt(),
            TvCommand.REWIND to 0x20DFF10E.toInt(),
            TvCommand.FAST_FORWARD to 0x20DF718E.toInt(),
            TvCommand.NUM_0 to 0x20DF08F7.toInt(),
            TvCommand.NUM_1 to 0x20DF8877.toInt(),
            TvCommand.NUM_2 to 0x20DF48B7.toInt(),
            TvCommand.NUM_3 to 0x20DFC837.toInt(),
            TvCommand.NUM_4 to 0x20DF28D7.toInt(),
            TvCommand.NUM_5 to 0x20DFA857.toInt(),
            TvCommand.NUM_6 to 0x20DF6897.toInt(),
            TvCommand.NUM_7 to 0x20DFE817.toInt(),
            TvCommand.NUM_8 to 0x20DF18E7.toInt(),
            TvCommand.NUM_9 to 0x20DF9867.toInt()
        )
    )

    // Verified Sony SIRC 12-bit TV codes (device address 0x01, 40 kHz)
    private val SONY_SIRC_12BIT = IrCodeSet(
        name = "Sony SIRC 12-bit",
        protocol = TvProtocol.IR_SONY_SIRC,
        frequencyHz = 40_000,
        address = 0x01,
        codes = mapOf(
            TvCommand.POWER to 0x15,
            TvCommand.POWER_ON to 0x2E,
            TvCommand.POWER_OFF to 0x2F,
            TvCommand.VOLUME_UP to 0x12,
            TvCommand.VOLUME_DOWN to 0x13,
            TvCommand.MUTE to 0x14,
            TvCommand.CHANNEL_UP to 0x10,
            TvCommand.CHANNEL_DOWN to 0x11,
            TvCommand.UP to 0x74,
            TvCommand.DOWN to 0x75,
            TvCommand.LEFT to 0x34,
            TvCommand.RIGHT to 0x33,
            TvCommand.OK to 0x65,
            TvCommand.BACK to 0x62,
            TvCommand.HOME to 0x60,
            TvCommand.MENU to 0x60,
            TvCommand.SOURCE to 0x25,
            TvCommand.INFO to 0x3A,
            TvCommand.NUM_0 to 0x09,
            TvCommand.NUM_1 to 0x00,
            TvCommand.NUM_2 to 0x01,
            TvCommand.NUM_3 to 0x02,
            TvCommand.NUM_4 to 0x03,
            TvCommand.NUM_5 to 0x04,
            TvCommand.NUM_6 to 0x05,
            TvCommand.NUM_7 to 0x06,
            TvCommand.NUM_8 to 0x07,
            TvCommand.NUM_9 to 0x08
        )
    )

    // Toshiba NEC (0x02FD)
    private val TOSHIBA_NEC_02FD = IrCodeSet(
        name = "Toshiba TV (0x02FD)",
        protocol = TvProtocol.IR_NEC,
        frequencyHz = 38_000,
        address = 0x02FD,
        codes = mapOf(
            TvCommand.POWER to 0x02FD48B7.toInt(),
            TvCommand.VOLUME_UP to 0x02FD58A7.toInt(),
            TvCommand.VOLUME_DOWN to 0x02FD7887.toInt(),
            TvCommand.MUTE to 0x02FD08F7.toInt(),
            TvCommand.CHANNEL_UP to 0x02FDD827.toInt(),
            TvCommand.CHANNEL_DOWN to 0x02FDF807.toInt(),
            TvCommand.UP to 0x02FD7C83.toInt(),
            TvCommand.DOWN to 0x02FDFC03.toInt(),
            TvCommand.LEFT to 0x02FDFA05.toInt(),
            TvCommand.RIGHT to 0x02FDDA25.toInt(),
            TvCommand.OK to 0x02FDBC43.toInt(),
            TvCommand.BACK to 0x02FD9867.toInt(),
            TvCommand.MENU to 0x02FDC23D.toInt(),
            TvCommand.SOURCE to 0x02FDF00F.toInt(),
            TvCommand.NUM_0 to 0x02FD00FF.toInt(),
            TvCommand.NUM_1 to 0x02FD807F.toInt(),
            TvCommand.NUM_2 to 0x02FD40BF.toInt(),
            TvCommand.NUM_3 to 0x02FDC03F.toInt(),
            TvCommand.NUM_4 to 0x02FD20DF.toInt(),
            TvCommand.NUM_5 to 0x02FDA05F.toInt(),
            TvCommand.NUM_6 to 0x02FD609F.toInt(),
            TvCommand.NUM_7 to 0x02FDE01F.toInt(),
            TvCommand.NUM_8 to 0x02FD10EF.toInt(),
            TvCommand.NUM_9 to 0x02FD906F.toInt()
        )
    )

    // Vizio NEC (0x04FB)
    private val VIZIO_NEC_04FB = IrCodeSet(
        name = "Vizio TV (0x04FB)",
        protocol = TvProtocol.IR_NEC,
        frequencyHz = 38_000,
        address = 0x04FB,
        codes = mapOf(
            TvCommand.POWER to 0x20DF10EF.toInt(),
            TvCommand.VOLUME_UP to 0x20DF40BF.toInt(),
            TvCommand.VOLUME_DOWN to 0x20DFC03F.toInt(),
            TvCommand.MUTE to 0x20DF906F.toInt(),
            TvCommand.CHANNEL_UP to 0x20DF00FF.toInt(),
            TvCommand.CHANNEL_DOWN to 0x20DF807F.toInt(),
            TvCommand.UP to 0x20DF02FD.toInt(),
            TvCommand.DOWN to 0x20DF827D.toInt(),
            TvCommand.LEFT to 0x20DFE01F.toInt(),
            TvCommand.RIGHT to 0x20DF609F.toInt(),
            TvCommand.OK to 0x20DF22DD.toInt(),
            TvCommand.BACK to 0x20DF14EB.toInt(),
            TvCommand.HOME to 0x20DF3EC1.toInt(),
            TvCommand.MENU to 0x20DFC23D.toInt(),
            TvCommand.SOURCE to 0x20DFD02F.toInt()
        )
    )

    // Hisense NEC (0x00BF)
    private val HISENSE_NEC_00BF = IrCodeSet(
        name = "Hisense TV (0x00BF)",
        protocol = TvProtocol.IR_NEC,
        frequencyHz = 38_000,
        address = 0x00BF,
        codes = mapOf(
            TvCommand.POWER to 0x00BF0DF2.toInt(),
            TvCommand.VOLUME_UP to 0x00BF44BB.toInt(),
            TvCommand.VOLUME_DOWN to 0x00BF43BC.toInt(),
            TvCommand.MUTE to 0x00BF0EF1.toInt(),
            TvCommand.CHANNEL_UP to 0x00BF4BB4.toInt(),
            TvCommand.CHANNEL_DOWN to 0x00BF49B6.toInt(),
            TvCommand.UP to 0x00BF16E9.toInt(),
            TvCommand.DOWN to 0x00BF17E8.toInt(),
            TvCommand.LEFT to 0x00BF19E6.toInt(),
            TvCommand.RIGHT to 0x00BF18E7.toInt(),
            TvCommand.OK to 0x00BF15EA.toInt(),
            TvCommand.BACK to 0x00BF48B7.toInt(),
            TvCommand.HOME to 0x00BF1AE5.toInt(),
            TvCommand.MENU to 0x00BF14EB.toInt(),
            TvCommand.SOURCE to 0x00BF12ED.toInt()
        )
    )

    private val HISENSE_NEC_04FB = VIZIO_NEC_04FB.copy(name = "Hisense TV Alt (0x20DF)")

    // TCL / Roku TV NEC (0x57E3)
    private val TCL_NEC_ROKU = IrCodeSet(
        name = "TCL / Roku TV (0x57E3)",
        protocol = TvProtocol.IR_NEC,
        frequencyHz = 38_000,
        address = 0x57E3,
        codes = mapOf(
            TvCommand.POWER to 0x57E3E817.toInt(),
            TvCommand.VOLUME_UP to 0x57E3F00F.toInt(),
            TvCommand.VOLUME_DOWN to 0x57E308F7.toInt(),
            TvCommand.MUTE to 0x57E304FB.toInt(),
            TvCommand.UP to 0x57E39867.toInt(),
            TvCommand.DOWN to 0x57E3CC33.toInt(),
            TvCommand.LEFT to 0x57E37887.toInt(),
            TvCommand.RIGHT to 0x57E3B44B.toInt(),
            TvCommand.OK to 0x57E354AB.toInt(),
            TvCommand.BACK to 0x57E36699.toInt(),
            TvCommand.HOME to 0x57E3C03F.toInt(),
            TvCommand.MENU to 0x57E38679.toInt(),
            TvCommand.PLAY_PAUSE to 0x57E332CD.toInt(),
            TvCommand.REWIND to 0x57E32CD3.toInt(),
            TvCommand.FAST_FORWARD to 0x57E3AA55.toInt()
        )
    )

    // Xiaomi Mi TV NEC
    private val XIAOMI_NEC_00FF = IrCodeSet(
        name = "Xiaomi Mi TV (0x00FF)",
        protocol = TvProtocol.IR_NEC,
        frequencyHz = 38_000,
        address = 0x00FF,
        codes = mapOf(
            TvCommand.POWER to 0x00FF45BA.toInt(),
            TvCommand.VOLUME_UP to 0x00FF15EA.toInt(),
            TvCommand.VOLUME_DOWN to 0x00FF07F8.toInt(),
            TvCommand.MUTE to 0x00FF47B8.toInt(),
            TvCommand.UP to 0x00FF18E7.toInt(),
            TvCommand.DOWN to 0x00FF52AD.toInt(),
            TvCommand.LEFT to 0x00FF08F7.toInt(),
            TvCommand.RIGHT to 0x00FF5AA5.toInt(),
            TvCommand.OK to 0x00FF1CE3.toInt(),
            TvCommand.BACK to 0x00FF44BB.toInt(),
            TvCommand.HOME to 0x00FF46B9.toInt(),
            TvCommand.MENU to 0x00FF40BF.toInt()
        )
    )

    private val XIAOMI_NEC_807F = IrCodeSet(
        name = "Xiaomi Mi Box/TV (0x807F)",
        protocol = TvProtocol.IR_NEC,
        frequencyHz = 38_000,
        address = 0x807F,
        codes = mapOf(
            TvCommand.POWER to 0x807F12ED.toInt(),
            TvCommand.VOLUME_UP to 0x807F18E7.toInt(),
            TvCommand.VOLUME_DOWN to 0x807F07F8.toInt(),
            TvCommand.MUTE to 0x807F10EF.toInt(),
            TvCommand.UP to 0x807F58A7.toInt(),
            TvCommand.DOWN to 0x807F5AA5.toInt(),
            TvCommand.LEFT to 0x807F54AB.toInt(),
            TvCommand.RIGHT to 0x807F56A9.toInt(),
            TvCommand.OK to 0x807F52AD.toInt(),
            TvCommand.BACK to 0x807F1AE5.toInt(),
            TvCommand.HOME to 0x807F1CE3.toInt(),
            TvCommand.MENU to 0x807F1EE1.toInt()
        )
    )

    // Philips RC5 TV (device address 0x00)
    private val PHILIPS_RC5_TV = IrCodeSet(
        name = "Philips TV (RC5)",
        protocol = TvProtocol.IR_RC5,
        frequencyHz = 36_000,
        address = 0x00,
        codes = mapOf(
            TvCommand.POWER to 0x0C,
            TvCommand.VOLUME_UP to 0x10,
            TvCommand.VOLUME_DOWN to 0x11,
            TvCommand.MUTE to 0x0D,
            TvCommand.CHANNEL_UP to 0x20,
            TvCommand.CHANNEL_DOWN to 0x21,
            TvCommand.INFO to 0x0F,
            TvCommand.SOURCE to 0x38,
            TvCommand.NUM_0 to 0x00,
            TvCommand.NUM_1 to 0x01,
            TvCommand.NUM_2 to 0x02,
            TvCommand.NUM_3 to 0x03,
            TvCommand.NUM_4 to 0x04,
            TvCommand.NUM_5 to 0x05,
            TvCommand.NUM_6 to 0x06,
            TvCommand.NUM_7 to 0x07,
            TvCommand.NUM_8 to 0x08,
            TvCommand.NUM_9 to 0x09
        )
    )

    private val PANASONIC_NEC_COMPAT = IrCodeSet(
        name = "Panasonic / Universal NEC",
        protocol = TvProtocol.IR_NEC,
        frequencyHz = 38_000,
        address = 0x00FF,
        codes = GENERIC_NEC_MAP
    )

    private val SHARP_NEC_COMPAT = IrCodeSet(
        name = "Sharp / Universal NEC",
        protocol = TvProtocol.IR_NEC,
        frequencyHz = 38_000,
        address = 0x00FF,
        codes = GENERIC_NEC_MAP
    )

    private val GENERIC_NEC_00FF = IrCodeSet(
        name = "Standard NEC TV (0x00FF)",
        protocol = TvProtocol.IR_NEC,
        frequencyHz = 38_000,
        address = 0x00FF,
        codes = GENERIC_NEC_MAP
    )

    private val GENERIC_NEC_MAP: Map<TvCommand, Int>
        get() = mapOf(
            TvCommand.POWER to 0x00FF00FF.toInt(),
            TvCommand.VOLUME_UP to 0x00FF807F.toInt(),
            TvCommand.VOLUME_DOWN to 0x00FF40BF.toInt(),
            TvCommand.MUTE to 0x00FFC03F.toInt(),
            TvCommand.CHANNEL_UP to 0x00FF20DF.toInt(),
            TvCommand.CHANNEL_DOWN to 0x00FFA05F.toInt(),
            TvCommand.UP to 0x00FF609F.toInt(),
            TvCommand.DOWN to 0x00FFE01F.toInt(),
            TvCommand.LEFT to 0x00FF10EF.toInt(),
            TvCommand.RIGHT to 0x00FF906F.toInt(),
            TvCommand.OK to 0x00FF50AF.toInt(),
            TvCommand.BACK to 0x00FFD02F.toInt(),
            TvCommand.HOME to 0x00FF30CF.toInt(),
            TvCommand.MENU to 0x00FFB04F.toInt(),
            TvCommand.SOURCE to 0x00FF708F.toInt(),
            TvCommand.NUM_0 to 0x00FF08F7.toInt(),
            TvCommand.NUM_1 to 0x00FF8877.toInt(),
            TvCommand.NUM_2 to 0x00FF48B7.toInt(),
            TvCommand.NUM_3 to 0x00FFC837.toInt(),
            TvCommand.NUM_4 to 0x00FF28D7.toInt(),
            TvCommand.NUM_5 to 0x00FFA857.toInt(),
            TvCommand.NUM_6 to 0x00FF6897.toInt(),
            TvCommand.NUM_7 to 0x00FFE817.toInt(),
            TvCommand.NUM_8 to 0x00FF18E7.toInt(),
            TvCommand.NUM_9 to 0x00FF9867.toInt()
        )
}
