package com.tanos.inami.model

import java.text.Normalizer
import java.util.Collections
import kotlinx.serialization.Serializable

/** A community list of artists that publish AI music. */
@Serializable
enum class AiMusicList(val bundled: Boolean = false) {
    SPOT_AI,
    AIMUSIC_BLOCKLIST,
    SURASSHU(bundled = true),
}

@Serializable
data class AiMusicSettings(
    val enabled: Boolean = false,
    val lists: Set<AiMusicList> = AiMusicList.entries.toSet(),
) {
    val activeLists: Set<AiMusicList> get() = if (enabled) lists else emptySet()
}

/** [channelId] is null on lists that only know names. */
data class AiArtist(val name: String, val channelId: String?)

/**
 * Decides whether online music comes from a listed artist. A YouTube channel is exact, so it settles every entry that
 * has one; the name decides only for entries without a channel and for music whose channel isn't known.
 */
class AiMusicFilter(artists: Collection<AiArtist>) {
    private val channels = HashSet<String>()
    private val nameOnly = HashSet<String>()
    private val channelNames = HashSet<String>()

    /** Videos already seen under a listed channel; queues and playlists keep the video but not its channel. */
    private val videos: MutableSet<String> = Collections.synchronizedSet(HashSet())

    init {
        artists.forEach { artist ->
            artist.channelId?.let(channels::add)
            val name = comparable(artist.name)
            if (isDistinctive(name)) (if (artist.channelId == null) nameOnly else channelNames).add(name)
        }
    }

    val isEmpty: Boolean = channels.isEmpty() && nameOnly.isEmpty()

    /** Equal for equal lists, so work done under one filter can be recognised as still valid. */
    val fingerprint: Int = if (isEmpty) 0 else 31 * (31 * channels.hashCode() + nameOnly.hashCode()) + channelNames.hashCode()

    fun blocks(track: RemoteTrack): Boolean =
        blocks(track.artist, track.youtubeInfo?.channelIds.orEmpty(), track.youtubeInfo?.videoId ?: track.sourceId)

    fun blocks(candidate: RecommendationCandidate): Boolean =
        !isEmpty && blocks(candidate.artists.joinToString(", "), candidate.channelIds, candidate.remoteId)

    fun blocks(artist: RemoteArtist): Boolean = blocks(artist.name, emptyList(), videoId = null)

    fun blocks(credit: String?, channelIds: List<String>, videoId: String?): Boolean {
        if (isEmpty) return false
        if (videoId != null && videoId in videos) return true
        val blocked = channelIds.any(channels::contains) || namesIn(credit).any { name ->
            name in nameOnly || channelIds.isEmpty() && name in channelNames
        }
        if (blocked && videoId != null) videos += videoId
        return blocked
    }

    private fun namesIn(credit: String?): Sequence<String> {
        if (credit.isNullOrBlank()) return emptySequence()
        return (sequenceOf(credit) + credit.splitToSequence(CREDIT_SEPARATOR)).map(::comparable).filter(String::isNotEmpty)
    }

    companion object {
        val Empty = AiMusicFilter(emptyList())

        private const val MIN_ONE_WORD_WEIGHT = 8
        private const val MIN_MORE_WORDS_WEIGHT = 6
        private const val IDEOGRAPH_WEIGHT = 3
        private val NOISE = Regex("[^\\p{L}\\p{M}\\p{N}]+")
        private val CREDIT_SEPARATOR = Regex("\\s*[,;&]\\s*|\\s+(?:feat\\.?|ft\\.?|featuring|x)\\s+", RegexOption.IGNORE_CASE)

        private fun comparable(name: String): String =
            Normalizer.normalize(name, Normalizer.Form.NFKC).lowercase().replace(NOISE, " ").trim()

        /**
         * Listed names such as "Nox", "Angel" or "Caspian" belong to real artists too. Without a channel to tell them
         * apart, a name that short says nothing.
         */
        private fun isDistinctive(name: String): Boolean {
            val weight = name.codePoints().filter { it != ' '.code }
                .map { if (isEastAsian(it)) IDEOGRAPH_WEIGHT else 1 }
                .sum()
            return weight >= if (' ' in name) MIN_MORE_WORDS_WEIGHT else MIN_ONE_WORD_WEIGHT
        }

        private fun isEastAsian(codePoint: Int): Boolean = when (Character.UnicodeScript.of(codePoint)) {
            Character.UnicodeScript.HAN,
            Character.UnicodeScript.HIRAGANA,
            Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.HANGUL,
            -> true
            else -> false
        }
    }
}
