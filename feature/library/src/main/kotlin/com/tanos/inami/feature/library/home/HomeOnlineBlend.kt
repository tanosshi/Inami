package com.tanos.inami.feature.library.home

import com.tanos.inami.data.StreamedPlay
import com.tanos.inami.model.HomeDataSource
import com.tanos.inami.model.HomeRange
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.onlineTrackKey

data class OnlineHomeTrack(
    val key: String,
    val title: String,
    val artist: String,
    val artworkUri: String? = null,
    val sourceUrl: String? = null,
    val backend: String? = null,
    val durationMs: Long = 0L,
    val weight: Float,
    val origins: Set<HomeDataSource>,
) {
    val songId: Long get() = onlineSongId(key)

    fun toHomeSong(): Song = Song(
        id = songId,
        title = title,
        artist = artist,
        album = origins.firstOrNull()?.label.orEmpty(),
        durationMs = durationMs,
        artworkUri = artworkUri,
        sourceUri = sourceUrl.orEmpty(),
        source = SongSource.STREAM,
        streamSourceUrl = sourceUrl,
        streamSourceBackend = backend?.let { name -> StreamSource.entries.firstOrNull { it.name == name } },
    )

    fun toRemoteTrack(): RemoteTrack? {
        val url = sourceUrl?.takeIf(String::isNotBlank) ?: return null
        return RemoteTrack(
            sourceId = YOUTUBE_VIDEO_PARAM.find(url)?.groupValues?.get(1) ?: url,
            sourceUrl = url,
            title = title,
            artist = artist,
            durationMs = durationMs,
            thumbnailUrl = artworkUri,
            backend = backend?.let { name -> StreamSource.entries.firstOrNull { it.name == name } } ?: StreamSource.NEWPIPE,
        )
    }
}

/**
 * How much a Home range leans on what was played lately (1) against what is loved for good (0): a week is only
 * recent listening, all time is only long-run play counts and liked songs.
 */
internal val HomeRange.recency: Float
    get() = when (this) {
        HomeRange.WEEK -> 1f
        HomeRange.MONTH -> 0.85f
        HomeRange.THREE_MONTHS -> 0.6f
        HomeRange.SIX_MONTHS -> 0.4f
        HomeRange.YEAR -> 0.2f
        HomeRange.ALL_TIME -> 0f
    }

/** Streamed songs last played since [sinceSec] (all of them when null), weighted by their play counts. */
internal fun streamedHomeTracks(plays: List<StreamedPlay>, sinceSec: Long? = null): List<OnlineHomeTrack> {
    val inRange = if (sinceSec == null) plays else plays.filter { it.lastPlayedSec >= sinceSec }
    val top = inRange.maxOfOrNull { it.playCount }?.coerceAtLeast(1) ?: return emptyList()
    return inRange.map { play ->
        OnlineHomeTrack(
            key = onlineTrackKey(play.title, play.artist),
            title = play.title,
            artist = play.artist,
            artworkUri = play.artworkUri,
            sourceUrl = play.sourceUrl,
            backend = play.backend,
            durationMs = play.durationMs,
            weight = 0.3f + 0.7f * play.playCount / top,
            origins = setOf(HomeDataSource.STREAMED),
        )
    }
}

/**
 * YouTube Music history and liked songs weighted for a range's [recency]. History only says what was played
 * lately, so it fades out towards all time; liked songs take over there. A liked song that was also played lately
 * is lifted in every range.
 */
