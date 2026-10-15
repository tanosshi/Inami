package com.tanos.inami.externalaudio

internal object UsbPacketMath {
    private const val LENGTH_PREFIX_BYTES = 4

    fun intervalsPerSecond(highSpeed: Boolean, interval: Int): Int =
        if (highSpeed) (8_000 shr (interval - 1).coerceIn(0, 7)).coerceAtLeast(1) else 1_000

    fun payloadBytes(maximumPacketSize: Int): Int =
        (maximumPacketSize and 0x7ff) * (1 + ((maximumPacketSize shr 11) and 0x3))

    fun maximumFrames(maximumPacketSize: Int, bytesPerFrame: Int, lengthPrefix: Boolean): Int {
        if (bytesPerFrame <= 0) return 0
        val payload = payloadBytes(maximumPacketSize) - if (lengthPrefix) LENGTH_PREFIX_BYTES else 0
        return (payload / bytesPerFrame).coerceAtLeast(0)
    }

    fun fits(
        rateHz: Int,
        maximumPacketSize: Int,
        interval: Int,
        bytesPerFrame: Int,
        highSpeed: Boolean,
        lengthPrefix: Boolean,
    ): Boolean {
        if (rateHz <= 0) return false
        val intervals = intervalsPerSecond(highSpeed, interval)
        val nominal = (rateHz + intervals - 1) / intervals
        return nominal <= maximumFrames(maximumPacketSize, bytesPerFrame, lengthPrefix)
    }
}
