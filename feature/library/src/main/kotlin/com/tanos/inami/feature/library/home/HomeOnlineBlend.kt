package com.tanos.inami.feature.library.home

import com.tanos.inami.data.StreamedPlay
import com.tanos.inami.model.HomeDataSource
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import java.util.Locale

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

fun onlineTrackKey(title: String, artist: String): String =
    "${artist.matchText()}|${title.matchText()}"

/** Negative ids never collide with library rows and stay stable across refreshes. */
fun onlineSongId(key: String): Long = -(key.hashCode().toLong() and 0x7fffffffL) - ONLINE_ID_OFFSET

fun isOnlineHomeSongId(id: Long): Boolean = id <= -ONLINE_ID_OFFSET

internal fun streamedHomeTracks(plays: List<StreamedPlay>): List<OnlineHomeTrack> {
    val top = plays.maxOfOrNull { it.playCount }?.coerceAtLeast(1) ?: return emptyList()
    return plays.map { play ->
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

internal fun youTubeHomeTracks(history: List<RemoteTrack>, liked: List<RemoteTrack>): List<OnlineHomeTrack> {
    val scores = LinkedHashMap<String, Pair<RemoteTrack, Float>>()
    val historySize = history.size.coerceAtLeast(1)
    history.forEachIndexed { rank, track ->
        val key = onlineTrackKey(track.title, track.artist.orEmpty())
        val recency = 1f - rank.toFloat() / historySize
        scores.merge(key, track to 0.25f + 0.5f * recency) { old, new -> old.first to (old.second + new.second * REPEAT_BONUS) }
    }
    val likedSize = liked.size.coerceAtLeast(1)
    liked.forEachIndexed { rank, track ->
        val key = onlineTrackKey(track.title, track.artist.orEmpty())
        val lift = 0.2f + 0.3f * (1f - rank.toFloat() / likedSize)
        scores.merge(key, track to lift) { old, new -> old.first to (old.second + new.second) }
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
    val size = library.size.coerceAtLeast(1)
    val scored = ArrayList<Pair<Song, Float>>(library.size + online.size)
    library.forEachIndexed { rank, song -> scored += song to (1f - rank.toFloat() / size) }
    val libraryKeys = library.mapTo(HashSet()) { onlineTrackKey(it.title, it.artist) }
    online.forEach { track ->
        if (track.key !in libraryKeys) scored += track.toHomeSong() to track.weight * ONLINE_SHARE
    }
    return scored.sortedByDescending { it.second }.map { it.first }.distinctBy(Song::id).take(limit)
}

private fun String.matchText(): String = lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

private const val ONLINE_ID_OFFSET = 1_000_000_000_000L
private const val REPEAT_BONUS = 0.35f
private const val AGREEMENT_BONUS = 0.5f
private const val ONLINE_SHARE = 0.85f
private val YOUTUBE_VIDEO_PARAM = Regex("[?&]v=([A-Za-z0-9_-]{11})")

internal fun homeMixSubtitle(state: HomeUiState, fallback: String): String {
    val sources = buildList {
        add("your library")
        if (state.blendsLastFm) add("Last.fm")
        if (HomeDataSource.YOUTUBE_MUSIC in state.onlineOrigins) add("YouTube Music")
        if (HomeDataSource.STREAMED in state.onlineOrigins) add("what you stream")
    }
    if (sources.size == 1) return fallback
    return "Mixed from " + sources.dropLast(1).joinToString(", ") + " and " + sources.last()
}
