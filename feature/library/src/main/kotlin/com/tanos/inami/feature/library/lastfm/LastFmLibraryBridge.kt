package com.tanos.inami.feature.library.lastfm

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.OnlineLookup
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.Song
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

sealed interface LastFmLaunchResult {
    data class Local(val songId: Long) : LastFmLaunchResult

    /** The player has the song and shows how it goes from here, also when no source has it. */
    data object Streaming : LastFmLaunchResult

    /** Not in the library, and this build can't play songs from online. */
    data object NotInLibrary : LastFmLaunchResult

    /** Another song was tapped while this one was looked up. */
    data object Superseded : LastFmLaunchResult
}

fun notInLibraryMessage(title: String): String = "“$title” isn't in your library"

/**
 * Connects Last.fm tracks to this device: finds the library copy of a scrobble (for covers and local playback)
 * and otherwise resolves an online stream, so every Last.fm list plays and looks the same.
 */
@Singleton
class LastFmLibraryBridge @Inject constructor(
    private val musicRepository: MusicRepository,
    private val streamingRepository: StreamingRepository,
    private val playerController: PlayerController,
) {
    private val localMatches = ConcurrentHashMap<String, LocalMatch>()
    private val lookups = Semaphore(MAX_PARALLEL_LOOKUPS)

    private val launches = AtomicLong()

    suspend fun launch(
        title: String,
        artist: String,
        durationMs: Long = 0L,
        artworkUri: String? = null,
        album: String = "",
    ): LastFmLaunchResult {
        val launch = launches.incrementAndGet()
        val local = findLocal(title, artist, LOCAL_PLAY_MINIMUM)
        return when {
            launches.get() != launch -> LastFmLaunchResult.Superseded
            local != null -> LastFmLaunchResult.Local(local.id)
            !streamingRepository.isAvailable -> LastFmLaunchResult.NotInLibrary
            else -> {
                playerController.setPendingStreamQueue(
                    items = listOf(OnlineLookup.spec(title, artist, album, artworkUri, durationMs)),
                    startIndex = 0,
                )
                LastFmLaunchResult.Streaming
            }
        }
    }

    /**
     * Library covers for scrobbles whose title and artist are a near-exact (≥95 %) match, keyed by [coverKey].
     * Results, including misses, are remembered for the session so repeated feeds cost nothing.
     */
    suspend fun localCovers(tracks: Collection<Pair<String, String>>): Map<String, String> = coroutineScope {
        tracks.associateBy { (artist, title) -> coverKey(artist, title) }
            .map { (key, track) ->
                async {
                    val match = localMatches[key] ?: lookups.withPermit {
                        val song = findLocal(title = track.second, artist = track.first, COVER_MINIMUM)
                        LocalMatch(song?.id, song?.artworkUri?.takeIf(String::isNotBlank)).also { localMatches[key] = it }
                    }
                    match.artworkUri?.let { key to it }
                }
            }
            .awaitAll()
            .filterNotNull()
            .toMap()
    }

    /** Library songs for scrobbles, in order, skipping anything not in the library. */
    suspend fun librarySongs(tracks: List<Pair<String, String>>): List<Song> =
        tracks.mapNotNull { (artist, title) -> findLocal(title, artist, LOCAL_PLAY_MINIMUM) }.distinctBy(Song::id)

    suspend fun findLocal(title: String, artist: String, minimum: Float): Song? {
        if (title.isBlank()) return null
        val hits = try {
            musicRepository.search(TrackMatching.scrobbleTitle(title)).first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        return hits
            .mapNotNull { song -> similarity(title, artist, song)?.takeIf { it >= minimum }?.let { song to it } }
            .maxByOrNull { it.second }
            ?.first
    }

    private class LocalMatch(val songId: Long?, val artworkUri: String?)

    companion object {
        private const val MAX_PARALLEL_LOOKUPS = 4
        private const val COVER_MINIMUM = 0.95f
        private const val LOCAL_PLAY_MINIMUM = 0.85f

        fun coverKey(artist: String, title: String): String =
            "${normalized(artist)}|${normalized(title)}"

        /** Title and artist similarity (0..1); null when the artist clearly differs. */
        internal fun similarity(title: String, artist: String, song: Song): Float? {
            val wantedArtist = normalized(TrackMatching.scrobbleArtist(artist))
            val songArtist = normalized(song.artist)
            val songLead = normalized(TrackMatching.scrobbleArtist(song.artist))
            val artistMatches = wantedArtist.isNotEmpty() && songArtist.isNotEmpty() &&
                (songArtist.contains(wantedArtist) || (songLead.isNotEmpty() && wantedArtist.contains(songLead)))
            if (!artistMatches) return null
            val wantedTitle = normalized(TrackMatching.scrobbleTitle(title))
            val songTitle = normalized(TrackMatching.scrobbleTitle(song.title))
            if (wantedTitle.isEmpty() || songTitle.isEmpty()) return null
            return textSimilarity(wantedTitle, songTitle)
        }

        internal fun textSimilarity(first: String, second: String): Float {
            if (first == second) return 1f
            val longest = maxOf(first.length, second.length)
            if (longest == 0) return 1f
            var previous = IntArray(second.length + 1) { it }
            var current = IntArray(second.length + 1)
            for (i in 1..first.length) {
                current[0] = i
                for (j in 1..second.length) {
                    val cost = if (first[i - 1] == second[j - 1]) 0 else 1
                    current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
                }
                val swap = previous
                previous = current
                current = swap
            }
            return 1f - previous[second.length].toFloat() / longest
        }

        private fun normalized(value: String): String =
            TrackMatching.normalize(value).lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
    }
}
