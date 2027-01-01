package com.tanos.inami.externalaudio

/** Reads and presets the speaker layout of a Media3 FFmpeg decoder, which Media3 itself reduces to a channel count. */
object FfmpegChannelLayout {
    private val available: Boolean by lazy { runCatching { System.loadLibrary("inami_codecs") }.isSuccess }

    /** FFmpeg's channel mask of an AVCodecContext, or 0 when it has none. */
    fun mask(codecContext: Long): Long = if (available) nativeMask(codecContext) else 0L

    fun declare(codecContext: Long, channels: Int): Boolean = available && nativeDeclare(codecContext, channels)

    private external fun nativeMask(codecContext: Long): Long

    private external fun nativeDeclare(codecContext: Long, channels: Int): Boolean
}
