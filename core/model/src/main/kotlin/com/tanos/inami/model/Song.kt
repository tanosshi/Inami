package com.tanos.inami.model

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val trackNumber: Int = 0,
    val year: Int = 0,
    val genres: List<String> = emptyList(),
    val artworkUri: String? = null,
    val sourceUri: String,
    val source: SongSource = SongSource.LOCAL,
    val trackGainDb: Double? = null,
    val albumGainDb: Double? = null,
    val streamSourceUrl: String? = null,
    val streamSourceBackend: StreamSource? = null,
    val mimeType: String? = null,
    val sizeBytes: Long = 0L,
    val bitrate: Int? = null,
    val sampleRate: Int? = null,
    val discNumber: Int = 0,
    val dateAddedSec: Long = 0L,
    val albumId: Long? = null,
)

const val EXTERNAL_MEDIA_ID_PREFIX = "external:"

val Song.isOutsideLibrary: Boolean get() = source == SongSource.LOCAL && id < 0

enum class SongSource {
    LOCAL,
    STREAM,
    /**
     * A song another Inami device shares. Its URI names the device and song, never a file; only a
     * [com.tanos.inami.data.PlaybackSourceResolver] may turn it into audio (D3, I01, I03).
     */
    REMOTE,
}
