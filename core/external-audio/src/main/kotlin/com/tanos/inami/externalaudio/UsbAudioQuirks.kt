package com.tanos.inami.externalaudio

/**
 * Per-device workarounds ported from Linux snd-usb-audio (sound/usb/quirks.c, implicit.c), keyed by VID:PID the
 * way the kernel keys them: the first matching row wins, and a vendor row matches every product of that vendor.
 * [flags] bits are shared with usb_quirks.h.
 */
internal object UsbAudioQuirks {
    const val SKIP_RATE_READBACK = 1 shl 0
    const val CONTROL_DELAY_20MS = 1 shl 1
    const val CONTROL_DELAY_1MS = 1 shl 2
    const val CONTROL_DELAY_5MS = 1 shl 3
    const val INTERFACE_DELAY = 1 shl 4
    const val SKIP_CLOCK_SELECTOR = 1 shl 5
    const val ALWAYS_SET_RATE = 1 shl 6
    const val IGNORE_CLOCK_SOURCE = 1 shl 7
    const val FIXED_RATE = 1 shl 8
    const val VALIDATE_RATES = 1 shl 9
    const val INTERFACE_FIRST = 1 shl 10
    const val GENERIC_IMPLICIT_FEEDBACK = 1 shl 11
    const val SKIP_IMPLICIT_FEEDBACK = 1 shl 12
    const val RAW_DSD = 1 shl 13
    const val ITF_DSD_LAST_ALT = 1 shl 14
    const val TX_LENGTH_PREFIX = 1 shl 15
    const val RESET_INTERFACE_ON_RESTART = 1 shl 16
    const val KEEP_INTERFACE_ON_RATE_CHANGE = 1 shl 17
    const val SWAP_RATES = 1 shl 18
    const val TENOR_FEEDBACK = 1 shl 19
    const val SNAP_FEEDBACK = 1 shl 20
    const val SKIP_FIRST_FEEDBACK = 1 shl 21
    const val SLOW_CLOCK = 1 shl 22
    const val RATE_ON_CAPTURE_ENDPOINT = 1 shl 23
    const val ROLAND_RATE = 1 shl 24

    private class Row(val vendorId: Int, val productId: Int?, val flags: Int)

    private fun device(vendorId: Int, productId: Int, flags: Int) = Row(vendorId, productId, flags)
    private fun vendor(vendorId: Int, flags: Int) = Row(vendorId, null, flags)

