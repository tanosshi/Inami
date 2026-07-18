package com.tanos.inami.playback.queue

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MediaItemMapperMetadataTest {

    @Test
    fun `refreshes notification metadata without changing playback configuration`() {
        val original = MediaItem.Builder()
            .setMediaId("42")
            .setUri("content://media/external/audio/42")
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    .setExtras(Bundle().apply { putString("preserved", "value") })
                    .build(),
            )
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("Gate Openerz")
                    .setArtist("DJ Sharpnel")
                    .setAlbumTitle("Old album")
                    .build(),
            )
            .build()
        val enriched = Song(
            id = 42L,
            title = "Gate Openerz",
            artist = "DJ Sharpnel",
            album = "Sharpnel Sound Collection",
            durationMs = 240_000L,
            trackNumber = 7,
            year = 2003,
            artworkUri = "content://artwork/42",
            sourceUri = "content://different/source",
        )

        val refreshed = MediaItemMapper.withSongMetadata(original, enriched)

        assertFalse(MediaItemMapper.hasSongMetadata(original, enriched))
        assertTrue(MediaItemMapper.hasSongMetadata(refreshed, enriched))
        assertEquals("Sharpnel Sound Collection", refreshed.mediaMetadata.albumTitle.toString())
        assertEquals(original.localConfiguration?.uri, refreshed.localConfiguration?.uri)
        assertEquals("value", refreshed.requestMetadata.extras?.getString("preserved"))
    }
}
