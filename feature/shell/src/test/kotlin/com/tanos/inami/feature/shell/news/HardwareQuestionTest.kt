package com.tanos.inami.feature.shell.news

import com.tanos.inami.data.PhoneQuestion
import com.tanos.inami.externalaudio.UsbAudioDeviceInfo
import com.tanos.inami.externalaudio.UsbAudioSupportLevel
import com.tanos.inami.feature.shell.headgestures.tracksHead
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.playback.audio.AndroidOutputKind
import com.tanos.inami.playback.audio.AndroidOutputRoute
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareQuestionTest {
    private val settings = AppSettings()
    private val speaker = route(AndroidOutputKind.SPEAKER, "Phone speaker")
    private val buds = route(AndroidOutputKind.BLUETOOTH, "Galaxy Buds3 Pro (1A2B)")

    private fun route(kind: AndroidOutputKind, name: String) = mockk<AndroidOutputRoute> {
        every { this@mockk.kind } returns kind
        every { this@mockk.name } returns name
    }

    private fun dac(level: UsbAudioSupportLevel = UsbAudioSupportLevel.DETECTED) = mockk<UsbAudioDeviceInfo> {
        every { displayName } returns "FiiO KA3"
        every { supportLevel } returns level
    }

    @Test
    fun `a DAC is asked about until it is set up or was asked about`() {
        assertEquals(HardwareQuestion.UsbDac("FiiO KA3"), hardwareQuestion(speaker, listOf(dac()), settings, emptySet()))
        assertNull(hardwareQuestion(speaker, listOf(dac()), settings, setOf(PhoneQuestion.USB_DAC)))
        assertNull(hardwareQuestion(speaker, listOf(dac(UsbAudioSupportLevel.UNSUPPORTED)), settings, emptySet()))
        val direct = settings.copy(externalAudio = settings.externalAudio.copy(mode = ExternalAudioMode.DIRECT_WHEN_AVAILABLE))
        assertNull(hardwareQuestion(speaker, listOf(dac()), direct, emptySet()))
    }

    @Test
    fun `buds are asked about while they play, one question at a time`() {
        assertEquals(HardwareQuestion.GalaxyBuds(buds.name), hardwareQuestion(buds, emptyList(), settings, emptySet()))
        assertEquals(HardwareQuestion.UsbDac("FiiO KA3"), hardwareQuestion(buds, listOf(dac()), settings, emptySet()))
        assertNull(hardwareQuestion(speaker, emptyList(), settings, emptySet()))
        val on = settings.copy(headGestures = settings.headGestures.copy(enabled = true))
        assertNull(hardwareQuestion(buds, emptyList(), on, emptySet()))
    }

    @Test
    fun `only models with the motion sensor count`() {
        listOf("Galaxy Buds3 Pro (1A2B)", "Galaxy Buds Live", "Sam's Galaxy Buds4", "galaxy buds2 pro").forEach { assertTrue(it, tracksHead(it)) }
        listOf("Galaxy Buds2 (1A2B)", "Galaxy Buds FE", "Galaxy Buds3 FE", "Galaxy Buds+", "Galaxy Buds", "AirPods Pro").forEach {
            assertFalse(it, tracksHead(it))
        }
    }
}
