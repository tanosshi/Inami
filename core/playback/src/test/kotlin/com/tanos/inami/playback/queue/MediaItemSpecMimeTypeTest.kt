package com.tanos.inami.playback.queue

import androidx.media3.common.MimeTypes
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.StreamDeliveryMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaItemSpecMimeTypeTest {

    @Test
    fun `HLS overrides resolver MIME for signed URL without suffix`() {
        val spec = spec(
            mimeType = "audio/mpeg",
            deliveryMethod = StreamDeliveryMethod.HLS,
        )

        assertEquals(MimeTypes.APPLICATION_M3U8, spec.playbackMimeType())
    }

    @Test
    fun `progressive preserves resolver MIME`() {
        val spec = spec(
            mimeType = "audio/mpeg",
            deliveryMethod = StreamDeliveryMethod.PROGRESSIVE_HTTP,
        )

        assertEquals("audio/mpeg", spec.playbackMimeType())
    }

    @Test
    fun `unknown delivery preserves nullable MIME`() {
        assertNull(spec(mimeType = null, deliveryMethod = null).playbackMimeType())
    }

    private fun spec(
        mimeType: String?,
        deliveryMethod: StreamDeliveryMethod?,
    ) = MediaItemSpec(
        id = "track",
        uri = "https://media.example/signed",
        title = "Title",
        artist = "Artist",
        mimeType = mimeType,
        deliveryMethod = deliveryMethod,
    )
}
