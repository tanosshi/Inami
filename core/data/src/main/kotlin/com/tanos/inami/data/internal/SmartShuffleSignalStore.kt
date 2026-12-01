package com.tanos.inami.data.internal

import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.SmartShuffleQueueItem
import com.tanos.inami.data.SmartShuffleTransitionEvent
import com.tanos.inami.data.SmartShuffleTransitionType
import com.tanos.inami.database.SmartShuffleCandidateProjection
import com.tanos.inami.database.SmartShuffleDao
import com.tanos.inami.database.SmartShuffleTransitionEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
internal class SmartShuffleSignalStore @Inject constructor(
    private val dao: SmartShuffleDao,
    @param:LocalBackend private val favoritesRepository: FavoritesRepository,
) {
    suspend fun candidates(seed: SmartShuffleQueueItem, randomSeed: Long): List<SmartShuffleSignalCandidate> {
        val songId = seed.localSongId
        val ids = LinkedHashSet<Long>(MAX_CANDIDATE_COUNT)
        if (songId != null) {
            dao.candidateIdsBySharedGenres(songId, GENRE_LIMIT).addTo(ids)
            dao.transitionsFrom(songId, TRANSITION_LIMIT).mapTo(ids) { it.toSongId }
            dao.candidateIdsBySharedPlaylists(songId, PLAYLIST_LIMIT).addTo(ids)
            dao.candidateIdsByArtist(
                songId = songId,
                artist = seed.artists.firstOrNull().orEmpty(),
                albumArtist = seed.albumArtist.orEmpty(),
                limit = ARTIST_LIMIT,
            ).addTo(ids)
            dao.candidateIdsByAlbumOrFolder(
                songId = songId,
                album = seed.album.orEmpty(),
                folderPrefix = seed.folderKey.orEmpty(),
                limit = ALBUM_FOLDER_LIMIT,
            ).addTo(ids)
        }
        dao.leastRecentlyPlayedCandidateIds(RECENCY_LIMIT).addTo(ids)
        addSeededReserve(ids, randomSeed)
        if (songId != null) ids.remove(songId)

        val boundedIds = ids.take(MAX_CANDIDATE_COUNT)
        if (boundedIds.isEmpty()) return emptyList()
        val favoriteIds = favoritesRepository.observeFavorites().first()
        return dao.candidateProjections(boundedIds).map { projection ->
            projection.toSignalCandidate(projection.songId in favoriteIds)
        }
    }

    suspend fun candidatesFor(songIds: Collection<Long>): List<SmartShuffleSignalCandidate> {
        if (songIds.isEmpty()) return emptyList()
        val favoriteIds = favoritesRepository.observeFavorites().first()
        return songIds.chunked(MAX_CANDIDATE_COUNT).flatMap { chunk ->
            dao.candidateProjections(chunk).map { it.toSignalCandidate(it.songId in favoriteIds) }
        }
    }

    suspend fun candidate(songId: Long): SmartShuffleSignalCandidate? {
        val projection = dao.candidateProjections(listOf(songId)).singleOrNull() ?: return null
        return projection.toSignalCandidate(favoritesRepository.isFavorite(songId))
    }

    suspend fun transitionsFrom(songId: Long): Map<Long, SmartShuffleTransitionEntity> =
        dao.transitionsFrom(songId, TRANSITION_LIMIT).associateBy { it.toSongId }

    suspend fun recordTransition(event: SmartShuffleTransitionEvent) {
        val deltas = when (event.type) {
            SmartShuffleTransitionType.COMPLETED -> TransitionDeltas(completed = 1)
            SmartShuffleTransitionType.MANUAL_QUEUE -> TransitionDeltas(manual = 1)
            SmartShuffleTransitionType.EARLY_SKIP -> TransitionDeltas(earlySkip = 1)
        }
        dao.recordTransition(
            fromSongId = event.fromLocalSongId,
            toSongId = event.toLocalSongId,
            completedDelta = deltas.completed,
            manualDelta = deltas.manual,
            earlySkipDelta = deltas.earlySkip,
            observedAt = event.observedAtEpochMs,
        )
        dao.trimTransitionsFrom(event.fromLocalSongId, TRANSITIONS_PER_SOURCE_LIMIT)
    }

    private suspend fun addSeededReserve(ids: MutableSet<Long>, seed: Long) {
        val maxSongId = dao.maxPlayableSongId()
        if (maxSongId <= 0) return
        val pivot = Math.floorMod(seed, maxSongId) + 1
        val first = dao.candidateIdsAtOrAfter(pivot, RANDOM_LIMIT)
        first.addTo(ids)
        val remaining = RANDOM_LIMIT - first.size
        if (remaining > 0) dao.candidateIdsBefore(pivot, remaining).addTo(ids)
    }

    private fun <T> Iterable<T>.addTo(destination: MutableSet<T>) {
        forEach {
            if (destination.size < MAX_CANDIDATE_COUNT) destination += it
        }
    }

    private data class TransitionDeltas(
        val completed: Int = 0,
        val manual: Int = 0,
        val earlySkip: Int = 0,
    )

    private companion object {
        const val GENRE_LIMIT = 100
        const val TRANSITION_LIMIT = 60
        const val PLAYLIST_LIMIT = 80
        const val ARTIST_LIMIT = 60
        const val ALBUM_FOLDER_LIMIT = 40
        const val RECENCY_LIMIT = 100
        const val RANDOM_LIMIT = 60
        const val MAX_CANDIDATE_COUNT = 300
        const val TRANSITIONS_PER_SOURCE_LIMIT = 200
    }
}

