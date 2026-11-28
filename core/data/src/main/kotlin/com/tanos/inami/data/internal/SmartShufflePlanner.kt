package com.tanos.inami.data.internal

import com.tanos.inami.data.SmartShuffleHistoryItem
import com.tanos.inami.data.SmartShuffleLoudness
import com.tanos.inami.data.SmartShufflePlan
import com.tanos.inami.data.SmartShufflePlanRequest
import com.tanos.inami.data.SmartShuffleQueueItem
import com.tanos.inami.data.SmartShuffleReason
import com.tanos.inami.database.SmartShuffleTransitionEntity
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.random.Random

internal object SmartShufflePlanner {
    const val SMART_WINDOW_SIZE = 50
    const val LOW_WATER_MARK = 15
    const val MAX_CANDIDATE_COUNT = 300

    fun plan(
        request: SmartShufflePlanRequest,
        signalsBySongId: Map<Long, SmartShuffleSignalCandidate>,
        transitionsFromSeed: Map<Long, SmartShuffleTransitionEntity>,
        generatedAtEpochMs: Long,
        habits: SmartShuffleHabits = SmartShuffleHabits.NONE,
        relatedSongIds: Set<Long> = signalsBySongId.keys,
    ): SmartShufflePlan {
        require(request.queue.map { it.queueIndex }.distinct().size == request.queue.size) {
            "Queue indices must be unique"
        }
        val byIndex = request.queue.associateBy(SmartShuffleQueueItem::queueIndex)
        require(request.currentQueueIndex in byIndex) { "Current queue index is missing" }

        val validIndices = byIndex.keys
        val played = request.playedQueueIndices
            .asSequence()
            .filter { it in validIndices && it != request.currentQueueIndex }
            .distinct()
            .toMutableList()
        played += request.currentQueueIndex
        val emitted = played.toMutableSet()

        val pinned = request.pinnedNextIndices
            .asSequence()
            .filter { it in validIndices && it !in emitted }
            .distinct()
            .toList()
        emitted += pinned

        val smartEligible = request.queue.filter {
            it.queueIndex !in emitted && it.isPlayable && !it.isUnavailable
        }
        val candidatePool = boundedCandidatePool(smartEligible, relatedSongIds, request.seed)
        val random = Random(request.seed)
        val intensities = HashMap<Int, SmartShuffleIntensity>()
        val intensityFor = { item: SmartShuffleQueueItem ->
            intensities.getOrPut(item.queueIndex) { measureIntensity(item, item.localSongId?.let(signalsBySongId::get)) }
        }
        val recent = RecentContext(request.recentHistory)
        byIndex[request.currentQueueIndex]?.let { recent.add(it, intensityFor(it)) }
        pinned.mapNotNull(byIndex::get).forEach { recent.add(it, intensityFor(it)) }
        val originalSeedSongId = byIndex[request.currentQueueIndex]?.localSongId
        val remaining = candidatePool.toMutableList()
        val selected = ArrayList<Int>(minOf(SMART_WINDOW_SIZE, remaining.size))
        val reasons = mutableMapOf<Int, SmartShuffleReason>()
        pinned.forEach { reasons[it] = SmartShuffleReason.MANUAL_PIN }

        while (selected.size < SMART_WINDOW_SIZE && remaining.isNotEmpty()) {
            val seedItem = recent.lastQueueItem ?: byIndex.getValue(request.currentQueueIndex)
            val choice = choose(
                seed = seedItem,
                candidates = remaining,
                signalsBySongId = signalsBySongId,
                transitions = if (seedItem.localSongId == originalSeedSongId) transitionsFromSeed else emptyMap(),
                recent = recent,
                random = random,
                nowEpochMs = generatedAtEpochMs,
                habits = habits,
                intensityFor = intensityFor,
            ) ?: break
            selected += choice.item.queueIndex
            reasons[choice.item.queueIndex] = choice.reason
            remaining.removeAll { it.queueIndex == choice.item.queueIndex }
            recent.add(choice.item, intensityFor(choice.item))
        }

        emitted += selected
        val tail = request.queue
            .asSequence()
            .map(SmartShuffleQueueItem::queueIndex)
            .filterNot(emitted::contains)
            .toMutableList()
            .also { it.shuffle(random) }
        val order = (played + pinned + selected + tail).toIntArray()
        check(order.size == request.queue.size && order.toSet().size == request.queue.size) {
            "Smart Shuffle order must contain every queue index exactly once"
        }
        return SmartShufflePlan(
            orderedQueueIndices = order,
            smartPrefixLength = selected.size,
            randomSeed = request.seed,
            reasonsByQueueIndex = reasons,
            generatedAtEpochMs = generatedAtEpochMs,
            queueGeneration = request.queueGeneration,
            stableQueueId = request.stableQueueId,
        )
    }

