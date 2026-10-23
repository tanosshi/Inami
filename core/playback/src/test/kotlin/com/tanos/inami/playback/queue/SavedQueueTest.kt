package com.tanos.inami.playback.queue

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.SongSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

@RunWith(RobolectricTestRunner::class)
class SavedQueueTest {

    @Test
    fun `queue and position survive a round trip`() {
        val queue = SavedQueue(
            revision = 7,
            entries = listOf(
                QueueEntry.Library(42),
                QueueEntry.Online(
                    MediaItemSpec(
                        id = "yt-1",
                        uri = "https://youtube.com/watch?v=1",
                        title = "Song",
                        artist = "Artist",
                        artworkUri = null,
                        source = SongSource.STREAM,
                        sourceUrl = "https://youtube.com/watch?v=1",
                        sourceBackend = "NEWPIPE",
                        trackGainDb = -3.5,
                    ),
                    polished = true,
                ),
            ),
            shuffleOrder = listOf(1, 0),
        )
        val position = SavedPosition(7, 1, "yt-1", 61_000, shuffleEnabled = true, repeatMode = 2)

        assertEquals(queue, roundTrip({ SavedQueueCodec.writeQueue(it, queue) }, SavedQueueCodec::readQueue))
        assertEquals(position, roundTrip({ SavedQueueCodec.writePosition(it, position) }, SavedQueueCodec::readPosition))
    }

    @Test
    fun `foreign bytes are rejected`() {
        assertNull(roundTrip({ it.writeInt(1); it.writeInt(1) }, SavedQueueCodec::readQueue))
    }

    @Test
    fun `library songs persist by id and resolved streams fall back to their page`() {
        assertEquals(QueueEntry.Library(5), entryOf(item("5", "content://media/5", SongSource.LOCAL)))

        val stream = entryOf(
            item(
                "abc",
                "https://cdn.example/expiring.m4a",
                SongSource.STREAM,
                sourceUrl = "https://youtube.com/watch?v=abc",
                backend = "NEWPIPE",
            ),
        ) as QueueEntry.Online
        assertEquals("https://youtube.com/watch?v=abc", stream.spec.uri)
        assertTrue(MediaItemMapper.isPendingStream(MediaItemMapper.fromSpec(stream.spec)))
        assertFalse(stream.polished)
    }

    @Test
    fun `cleaned up names are remembered so a restore doesn't look them up again`() {
        val polished = MediaItemMapper.markPolished(
            item("abc", "https://cdn.example/expiring.m4a", SongSource.STREAM, "https://youtube.com/watch?v=abc", "NEWPIPE"),
        )
        assertTrue((entryOf(polished) as QueueEntry.Online).polished)
    }

    @Test
    fun `streams that can't be resolved again are dropped`() {
        assertNull(entryOf(item("abc", "https://cdn.example/expiring.m4a", SongSource.STREAM)))
        assertNull(
            entryOf(
                item("s", "https://peer/file", SongSource.STREAM, sourceUrl = "slsk://peer/file", backend = "SOULSEEK"),
            ),
        )
    }

    private fun item(
        id: String,
        uri: String,
        source: SongSource,
        sourceUrl: String? = null,
        backend: String? = null,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri)
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder()
                .setExtras(
                    Bundle().apply {
                        sourceUrl?.let { putString(MediaItemMapper.EXTRA_STREAM_SOURCE_URL, it) }
                        backend?.let { putString(MediaItemMapper.EXTRA_STREAM_BACKEND, it) }
                    },
                )
                .build(),
        )
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Title")
                .setExtras(Bundle().apply { putString(MediaItemMapper.EXTRA_SOURCE, source.name) })
                .build(),
        )
        .build()

    private fun <T> roundTrip(write: (DataOutputStream) -> Unit, read: (DataInputStream) -> T?): T? {
        val bytes = ByteArrayOutputStream().also { out -> DataOutputStream(out).use(write) }.toByteArray()
        return DataInputStream(ByteArrayInputStream(bytes)).use(read)
    }
}
