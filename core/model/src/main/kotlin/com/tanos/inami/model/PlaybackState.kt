package com.tanos.inami.model

data class PlaybackState(
    val currentSong: Song? = null,
    val queue: List<Song> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isBufferingIndicatorVisible: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val smartShuffleEnabled: Boolean = false,
    /** Smart Shuffle is still ordering this queue; the queue list shows a loading state instead of the list. */
    val smartQueuePreparing: Boolean = false,
    val playOrder: List<Int> = emptyList(),
    val mixedInSongIds: Set<Long> = emptySet(),
    /** Added because the queue was about to end, not by the person. */
    val queueEndSongIds: Set<Long> = emptySet(),
    val onlineRadioShuffle: Boolean = false,
    val onlineRadioOnHold: Boolean = false,
    val favoriteSongIds: Set<Long> = emptySet(),
    val playbackError: String? = null,
    val streamErrors: List<StreamFailure> = emptyList(),
    val playbackNotice: String? = null,
    val songRadioState: SongRadioState = SongRadioState.Idle,
    val freshMixPrompt: FreshMixPrompt = FreshMixPrompt.Hidden,
    val suggestionPlaylist: SuggestionPlaylist? = null,
)

data class SuggestionPlaylist(
    val playlistId: Long,
    val playlistName: String,
    val trackIds: Set<String>,
)

/** Low-frequency playback snapshot. Position-only polling never emits this stream. */
typealias StructuralPlaybackState = PlaybackState

data class PlaybackPositionState(
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val sampledAtElapsedRealtimeMs: Long = 0L,
    /** Goes up with every seek, so a view that smooths over samples knows a jump from drift. */
    val seekCount: Int = 0,
    /** The song this position was read from; null when the source doesn't say. */
    val songId: Long? = null,
) {
    /** Song and position reach a screen separately, so the last song's position can still be here when the next one shows. */
    fun positionIn(song: Long?): Long = if (songId == null || song == null || songId == song) positionMs else 0L
}

enum class RepeatMode {
    OFF,
    ONE,
    ALL,
}

fun PlaybackState.visualNextSong(): Song? = adjacentSong(step = 1)

fun PlaybackState.visualPreviousSong(): Song? = adjacentSong(step = -1)

val PlaybackState.hasNextSong: Boolean get() = adjacentSong(step = 1) != null

val PlaybackState.hasPreviousSong: Boolean get() = adjacentSong(step = -1) != null

private fun PlaybackState.adjacentSong(step: Int): Song? {
    if (queue.isEmpty() || currentIndex !in queue.indices) return null
    val order = playOrder.takeIf { it.isNotEmpty() && currentIndex in it } ?: queue.indices.toList()
    val position = order.indexOf(currentIndex)
    val rawTarget = position + step
    val target = when {
        rawTarget in order.indices -> order[rawTarget]
        repeatMode != RepeatMode.OFF -> order[(rawTarget % order.size + order.size) % order.size]
        else -> return null
    }
    return queue.getOrNull(target)
}

data class MediaItemSpec(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUri: String? = null,
    val source: SongSource = SongSource.LOCAL,
    val httpHeaders: Map<String, String> = emptyMap(),
    val mimeType: String? = null,
    val deliveryMethod: StreamDeliveryMethod? = null,
    val sourceUrl: String? = null,
    val sourceBackend: String? = null,
    val durationMs: Long = 0L,
    val trackGainDb: Double? = null,
    val streamExpiresAtMillis: Long? = null,
    val albumGainDb: Double? = null,
    val metadataPolished: Boolean = false,
    /** Shown once when the song starts, for a stream that isn't quite what its title says. */
    val notice: String? = null,
)