    fun selectFallback(
        seed: SmartShuffleQueueItem,
        candidates: List<SmartShuffleSignalCandidate>,
        transitions: Map<Long, SmartShuffleTransitionEntity>,
        recentHistory: List<SmartShuffleHistoryItem>,
        randomSeed: Long,
        nowEpochMs: Long,
        habits: SmartShuffleHabits = SmartShuffleHabits.NONE,
        seedSignals: SmartShuffleSignalCandidate? = null,
    ): SmartShuffleSignalCandidate? {
        if (candidates.isEmpty()) return null
        val queueCandidates = candidates.mapIndexed { index, candidate -> candidate.toQueueItem(index) }
        val signals = candidates.associateBy(SmartShuffleSignalCandidate::songId)
        val intensities = HashMap<Int, SmartShuffleIntensity>()
        val intensityFor = { item: SmartShuffleQueueItem ->
            intensities.getOrPut(item.queueIndex) { measureIntensity(item, item.localSongId?.let(signals::get)) }
        }
        val recent = RecentContext(recentHistory).apply { add(seed, measureIntensity(seed, seedSignals)) }
        return choose(seed, queueCandidates, signals, transitions, recent, Random(randomSeed), nowEpochMs, habits, intensityFor)
            ?.item
            ?.localSongId
            ?.let(signals::get)
    }

    private fun boundedCandidatePool(
        eligible: List<SmartShuffleQueueItem>,
        relatedIds: Set<Long>,
        seed: Long,
    ): List<SmartShuffleQueueItem> {
        if (eligible.size <= MAX_CANDIDATE_COUNT) return eligible
        val selected = LinkedHashMap<Int, SmartShuffleQueueItem>(MAX_CANDIDATE_COUNT)
        eligible.forEach { item ->
            if (item.localSongId in relatedIds && selected.size < MAX_CANDIDATE_COUNT) {
                selected[item.queueIndex] = item
            }
        }
        if (selected.size == MAX_CANDIDATE_COUNT) return selected.values.toList()
        val start = Math.floorMod(seed, eligible.size.toLong()).toInt()
        repeat(eligible.size) { offset ->
            if (selected.size == MAX_CANDIDATE_COUNT) return@repeat
            val item = eligible[(start + offset) % eligible.size]
            selected.putIfAbsent(item.queueIndex, item)
        }
        return selected.values.toList()
    }

    private fun choose(
        seed: SmartShuffleQueueItem,
        candidates: List<SmartShuffleQueueItem>,
        signalsBySongId: Map<Long, SmartShuffleSignalCandidate>,
        transitions: Map<Long, SmartShuffleTransitionEntity>,
        recent: RecentContext,
        random: Random,
        nowEpochMs: Long,
        habits: SmartShuffleHabits,
        intensityFor: (SmartShuffleQueueItem) -> SmartShuffleIntensity,
    ): ScoredChoice? {
        val reference = recent.referenceIntensity()
        val scored = candidates.map { candidate ->
            score(
                habits = habits,
                seed = seed,
                candidate = candidate,
                seedSignals = seed.localSongId?.let(signalsBySongId::get),
                candidateSignals = candidate.localSongId?.let(signalsBySongId::get),
                transition = candidate.localSongId?.let(transitions::get),
                recent = recent,
                nowEpochMs = nowEpochMs,
                shift = SmartShuffleIntensityRules.shift(reference, intensityFor(candidate)),
            )
        }
        val valid = (0..MAX_RELAXATION).firstNotNullOfOrNull { relaxation ->
            scored.filter { it.allowedAtRelaxation(relaxation) }.takeIf(List<ScoredChoice>::isNotEmpty)
        }.orEmpty()
        if (valid.isEmpty()) return null
        if (random.nextDouble() < EXPLORATION_CHANCE) return valid[random.nextInt(valid.size)]
        val top = valid.sortedWith(compareByDescending<ScoredChoice> { it.score }.thenBy { it.item.queueIndex })
            .take(TOP_CANDIDATE_COUNT)
        val maxScore = top.maxOf(ScoredChoice::score)
        val weights = top.map { exp((it.score - maxScore) / SOFTMAX_TEMPERATURE) }
        var cursor = random.nextDouble() * weights.sum()
        top.forEachIndexed { index, choice ->
            cursor -= weights[index]
            if (cursor <= 0.0) return choice
        }
        return top.last()
    }

