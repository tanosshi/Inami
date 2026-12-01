package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.MusicMercyRepository
import com.tanos.inami.data.OnlineMixPick
import com.tanos.inami.data.OnlineMixRepository
import com.tanos.inami.data.OnlineMixRequest
import com.tanos.inami.data.OnlineMixSeed
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.quickRecording
import com.tanos.inami.data.history.LastFmSongLinker
import com.tanos.inami.data.history.LastFmTrackIdentity
import com.tanos.inami.data.internal.LastFmCatalogSource
import com.tanos.inami.data.internal.SmartShuffleIntensityRules
import com.tanos.inami.database.ListeningHabitsDao
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.model.OnlineMixKind
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RemoteTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
        val session = sessionOf(request)
        val sessionEnergyLookup = async { sessionEnergy(session) }
        val shuffled = request.kinds.shuffled(random)
        val order = if (OnlineMixKind.SIMILAR in shuffled && random.nextDouble() < SIMILAR_FIRST_CHANCE) {
            listOf(OnlineMixKind.SIMILAR) + (shuffled - OnlineMixKind.SIMILAR)
        } else {
            shuffled
        }
        for (kind in order) {
            val ideas = try {
                ideas(kind, request, session, random)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            val fresh = ideas
                .filter {
                    it.key !in owned &&
                        it.key !in request.excludedKeys &&
                        it.title.trim().lowercase() !in request.excludedTitles
                }
                .distinctBy { it.key }
            val shortlist = fresh.take(SHORTLIST_SIZE)
                .withIndex()
                .shuffled(random)
                .sortedBy { it.index / SHORTLIST_BAND }
                .map { it.value }
            val sessionEnergy = sessionEnergyLookup.await()
            val energies = if (sessionEnergy != null) energiesOf(shortlist.take(MAX_ENERGY_CHECKS).map(Idea::artist)) else emptyMap()
            var resolveAttempts = 0
            for (idea in shortlist) {
                if (resolveAttempts >= MAX_RESOLVE_ATTEMPTS) break
                if (sessionEnergy != null) {
                    val energy = energies[idea.artist.lowercase()]
                    if (energy != null && abs(energy - sessionEnergy) >= MAX_ENERGY_GAP) continue
                }
                resolveAttempts++
                resolve(idea)?.let { track -> return@withContext OnlineMixPick(track, kind, idea.reason, idea.key) }
            }
        }
        null
    }

    override suspend fun notInLibrary(candidates: List<RecommendationCandidate>): List<RecommendationCandidate> {
        if (candidates.isEmpty()) return candidates
        val owned = withContext(ioDispatcher) { ownedKeys() }
        return candidates.filter { candidate ->
            val artists = candidate.artists.ifEmpty { return@filter true }
            (artists + artists.joinToString(", ")).none { identityKey(it, candidate.title) in owned }
        }
    }

    /** The seed song first, then the rest of the session, without repeats. */
    private fun sessionOf(request: OnlineMixRequest): List<OnlineMixSeed> =
        (listOf(OnlineMixSeed(request.seedTitle, request.seedArtist)) + request.sessionSeeds)
            .filter { it.title.isNotBlank() && it.artist.isNotBlank() && !it.artist.equals(UNKNOWN_ARTIST, ignoreCase = true) }
            .distinctBy { identityKey(it.artist, it.title) }
            .take(MAX_SESSION_SEEDS)

    private suspend fun ideas(
        kind: OnlineMixKind,
        request: OnlineMixRequest,
        session: List<OnlineMixSeed>,
        random: Random,
    ): List<Idea> = when (kind) {
        OnlineMixKind.SIMILAR -> similar(session, random)
        OnlineMixKind.UNDERPLAYED -> underplayed(request, session, random)
        OnlineMixKind.FORGOTTEN -> forgotten()
    }

    /**
     * Similar songs to one song of the session, leaning towards the one playing but not always it. Songs that are
     * also similar to a second song of the session go first, since they fit the session as a whole. Now and then
     * the pick follows an artist instead of a song.
     */
    private suspend fun similar(session: List<OnlineMixSeed>, random: Random): List<Idea> {
        if (session.isEmpty()) return emptyList()
        val primary = weightedSeed(session, random)
        if (random.nextDouble() < ARTIST_SEED_CHANCE) {
            soundsLike(primary.artist, random).takeIf { it.isNotEmpty() }?.let { return it }
        }
        val tracks = catalog.similarTracks(primary.artist, primary.title, SIMILAR_LIMIT).sortedByDescending { it.match }
        if (tracks.isEmpty()) return soundsLike(primary.artist, random)
        val secondary = (session - primary).takeIf { it.isNotEmpty() }?.let { weightedSeed(it, random) }
        val alsoFits = secondary?.let { seed ->
            catalog.similarTracks(seed.artist, seed.title, SIMILAR_LIMIT).mapTo(HashSet()) { identityKey(it.artist, it.title) }
        }.orEmpty()
        val reason = if (primary == session.first()) "Similar to ${primary.title}" else "Fits ${primary.title} and what's playing"
        return tracks
            .map { Idea(it.title, it.artist, reason) }
            .sortedByDescending { it.key in alsoFits }
    }

    private suspend fun soundsLike(artist: String, random: Random): List<Idea> {
        val similar = catalog.similarArtists(artist, SIMILAR_ARTIST_LIMIT).takeIf { it.isNotEmpty() } ?: return emptyList()
        // The closest few artists, so "sounds like" stays close.
        val chosen = similar.take(CLOSE_ARTISTS)[random.nextInt(minOf(CLOSE_ARTISTS, similar.size))]
        return catalog.artistTopTracks(chosen.name, ARTIST_TOP_LIMIT)
            .map { Idea(it.name, it.artist, "Sounds like $artist") }
    }

    private fun weightedSeed(seeds: List<OnlineMixSeed>, random: Random): OnlineMixSeed {
        val weights = seeds.indices.map { 1.0 / (it + 1.0) }
        var cursor = random.nextDouble() * weights.sum()
        seeds.forEachIndexed { index, seed ->
            cursor -= weights[index]
            if (cursor <= 0.0) return seed
        }
        return seeds.last()
    }

    private suspend fun underplayed(request: OnlineMixRequest, session: List<OnlineMixSeed>, random: Random): List<Idea> {
        val artists = (session.map(OnlineMixSeed::artist) + request.seedArtist + playStatsDao.topArtists(TOP_ARTISTS).first().map { it.name })
            .filter { it.isNotBlank() && !it.equals(UNKNOWN_ARTIST, ignoreCase = true) }
            .distinctBy { it.lowercase() }
        if (artists.isEmpty()) return emptyList()
        // Artists of this session first: a favourite from another mood would break it.
        val sessionArtists = session.size.coerceAtMost(artists.size)
        val artist = if (sessionArtists > 0 && random.nextDouble() < SESSION_ARTIST_CHANCE) {
            artists[random.nextInt(sessionArtists)]
        } else {
            artists[random.nextInt(artists.size)]
        }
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

    /** How calm or intense the session is, from the Last.fm tags of its artists; null when nothing is known. */
    private suspend fun sessionEnergy(session: List<OnlineMixSeed>): Double? {
        val artists = session.map(OnlineMixSeed::artist).distinctBy { it.lowercase() }.take(ENERGY_SESSION_ARTISTS)
        val known = energiesOf(artists)
        val tiers = artists.mapIndexedNotNull { index, artist -> known[artist.lowercase()]?.let { it to 1.0 / (index + 1.0) } }
        if (tiers.isEmpty()) return null
        return tiers.sumOf { it.first * it.second } / tiers.sumOf { it.second }
    }

    /**
     * Energy tiers by lowercase artist, looked up together. A loud session does not jump to ambient or piano, and a
     * calm one does not jump to metal; artists with no known tier always fit.
     */
    private suspend fun energiesOf(artists: List<String>): Map<String, Double> = coroutineScope {
        artists.distinctBy(String::lowercase)
            .map { artist -> async { energyOf(artist)?.let { artist.lowercase() to it } } }
            .awaitAll()
            .filterNotNull()
            .toMap()
    }

    private suspend fun energyOf(artist: String): Double? = try {
        SmartShuffleIntensityRules.energyTier(catalog.artistTags(artist))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private suspend fun resolve(idea: Idea): RemoteTrack? = try {
        streamingRepository.quickRecording(
            title = idea.title,
            artist = idea.artist,
            query = "${idea.artist} ${idea.title}",
            limit = SEARCH_LIMIT,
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
        const val UNKNOWN_ARTIST = "<unknown>"
        const val SIMILAR_LIMIT = 40
        const val SIMILAR_ARTIST_LIMIT = 8
        const val CLOSE_ARTISTS = 4
        const val ARTIST_TOP_LIMIT = 30
        const val TOP_ARTISTS = 15
        const val SHORTLIST_SIZE = 12
        const val SHORTLIST_BAND = 4
        const val MAX_RESOLVE_ATTEMPTS = 3
        const val MAX_ENERGY_CHECKS = 8
        const val MAX_SESSION_SEEDS = 6
        const val ENERGY_SESSION_ARTISTS = 4
        const val MAX_ENERGY_GAP = 1.5
        const val SIMILAR_FIRST_CHANCE = 0.6
        const val ARTIST_SEED_CHANCE = 0.2
        const val SESSION_ARTIST_CHANCE = 0.7
        const val SEARCH_LIMIT = 8
        const val MATCH_MINIMUM = 0.6f
        const val LIBRARY_KEYS_TTL_MS = 10L * 60L * 1_000L
    }
}

private fun identityKey(artist: String, title: String): String = LastFmTrackIdentity.trackKey(null, artist, title)
