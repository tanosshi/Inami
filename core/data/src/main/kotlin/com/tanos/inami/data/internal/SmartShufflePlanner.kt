package com.tanos.inami.data.internal

import com.tanos.inami.data.SmartShuffleHistoryItem
import com.tanos.inami.data.SmartShuffleLoudness
import com.tanos.inami.data.SmartShufflePlan
import com.tanos.inami.data.SmartShufflePlanRequest
import com.tanos.inami.data.SmartShuffleQueueItem
import com.tanos.inami.data.SmartShuffleReason
import com.tanos.inami.data.SmartShuffleSourceType
import com.tanos.inami.database.SmartShuffleTransitionEntity
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

internal object SmartShufflePlanner {
    const val SCORED_PLACEMENTS = 120

    fun plan(
        request: SmartShufflePlanRequest,
        signalsBySongId: Map<Long, SmartShuffleSignalCandidate>,
        transitionsFromSeed: Map<Long, SmartShuffleTransitionEntity>,
        generatedAtEpochMs: Long,
        habits: SmartShuffleHabits = SmartShuffleHabits.NONE,
        taste: SmartShuffleTaste = SmartShuffleTaste.NONE,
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

        val random = Random(request.seed)
        val intensities = HashMap<Int, SmartShuffleIntensity>()
        val intensityFor = { item: SmartShuffleQueueItem ->
            intensities.getOrPut(item.queueIndex) { measureIntensity(item, item.localSongId?.let(signalsBySongId::get)) }
        }
        val targetStep = taste.energyStep
        val recent = RecentContext(request.recentHistory)
        byIndex[request.currentQueueIndex]?.let { recent.add(it, intensityFor(it)) }
        pinned.mapNotNull(byIndex::get).forEach { recent.add(it, intensityFor(it)) }
        val originalSeedSongId = byIndex[request.currentQueueIndex]?.localSongId
        val reasons = mutableMapOf<Int, SmartShuffleReason>()
        pinned.forEach { reasons[it] = SmartShuffleReason.MANUAL_PIN }

        // Loudness alone cannot separate a fast track from a slow one at the same level, and four levels leave most of
        // a library in one of them. Songs are ranked by measured loudness *and* measured tempo instead, and the queue
        // walks outward from the current song's rank in short blocks: neighbours are always close in both, so a slow
        // song cannot follow a fast one just because the levels match. Unmeasured songs wait at the end.
        val unplayable = ArrayList<Int>()
        // Two files of the same recording are one track as far as the listener is concerned: the copy waits at the end
        // of the queue instead of playing next to its twin.
        val knownTracks = HashSet<String>(request.queue.size * 2)
        played.mapNotNull(byIndex::get).forEach { trackKeys(it).forEach(knownTracks::add) }
        pinned.mapNotNull(byIndex::get).forEach { trackKeys(it).forEach(knownTracks::add) }
        val repeats = ArrayList<Int>()
        val playable = ArrayList<SmartShuffleQueueItem>(request.queue.size)
        request.queue.asSequence()
            .filter { it.queueIndex !in emitted }
            .forEach { item ->
                when {
                    !item.isPlayable || item.isUnavailable -> unplayable += item.queueIndex
                    isKnownTrack(item, knownTracks) -> repeats += item.queueIndex
                    else -> playable += item
                }
            }
        val tempoNeutral = tempoNeutralTerm(playable, signalsBySongId)
        val impact = scoreScale(playable, signalsBySongId) { it.tempoImpact }
        val brightness = scoreScale(playable, signalsBySongId, BRIGHTNESS_LOW_PERCENTILE, BRIGHTNESS_HIGH_PERCENTILE) { it.tempoBrightness }
        val density = scoreScale(playable, signalsBySongId) { it.tempoDensity }
        val ranked = ArrayList<RankedSong>(playable.size)
        val unmeasured = ArrayList<SmartShuffleQueueItem>()
        playable.forEach { item ->
            val score = energyScore(intensityFor(item), tempoNeutral, impact, brightness, density)
            if (score == null) unmeasured += item else ranked += RankedSong(item, score)
        }
        ranked.sortBy { it.score }
        val currentScore =
            energyScore(intensityFor(byIndex.getValue(request.currentQueueIndex)), tempoNeutral, impact, brightness, density)
        val anchor = anchorIndex(ranked, currentScore)
        // A song in the quieter half of the library walks down first, one in the louder half walks up first: quiet
        // music stays with quiet music and loud music with loud music, instead of a calm song opening its queue with
        // the loud end. The far half is taken on the way back, so the queue still changes energy in small steps.
        val here = currentScore ?: ranked.getOrNull(anchor)?.score ?: 0.0
        val belowGap = when {
            anchor <= 0 -> Double.MAX_VALUE
            else -> abs(here - ranked[anchor - 1].score)
        }
        val aboveGap = when {
            anchor >= ranked.size -> Double.MAX_VALUE
            else -> abs(ranked[anchor].score - here)
        }
        val toHigherEnd = when {
            anchor >= ranked.size -> false
            anchor <= 0 -> true
            // Never open with a jump: the side whose neighbour is a real neighbour is taken first, even when the
            // current song happens to sit in the other half of the library.
            belowGap > TIE_WINDOW && aboveGap > TIE_WINDOW -> belowGap > aboveGap
            else -> when {
                belowGap > TIE_WINDOW -> true
                aboveGap > TIE_WINDOW -> false
                else -> anchor > ranked.size / 2
            }
        }
        val expansion = IntArray(ranked.size)
        var filled = 0
        if (toHigherEnd) {
            for (index in anchor until ranked.size) expansion[filled++] = index
            for (index in 0 until anchor) expansion[filled++] = index
        } else {
            for (index in anchor - 1 downTo 0) expansion[filled++] = index
            for (index in ranked.size - 1 downTo anchor) expansion[filled++] = index
        }

        var scored = 0
        var position = 0
        var lastArtist = byIndex.getValue(request.currentQueueIndex).primaryArtist()?.lowercase()
        while (position < expansion.size) {
            // Preference may only reorder songs of practically the same energy, so it can never create a jump.
            val anchorScore = ranked[expansion[position]].score
            var window = 1
            while (window < PREFERENCE_POOL && position + window < expansion.size &&
                abs(ranked[expansion[position + window]].score - anchorScore) <= TIE_WINDOW
            ) {
                window++
            }
            val windowItems = (0 until window).map { ranked[expansion[position + it]].item }
            // The same artist never plays back to back while anything else is still in reach.
            val spaced = lastArtist?.let { artist -> windowItems.filter { it.primaryArtist()?.lowercase() != artist } }.orEmpty()
            val pool = spaced.ifEmpty { windowItems }
            if (scored < SCORED_PLACEMENTS) {
                val seedItem = recent.lastQueueItem ?: byIndex.getValue(request.currentQueueIndex)
                val choice = choose(
                    seed = seedItem,
                    candidates = pool,
                    signalsBySongId = signalsBySongId,
                    transitions = if (seedItem.localSongId == originalSeedSongId) transitionsFromSeed else emptyMap(),
                    recent = recent,
                    random = random,
                    nowEpochMs = generatedAtEpochMs,
                    habits = habits,
                    intensityFor = intensityFor,
                    targetStep = targetStep,
                    tired = taste.tired,
                )
                val pick = choice?.item?.queueIndex
                val at = (0 until window).indexOfFirst { ranked[expansion[position + it]].queueIndex == pick }
                if (pick != null && choice != null) reasons[pick] = choice.reason
                if (at > 0) {
                    val moved = expansion[position + at]
                    for (slot in at downTo 1) expansion[position + slot] = expansion[position + slot - 1]
                    expansion[position] = moved
                }
            }
            lastArtist = ranked[expansion[position]].item.primaryArtist()?.lowercase() ?: lastArtist
            recent.add(ranked[expansion[position]].item, intensityFor(ranked[expansion[position]].item))
            scored++
            position++
        }
        val current = byIndex.getValue(request.currentQueueIndex)
        val curve = separate(
            songs = expansion.map { ranked[it].item },
            left = current,
        )
        val tail = separate(
            songs = unmeasured.shuffled(random) + unplayable.mapNotNull(byIndex::get) + repeats.mapNotNull(byIndex::get),
            artistRule = false,
        )
        val order = (
            separate(played.mapNotNull(byIndex::get).dropLast(1), right = current) +
                current +
                pinned.mapNotNull(byIndex::get) +
                curve +
                tail
            ).map(SmartShuffleQueueItem::queueIndex).toIntArray()
        check(order.size == request.queue.size && order.toSet().size == request.queue.size) {
            "Smart Shuffle order must contain every queue index exactly once"
        }
        return SmartShufflePlan(
            orderedQueueIndices = order,
            smartPrefixLength = curve.size,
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
        return choose(
            seed = seed,
            candidates = queueCandidates,
            signalsBySongId = signals,
            transitions = transitions,
            recent = recent,
            random = Random(randomSeed),
            nowEpochMs = nowEpochMs,
            habits = habits,
            intensityFor = intensityFor,
            targetStep = null,
            tired = false,
        )
            ?.item
            ?.localSongId
            ?.let(signals::get)
    }

    /**
     * Energy on a fixed scale, 0 quiet and slow to 1 loud and fast. Loudness carries most of the weight because a
     * decibel difference is what a listener actually hears, while a measured tempo can be off by an octave. A song
     * with no tempo uses the queue's median tempo instead of dropping the term, so it is never scored on a scale of
     * its own, and a low-confidence tempo is pulled towards that median rather than trusted outright.
     */
    private fun energyScore(
        intensity: SmartShuffleIntensity,
        tempoNeutral: Double,
        impact: ScoreScale,
        brightness: ScoreScale,
        density: ScoreScale,
    ): Double? {
        val loudness = intensity.loudnessLufs?.let {
            ((it - LOUDNESS_FLOOR_DB) / LOUDNESS_SPAN_DB).coerceIn(0.0, 1.0)
        }
        val tempo = intensity.tempoBpm?.let { bpm ->
            val trust = TEMPO_MIN_TRUST + (1.0 - TEMPO_MIN_TRUST) * intensity.tempoConfidence.coerceIn(0.0, 1.0)
            tempoNeutral + (logTempoTerm(bpm) - tempoNeutral) * trust
        }
        return when {
            loudness != null -> loudness * LOUDNESS_SCORE_WEIGHT +
                (tempo ?: tempoNeutral) * TEMPO_SCORE_WEIGHT +
                impact.term(intensity.impact) * IMPACT_SCORE_WEIGHT +
                brightness.term(intensity.brightness) * BRIGHTNESS_SCORE_WEIGHT +
                density.term(intensity.density) * DENSITY_SCORE_WEIGHT
            tempo != null -> tempo
            else -> intensity.energyTier?.let { (it / MAX_ENERGY_STEP).coerceIn(0.0, 1.0) }
        }
    }

    /** Median tempo of the queue on the same scale, standing in for songs that have no tempo of their own. */
    private fun tempoNeutralTerm(
        items: List<SmartShuffleQueueItem>,
        signals: Map<Long, SmartShuffleSignalCandidate>,
    ): Double {
        val measured = items.mapNotNull { item ->
            item.localSongId?.let(signals::get)?.tempoBpm?.takeIf { it >= MIN_TEMPO_BPM }?.let(::logTempoTerm)
        }.sorted()
        return if (measured.isEmpty()) DEFAULT_TEMPO_TERM else measured[measured.size / 2]
    }

    /** Beat rate on a log scale between a slow ballad and a fast track. No octave fold, so 82 BPM stays slow. */
    /**
     * Percussive impact spread over the queue itself, so the term needs no absolute units: a mix with a hit on every
     * beat lands at the top of the scale and drifting ambient at the bottom, whatever the library's own range is.
     */
    /**
     * Puts a measured signal on the queue's own 0..1 scale, between its 10th and 90th percentile. A song without a
     * measurement sits where the library's median sits, never above the middle: unknown is not "dense".
     */
    private fun scoreScale(
        items: List<SmartShuffleQueueItem>,
        signals: Map<Long, SmartShuffleSignalCandidate>,
        lowPercentile: Double = SCALE_LOW_PERCENTILE,
        highPercentile: Double = SCALE_HIGH_PERCENTILE,
        select: (SmartShuffleSignalCandidate) -> Double?,
    ): ScoreScale {
        val values = items.mapNotNull { item -> item.localSongId?.let(signals::get)?.let(select) }.sorted()
        if (values.size < SCALE_MIN_SAMPLES) return ScoreScale(0.0, 1.0, UNKNOWN_SCALE_TERM)
        val low = values[(values.size * lowPercentile).toInt()]
        val high = values[((values.size - 1) * highPercentile).toInt()]
        val span = high - low
        if (span < MIN_SCALE_SPAN) return ScoreScale(0.0, 1.0, UNKNOWN_SCALE_TERM)
        val median = values[values.size / 2]
        // Unknown never claims the top half: a missing measurement is not a dense song.
        return ScoreScale(low, span, ((median - low) / span).coerceIn(0.0, UNKNOWN_MAX_TERM))
    }

    private fun logTempoTerm(bpm: Double): Double =
        ((ln(bpm) - ln(TEMPO_SLOW_BPM)) / (ln(TEMPO_FAST_BPM) - ln(TEMPO_SLOW_BPM))).coerceIn(0.0, 1.0)

    /** First position whose score is not below [value], so songs of equal energy keep one anchor. */
    private fun lowerBound(size: Int, reached: (Int) -> Boolean): Int {
        var low = 0
        var high = size
        while (low < high) {
            val middle = (low + high) / 2
            if (reached(middle)) high = middle else low = middle + 1
        }
        return low
    }

    /** Where the current song would sit among the ranked ones: the walk starts there and spreads both ways. */
    private fun anchorIndex(ranked: List<RankedSong>, score: Double?): Int {
        if (ranked.isEmpty()) return 0
        if (score == null) return ranked.size / 2
        return lowerBound(ranked.size) { ranked[it].score >= score }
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
        targetStep: Int?,
        tired: Boolean,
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
                intensity = intensityFor(candidate),
                shift = SmartShuffleIntensityRules.shift(reference, intensityFor(candidate)),
                targetStep = targetStep,
                tired = tired,
            )
        }
        val valid = (0..MAX_RELAXATION).firstNotNullOfOrNull { relaxation ->
            scored.filter { it.allowedAtRelaxation(relaxation) }.takeIf(List<ScoredChoice>::isNotEmpty)
        }.orEmpty()
        if (valid.isEmpty()) return null
        val explorationChance = if (tired) TIRED_EXPLORATION_CHANCE else EXPLORATION_CHANCE
        if (random.nextDouble() < explorationChance) return valid[random.nextInt(valid.size)]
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
        intensity: SmartShuffleIntensity,
        shift: IntensityShift,
        targetStep: Int?,
        tired: Boolean,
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
                val weight = if (tired) DISCOVERY_WEIGHT * TIRED_DISCOVERY_BOOST else DISCOVERY_WEIGHT
                add(Signal(weight, discovery, SmartShuffleReason.DISCOVERY))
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
        val profileBias = targetStep?.let { target ->
            energyStep(intensity)?.let { step ->
                PROFILE_BIAS * (1.0 - abs(step - target).toDouble() / MAX_ENERGY_STEP)
            }
        } ?: 0.0
        return ScoredChoice(
            item = candidate,
            score = (positive + profileBias - repetitionPenalty - recencyPenalty - skipPenalty - skipRatePenalty - shift.penalty)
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

    /** Same recording, whatever the file: case, spacing and wrapping must not let a duplicate through. */
    private fun trackKey(item: SmartShuffleQueueItem): String =
        item.title.trim().lowercase().replace(WHITESPACE, " ") + CHARACTER_SEPARATOR + item.primaryArtist().orEmpty().lowercase()

    /**
     * Energy as a step from 0 (calm) to 3 (intense). Measured loudness wins because it is per song; the genre tier
     * is only a coarse tag and stands in when nothing has been measured yet.
     */
    /**
     * Same recording or same artist never plays back to back. A repeat is answered by the nearest song that fits,
     * forwards first and then backwards; two rounds settle a run that has piled up at one end of the queue.
     */
    private fun separate(
        songs: List<SmartShuffleQueueItem>,
        left: SmartShuffleQueueItem? = null,
        right: SmartShuffleQueueItem? = null,
        artistRule: Boolean = true,
    ): List<SmartShuffleQueueItem> {
        if (songs.size < 2) return songs
        val reordered = ArrayList(songs)
        val before = { index: Int -> if (index <= 0) left else reordered[index - 1] }
        val after = { index: Int -> if (index >= reordered.lastIndex) right else reordered[index + 1] }
        repeat(SPACING_ROUNDS) {
            for (index in reordered.indices) {
                val previous = before(index) ?: continue
                if (!clashes(previous, reordered[index], artistRule) || index >= reordered.lastIndex) continue
                val following = after(index)
                val swapAt = (index + 1 until minOf(index + 1 + SPACING_SLOTS, reordered.size))
                    .firstOrNull { candidate ->
                        !clashes(previous, reordered[candidate], artistRule) &&
                            (following == null || !clashes(reordered[candidate], following, artistRule))
                    } ?: continue
                reordered[index] = reordered[swapAt].also { reordered[swapAt] = reordered[index] }
            }
            for (index in reordered.indices.reversed()) {
                val next = after(index) ?: continue
                if (!clashes(reordered[index], next, artistRule) || index <= 0) continue
                val previous = before(index)
                val swapAt = (index - 1 downTo maxOf(0, index - SPACING_SLOTS))
                    .firstOrNull { candidate ->
                        !clashes(reordered[candidate], next, artistRule) &&
                            (previous == null || !clashes(previous, reordered[candidate], artistRule))
                    } ?: continue
                reordered[index] = reordered[swapAt].also { reordered[swapAt] = reordered[index] }
            }
        }
        return reordered
    }

    private fun clashes(
        first: SmartShuffleQueueItem,
        second: SmartShuffleQueueItem,
        artistRule: Boolean,
    ): Boolean = sameRecording(first, second) ||
        (artistRule && normalizedArtist(first)?.let { it == normalizedArtist(second) } == true)

    private fun normalizedArtist(item: SmartShuffleQueueItem): String? =
        item.primaryArtist()?.let(::normalized)?.takeIf(String::isNotEmpty)

    /** The same recording whatever the file: same title with the same artist, or the same album line. */
    private fun sameRecording(first: SmartShuffleQueueItem, second: SmartShuffleQueueItem): Boolean {
        val title = normalized(first.title)
        if (title.isEmpty() || title != normalized(second.title)) return false
        val firstArtist = normalizedArtist(first)
        if (firstArtist != null && firstArtist == normalizedArtist(second)) return true
        val album = normalizedAlbum(first)
        if (album != null && album == normalizedAlbum(second)) return true
        // A stream and a file of the same title are one song, even when the catalogue tags the artist differently.
        return first.sourceType != second.sourceType
    }

    private fun normalizedAlbum(item: SmartShuffleQueueItem): String? =
        item.album?.let(::normalized)?.takeIf(String::isNotEmpty)

    private fun normalized(text: String): String = text.trim().lowercase().replace(WHITESPACE, " ")

    /** A song is known once any of its keys matched; every key is kept so a later copy still finds it. */
    private fun isKnownTrack(item: SmartShuffleQueueItem, known: MutableSet<String>): Boolean {
        val keys = trackKeys(item)
        // Online catalogues romanise artists differently, so a stream only has its title to be recognised by.
        val duplicate = keys.any(known::contains) || titleKey(item) in known
        known += keys
        known += titleKey(item)
        return duplicate
    }

    private fun titleKey(item: SmartShuffleQueueItem): String =
        normalized(item.title) + TITLE_SEPARATOR + if (item.sourceType == SmartShuffleSourceType.REMOTE) "stream" else "file"

    private fun trackKeys(item: SmartShuffleQueueItem): List<String> {
        val title = normalized(item.title)
        if (title.isEmpty()) return emptyList()
        return buildList {
            normalizedArtist(item)?.let { add(title + CHARACTER_SEPARATOR + it) }
            normalizedAlbum(item)?.let { add(title + ALBUM_SEPARATOR + it) }
        }
    }

    private fun energyStep(intensity: SmartShuffleIntensity): Int? {
        intensity.loudnessLufs?.let { loudness ->
            return ((loudness - LOUDNESS_STEP_FLOOR_DB) / LOUDNESS_STEP_DB)
                .roundToInt()
                .coerceIn(0, MAX_ENERGY_STEP)
        }
        return intensity.energyTier?.roundToInt()?.coerceIn(0, MAX_ENERGY_STEP)
    }

    /** The closest song in energy among the few that are left in the pool, so nothing leaps a whole genre away. */
    private fun nearestTo(pool: List<RankedSong>, from: Double?): RankedSong {
        if (from == null) return pool.first()
        return pool.minByOrNull { abs(it.score - from) } ?: pool.first()
    }

    private fun measureIntensity(item: SmartShuffleQueueItem, signals: SmartShuffleSignalCandidate?): SmartShuffleIntensity {
        val loudness = item.loudnessLufs
            ?: signals?.loudnessLufs
            ?: signals?.trackGainDb?.let(SmartShuffleLoudness::fromReplayGain)
        val namedGenres = item.genres.filterNot { it.startsWith("#") }
        val genres = signals?.genreNames?.let { namedGenres + it } ?: namedGenres
        val energy = SmartShuffleIntensityRules.energyTier(genres) ?: SmartShuffleIntensityRules.calmTierFromTitle(item.title)
        return SmartShuffleIntensity(
            loudnessLufs = loudness,
            energyTier = energy,
            tempoBpm = signals?.tempoBpm?.takeIf { it >= MIN_TEMPO_BPM },
            tempoConfidence = signals?.tempoConfidence ?: 0.0,
            impact = signals?.tempoImpact,
            brightness = signals?.tempoBrightness,
            density = signals?.tempoDensity,
        )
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

    private class ScoreScale(private val low: Double, private val span: Double, private val unknown: Double) {
        fun term(value: Double?): Double =
            if (value == null) unknown else ((value - low) / span).coerceIn(0.0, 1.0)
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
    private const val MAX_ENERGY_STEP = 3
    private const val LOUDNESS_STEP_FLOOR_DB = -26.0
    private const val LOUDNESS_STEP_DB = 6.0
    private const val MIN_TEMPO_BPM = 40.0
    private const val PREFERENCE_POOL = 4
    private const val TIE_WINDOW = 0.015
    private val WHITESPACE = Regex("\\s+")
    private const val TITLE_SEPARATOR = ""
    private const val ALBUM_SEPARATOR = ""
    private const val SPACING_SLOTS = 24
    private const val SPACING_ROUNDS = 2
    private const val CHARACTER_SEPARATOR = "\u0000"
    private const val UNKNOWN_SCALE_TERM = 0.5
    private const val UNKNOWN_MAX_TERM = 0.5
    private const val LOUDNESS_FLOOR_DB = -30.0
    private const val LOUDNESS_SPAN_DB = 28.0
    private const val TEMPO_SLOW_BPM = 60.0
    private const val TEMPO_FAST_BPM = 180.0
    private const val TEMPO_MIN_TRUST = 0.45
    private const val DEFAULT_TEMPO_TERM = 0.55
    private const val LOUDNESS_SCORE_WEIGHT = 0.45
    private const val TEMPO_SCORE_WEIGHT = 0.12
    private const val IMPACT_SCORE_WEIGHT = 0.04
    private const val BRIGHTNESS_SCORE_WEIGHT = 0.19
    // How continuously a song fills the air separates a wall of guitars from single piano notes, which loudness,
    // tempo, impact and brightness all fail to do at the same level.
    private const val DENSITY_SCORE_WEIGHT = 0.20
    private const val SCALE_MIN_SAMPLES = 8
    private const val SCALE_LOW_PERCENTILE = 0.1
    private const val SCALE_HIGH_PERCENTILE = 0.9
    // Brightness is compressed at the bottom of the library, so its own scale opens up the middle of the range.
    private const val BRIGHTNESS_LOW_PERCENTILE = 0.2
    private const val BRIGHTNESS_HIGH_PERCENTILE = 0.8
    private const val MIN_SCALE_SPAN = 1e-4
    private const val TIRED_EXPLORATION_CHANCE = 0.25
    private const val TIRED_DISCOVERY_BOOST = 1.8
    private const val PROFILE_BIAS = 0.12
    private const val TOP_CANDIDATE_COUNT = 12
    private const val SOFTMAX_TEMPERATURE = 0.18
    private const val EXPLORATION_CHANCE = 0.05
    private val GENERIC_GENRES = setOf("music", "other", "unknown")
}

/**
 * What the listener's play history says: how energetic the library they actually play is, and whether they are
 * burning through tracks right now. A tired listener gets more exploration and less of the same shape.
 */
internal data class SmartShuffleTaste(
    val energy: Double?,
    val tired: Boolean,
) {
    val energyStep: Int?
        get() = energy?.let { (it * ENERGY_STEPS).roundToInt().coerceIn(0, ENERGY_STEPS) }

    companion object {
        val NONE = SmartShuffleTaste(energy = null, tired = false)
        private const val ENERGY_STEPS = 3
    }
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

private data class RankedSong(val item: SmartShuffleQueueItem, val score: Double) {
    val queueIndex: Int get() = item.queueIndex
}