    private fun score(
        habits: SmartShuffleHabits,
        seed: SmartShuffleQueueItem,
        candidate: SmartShuffleQueueItem,
        seedSignals: SmartShuffleSignalCandidate?,
        candidateSignals: SmartShuffleSignalCandidate?,
        transition: SmartShuffleTransitionEntity?,
        recent: RecentContext,
        nowEpochMs: Long,
        shift: IntensityShift,
    ): ScoredChoice {
        val contributions = buildList {
            transitionScore(transition)?.let { add(Signal(TRANSITION_WEIGHT, it, SmartShuffleReason.TRANSITION)) }
            overlap(seedGenres(seed, seedSignals), candidateGenres(candidate, candidateSignals))
                ?.let { add(Signal(GENRE_WEIGHT, it, SmartShuffleReason.GENRE)) }
            overlap(seedSignals?.playlistIds, candidateSignals?.playlistIds)
                ?.let { add(Signal(PLAYLIST_WEIGHT, it, SmartShuffleReason.PLAYLIST)) }
            artistRelationship(seed, candidate)?.let { add(Signal(ARTIST_WEIGHT, it, SmartShuffleReason.ARTIST)) }
            albumFolderRelationship(seed, candidate)?.let {
                add(Signal(ALBUM_FOLDER_WEIGHT, it, if (same(seed.album, candidate.album)) SmartShuffleReason.ALBUM else SmartShuffleReason.FOLDER))
            }
            candidateSignals?.let {
                add(Signal(AFFINITY_WEIGHT, (ln1p(it.playCount.toDouble()) / ln1p(100.0)).coerceIn(0.0, 1.0), SmartShuffleReason.AFFINITY))
            }
            yearProximity(seed.year, candidate.year)?.let { add(Signal(YEAR_WEIGHT, it, SmartShuffleReason.YEAR)) }
            durationProximity(seed.durationMs, candidate.durationMs)
                ?.let { add(Signal(DURATION_WEIGHT, it, SmartShuffleReason.DURATION)) }
            candidate.localSongId?.let(habits.timeAffinity::get)?.let {
                add(Signal(TIME_OF_DAY_WEIGHT, it, SmartShuffleReason.TIME_OF_DAY))
            }
            candidateSignals?.let {
                val discovery = if (it.playCount == 0) 1.0 else 1.0 / (1.0 + ln1p(it.playCount.toDouble()))
                add(Signal(DISCOVERY_WEIGHT, discovery, SmartShuffleReason.DISCOVERY))
            }
        }
        val totalWeight = contributions.sumOf(Signal::weight)
        val positive = if (totalWeight > 0.0) {
            contributions.sumOf { it.weight * it.value } / totalWeight
        } else {
            0.0
        }
        val primaryReason = contributions.maxByOrNull { it.weight * it.value }?.reason
            ?: SmartShuffleReason.RECENCY_FALLBACK
        val sameArtistRecent = recent.artistSeen(candidate.primaryArtist(), 2)
        val artistTwiceInFive = recent.artistCount(candidate.primaryArtist(), 5) >= 2
        val sameAlbumPrevious = recent.sameAlbumAsLast(candidate.album)
        val recencyPenalty = candidateSignals?.lastPlayedAt?.let { lastPlayed ->
            val age = (nowEpochMs - lastPlayed).coerceAtLeast(0)
            if (age >= RECENCY_PENALTY_WINDOW_MS) 0.0 else {
                RECENCY_PENALTY * (1.0 - age.toDouble() / RECENCY_PENALTY_WINDOW_MS)
            }
        } ?: 0.0
        val skipPenalty = candidateSignals?.earlySkipCount?.let {
            (ln1p(it.toDouble()) * EARLY_SKIP_PENALTY_SCALE).coerceAtMost(MAX_EARLY_SKIP_PENALTY)
        } ?: 0.0
        val skipRatePenalty = if (habits.skipAware) {
            candidate.localSongId?.let(habits.skipRates::get)?.let { it * SKIP_RATE_PENALTY } ?: 0.0
        } else {
            0.0
        }
        val repetitionPenalty =
            (if (sameArtistRecent) SAME_ARTIST_PENALTY else 0.0) +
                (if (artistTwiceInFive) ARTIST_FREQUENCY_PENALTY else 0.0) +
                (if (sameAlbumPrevious) SAME_ALBUM_PENALTY else 0.0)
        return ScoredChoice(
            item = candidate,
            score = (positive - repetitionPenalty - recencyPenalty - skipPenalty - skipRatePenalty - shift.penalty)
                .coerceIn(0.0, 1.0),
            reason = primaryReason,
            recentTrack = recent.containsSong(candidate.localSongId),
            sameArtistRecent = sameArtistRecent,
            sameAlbumPrevious = sameAlbumPrevious,
            jarring = shift.jarring,
        )
    }

