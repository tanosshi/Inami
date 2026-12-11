package com.tanos.inami.externalaudio

import java.nio.ByteBuffer

class XiphPacketDecoder private constructor(private var handle: Long) : AutoCloseable {
    val channelCount: Int = nativeChannels(handle)

    /** Reused for every packet: valid up to the count [decode] returned, until the next call. */
    val samples = ShortArray(MAX_FRAMES_PER_PACKET * channelCount)

    fun reset() {
        if (handle != 0L) nativeReset(handle)
    }

    fun decode(packet: ByteBuffer, size: Int): Int {
        check(handle != 0L) { "Decoder released" }
        require(packet.isDirect) { "Packet buffer must be direct" }
        return nativeDecode(handle, packet, size, samples).coerceAtLeast(0)
    }

    override fun close() {
        if (handle != 0L) {
            nativeRelease(handle)
            handle = 0L
        }
    }

    companion object {
        private const val MAX_FRAMES_PER_PACKET = 8_192

        private val available: Boolean by lazy {
            runCatching { System.loadLibrary("inami_codecs") }.isSuccess
        }

        fun vorbis(identificationHeader: ByteArray, setupHeader: ByteArray): XiphPacketDecoder? {
            if (!available) return null
            val handle = nativeOpenVorbis(identificationHeader, setupHeader)
            return if (handle == 0L) null else XiphPacketDecoder(handle)
        }

        fun opus(opusHead: ByteArray): XiphPacketDecoder? {
            if (!available) return null
            val handle = nativeOpenOpus(opusHead)
            return if (handle == 0L) null else XiphPacketDecoder(handle)
        }

        @JvmStatic private external fun nativeOpenVorbis(identification: ByteArray, setup: ByteArray): Long
        @JvmStatic private external fun nativeOpenOpus(head: ByteArray): Long
        @JvmStatic private external fun nativeChannels(handle: Long): Int
        @JvmStatic private external fun nativeReset(handle: Long)
        @JvmStatic private external fun nativeDecode(handle: Long, packet: ByteBuffer, size: Int, output: ShortArray): Int
        @JvmStatic private external fun nativeRelease(handle: Long)
    }
}
