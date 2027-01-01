package com.tanos.inami.playback.external

import android.provider.Settings
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutputProvider
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** An HDMI receiver that takes Dolby undecoded must not pull a Dolby song away from the DAC. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class EncodedAudioRouteTest {
    private var dacInUse = false
    private val coordinator = mockk<ExternalAudioOutputCoordinator>(relaxed = true) {
        every { directOutputExpected() } answers { dacInUse }
        every { snapshot.value } returns ExternalAudioRuntimeSnapshot()
    }

    @Before
    fun surroundReceiverOnHdmi() {
        val resolver = RuntimeEnvironment.getApplication().contentResolver
        Settings.Global.putInt(resolver, "use_external_surround_sound_flag", 1)
        Settings.Global.putInt(resolver, "external_surround_sound_enabled", 1)
    }

    @Test
    fun dolbyIsDecodedForTheDacAndPassedThroughWithoutOne() {
        assertEquals(AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY, support(MimeTypes.AUDIO_E_AC3_JOC))
        dacInUse = true
        assertEquals(AudioOutputProvider.FORMAT_UNSUPPORTED, support(MimeTypes.AUDIO_E_AC3_JOC))
    }

    private fun support(mimeType: String): Int {
        val provider = InamiAudioOutputProvider(
            RuntimeEnvironment.getApplication(), coordinator, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            allowDirectOutput = { true }, isDspTransparent = { true },
        )
        val format = Format.Builder().setSampleMimeType(mimeType).setCodecs("ec-3").setChannelCount(6).setSampleRate(48_000).build()
        return provider.getFormatSupport(
            AudioOutputProvider.FormatConfig.Builder(format).setAudioAttributes(AudioAttributes.DEFAULT).build(),
        ).supportLevel.also { provider.release() }
    }
}