    private val rows = listOf(
        device(0x001f, 0x0b21, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x001f, 0x0b23, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x0020, 0x0b21, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x0124, 0x0c21, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x0124, 0x0c36, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x03f0, 0x0c56, FIXED_RATE),
        device(0x03f0, 0x654a, SKIP_RATE_READBACK),
        device(0x041e, 0x4080, SKIP_RATE_READBACK),
        device(0x045e, 0x083c, SKIP_RATE_READBACK or CONTROL_DELAY_20MS),
        device(0x045e, 0x070f, 0),
        device(0x046d, 0x0807, CONTROL_DELAY_1MS),
        device(0x046d, 0x0808, CONTROL_DELAY_1MS),
        device(0x046d, 0x0809, CONTROL_DELAY_1MS),
        device(0x046d, 0x0819, CONTROL_DELAY_1MS),
        device(0x046d, 0x081b, CONTROL_DELAY_1MS),
        device(0x046d, 0x081d, CONTROL_DELAY_1MS),
        device(0x046d, 0x0825, CONTROL_DELAY_1MS),
        device(0x046d, 0x0826, CONTROL_DELAY_1MS),
        device(0x046d, 0x084c, SKIP_RATE_READBACK or CONTROL_DELAY_1MS),
        device(0x046d, 0x08ca, CONTROL_DELAY_1MS),
        device(0x046d, 0x08e5, SKIP_RATE_READBACK),
        device(0x046d, 0x0991, CONTROL_DELAY_1MS),
        device(0x046d, 0x09a2, CONTROL_DELAY_1MS),
        device(0x046d, 0x09a4, CONTROL_DELAY_1MS),
        device(0x046d, 0x0a8f, CONTROL_DELAY_1MS),
        device(0x046d, 0x0aba, 0),
        device(0x046d, 0x0af7, CONTROL_DELAY_1MS or INTERFACE_DELAY),
        device(0x0493, 0x4170, SNAP_FEEDBACK),
        device(0x0499, 0x1506, GENERIC_IMPLICIT_FEEDBACK),
        device(0x0499, 0x1509, GENERIC_IMPLICIT_FEEDBACK),
        device(0x0499, 0x1516, GENERIC_IMPLICIT_FEEDBACK),
        device(0x0499, 0x1764, ALWAYS_SET_RATE),
        device(0x0499, 0x1773, ALWAYS_SET_RATE),
        device(0x0499, 0x3108, SKIP_RATE_READBACK),
        device(0x04d8, 0xfeea, SKIP_RATE_READBACK),
        device(0x04e8, 0xa051, SKIP_CLOCK_SELECTOR or CONTROL_DELAY_5MS),
        device(0x0525, 0xa4ad, KEEP_INTERFACE_ON_RATE_CHANGE),
        device(0x054c, 0x0b8c, INTERFACE_FIRST),
        device(0x0556, 0x0014, SKIP_RATE_READBACK),
        device(0x05a3, 0x9420, SKIP_RATE_READBACK),
        device(0x05a7, 0x1020, SKIP_RATE_READBACK),
        device(0x05fc, 0x0231, SKIP_RATE_READBACK),
        device(0x0624, 0x3d3f, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x0644, 0x8038, TENOR_FEEDBACK or CONTROL_DELAY_20MS or INTERFACE_DELAY),
        device(0x0644, 0x8043, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS or INTERFACE_DELAY),
        device(0x0644, 0x8044, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS or INTERFACE_DELAY or RESET_INTERFACE_ON_RESTART),
        device(0x0644, 0x8047, CONTROL_DELAY_20MS or INTERFACE_DELAY or RESET_INTERFACE_ON_RESTART),
        device(0x0644, 0x804a, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS or INTERFACE_DELAY),
        device(0x0644, 0x805f, RESET_INTERFACE_ON_RESTART),
        device(0x0644, 0x806b, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS or INTERFACE_DELAY or RESET_INTERFACE_ON_RESTART),
        device(0x0644, 0x807d, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS or INTERFACE_DELAY or RESET_INTERFACE_ON_RESTART),
        device(0x0644, 0x806c, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS or INTERFACE_DELAY or RESET_INTERFACE_ON_RESTART),
        device(0x0661, 0x0883, RAW_DSD),
        device(0x0666, 0x0880, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY or CONTROL_DELAY_5MS),
        device(0x0711, 0x5800, SKIP_RATE_READBACK),
        device(0x074d, 0x3553, SKIP_RATE_READBACK),
        device(0x0763, 0x2030, GENERIC_IMPLICIT_FEEDBACK),
        device(0x0763, 0x2031, GENERIC_IMPLICIT_FEEDBACK),
        device(0x0763, 0x2080, GENERIC_IMPLICIT_FEEDBACK),
        device(0x0763, 0x2081, GENERIC_IMPLICIT_FEEDBACK),
        device(0x0763, 0x2084, SKIP_RATE_READBACK),
        device(0x07fd, 0x0004, SLOW_CLOCK or VALIDATE_RATES),
        device(0x07fd, 0x0005, SLOW_CLOCK or VALIDATE_RATES),
        device(0x07fd, 0x000b, CONTROL_DELAY_1MS),
        device(0x0951, 0x16ad, CONTROL_DELAY_1MS),
        device(0x0a73, 0x003a, ALWAYS_SET_RATE),
        device(0x0b0e, 0x0349, CONTROL_DELAY_1MS),
        device(0x0bda, 0x8808, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x0c45, 0x6340, SKIP_RATE_READBACK),
        device(0x0c45, 0x636b, SKIP_RATE_READBACK),
        device(0x0d8c, 0x0014, CONTROL_DELAY_1MS),
        device(0x0582, 0x0120, ROLAND_RATE or SKIP_RATE_READBACK),
        device(0x0582, 0x012f, ROLAND_RATE or SKIP_RATE_READBACK),
        device(0x08e4, 0x0163, RATE_ON_CAPTURE_ENDPOINT or SKIP_RATE_READBACK),
        device(0x08e4, 0x017f, RATE_ON_CAPTURE_ENDPOINT or SKIP_RATE_READBACK),
        device(0x08e4, 0x0191, RATE_ON_CAPTURE_ENDPOINT or SKIP_RATE_READBACK),
        device(0x0d8c, 0x0102, SKIP_RATE_READBACK),
        device(0x0e0b, 0xfa01, SKIP_RATE_READBACK),
        device(0x0ecb, 0x205c, FIXED_RATE),
        device(0x0ecb, 0x2125, FIXED_RATE),
        device(0x0ecb, 0x2069, FIXED_RATE),
        device(0x0fd9, 0x0070, GENERIC_IMPLICIT_FEEDBACK),
        device(0x0fd9, 0x00a6, GENERIC_IMPLICIT_FEEDBACK),
        device(0x1101, 0x0003, SKIP_RATE_READBACK),
        device(0x1237, 0x17b8, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x12d1, 0x3a07, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x1224, 0x2a25, SKIP_RATE_READBACK),
        device(0x1395, 0x740a, SKIP_RATE_READBACK),
        device(0x1397, 0x0507, GENERIC_IMPLICIT_FEEDBACK),
        device(0x1397, 0x0508, GENERIC_IMPLICIT_FEEDBACK),
        device(0x1397, 0x0509, GENERIC_IMPLICIT_FEEDBACK),
        device(0x1397, 0x0510, GENERIC_IMPLICIT_FEEDBACK),
        device(0x1415, 0x2000, SKIP_RATE_READBACK),
        device(0x152a, 0x85dd, RAW_DSD),
        device(0x152a, 0x880a, 0),
        device(0x1532, 0x0e06, SKIP_RATE_READBACK),
        device(0x154e, 0x1002, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS),
        device(0x154e, 0x1003, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS),
        device(0x154e, 0x3005, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS),
        device(0x154e, 0x3006, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS),
        device(0x154e, 0x300b, RAW_DSD),
        device(0x154e, 0x500e, IGNORE_CLOCK_SOURCE),
        device(0x1686, 0x00dd, TX_LENGTH_PREFIX or CONTROL_DELAY_1MS),
        device(0x16d0, 0x0ab1, RAW_DSD),
        device(0x16d0, 0xeca1, RAW_DSD),
        device(0x17ef, 0x3083, SKIP_RATE_READBACK),
        device(0x1852, 0x5034, TENOR_FEEDBACK),
        device(0x1852, 0x5062, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS),
        device(0x1852, 0x5065, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS),
        device(0x1901, 0x0191, SKIP_RATE_READBACK),
        device(0x194f, 0x0301, SKIP_RATE_READBACK),
        device(0x19f7, 0x0035, SKIP_RATE_READBACK),
        device(0x1bcf, 0x2281, SKIP_RATE_READBACK),
        device(0x1bcf, 0x2283, SKIP_RATE_READBACK),
        device(0x1ff7, 0x0f81, SKIP_RATE_READBACK),
        device(0x20b1, 0x2009, SKIP_IMPLICIT_FEEDBACK or RAW_DSD),
        device(0x21b4, 0x0081, SKIP_RATE_READBACK),
        device(0x21b4, 0x0230, RAW_DSD),
        device(0x21b4, 0x0232, RAW_DSD),
        device(0x22e8, 0xca10, RAW_DSD),
        device(0x2522, 0x0007, INTERFACE_FIRST),
        device(0x25aa, 0x600b, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x262a, 0x0001, RAW_DSD),
        device(0x262a, 0x1a0b, RAW_DSD),
        device(0x262a, 0x9302, RAW_DSD),
        device(0x2772, 0x0502, 0),
        device(0x2912, 0x30c8, SKIP_RATE_READBACK),
        device(0x2b53, 0x0023, GENERIC_IMPLICIT_FEEDBACK),
        device(0x2b53, 0x0024, GENERIC_IMPLICIT_FEEDBACK),
        device(0x2b53, 0x0031, GENERIC_IMPLICIT_FEEDBACK),
        device(0x2b73, 0x000a, RATE_ON_CAPTURE_ENDPOINT or SKIP_RATE_READBACK),
        device(0x2b73, 0x0013, RATE_ON_CAPTURE_ENDPOINT or SKIP_RATE_READBACK),
        device(0x2b73, 0x0034, RATE_ON_CAPTURE_ENDPOINT or SKIP_RATE_READBACK),
        device(0x2b73, 0x0047, GENERIC_IMPLICIT_FEEDBACK),
        device(0x2bdf, 0x0280, CONTROL_DELAY_1MS),
        device(0x2d95, 0x8011, CONTROL_DELAY_1MS),
        device(0x2d95, 0x8021, CONTROL_DELAY_1MS),
        device(0x2fc6, 0xf06b, CONTROL_DELAY_20MS),
        device(0x2fc6, 0xf0b5, CONTROL_DELAY_1MS),
        device(0x2fc6, 0xf0b7, CONTROL_DELAY_1MS),
        device(0x3255, 0x0000, ITF_DSD_LAST_ALT or CONTROL_DELAY_20MS),
        device(0x32bb, 0x0004, RAW_DSD),
        device(0x3302, 0x17c2, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x3302, 0x39c3, RAW_DSD),
        device(0x3443, 0x930d, SKIP_RATE_READBACK),
        device(0x3443, 0xe972, SKIP_RATE_READBACK),
        device(0x35d8, 0x011d, RAW_DSD),
        device(0x3654, 0x4a55, SKIP_RATE_READBACK or INTERFACE_DELAY),
        device(0x36f9, 0xc009, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x3703, 0x2000, SWAP_RATES),
        device(0x3c20, 0x3d21, RESET_INTERFACE_ON_RESTART or INTERFACE_DELAY),
        device(0x413c, 0xa506, SKIP_RATE_READBACK),
        device(0x84ef, 0x002a, GENERIC_IMPLICIT_FEEDBACK),
        vendor(0x045e, SKIP_RATE_READBACK),
        vendor(0x046d, CONTROL_DELAY_1MS),
        vendor(0x047f, SKIP_RATE_READBACK or CONTROL_DELAY_20MS),
        vendor(0x0644, CONTROL_DELAY_20MS or INTERFACE_DELAY),
        vendor(0x07fd, VALIDATE_RATES),
        device(0x1235, 0x8006, 0),
        device(0x1235, 0x800a, 0),
        device(0x1235, 0x800c, 0),
        device(0x1235, 0x8016, 0),
        device(0x1235, 0x801c, 0),
        vendor(0x1235, SKIP_CLOCK_SELECTOR),
        vendor(0x1511, RAW_DSD),
        vendor(0x152a, RAW_DSD),
        vendor(0x18d1, RAW_DSD),
        vendor(0x1de7, SKIP_RATE_READBACK),
        vendor(0x20b1, RAW_DSD),
        vendor(0x21ed, RAW_DSD),
        vendor(0x22d9, RAW_DSD),
        vendor(0x23ba, CONTROL_DELAY_20MS or INTERFACE_DELAY or RAW_DSD or SKIP_FIRST_FEEDBACK),
        vendor(0x25ce, RAW_DSD),
        vendor(0x2622, RAW_DSD),
        vendor(0x2708, 0),
        vendor(0x2772, RAW_DSD),
        vendor(0x278b, RAW_DSD),
        vendor(0x292b, RAW_DSD),
        vendor(0x2972, RAW_DSD),
        vendor(0x2ab6, RAW_DSD),
        vendor(0x2afd, RAW_DSD),
        vendor(0x2d87, RAW_DSD),
        vendor(0x2fc6, RAW_DSD),
        vendor(0x3336, RAW_DSD),
        vendor(0x3353, RAW_DSD),
        vendor(0x35f4, RAW_DSD),
        vendor(0x3842, RAW_DSD),
        vendor(0xc502, RAW_DSD),
    )

