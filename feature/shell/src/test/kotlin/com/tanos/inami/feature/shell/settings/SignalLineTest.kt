package com.tanos.inami.feature.shell.settings

import com.tanos.inami.externalaudio.UsbAudioDeviceInfo
import com.tanos.inami.externalaudio.UsbOutputPlan
import com.tanos.inami.feature.shell.settings.audio.signalLine
import com.tanos.inami.playback.audio.AndroidAudioPath
import com.tanos.inami.playback.audio.AndroidOutputKind
import com.tanos.inami.playback.audio.AndroidOutputRoute
import com.tanos.inami.playback.audio.AudioPipelineSnapshot
import com.tanos.inami.playback.audio.SourceStage
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class SignalLineTest {
    private val hiRes = AudioPipelineSnapshot(source = SourceStage(codec = "FLAC", sampleRateHz = 96_000, bitsPerSample = 24))
    private val speaker = AndroidOutputRoute(name = "Phone speaker", kind = AndroidOutputKind.SPEAKER, mixerRateHz = 48_000)
    private val dac = mockk<UsbAudioDeviceInfo> { every { displayName } returns "FiiO KA3" }

    private fun usb(outputRateHz: Int, exact: Boolean): ExternalAudioUiState {
        val plan = mockk<UsbOutputPlan> {
            every { this@mockk.outputRateHz } returns outputRateHz
            every { resampling } returns (outputRateHz != 96_000)
            every { format.bitDepth } returns 24
        }
        val state = ExternalAudioUiState(pipeline = hiRes)
        val diagnostics = state.live.diagnostics.copy(directPcmActive = true, outputPlan = plan, bitPerfectActive = exact)
        return state.copy(live = state.live.copy(diagnostics = diagnostics))
    }

    @Test
    fun `the whole way to a DAC fits one line`() {
        assertEquals("FLAC 96/24 → USB → FiiO KA3 96/24 · bit-perfect", signalLine(usb(96_000, exact = true), dac, directMode = true))
        assertEquals("FLAC 96/24 → USB → FiiO KA3 48/24 · resampled", signalLine(usb(48_000, exact = false), dac, directMode = true))
    }

    @Test
    fun `phone audio names the output and says when it converts`() {
        val matched = ExternalAudioUiState(
            pipeline = AudioPipelineSnapshot(source = SourceStage(codec = "MP3", sampleRateHz = 48_000)),
            androidPath = AndroidAudioPath(speaker, sourceRateHz = 48_000, deliveredRateHz = 48_000),
        )
        assertEquals("MP3 48 kHz → Android → Phone speaker 48 kHz", signalLine(matched, null, directMode = false))

        val converted = matched.copy(pipeline = hiRes, androidPath = AndroidAudioPath(speaker, sourceRateHz = 96_000, deliveredRateHz = 48_000))
        assertEquals("FLAC 96/24 → Android → Phone speaker 48 kHz · resampled", signalLine(converted, null, directMode = false))
    }

    @Test
    fun `nothing playing asks to play something`() {
        assertEquals("Play something to watch it live", signalLine(ExternalAudioUiState(), null, directMode = false))
    }
}
