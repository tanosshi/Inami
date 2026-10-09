package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.MusicMercyRepository
import com.tanos.inami.data.OnlineMixPick
import com.tanos.inami.data.OnlineMixRepository
import com.tanos.inami.data.OnlineMixRequest
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.history.LastFmSongLinker
import com.tanos.inami.data.history.LastFmTrackIdentity
import com.tanos.inami.data.internal.LastFmCatalogSource
import com.tanos.inami.database.ListeningHabitsDao
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.model.OnlineMixKind
import com.tanos.inami.model.RemoteTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
internal class OnlineMixRepositoryImpl @Inject constructor(
    private val catalog: LastFmCatalogSource,
    private val streamingRepository: StreamingRepository,
    private val mercy: MusicMercyRepository,
    private val linker: LastFmSongLinker,
    private val habitsDao: ListeningHabitsDao,
    private val playStatsDao: PlayStatsDao,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : OnlineMixRepository {
    private val libraryKeysMutex = Mutex()
    private var libraryKeys: Set<String> = emptySet()
    private var libraryKeysLoadedAtMs = 0L

    override suspend fun pick(request: OnlineMixRequest): OnlineMixPick? = withContext(ioDispatcher) {
        val random = Random(request.randomSeed)
        val owned = ownedKeys()
        val shuffled = request.kinds.shuffled(random)
        val order = if (OnlineMixKind.SIMILAR in shuffled && random.nextBoolean()) {
            listOf(OnlineMixKind.SIMILAR) + (shuffled - OnlineMixKind.SIMILAR)
        } else {
            shuffled
        }
        for (kind in order) {
            val ideas = try {
                ideas(kind, request, random)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            val fresh = ideas
                .filter { it.key !in owned && it.key !in request.excludedKeys }
                .distinctBy { it.key }
            val shortlist = fresh.take(SHORTLIST_SIZE)
                .withIndex()
                .shuffled(random)
                .sortedBy { it.index / SHORTLIST_BAND }
                .map { it.value }
            for (idea in shortlist.take(MAX_RESOLVE_ATTEMPTS)) {
                resolve(idea)?.let { track -> return@withContext OnlineMixPick(track, kind, idea.reason, idea.key) }
            }
        }
        null
    }

    private suspend fun ideas(kind: OnlineMixKind, request: OnlineMixRequest, random: Random): List<Idea> = when (kind) {
        OnlineMixKind.SIMILAR -> similar(request, random)
        OnlineMixKind.UNDERPLAYED -> underplayed(request, random)
        OnlineMixKind.FORGOTTEN -> forgotten()
    }

    private suspend fun similar(request: OnlineMixRequest, random: Random): List<Idea> {
        if (request.seedArtist.isBlank() || request.seedTitle.isBlank()) return emptyList()
        val reason = "Similar to ${request.seedTitle}"
        val tracks = catalog.similarTracks(request.seedArtist, request.seedTitle, SIMILAR_LIMIT)
            .sortedByDescending { it.match }
            .map { Idea(it.title, it.artist, reason) }
        if (tracks.isNotEmpty()) return tracks
        val artist = catalog.similarArtists(request.seedArtist, SIMILAR_ARTIST_LIMIT).takeIf { it.isNotEmpty() }
            ?.let { it[random.nextInt(it.size)] }
            ?: return emptyList()
        return catalog.artistTopTracks(artist.name, ARTIST_TOP_LIMIT)
            .map { Idea(it.name, it.artist, "Sounds like ${request.seedArtist}") }
    }

    private suspend fun underplayed(request: OnlineMixRequest, random: Random): List<Idea> {
        val artists = (listOf(request.seedArtist) + playStatsDao.topArtists(TOP_ARTISTS).first().map { it.name })
            .filter { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
            .distinctBy { it.lowercase() }
        if (artists.isEmpty()) return emptyList()
        val artist = artists[random.nextInt(artists.size)]
        return catalog.artistTopTracks(artist, ARTIST_TOP_LIMIT)
            .sortedByDescending { it.playCount }
            .map { Idea(it.name, it.artist, "Popular by $artist you haven't heard here") }
    }

    private suspend fun forgotten(): List<Idea> {
        val username = linker.activeAccount() ?: return emptyList()
        return mercy.dailySelection(username).results
            .filter { it.localSongId == null || it.localUnavailable }
            .sortedByDescending { it.confidence }
            .map { Idea(it.title, it.artist, "You used to play this a lot") }
    }

    private suspend fun resolve(idea: Idea): RemoteTrack? = try {
        val hits = streamingRepository.search("${idea.artist} ${idea.title}", SEARCH_LIMIT)
            .first { it !is InamiResult.Loading }
            .let { (it as? InamiResult.Success)?.data.orEmpty() }
        TrackMatching.best(
            targetTitle = idea.title,
            targetArtist = idea.artist,
            targetDurationMs = 0L,
            candidates = hits,
            title = { it.title },
            artist = { it.artist },
            durationMs = { it.durationMs },
            minimum = MATCH_MINIMUM,
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private suspend fun ownedKeys(): Set<String> = libraryKeysMutex.withLock {
        val now = System.currentTimeMillis()
        if (now - libraryKeysLoadedAtMs > LIBRARY_KEYS_TTL_MS) {
            libraryKeys = habitsDao.songIdentities().mapTo(HashSet()) { identityKey(it.artist, it.title) }
            libraryKeysLoadedAtMs = now
        }
        libraryKeys
    }

    private data class Idea(val title: String, val artist: String, val reason: String) {
        val key: String = identityKey(artist, title)
    }

    private companion object {
        const val SIMILAR_LIMIT = 40
        const val SIMILAR_ARTIST_LIMIT = 8
        const val ARTIST_TOP_LIMIT = 30
        const val TOP_ARTISTS = 15
        const val SHORTLIST_SIZE = 12
        const val SHORTLIST_BAND = 4
        const val MAX_RESOLVE_ATTEMPTS = 3
        const val SEARCH_LIMIT = 8
        const val MATCH_MINIMUM = 0.6f
        const val LIBRARY_KEYS_TTL_MS = 10L * 60L * 1_000L
    }
}

private fun identityKey(artist: String, title: String): String = LastFmTrackIdentity.trackKey(null, artist, title)
