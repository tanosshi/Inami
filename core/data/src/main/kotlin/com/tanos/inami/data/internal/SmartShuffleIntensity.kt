package com.tanos.inami.data.internal

import kotlin.math.abs

/**
 * How loud and how energetic a song is, as far as local data can tell. Used to keep Smart
 * Shuffle from jumping between extremes, such as a loud rock song straight into ambient.
 */
internal data class SmartShuffleIntensity(
    val loudnessLufs: Double?,
    val energyTier: Double?,
    val tempoBpm: Double? = null,
    val tempoConfidence: Double = 0.0,
    val impact: Double? = null,
    val brightness: Double? = null,
    val density: Double? = null,
) {
    val isKnown: Boolean get() = loudnessLufs != null || energyTier != null || tempoBpm != null

    companion object {
        val UNKNOWN = SmartShuffleIntensity(null, null)
    }
}

internal data class IntensityShift(val penalty: Double, val jarring: Boolean) {
    companion object {
        val NONE = IntensityShift(0.0, jarring = false)
    }
}

internal object SmartShuffleIntensityRules {
    fun shift(reference: SmartShuffleIntensity, candidate: SmartShuffleIntensity): IntensityShift {
        if (!reference.isKnown || !candidate.isKnown) return IntensityShift.NONE
        val loudnessGap = gap(reference.loudnessLufs, candidate.loudnessLufs)
        val tierGap = gap(reference.energyTier, candidate.energyTier)
        val loudnessPenalty = loudnessGap?.let {
            ((it - LOUDNESS_FREE_DB) / (LOUDNESS_MAX_DB - LOUDNESS_FREE_DB)).coerceIn(0.0, 1.0) * MAX_LOUDNESS_PENALTY
        } ?: 0.0
        val tierPenalty = tierGap?.let {
            ((it - TIER_FREE) / (TIER_MAX - TIER_FREE)).coerceIn(0.0, 1.0) * MAX_TIER_PENALTY
        } ?: 0.0
        val tempoGap = tempoRatio(reference.tempoBpm, candidate.tempoBpm)
        val tempoPenalty = tempoGap?.let {
            ((it - TEMPO_FREE_RATIO) / (TEMPO_MAX_RATIO - TEMPO_FREE_RATIO)).coerceIn(0.0, 1.0) * MAX_TIER_PENALTY
        } ?: 0.0
        val jarring = (loudnessGap ?: 0.0) >= JARRING_LOUDNESS_DB ||
            (tierGap ?: 0.0) >= JARRING_TIER_GAP ||
            (tempoGap ?: 0.0) >= JARRING_TEMPO_RATIO
        return IntensityShift(maxOf(loudnessPenalty, tierPenalty, tempoPenalty), jarring)
    }

    /** Beat rate as a ratio, so 90 → 150 reads as a bigger jump than 90 → 105, octave errors aside. */
    private fun tempoRatio(reference: Double?, candidate: Double?): Double? {
        if (reference == null || candidate == null || reference <= 0.0 || candidate <= 0.0) return null
        val high = maxOf(reference, candidate)
        val low = minOf(reference, candidate)
        return high / low
    }

    /**
     * Coarse energy tier from genre names: 0 calm, 1 mellow, 2 moderate, 3 intense. Songs tagged
     * across tiers land between them.
     */
    fun energyTier(genres: Collection<String>): Double? {
        var total = 0.0
        var matched = 0
        genres.forEach { genre ->
            tierOf(genre)?.let {
                total += it
                matched++
            }
        }
        return if (matched == 0) null else total / matched
    }

    /**
     * A calm tier for untagged songs whose title says what they are ("Piano Sonata", "Rain Sounds for Sleep").
     * Only calm words count: a title with "rock" or "house" in it says nothing about the song.
     */
    fun calmTierFromTitle(title: String): Double? {
        val padded = " " + title.lowercase().replace(NON_WORD, " ").trim() + " "
        return when {
            CALM_TITLE_WORDS.any { padded.contains(" $it ") } -> 0.0
            MELLOW_TITLE_WORDS.any { padded.contains(" $it ") } -> 1.0
            else -> null
        }
    }

    private fun tierOf(genre: String): Int? {
        val padded = " " + genre.lowercase().replace(NON_WORD, " ").trim() + " "
        if (padded.isBlank()) return null
        return TIERS.firstOrNull { (_, keywords) -> keywords.any { padded.contains(" $it ") } }?.first
    }

    private fun gap(first: Double?, second: Double?): Double? =
        if (first == null || second == null) null else abs(first - second)

    private val NON_WORD = Regex("[^a-z0-9&]+")

    // Checked in order so compound names resolve to the more specific tier ("soft rock" before "rock").
    private val TIERS: List<Pair<Int, List<String>>> = listOf(
        0 to listOf(
            "ambient", "dark ambient", "drone", "new age", "meditation", "sleep", "healing", "relaxation",
            "relaxing", "nature sounds", "field recording", "soundscape", "classical", "baroque",
            "modern classical", "neoclassical", "contemporary classical", "minimalism", "piano", "lullaby",
            "spa", "asmr", "choral", "chamber music",
        ),
        1 to listOf(
            "acoustic", "folk", "indie folk", "singer songwriter", "lo fi", "lofi", "chill", "chillout",
            "chillhop", "downtempo", "trip hop", "jazz", "smooth jazz", "blues", "soul", "neo soul", "bossa nova",
            "bossa", "lounge", "easy listening", "soundtrack", "score", "film score", "ballad", "ballads",
            "soft rock", "dream pop", "slowcore", "r&b", "rnb", "quiet storm", "instrumental", "post rock",
        ),
        3 to listOf(
            "metal", "heavy metal", "death metal", "black metal", "thrash", "metalcore", "deathcore",
            "grindcore", "punk", "pop punk", "hardcore", "post hardcore", "hard rock", "grunge", "nu metal",
            "edm", "electro", "house", "techno", "trance", "drum and bass", "drum & bass", "dnb", "dubstep",
            "hardstyle", "trap", "drill", "industrial", "breakbeat", "big room", "gabber", "phonk",
            "nightcore", "brostep", "jungle", "speed garage", "screamo",
        ),
        2 to listOf(
            "pop", "indie", "indie pop", "indie rock", "alternative", "alt rock", "rock", "hip hop", "rap",
            "reggae", "reggaeton", "funk", "disco", "dance", "electronic", "electropop", "synthpop",
            "synthwave", "country", "latin", "k pop", "j pop", "j rock", "afrobeats", "dancehall",
            "new wave", "garage", "britpop", "emo", "shoegaze", "ska",
        ),
    )

    private val CALM_TITLE_WORDS = listOf(
        "piano", "ambient", "sleep", "sleeping", "relax", "relaxing", "meditation", "lullaby", "nocturne",
        "sonata", "etude", "rain sounds", "white noise", "calm", "healing", "asmr",
    )
    private val MELLOW_TITLE_WORDS = listOf("lofi", "lo fi", "acoustic", "unplugged", "chill", "chillout")

    private const val LOUDNESS_FREE_DB = 3.0
    private const val LOUDNESS_MAX_DB = 11.0
    private const val MAX_LOUDNESS_PENALTY = 0.45
    private const val JARRING_LOUDNESS_DB = 8.0
    private const val TIER_FREE = 0.75
    private const val TIER_MAX = 2.5
    private const val MAX_TIER_PENALTY = 0.4
    private const val JARRING_TIER_GAP = 2.0
    private const val TEMPO_FREE_RATIO = 1.08
    private const val TEMPO_MAX_RATIO = 1.45
    private const val JARRING_TEMPO_RATIO = 1.30
}