internal fun youTubeHomeTracks(history: List<RemoteTrack>, liked: List<RemoteTrack>, recency: Float = 1f): List<OnlineHomeTrack> {
    val scores = LinkedHashMap<String, Pair<RemoteTrack, Float>>()
    if (recency > 0f) {
        val historySize = history.size.coerceAtLeast(1)
        history.forEachIndexed { rank, track ->
            val key = onlineTrackKey(track.title, track.artist.orEmpty())
            val freshness = 1f - rank.toFloat() / historySize
            scores.merge(key, track to (0.25f + 0.5f * freshness) * recency) { old, new -> old.first to (old.second + new.second * REPEAT_BONUS) }
        }
    }
    val longTerm = 1f - recency
    val likedSize = liked.size.coerceAtLeast(1)
    liked.forEachIndexed { rank, track ->
        val key = onlineTrackKey(track.title, track.artist.orEmpty())
        val lift = (0.35f + 0.55f * (1f - rank.toFloat() / likedSize)) * longTerm
        val played = scores[key]
        when {
            played != null -> scores[key] = played.first to (played.second + lift + LIKED_PLAYED_BONUS)
            lift > 0f -> scores[key] = track to lift
        }
    }
    return scores.map { (key, value) ->
        val (track, score) = value
        OnlineHomeTrack(
            key = key,
            title = track.title,
            artist = track.artist.orEmpty(),
            artworkUri = track.thumbnailUrl,
            sourceUrl = track.sourceUrl,
            backend = track.backend.name,
            durationMs = track.durationMs,
            weight = score.coerceAtMost(1f),
            origins = setOf(HomeDataSource.YOUTUBE_MUSIC),
        )
    }
}

internal fun lastFmHomeTracks(tracks: List<LastFmTrackPlayCount>, weights: Map<String, Float>): List<OnlineHomeTrack> =
    tracks.map { track ->
        val key = onlineTrackKey(track.name, track.artist)
        OnlineHomeTrack(
            key = key,
            title = track.name,
            artist = track.artist,
            artworkUri = track.artworkUrl,
            weight = weights[key] ?: 0.3f,
            origins = setOf(HomeDataSource.LAST_FM),
        )
    }

internal fun mergeOnlineTracks(sources: List<List<OnlineHomeTrack>>, limit: Int): List<OnlineHomeTrack> {
    val merged = LinkedHashMap<String, OnlineHomeTrack>()
    sources.flatten().forEach { track ->
        if (track.title.isBlank()) return@forEach
        merged.merge(track.key, track) { old, new ->
            old.copy(
                artworkUri = old.artworkUri ?: new.artworkUri,
                sourceUrl = old.sourceUrl ?: new.sourceUrl,
                backend = if (old.sourceUrl != null) old.backend else new.backend,
                durationMs = old.durationMs.takeIf { it > 0L } ?: new.durationMs,
                weight = (maxOf(old.weight, new.weight) + AGREEMENT_BONUS * minOf(old.weight, new.weight)).coerceAtMost(1f),
                origins = old.origins + new.origins,
            )
        }
    }
    return merged.values.sortedByDescending { it.weight }.take(limit)
}

internal fun blendOnlineIntoSongs(library: List<Song>, online: List<OnlineHomeTrack>, limit: Int): List<Song> {
    if (online.isEmpty()) return library.take(limit)
    val libraryKeys = library.mapTo(HashSet()) { onlineTrackKey(it.title, it.artist) }
    val picks = online.filter { it.key !in libraryKeys }.sortedByDescending { it.weight }.map { it.toHomeSong() }
    val result = ArrayList<Song>(limit)
    var nextLibrary = 0
    var nextOnline = 0
    while (result.size < limit && (nextLibrary < library.size || nextOnline < picks.size)) {
        val onlineTurn = (result.size + 1) % ONLINE_SLOT_EVERY == 0
        result += when {
            onlineTurn && nextOnline < picks.size -> picks[nextOnline++]
            nextLibrary < library.size -> library[nextLibrary++]
            else -> picks[nextOnline++]
        }
    }
    return result.distinctBy(Song::id)
}

private const val REPEAT_BONUS = 0.35f
private const val LIKED_PLAYED_BONUS = 0.15f
private const val AGREEMENT_BONUS = 0.5f
private const val ONLINE_SLOT_EVERY = 3
private val YOUTUBE_VIDEO_PARAM = Regex("[?&]v=([A-Za-z0-9_-]{11})")