    private fun transitionScore(transition: SmartShuffleTransitionEntity?): Double? = transition?.let {
        val positive = it.completedTransitions * 2.0 + it.manualQueueTransitions * 3.0
        if (positive <= 0.0 && it.earlySkipTransitions <= 0) null else {
            (positive / (positive + it.earlySkipTransitions + 1.0)).coerceIn(0.0, 1.0)
        }
    }

    private fun measureIntensity(item: SmartShuffleQueueItem, signals: SmartShuffleSignalCandidate?): SmartShuffleIntensity {
        val loudness = item.loudnessLufs ?: signals?.trackGainDb?.let(SmartShuffleLoudness::fromReplayGain)
        val namedGenres = item.genres.filterNot { it.startsWith("#") }
        val genres = signals?.genreNames?.let { namedGenres + it } ?: namedGenres
        val energy = SmartShuffleIntensityRules.energyTier(genres) ?: SmartShuffleIntensityRules.calmTierFromTitle(item.title)
        return SmartShuffleIntensity(loudness, energy)
    }

    private fun seedGenres(item: SmartShuffleQueueItem, signals: SmartShuffleSignalCandidate?): Set<String>? =
        item.genres.normalizedGenres().takeIf(Set<String>::isNotEmpty)
            ?: signals?.genreIds?.mapTo(mutableSetOf()) { "#$it" }?.takeIf(Set<String>::isNotEmpty)

    private fun candidateGenres(item: SmartShuffleQueueItem, signals: SmartShuffleSignalCandidate?): Set<String>? =
        item.genres.normalizedGenres().takeIf(Set<String>::isNotEmpty)
            ?: signals?.genreIds?.mapTo(mutableSetOf()) { "#$it" }?.takeIf(Set<String>::isNotEmpty)

    private fun Set<String>.normalizedGenres(): Set<String> = asSequence()
        .map(String::trim)
        .map(String::lowercase)
        .filter { it.isNotEmpty() && it !in GENERIC_GENRES }
        .toSet()

    private fun <T> overlap(left: Set<T>?, right: Set<T>?): Double? {
        if (left.isNullOrEmpty() || right.isNullOrEmpty()) return null
        return left.intersect(right).size.toDouble() / left.union(right).size
    }

    private fun artistRelationship(seed: SmartShuffleQueueItem, candidate: SmartShuffleQueueItem): Double? {
        val seedArtists = (seed.artists + listOfNotNull(seed.albumArtist)).normalizedText()
        val candidateArtists = (candidate.artists + listOfNotNull(candidate.albumArtist)).normalizedText()
        if (seedArtists.isEmpty() || candidateArtists.isEmpty()) return null
        return if (seedArtists.any(candidateArtists::contains)) 1.0 else 0.0
    }

