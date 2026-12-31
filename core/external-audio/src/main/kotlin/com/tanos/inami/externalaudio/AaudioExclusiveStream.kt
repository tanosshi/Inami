package com.tanos.inami.externalaudio

import android.os.Build
import com.tanos.inami.externalaudio.AaudioNativeBridge as Native
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * An exclusive AAudio stream on the phone's own output, so the internal jack or a USB-C dongle bypasses Android's
 * mixer. The stream only exists when the post-open read-back confirmed the exclusive grant.
 */
class AaudioExclusiveStream internal constructor(
    private val handle: Long,
    private val grant: Native.AaudioGrant,
    private val encoding: UsbPcmEncoding,
) : ExternalAudioStream {
    private val released = AtomicBoolean(false)
    /** Calls share it and only release waits for them, because a write can block for a while. */
    private val handleLock = ReentrantReadWriteLock()

    override val sampleRateHz: Int get() = grant.sampleRateHz
    override val outputSampleRateHz: Int get() = grant.sampleRateHz
    override val channelCount: Int get() = grant.channelCount
    override val bytesPerFrame: Int get() = encoding.bytesPerSample * grant.channelCount
    override val bufferSizeInFrames: Long get() = grant.bufferCapacityFrames.toLong()

    override val isReleased: Boolean get() = released.get()

    override fun play() {
        whileOpen { Native.play(handle) }
    }

    override fun pause() {
        whileOpen { Native.pause(handle) }
    }

    override fun write(buffer: ByteBuffer): Int {
        if (!buffer.hasRemaining() && !released.get()) return 0
        val frames = whileOpen { Native.write(handle, buffer) }
            ?: throw ExternalAudioStreamException(ExternalAudioError.DeviceDetached)
        if (frames < 0) {
            val error = if (frames == ENODEV) {
                ExternalAudioError.DeviceDetached
            } else {
                ExternalAudioError.NativeFailure("aaudio write", frames)
            }
            throw ExternalAudioStreamException(error)
        }
        val consumed = (frames * bytesPerFrame).coerceAtMost(buffer.remaining())
        buffer.position(buffer.position() + consumed)
        return consumed
    }

    override fun flush() {
        whileOpen { Native.flush(handle) }
    }

    override fun drain() {
        whileOpen { Native.drain(handle) }
    }

    override fun setVolume(volume: Float) {
        whileOpen { Native.setVolume(handle, volume) }
    }

    override fun release() {
        handleLock.write {
            if (released.compareAndSet(false, true)) Native.release(handle)
        }
    }

    override fun positionUs(): Long {
        val frames = whileOpen { Native.positionFrames(handle) } ?: return 0
        return frames * 1_000_000L / outputSampleRateHz
    }

    override fun isStalled(): Boolean = whileOpen { Native.isStalled(handle) } ?: false

    override fun isDrained(): Boolean = released.get()

    override fun stats(): UsbDirectStreamStats {
        val values = whileOpen { Native.stats(handle) } ?: return UsbDirectStreamStats()
        fun value(index: Int): Long = values.getOrElse(index) { 0 }
        return UsbDirectStreamStats(
            writtenFrames = value(STAT_WRITTEN),
            playedFrames = value(STAT_PLAYED),
            bufferedFrames = value(STAT_BUFFERED),
            underrunCount = value(STAT_XRUNS),
            lastNativeError = value(STAT_LAST_ERROR).toInt(),
            inexactSampleCount = value(STAT_INEXACT),
            clockReadbackRateHz = value(STAT_RATE).toInt(),
        )
    }

    private inline fun <T> whileOpen(action: () -> T): T? =
        handleLock.read { if (released.get()) null else action() }

    private companion object {
        const val ENODEV = -19
        const val STAT_WRITTEN = 0
        const val STAT_PLAYED = 1
        const val STAT_BUFFERED = 2
        const val STAT_XRUNS = 3
        const val STAT_LAST_ERROR = 6
        const val STAT_INEXACT = 10
        const val STAT_RATE = 15
    }
}

/** Opens the exclusive AAudio output and refuses the path unless Android really granted it. */
object AaudioExclusiveOutput {
    val supported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Native.available

    @Throws(ExternalAudioStreamException::class)
    fun open(request: UsbPcmRequest, burstFrames: Int): AaudioExclusiveStream {
        if (!supported) {
            throw ExternalAudioStreamException(
                ExternalAudioError.ExclusiveDenied("Exclusive AAudio is unavailable on this device"),
            )
        }
        val result = Native.open(
            sampleRateHz = request.sampleRateHz,
            channelCount = request.channelCount,
            encoding = request.encoding,
            framesPerBurst = burstFrames.coerceAtLeast(MIN_BURST_FRAMES),
        )
        val grant = result.grant
        if (result.handle == 0L || grant == null) {
            throw ExternalAudioStreamException(ExternalAudioError.ExclusiveDenied(denialReason(request, grant, result.errorCode)))
        }
        return AaudioExclusiveStream(result.handle, grant, request.encoding)
    }

    private fun denialReason(
        request: UsbPcmRequest,
        grant: Native.AaudioGrant?,
        errorCode: Int,
    ): String = when {
        errorCode == Native.ERROR_NATIVE_UNAVAILABLE -> "Exclusive AAudio is unavailable on this device"
        grant != null && grant.sharingMode != Native.SHARING_MODE_EXCLUSIVE ->
            "Android kept the shared mixer instead of handing over the output"
        grant != null && grant.sampleRateHz > 0 && grant.sampleRateHz != request.sampleRateHz ->
            "Android opened it at ${DacSupportProfile.rateLabel(grant.sampleRateHz)} instead of " +
                DacSupportProfile.rateLabel(request.sampleRateHz)
        grant != null && grant.format != 0 && grant.format != grantedFormat(request.encoding) ->
            "Android opened the output in another format"
        errorCode == Native.ERROR_ACCESS_DENIED -> "Android refused exclusive access to the output"
        else -> "Android refused exclusive audio access (error $errorCode)"
    }

    private fun grantedFormat(encoding: UsbPcmEncoding): Int = when (encoding) {
        UsbPcmEncoding.PCM_16 -> Native.FORMAT_PCM_I16
        // PCM_I32 only exists from Android 12; older releases widen 24/32-bit to float instead.
        UsbPcmEncoding.PCM_24, UsbPcmEncoding.PCM_32 -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Native.FORMAT_PCM_I32 else Native.FORMAT_PCM_FLOAT
        }
        UsbPcmEncoding.PCM_FLOAT -> Native.FORMAT_PCM_FLOAT
    }

    private const val MIN_BURST_FRAMES = 96
}
