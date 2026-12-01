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
    /** Queue songs Smart Shuffle mixed in from online. */
    val mixedInSongIds: Set<Long> = emptySet(),
    /** Shuffle plays as Online radio shuffle; the shuffle button shows a radio. */
    val onlineRadioShuffle: Boolean = false,
    /** Holding the shuffle button starts Online radio shuffle. */
    val onlineRadioOnHold: Boolean = false,
    val favoriteSongIds: Set<Long> = emptySet(),
    val playbackError: String? = null,
    /** Every source that refused the current song, listed in the error dialog. */
    val streamErrors: List<StreamFailure> = emptyList(),
    val playbackNotice: String? = null,
    val songRadioState: SongRadioState = SongRadioState.Idle,
    val freshMixPrompt: FreshMixPrompt = FreshMixPrompt.Hidden,
    /** Set while the queue came from a playlist's More like this rail; the player's like slot edits that playlist. */
    val suggestionPlaylist: SuggestionPlaylist? = null,
)

/** The playlist a suggestion rail queued from, and which of its songs are in that queue. */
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
)

enum class RepeatMode {
    OFF,
    ONE,
    ALL,
}

/** The song a forward swipe reveals — playOrder-aware so shuffle shows the real next track. */
fun PlaybackState.visualNextSong(): Song? = adjacentSong(step = 1)

/** The song a backward swipe reveals. */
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
)