    private fun albumFolderRelationship(seed: SmartShuffleQueueItem, candidate: SmartShuffleQueueItem): Double? {
        val hasAlbum = !seed.album.isNullOrBlank() && !candidate.album.isNullOrBlank()
        val hasFolder = !seed.folderKey.isNullOrBlank() && !candidate.folderKey.isNullOrBlank()
        if (!hasAlbum && !hasFolder) return null
        return when {
            hasAlbum && same(seed.album, candidate.album) -> 1.0
            hasFolder && same(seed.folderKey, candidate.folderKey) -> 0.65
            else -> 0.0
        }
    }

    private fun yearProximity(seed: Int?, candidate: Int?): Double? {
        if (seed == null || candidate == null) return null
        return (1.0 - abs(seed - candidate) / 20.0).coerceIn(0.0, 1.0)
    }

    private fun durationProximity(seed: Long?, candidate: Long?): Double? {
        if (seed == null || candidate == null || seed <= 0 || candidate <= 0) return null
        return (1.0 - abs(seed - candidate).toDouble() / max(seed, candidate)).coerceIn(0.0, 1.0)
    }

    private fun same(first: String?, second: String?): Boolean =
        !first.isNullOrBlank() && !second.isNullOrBlank() && first.equals(second, ignoreCase = true)

    private fun List<String>.normalizedText(): Set<String> = asSequence()
        .map(String::trim)
        .map(String::lowercase)
        .filter(String::isNotEmpty)
        .toSet()

    private fun SmartShuffleQueueItem.primaryArtist(): String? =
        artists.firstOrNull()?.trim()?.takeIf(String::isNotEmpty) ?: albumArtist?.trim()?.takeIf(String::isNotEmpty)

    private fun SmartShuffleSignalCandidate.toQueueItem(queueIndex: Int) = SmartShuffleQueueItem(
        queueIndex = queueIndex,
        stableQueueId = "local:$songId",
        localSongId = songId,
        sourceType = com.tanos.inami.data.SmartShuffleSourceType.LOCAL,
        title = title,
        artists = listOfNotNull(artist),
        albumArtist = albumArtist,
        album = album,
        genres = genreIds.mapTo(mutableSetOf()) { "#$it" },
        year = year,
        durationMs = durationMs,
        folderKey = folderKey,
        isPlayable = true,
        isUnavailable = false,
        wasManuallyPinned = false,
    )

    private data class Signal(
        val weight: Double,
        val value: Double,
        val reason: SmartShuffleReason,
    )

    private data class ScoredChoice(
        val item: SmartShuffleQueueItem,
        val score: Double,
        val reason: SmartShuffleReason,
        val recentTrack: Boolean,
        val sameArtistRecent: Boolean,
        val sameAlbumPrevious: Boolean,
        val jarring: Boolean,
    ) {
        // A jarring jump in loudness or energy is the last rule to give way.
        fun allowedAtRelaxation(level: Int): Boolean = when (level) {
            0 -> !jarring && !recentTrack && !sameArtistRecent && !sameAlbumPrevious
            1 -> !jarring && !recentTrack && !sameArtistRecent
            2 -> !jarring && !recentTrack
            3 -> !jarring
            else -> true
        }
    }

    private class RecentContext(history: List<SmartShuffleHistoryItem>) {
        private val songIds = history.takeLast(RECENT_TRACK_WINDOW).mapNotNullTo(ArrayDeque()) { it.localSongId }
        private val artists = history.takeLast(5).mapTo(ArrayDeque()) { it.primaryArtist?.trim()?.lowercase() }
        private val albums = history.takeLast(2).mapTo(ArrayDeque()) { it.album?.trim()?.lowercase() }
        private val intensities = ArrayDeque<SmartShuffleIntensity>(INTENSITY_WINDOW)
        var lastQueueItem: SmartShuffleQueueItem? = null
            private set

        /**
         * The recent songs' loudness and energy, weighted towards the latest. One unknown song doesn't erase the
         * context, and small steps can't add up to a drift from a loud song to ambient within a few songs.
         */
        fun referenceIntensity(): SmartShuffleIntensity {
            if (intensities.isEmpty()) return SmartShuffleIntensity.UNKNOWN
            return SmartShuffleIntensity(
                loudnessLufs = weightedRecent { it.loudnessLufs },
                energyTier = weightedRecent { it.energyTier },
            )
        }