    fun flagsFor(vendorId: Int, productId: Int): Int =
        rows.firstOrNull { it.vendorId == vendorId && (it.productId == null || it.productId == productId) }?.flags ?: 0

    /**
     * Alternate settings that firmware declares as plain PCM but that carry native DSD (format.c's
     * snd_usb_interface_dsd_format_quirks). PCM sent there plays as noise, so they are never used for PCM.
     */
    fun isVendorDsdAlternate(vendorId: Int, productId: Int, alternateSetting: Int, bcdDevice: Int): Boolean {
        val id = (vendorId shl 16) or productId
        if (vendorId == 0x23ba && productId < 0x0110) return alternateSetting in 2..3
        return when (id) {
            in XMOS_DSD_ON_ALT_2 -> alternateSetting == 2
            in XMOS_DSD_ON_ALT_3 -> alternateSetting == 3
            AMANERO_COMBO_384 -> alternateSetting == 2 && bcdDevice in setOf(0x199, 0x19b, 0x203)
            0x16d00a23 -> alternateSetting == 2
            else -> false
        }
    }

    /**
     * The rates one alternate setting really runs, for interfaces whose clock lists rates that belong to another
     * alternate setting (format.c focusrite_valid_sample_rate and s1810c_valid_sample_rate). Null when all are real.
     */
    fun alternateRates(
        vendorId: Int,
        productId: Int,
        alternateSetting: Int,
        alternateCount: Int,
        /** From Focusrite's longer format descriptor. */
        declaredMaximumRate: Int?,
        validAlternatesReadable: Boolean,
    ): Set<Int>? {
        if (vendorId == 0x194f && productId in PRESONUS_STUDIO_18) return ratePairs.getOrNull(alternateSetting - 1)
        if (vendorId != 0x1235) return null
        if (declaredMaximumRate != null) {
            val index = ratePairs.indexOfFirst { declaredMaximumRate in it }
            if (index < 0) return null
            return if (validAlternatesReadable) ratePairs[index] else ratePairs.take(index + 1).flatten().toSet()
        }
        if (!validAlternatesReadable || alternateCount <= 2) return null
        return ratePairs.getOrNull(alternateSetting - 1)
    }