internal data class SmartShuffleSignalCandidate(
    val songId: Long,
    val title: String,
    val artist: String?,
    val albumArtist: String?,
    val album: String?,
    val year: Int?,
    val durationMs: Long?,
    val folderKey: String?,
    val isFavourite: Boolean,
    val playCount: Int,
    val lastPlayedAt: Long?,
    val earlySkipCount: Int,
    val genreIds: Set<Long>,
    val playlistIds: Set<Long>,
    val trackGainDb: Double? = null,
    val loudnessLufs: Double? = null,
    val genreNames: Set<String> = emptySet(),
    val tempoBpm: Double? = null,
    val tempoConfidence: Double = 0.0,
    val tempoImpact: Double? = null,
    val tempoBrightness: Double? = null,
    val tempoDensity: Double? = null,
)

private fun SmartShuffleCandidateProjection.toSignalCandidate(
    isFavourite: Boolean,
): SmartShuffleSignalCandidate = SmartShuffleSignalCandidate(
    songId = songId,
    title = title,
    artist = artist,
    albumArtist = albumArtist,
    album = album,
    year = year,
    durationMs = durationMs,
    folderKey = folderKey,
    isFavourite = isFavourite,
    playCount = playCount,
    lastPlayedAt = lastPlayedAt,
    earlySkipCount = earlySkipCount,
    genreIds = genreIdsCsv.toLongSet(),
    playlistIds = playlistIdsCsv.toLongSet(),
    trackGainDb = trackGainDb,
    loudnessLufs = lufs,
    genreNames = genreNamesCsv.splitToSequence(GENRE_NAME_SEPARATOR)
        .map(String::trim)
        .filter(String::isNotEmpty)
        .toSet(),
    tempoBpm = bpm,
    tempoConfidence = tempoConfidence,
    tempoImpact = tempoImpact,
    tempoBrightness = tempoBrightness,
    tempoDensity = tempoDensity,
)

private const val GENRE_NAME_SEPARATOR = '\u001F'

private fun String.toLongSet(): Set<Long> =
    splitToSequence(',')
        .mapNotNull(String::toLongOrNull)
        .toSet()
