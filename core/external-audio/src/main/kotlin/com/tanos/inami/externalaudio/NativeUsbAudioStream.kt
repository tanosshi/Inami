package com.tanos.inami.externalaudio

import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

private const val DIAGNOSTICS_WRITE_INTERVAL = 64

internal class NativeUsbAudioStream(
    private val handle: Long,
    override val sampleRateHz: Int,
    override val channelCount: Int,
    private val bytesPerSampleSlot: Int,
    override val bufferSizeInFrames: Long,
    private val onState: (ExternalAudioConnectionState, UsbDirectStreamStats?) -> Unit,
    private val onRelease: (NativeUsbAudioStream) -> Unit,
) : ExternalAudioStream {
    private val released = AtomicBoolean(false)
    private var writesSinceDiagnostics = 0

    override val bytesPerFrame: Int = channelCount * bytesPerSampleSlot

    override fun play() {
        withHandle(UsbAudioNativeBridge::nativePlay)
        onState(ExternalAudioConnectionState.STREAMING, stats())
    }

    override fun pause() {
        withHandle(UsbAudioNativeBridge::nativePause)
        onState(ExternalAudioConnectionState.PAUSED, stats())
    }

    override fun write(buffer: ByteBuffer): Int {
        if (released.get()) throw ExternalAudioStreamException(ExternalAudioError.DeviceDetached)
        if (!buffer.hasRemaining()) return 0
        val consumed = UsbAudioNativeBridge.write(handle, buffer)
        if (consumed < 0) {
            val error = ExternalAudioError.NativeFailure("write", consumed)
            onState(ExternalAudioConnectionState.ERROR, stats().copy(lastNativeError = consumed))
            throw ExternalAudioStreamException(error)
        }
        buffer.position(buffer.position() + consumed)
        if (consumed > 0 && ++writesSinceDiagnostics >= DIAGNOSTICS_WRITE_INTERVAL) {
            writesSinceDiagnostics = 0
            onState(ExternalAudioConnectionState.STREAMING, stats())
        }
        return consumed
    }

    override fun flush() = withHandle(UsbAudioNativeBridge::nativeFlush)

    override fun stop() {
        withHandle(UsbAudioNativeBridge::nativeStop)
        onState(ExternalAudioConnectionState.READY, stats())
    }

    override fun release() {
        if (released.get()) return
        val finalStats = stats()
        if (!released.compareAndSet(false, true)) return
        UsbAudioNativeBridge.nativeRelease(handle)
        onState(ExternalAudioConnectionState.READY, finalStats)
        onRelease(this)
    }

    override fun positionUs(): Long {
        if (released.get()) return 0
        val frames = UsbAudioNativeBridge.nativePositionFrames(handle).coerceAtLeast(0)
        return frames * 1_000_000L / sampleRateHz
    }

    override fun isStalled(): Boolean = !released.get() && UsbAudioNativeBridge.nativeIsStalled(handle)

    override fun stats(): UsbDirectStreamStats {
        if (released.get()) return UsbDirectStreamStats()
        val values = UsbAudioNativeBridge.nativeStats(handle)
        return UsbDirectStreamStats(
            writtenFrames = values.getOrElse(0) { 0 },
            playedFrames = values.getOrElse(1) { 0 },
            bufferedFrames = values.getOrElse(2) { 0 },
            underrunCount = values.getOrElse(3) { 0 },
            packetErrorCount = values.getOrElse(4) { 0 },
            shortTransferCount = values.getOrElse(5) { 0 },
            lastNativeError = values.getOrElse(6) { 0 }.toInt(),
            feedbackErrorCount = values.getOrElse(7) { 0 },
            measuredRateMilliHz = values.getOrElse(8) { 0 },
            driftPpm = values.getOrElse(9) { 0 },
        )
    }

    private inline fun withHandle(action: (Long) -> Unit) {
        if (!released.get()) action(handle)
    }
}
