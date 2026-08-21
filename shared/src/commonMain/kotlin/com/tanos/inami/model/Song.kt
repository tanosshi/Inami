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
)

enum class SongSource {
    LOCAL,
    STREAM,
}
