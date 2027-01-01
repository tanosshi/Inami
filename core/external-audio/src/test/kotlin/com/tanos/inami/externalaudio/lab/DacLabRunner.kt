package com.tanos.inami.externalaudio.lab

import com.tanos.inami.externalaudio.ExternalAudioStreamException
import com.tanos.inami.externalaudio.NativeUsbAudioStream
import com.tanos.inami.externalaudio.UsbAlternateProbe
import com.tanos.inami.externalaudio.UsbAudioCapabilities
import com.tanos.inami.externalaudio.UsbAudioDescriptorParser
import com.tanos.inami.externalaudio.UsbAudioFormat
import com.tanos.inami.externalaudio.UsbAudioNativeBridge
import com.tanos.inami.externalaudio.UsbClockPath
import com.tanos.inami.externalaudio.UsbDirectStreamRequest
import com.tanos.inami.externalaudio.UsbOutputPlan
import com.tanos.inami.externalaudio.UsbOutputPlanner
import com.tanos.inami.externalaudio.UsbPcmRequest
import com.tanos.inami.model.UsbBufferProfile
import com.tanos.inami.model.UsbResamplerQuality
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.random.Random

internal class CaseResult(val case: LabCase, val problems: List<String>, val labError: String?, val hostGaps: Int, val seconds: Double) {
    val passed: Boolean get() = problems.isEmpty() && labError == null
}

