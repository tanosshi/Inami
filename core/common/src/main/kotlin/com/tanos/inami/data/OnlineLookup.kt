package com.tanos.inami.data

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.onlineTrackKey

/**
 * A song known only by name, such as a scrobble. It can be queued at once, so the player shows it as loading; the
 * upload to play is searched for when the player asks [StreamingRepository] for its audio.
 */
object OnlineLookup {
    private const val PREFIX = "inami-lookup:"

    fun spec(
        title: String,
        artist: String,
        album: String = "",
        artworkUri: String? = null,
        durationMs: Long = 0L,
    ): MediaItemSpec {
        val address = PREFIX + java.net.URLEncoder.encode(onlineTrackKey(title, artist), "UTF-8")
        return MediaItemSpec(
            id = address,
            uri = address,
            title = title,
            artist = artist,
            album = album,
            artworkUri = artworkUri,
            source = SongSource.STREAM,
            sourceUrl = address,
            sourceBackend = StreamSource.NEWPIPE.name,
            durationMs = durationMs,
        )
    }

    fun isLookup(sourceUrl: String): Boolean = sourceUrl.startsWith(PREFIX)
}

/** Queued by its page address, so the player shows the song right away and finds the audio itself. */
fun RemoteTrack.toQueuedSpec(): MediaItemSpec = MediaItemSpec(
    id = sourceId,
    uri = sourceUrl,
    title = title,
    artist = artist.orEmpty(),
    album = album.orEmpty(),
    artworkUri = thumbnailUrl,
    source = SongSource.STREAM,
    sourceUrl = sourceUrl,
    sourceBackend = backend.name,
    durationMs = durationMs,
    metadataPolished = namedByCatalog,
)
