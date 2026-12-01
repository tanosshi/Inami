package com.tanos.inami.provider.soundcloud.network.newpipe

import com.tanos.inami.model.StreamDeliveryMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SoundCloudAudioCandidateTest {

    @Test
    fun `progressive wins when quality is comparable`() {
        val progressive = candidate(StreamDeliveryMethod.PROGRESSIVE_HTTP, bitrateKbps = 128)
        val hls = candidate(StreamDeliveryMethod.HLS, bitrateKbps = 159)

        assertEquals(progressive, selectSoundCloudAudioCandidate(listOf(hls, progressive)))
    }

    @Test
    fun `higher quality HLS wins over lower quality progressive`() {
        val progressive = candidate(StreamDeliveryMethod.PROGRESSIVE_HTTP, bitrateKbps = 128)
        val hls = candidate(StreamDeliveryMethod.HLS, bitrateKbps = 192)

        assertEquals(hls, selectSoundCloudAudioCandidate(listOf(progressive, hls)))
    }

    @Test
    fun `empty candidates return null`() {
        assertNull(selectSoundCloudAudioCandidate(emptyList()))
    }

    @Test
    fun `normalizeSoundCloudUrl cleans mobile domain and query params`() {
        assertEquals(
            "https://soundcloud.com/artist/girl-like-me",
            normalizeSoundCloudUrl("https://m.soundcloud.com/artist/girl-like-me?in=artist/sets/default&si=12345"),
        )
        assertEquals(
            "https://soundcloud.com/artist/girl-like-me",
            normalizeSoundCloudUrl("https://soundcloud.com/artist/girl-like-me/"),
        )
        assertEquals(
            "https://soundcloud.com/artist/girl-like-me",
            normalizeSoundCloudUrl("/artist/girl-like-me"),
        )
    }

    private fun candidate(
        deliveryMethod: StreamDeliveryMethod,
        bitrateKbps: Int,
    ) = SoundCloudAudioCandidate(
        url = "https://media.example/$bitrateKbps",
        mimeType = "audio/mpeg",
        deliveryMethod = deliveryMethod,
        bitrateKbps = bitrateKbps,
        isLossless = false,
    )
}
