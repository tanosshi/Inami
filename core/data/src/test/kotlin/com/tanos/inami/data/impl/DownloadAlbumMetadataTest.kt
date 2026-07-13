package com.tanos.inami.data.impl

import com.tanos.inami.data.work.DownloadWorker
import com.tanos.inami.data.work.preferredDownloadAlbum
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadAlbumMetadataTest {

    @Test
    fun `worker data preserves album for every format`() {
        DownloadFormat.entries.forEach { format ->
            val request = DownloadRequest(
                track = RemoteTrack(
                    sourceId = "track-id",
                    sourceUrl = "https://example.test/track",
                    title = "Track",
                    artist = "Artist",
                    album = "Actual Album",
                    backend = StreamSource.YT_DLP,
                ),
                format = format,
                destTreeUri = "content://downloads",
            )

            val data = request.toWorkerInputData()

            assertEquals(format.name, data.getString(DownloadWorker.KEY_FORMAT))
            assertEquals("Actual Album", data.getString(DownloadWorker.KEY_ALBUM))
        }
    }

    @Test
    fun `enriched album wins with source album as fallback`() {
        assertEquals("Enriched Album", preferredDownloadAlbum("Source Album", "Enriched Album"))
        assertEquals("Source Album", preferredDownloadAlbum("Source Album", ""))
        assertEquals(null, preferredDownloadAlbum("", null))
    }
}