/** Plays one [LabCase] through Inami's parser, planner and native engine into a fake DAC on a virtual USB port. */
internal class DacLabRunner(
    private val case: LabCase,
    private val decoded: DecodedMedia? = null,
    private val refuseTransfers: Boolean = false,
) {
    private val spec = case.spec
    private val random = Random(case.seed xor 0x5EED)
    private val problems: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()
    private var hostGaps = 0

    fun run(): CaseResult {
        val started = System.nanoTime()
        val dac = FakeDac(spec)
        var labError: String? = null
        UsbIpDacServer(dac).use { server ->
            try {
                server.start()
                VirtualUsbPort.attach(server.port, spec).use { play(dac, it) }
            } catch (error: Exception) {
                labError = error.toString()
            }
            server.failure?.let { labError = "fake DAC failed: $it" }
        }
        return CaseResult(case, problems, labError, hostGaps, (System.nanoTime() - started) / 1e9)
    }

    private fun play(dac: FakeDac, port: VirtualUsbPort) {
        val capabilities = UsbAudioDescriptorParser.parse(port.rawDescriptors, 1).getOrElse {
            problems += "parser refused the DAC: $it"
            return
        }
        problems += PlanOracle.descriptorProblems(spec, capabilities)
        val probed = withDevice(port) { probe(it, capabilities) }
        val verified = probed.alternateProbes.any(UsbAlternateProbe::passed)
        if (spec.fault == DacFault.ClockNeverValid) {
            if (verified) problems += "accepted a DAC whose clock never becomes valid"
            return
        }
        if (!verified) {
            problems += "silent probe failed: ${probed.alternateProbes.joinToString { "alt ${it.alternateSetting} at ${it.sampleRateHz}: ${it.code}" }}"
            return
        }
        for ((index, track) in case.tracks.withIndex()) {
            val plan = UsbOutputPlanner.plan(probed, track, allowResampling = true, allowChannelMixing = true)
            val wrong = PlanOracle.planProblems(spec, track, plan)
            if (wrong.isNotEmpty() || plan == null) {
                problems += wrong
                return
            }
            val before = problems.size
            playTrack(dac, port, probed, track, plan)
            if (case.tracks.size > 1 && problems.size > before) {
                problems[before] = "song ${index + 1} (${track.label}): ${problems[before]}"
                return
            }
        }
    }

    private fun playTrack(dac: FakeDac, port: VirtualUsbPort, capabilities: UsbAudioCapabilities, track: UsbPcmRequest, plan: UsbOutputPlan) {
        val stops = case.scenario == Scenario.PAUSE_STOP || (case.scenario == Scenario.ABUSE && random.nextBoolean())
        val request = UsbDirectStreamRequest(track, plan, case.buffer, UsbResamplerQuality.VERY_HIGH, keepAliveWhilePaused = !stops)
        val profile = bufferProfile(plan.outputRateHz)
        dac.clearRecordings()
        val opened = withDevice(port) { UsbAudioNativeBridge.open(it, capabilities, request, profile) }
        if (opened.handle == 0L) {
            problems += "engine refused ${plan.outputRateHz} Hz on alternate ${plan.format.alternateSetting}: error ${opened.code}"
            return
        }
        val stream = NativeUsbAudioStream(opened.handle, request, profile.ringBufferFrames, { _, _ -> }, {})
        dac.armFaults()
        try {
            if (refuseTransfers) {
                expectRefusal(port, stream, track)
                return
            }
            when (spec.fault) {
                is DacFault.Unplugged -> expectDeviceLoss(stream, track)
                is DacFault.Frozen -> expectStall(stream, track)
                else -> playAndVerify(dac, stream, track, plan)
            }
        } catch (error: ExternalAudioStreamException) {
            problems += "stream failed: ${error.error}"
        } finally {
            val releaseStarted = System.nanoTime()
            stream.release()
            val releaseMs = (System.nanoTime() - releaseStarted) / 1_000_000
            // A frozen DAC leaves transfers for the kernel to cancel, which takes the engine's full reap window.
            if (releaseMs > RELEASE_LIMIT_MS) problems += "release took $releaseMs ms"
        }
    }

    private fun playAndVerify(dac: FakeDac, stream: NativeUsbAudioStream, track: UsbPcmRequest, plan: UsbOutputPlan) {
        val frames = (track.sampleRateHz * SECONDS).toInt()
        val processed = plan.resampling || plan.channelMixing
        if (decoded != null) {
            playDecoded(dac, stream, decoded, plan)
            return
        }
        val scenario = if (track.dop || (processed && case.scenario !in listOf(Scenario.PAUSE_STOP, Scenario.ABUSE))) Scenario.STEADY else case.scenario
        if (scenario == Scenario.ABUSE) abuse(dac, stream, track)
        checkClockLater(stream)
        val first = when {
            plan.channelMixing -> LabAudio.channelTones(frames, track.channelCount, track.sampleRateHz, track.encoding)
            track.dop -> LabAudio.dop(random, frames, track.channelCount)
            processed -> LabAudio.tone(frames, track.channelCount, track.sampleRateHz, track.encoding)
            else -> LabAudio.noise(random, frames, track.channelCount, track.encoding)
        }
        var second: IntArray? = null
        when (scenario) {
            Scenario.STEADY, Scenario.NEXT_SONG, Scenario.ABUSE -> {
                stream.play()
                writeAll(stream, LabAudio.encode(first, track.encoding))
            }
            Scenario.PAUSE_RESUME -> {
                stream.play()
                writeAll(stream, LabAudio.encode(first, track.encoding))
                stream.pause()
                Thread.sleep(random.nextLong(20, 150))
                stream.play()
            }
            Scenario.PAUSE_STOP -> {
                // Longer than the stall timeout, before the first transfer and between two of them.
                Thread.sleep(STOP_MS)
                stream.play()
                writeAll(stream, LabAudio.encode(first, track.encoding))
                stream.pause()
                Thread.sleep(STOP_MS)
                stream.play()
            }
            Scenario.SEEK -> {
                stream.play()
                writeAll(stream, LabAudio.encode(first, track.encoding))
                // Shorter than the smallest buffer (100 ms): a ring that runs dry fades out, which is not what was sent.
                Thread.sleep(random.nextLong(0, 100) / 2)
                stream.pause()
                stream.flush()
                second = LabAudio.noise(random, frames, track.channelCount, track.encoding)
                stream.play()
                writeAll(stream, LabAudio.encode(second, track.encoding))
            }
        }
        stream.drain()
        var falseStall = false
        val drained = waitUntil((SECONDS * 1_000).toLong() + DRAIN_LIMIT_MS) {
            falseStall = falseStall || stream.isStalled()
            stream.isDrained()
        }
        val stats = stream.stats()
        if (falseStall) problems += "a playing DAC was reported as stalled"
        if (drained && stats.playedFrames != stats.writtenFrames) problems += "position ends at ${stats.playedFrames} of ${stats.writtenFrames} frames"
        if (dac.hangingReads > 0) problems += "asked for the rate ${dac.hangingReads} times on a DAC that hangs"
        if (spec.fault is DacFault.ClockDrops) {
            if (dac.currentRate() != plan.outputRateHz) problems += "clock stayed at ${dac.currentRate()} Hz after it dropped"
        } else if (dac.clockWritesWhilePlaying > 0) {
            problems += "clock was programmed ${dac.clockWritesWhilePlaying} times during playback"
        }
        stream.release()
        if (!drained) problems += "never finished playing: $stats"
        if (stats.packetErrorCount > 0 && spec.fault !is DacFault.LostPackets) problems += "${stats.packetErrorCount} packet errors, last ${stats.lastNativeError}"
        if (stats.underrunCount > 0) problems += "${stats.underrunCount} underruns with a full buffer"

        val recordings = dac.recordings()
        hostGaps += recordings.sumOf { it.hostGaps }
        val recording = recordings.singleOrNull()
        if (recording == null) {
            problems += "DAC saw ${recordings.size} streams instead of one"
            return
        }
        verifyTransport(recording, plan)
        val samples = recording.samples()
        if (track.dop) {
            problems += LabAudio.dopProblems(samples, first, track.channelCount)
            return
        }
        if (processed) {
            val expectedFrames = frames.toLong() * plan.outputRateHz / track.sampleRateHz
            if (plan.channelMixing) {
                LabAudio.mixProblem(samples, spec.channelsOf(recording.alternate), track.channelCount, plan.outputRateHz, expectedFrames)?.let { problems += it }
                return
            }
            LabAudio.toneProblem(samples, spec.channelsOf(recording.alternate), plan.outputRateHz, expectedFrames)?.let { problems += it }
            return
        }
        val exact = recording.alternate.bits >= track.encoding.significantBits
        // Narrowing may round and add up to one LSB of dither either way.
        val tolerance = if (exact) 0L else 2L shl (32 - recording.alternate.bits)
        if (exact && stats.inexactSampleCount > 0) problems += "engine reports ${stats.inexactSampleCount} inexact samples on an exact path"
        if (!exact && stats.inexactSampleCount == 0L) problems += "engine claims bit-perfect output while narrowing ${track.encoding.label} to ${recording.alternate.bits} bits"
        val received = LabAudio.withoutSilence(samples, track.channelCount)
        val difference = second
            ?.let { LabAudio.compareSeek(received, first, it, track.channelCount, tolerance) }
            ?: if (second == null) LabAudio.compare(received, first, track.channelCount, tolerance) else null
        difference?.let { problems += it }
        if (!exact && LabAudio.lacksDither(received, first, recording.alternate.bits)) {
            problems += "${track.encoding.label} was cut to ${recording.alternate.bits} bits without dither"
        }
    }

    /** What the clock watchdog does every five seconds, compressed into one short song. */
    private fun checkClockLater(stream: NativeUsbAudioStream) = kotlin.concurrent.thread(name = "clock-watchdog") {
        // Runs on past the end of the stream, so a check can also meet its release.
        while (!stream.isReleased) {
            Thread.sleep(CLOCK_CHECK_MS)
            stream.verifyClock()
        }
    }

    /** Random rough use, with other threads asking for the state as the player and its screens do. */
    private fun abuse(dac: FakeDac, stream: NativeUsbAudioStream, track: UsbPcmRequest) {
        val busy = java.util.concurrent.atomic.AtomicBoolean(true)
        val watchers = List(2) {
            kotlin.concurrent.thread(name = "watcher") {
                while (busy.get()) {
                    if (stream.isStalled()) problems += "a DAC in use was reported as stalled"
                    if (stream.positionUs() < 0) problems += "negative position"
                    stream.stats()
                    Thread.sleep(3)
                }
            }
        }
        val audio = LabAudio.encode(LabAudio.noise(random, track.sampleRateHz, track.channelCount, track.encoding), track.encoding)
        repeat(ABUSE_STEPS) {
            when (random.nextInt(9)) {
                0, 1 -> stream.play()
                2 -> stream.pause()
                3 -> stream.flush()
                4 -> stream.drain()
                5 -> stream.setVolume(random.nextFloat())
                else -> {
                    if (audio.remaining() < audio.capacity() / 4) audio.rewind()
                    stream.write(audio)
                }
            }
            if (random.nextInt(3) == 0) Thread.sleep(random.nextLong(0, 40))
        }
        // The volume glides back to full while audio plays; only then is the output exact again.
        stream.setVolume(1f)
        stream.flush()
        stream.play()
        audio.rewind()
        val quarter = audio.duplicate().order(audio.order()).apply { limit(capacity() / track.bytesPerFrame / 4 * track.bytesPerFrame) }
        writeAll(stream, quarter)
        stream.drain()
        if (!waitUntil(DRAIN_LIMIT_MS) { stream.isDrained() }) problems += "never finished after rough use: ${stream.stats()}"
        busy.set(false)
        watchers.forEach(Thread::join)
        stream.pause()
        stream.flush()
        Thread.sleep(QUEUE_MS)
        dac.restartRecording()
    }

    /** Plays a real decoded file and compares what the DAC got with the decoder's own output. */
    private fun playDecoded(dac: FakeDac, stream: NativeUsbAudioStream, media: DecodedMedia, plan: UsbOutputPlan) {
        stream.play()
        writeAll(stream, media.buffer())
        stream.drain()
        if (!waitUntil(media.durationMs + DRAIN_LIMIT_MS) { stream.isDrained() }) problems += "never finished playing: ${stream.stats()}"
        val stats = stream.stats()
        stream.release()
        if (stats.underrunCount > 0) problems += "${stats.underrunCount} underruns with a full buffer"
        val recording = dac.recordings().singleOrNull()
        if (recording == null) {
            problems += "DAC saw ${dac.recordings().size} streams instead of one"
            return
        }
        hostGaps += recording.hostGaps
        verifyTransport(recording, plan)
        media.problem(recording.samples(), spec.channels, recording.alternate.bits, plan)?.let { problems += it }
    }

    private fun verifyTransport(recording: DacRecording, plan: UsbOutputPlan) {
        if (recording.alternate.number != plan.format.alternateSetting) problems += "engine selected alternate ${recording.alternate.number}"
        if (recording.alternate.kind != AlternateKind.PCM) problems += "PCM was sent to a ${recording.alternate.kind} alternate: loud noise"
        if (recording.malformedPackets > 0) problems += "${recording.malformedPackets} packets did not hold whole frames"
        // A clock that drops by itself is wrong until the app repairs it, which is checked on its own.
        if (recording.wrongClockPackets > 0 && spec.fault !is DacFault.ClockDrops) problems += "${recording.wrongClockPackets} packets arrived while the clock ran another rate"
        if (recording.mutedPackets > 0) problems += "${recording.mutedPackets} packets sent to a DAC that waits for its interface to be selected"
        if (recording.oversizedPackets > 0) problems += "${recording.oversizedPackets} packets were larger than the endpoint allows"
        val feedbackWorks = spec.fault != DacFault.GarbageFeedback && spec.fault != DacFault.EmptyFeedback
        val followsClock = spec.sync == DacSync.ASYNC_IMPLICIT || (spec.sync == DacSync.ASYNC_EXPLICIT && feedbackWorks) || spec.driftPpm == 0
        // Both restart the measurement in the middle of the stream.
        if (spec.fault is DacFault.ClockDrops || case.scenario == Scenario.PAUSE_STOP) return
        if (!followsClock || recording.hostGaps > 0) return
        val change = recording.lateLevelChange()
        val allowed = maxOf(16.0, recording.framesInSecondHalf(spec.channelsOf(recording.alternate)) * 500 / 1e6)
        if (abs(change) > allowed) {
            problems += "DAC buffer moved %.0f frames with a clock %d ppm off: feedback is not followed".format(change, spec.driftPpm)
        }
    }

    private fun expectDeviceLoss(stream: NativeUsbAudioStream, track: UsbPcmRequest) {
        val audio = LabAudio.encode(LabAudio.noise(random, track.sampleRateHz, track.channelCount, track.encoding), track.encoding)
        stream.play()
        val noticed = waitUntil(LOSS_LIMIT_MS) {
            if (!audio.hasRemaining()) audio.rewind()
            try {
                stream.write(audio)
                stream.isStalled()
            } catch (error: ExternalAudioStreamException) {
                true
            }
        }
        if (!noticed) problems += "unplugged DAC was not noticed within $LOSS_LIMIT_MS ms: ${stream.stats()}"
    }

    private fun expectRefusal(port: VirtualUsbPort, stream: NativeUsbAudioStream, track: UsbPcmRequest) {
        val taken = VhciNative.exhaustUsbMemory(port.open())
        check(taken > 0) { "no USB memory was taken" }
        // The rest would still fit one small transfer, so the limit drops below what is taken.
        java.io.File("/sys/module/usbcore/parameters/usbfs_memory_mb").writeText("1")
        val audio = LabAudio.encode(LabAudio.noise(random, track.sampleRateHz, track.channelCount, track.encoding), track.encoding)
        stream.play()
        stream.write(audio)
        if (!waitUntil(LOSS_LIMIT_MS) { stream.isStalled() }) problems += "refused transfers were not reported: ${stream.stats()}"
    }

    private fun expectStall(stream: NativeUsbAudioStream, track: UsbPcmRequest) {
        val audio = LabAudio.encode(LabAudio.noise(random, track.sampleRateHz, track.channelCount, track.encoding), track.encoding)
        stream.play()
        val noticed = waitUntil(LOSS_LIMIT_MS) {
            if (!audio.hasRemaining()) audio.rewind()
            stream.write(audio)
            stream.isStalled()
        }
        if (!noticed) problems += "frozen DAC was not reported as stalled within $LOSS_LIMIT_MS ms"
    }

    private fun writeAll(stream: NativeUsbAudioStream, audio: ByteBuffer) {
        val finished = waitUntil((decoded?.durationMs ?: (SECONDS * 1_000).toLong()) + DRAIN_LIMIT_MS) {
            while (audio.hasRemaining() && stream.write(audio) > 0) Unit
            !audio.hasRemaining()
        }
        if (!finished) problems += "engine stopped taking audio with ${audio.remaining()} bytes left: ${stream.stats()}"
    }

    /**
     * Follows ExternalAudioManagerImpl.probeAlternates, which needs Android's UsbManager. Keep the two in step:
     * the rates, the clock path order and the early exits decide what the planner may use.
     */
    private fun probe(descriptor: Int, capabilities: UsbAudioCapabilities): UsbAudioCapabilities {
        val clocks = capabilities.formats.flatMap { it.clockPaths.map(UsbClockPath::clockSourceId) }.distinct().toIntArray()
        var discovered = capabilities
        var rangesRead = clocks.isEmpty()
        val results = mutableListOf<UsbAlternateProbe>()
        for (format in capabilities.formats) {
            for (rate in probeRates(discovered, format)) {
                val paths = format.clockPaths
                    .sortedByDescending { rate in discovered.clockSourceRates[it.clockSourceId].orEmpty() }
                    .ifEmpty { listOf(null) }
                var code = 0
                var triedPath: UsbClockPath? = null
                for (path in paths) {
                    val attempt = UsbAudioNativeBridge.probe(descriptor, discovered, format, rate, path, if (rangesRead) IntArray(0) else clocks)
                    if (!rangesRead && attempt.interfaceClaimed) {
                        rangesRead = true
                        discovered = discovered.copy(clockSourceRates = attempt.clockSourceRates)
                    }
                    if (attempt.highSpeed != null) discovered = discovered.copy(highSpeed = attempt.highSpeed)
                    code = attempt.code
                    triedPath = path
                    if (attempt.isochronousSubmissionVerified || !attempt.interfaceClaimed) break
                }
                results += UsbAlternateProbe(format.interfaceNumber, format.alternateSetting, rate, code, triedPath)
                if (code == -16 || code == -19) break
            }
        }
        if (discovered.highSpeed != spec.highSpeed) problems += "bus speed read as highSpeed=${discovered.highSpeed}"
        return discovered.copy(alternateProbes = results)
    }

    private fun probeRates(capabilities: UsbAudioCapabilities, format: UsbAudioFormat): List<Int> {
        val rates = UsbOutputPlanner.supportedRates(capabilities, format)
            ?.filter { UsbOutputPlanner.fitsPacket(capabilities, format, it) }
            ?.sorted()
            ?: return if (format.clockPaths.size > 1) listOf(48_000, 44_100) else listOf(48_000)
        if (rates.isEmpty()) return emptyList()
        return listOf(44_100, 48_000).mapNotNull { anchor ->
            val family = rates.filter { it % anchor == 0 }
            family.firstOrNull { it == anchor } ?: family.firstOrNull()
        }.ifEmpty { listOf(rates.first()) }
    }

    /** Same sizes as ExternalAudioManagerImpl.nativeProfile. */
    private fun bufferProfile(rateHz: Int) = when (case.buffer) {
        UsbBufferProfile.SAFE -> UsbAudioNativeBridge.NativeBufferProfile(rateHz / 2, 16, 16)
        UsbBufferProfile.BALANCED -> UsbAudioNativeBridge.NativeBufferProfile(rateHz / 4, 12, 12)
        UsbBufferProfile.LOW_LATENCY -> UsbAudioNativeBridge.NativeBufferProfile(rateHz / 10, 8, 8)
    }

    private fun <T> withDevice(port: VirtualUsbPort, action: (Int) -> T): T {
        val descriptor = port.open()
        try {
            return action(descriptor)
        } finally {
            VhciNative.closeUsb(descriptor)
        }
    }

    private inline fun waitUntil(limitMs: Long, done: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + limitMs * 1_000_000
        while (true) {
            if (done()) return true
            if (System.nanoTime() >= deadline) return false
            Thread.sleep(2)
        }
    }

    private companion object {
        const val SECONDS = 0.6
        const val DRAIN_LIMIT_MS = 3_000L
        const val STOP_MS = 900L
        const val CLOCK_CHECK_MS = 60L
        const val ABUSE_STEPS = 60
        /** Longer than every transfer the engine keeps queued. */
        const val QUEUE_MS = 400L
        const val LOSS_LIMIT_MS = 3_000L
        const val RELEASE_LIMIT_MS = 2_000L
    }
}