    private val ratePairs = listOf(setOf(44_100, 48_000), setOf(88_200, 96_000), setOf(176_400, 192_000))
    private val PRESONUS_STUDIO_18 = setOf(0x010c, 0x010d, 0x0107)

    /** Playback endpoints whose clock follows a fixed capture endpoint (implicit.c's playback_implicit_fb_quirks). */
    fun fixedImplicitFeedback(vendorId: Int, productId: Int): Pair<Int, Int>? =
        FIXED_IMPLICIT_FEEDBACK[(vendorId shl 16) or productId]

    private const val AMANERO_COMBO_384 = 0x16d0071a
    private val XMOS_DSD_ON_ALT_2 = setOf(0x139f5504, 0x20b13089, 0x25220007, 0x25220009, 0x25220012, 0x27720230)
    private val XMOS_DSD_ON_ALT_3 = setOf(
        0x0d8c0316, 0x10cb0103, 0x16d006b2, 0x16d006b4, 0x16d00733, 0x16d009d8, 0x16d009db, 0x16d009dd,
        0x16d00ab1, 0x16d0eca1, 0x1db50003, 0x20a04143, 0x22e1ca01, 0x249c9326, 0x26160106, 0x26220041,
        0x26220061, 0x278b5100, 0x27f73002, 0x29a20086, 0x6b420042,
    )

    private val FIXED_IMPLICIT_FEEDBACK = mapOf(
        0x07632030 to (0x81 to 3),
        0x07632031 to (0x81 to 3),
        0x07632080 to (0x81 to 2),
        0x07632081 to (0x81 to 2),
        0x24668010 to (0x81 to 2),
        0x31e90001 to (0x81 to 2),
        0x31e90002 to (0x81 to 2),
        0x0499172f to (0x81 to 2),
        0x0d9a00df to (0x81 to 2),
        0x19f7000a to (0x84 to 3),
        0x22f00006 to (0x81 to 3),
        0x1686f029 to (0x82 to 2),
        0x24668003 to (0x86 to 2),
        0x0499172a to (0x86 to 2),
    )
}
