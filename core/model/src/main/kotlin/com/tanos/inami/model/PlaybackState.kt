package com.tanos.inami.model

data class PlaybackState(
    val currentSong: Song? = null,
    val queue: List<Song> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val playOrder: List<Int> = emptyList(),
    val favoriteSongIds: Set<Long> = emptySet(),
    val playbackError: String? = null,
)

enum class RepeatMode {
    OFF,
    ONE,
    ALL,
}

data class MediaItemSpec(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val artworkUri: String? = null,
    val source: SongSource = SongSource.LOCAL,
    val httpHeaders: Map<String, String> = emptyMap(),
    val sourceUrl: String? = null,
    val sourceBackend: String? = null,
)