        private fun weightedRecent(value: (SmartShuffleIntensity) -> Double?): Double? {
            var total = 0.0
            var weights = 0.0
            var weight = 1.0
            for (index in intensities.indices.reversed()) {
                value(intensities[index])?.let {
                    total += it * weight
                    weights += weight
                }
                weight *= RECENT_INTENSITY_DECAY
            }
            return if (weights == 0.0) null else total / weights
        }

        fun add(item: SmartShuffleQueueItem, intensity: SmartShuffleIntensity) {
            lastQueueItem = item
            intensities += intensity
            while (intensities.size > INTENSITY_WINDOW) intensities.removeFirst()
            item.localSongId?.let {
                songIds += it
                while (songIds.size > RECENT_TRACK_WINDOW) songIds.removeFirst()
            }
            artists += item.primaryArtist()?.lowercase()
            while (artists.size > 5) artists.removeFirst()
            albums += item.album?.trim()?.lowercase()
            while (albums.size > 2) albums.removeFirst()
        }

        fun containsSong(songId: Long?): Boolean = songId != null && songId in songIds

        fun artistSeen(artist: String?, window: Int): Boolean = artistCount(artist, window) > 0

        fun artistCount(artist: String?, window: Int): Int {
            val normalized = artist?.trim()?.lowercase() ?: return 0
            return artists.takeLast(window).count { it == normalized }
        }

        fun sameAlbumAsLast(album: String?): Boolean {
            val normalized = album?.trim()?.lowercase() ?: return false
            return albums.lastOrNull() == normalized
        }
    }

    private const val TRANSITION_WEIGHT = 0.24
    private const val GENRE_WEIGHT = 0.22
    private const val PLAYLIST_WEIGHT = 0.16
    private const val ARTIST_WEIGHT = 0.12
    private const val ALBUM_FOLDER_WEIGHT = 0.08
    private const val AFFINITY_WEIGHT = 0.07
    private const val YEAR_WEIGHT = 0.04
    private const val DURATION_WEIGHT = 0.02
    private const val DISCOVERY_WEIGHT = 0.05
    private const val TIME_OF_DAY_WEIGHT = 0.12
    private const val SKIP_RATE_PENALTY = 0.35
    private const val SAME_ARTIST_PENALTY = 0.35
    private const val ARTIST_FREQUENCY_PENALTY = 0.20
    private const val SAME_ALBUM_PENALTY = 0.15
    private const val RECENCY_PENALTY = 0.18
    private const val EARLY_SKIP_PENALTY_SCALE = 0.08
    private const val MAX_EARLY_SKIP_PENALTY = 0.25
    private const val RECENCY_PENALTY_WINDOW_MS = 30L * 24 * 60 * 60 * 1_000
    private const val RECENT_TRACK_WINDOW = 20
    private const val INTENSITY_WINDOW = 5
    private const val RECENT_INTENSITY_DECAY = 0.6
    private const val MAX_RELAXATION = 4
    private const val TOP_CANDIDATE_COUNT = 12
    private const val SOFTMAX_TEMPERATURE = 0.18
    private const val EXPLORATION_CHANCE = 0.05
    private val GENERIC_GENRES = setOf("music", "other", "unknown")
}

internal data class SmartShuffleHabits(
    val timeAffinity: Map<Long, Double>,
    val skipRates: Map<Long, Double>,
    val skipAware: Boolean,
) {
    companion object {
        val NONE = SmartShuffleHabits(emptyMap(), emptyMap(), skipAware = false)
    }
}

/**
 * Scales habit affinity against the strongest song plus [HABIT_MASS_FLOOR]: one play at this hour lands around 0.32
 * instead of 1.0, so a fluke cannot tie with an artist match; a song needs a few plays at this hour before it reads
 * as half a habit. Scores below zero or an empty map mean no habit at all.
 */
internal fun normaliseHabitAffinity(scores: Map<Long, Double>): Map<Long, Double> {
    if (scores.isEmpty()) return emptyMap()
    val strongest = scores.values.max()
    if (strongest <= 0.0) return emptyMap()
    val scale = strongest + HABIT_MASS_FLOOR
    return scores.mapValues { (_, score) -> (score / scale).coerceIn(0.0, 1.0) }
}

private const val HABIT_MASS_FLOOR = 2.0
