package com.tanos.inami.model

import java.text.Normalizer
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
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
 *
 * With [hidesExplicit], [hides] also leaves out songs YouTube Music marks as explicit. That is about what gets offered:
 * a song picked by hand, such as one in an own playlist, still plays.
 */
class AiMusicFilter(artists: Collection<AiArtist>, val hidesExplicit: Boolean = false) {
    private val channels = HashSet<String>()
    private val nameOnly = HashSet<String>()
    private val channelNames = HashSet<String>()

    /** Videos already seen under a listed channel; queues and playlists keep the video but not its channel. */
    private val videos: MutableSet<String> = Collections.synchronizedSet(HashSet())

    private val explicitVideos: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val cleanVideos: MutableSet<String> = Collections.synchronizedSet(HashSet())

    /** Titles of explicit songs by artist. */
    private val explicitSongs = ConcurrentHashMap<String, MutableSet<String>>()

    init {
        artists.forEach { artist ->
            artist.channelId?.let(channels::add)
            val name = comparable(artist.name)
            if (isDistinctive(name)) (if (artist.channelId == null) nameOnly else channelNames).add(name)
        }
    }

    val isEmpty: Boolean = channels.isEmpty() && nameOnly.isEmpty()

    /** Equal for equal lists, so work done under one filter can be recognised as still valid. */
    val fingerprint: Int =
        (if (isEmpty) 0 else 31 * (31 * channels.hashCode() + nameOnly.hashCode()) + channelNames.hashCode()) +
            if (hidesExplicit) EXPLICIT_FINGERPRINT else 0

    /** Whether [track] stays out of search results and suggestions. */
    fun hides(track: RemoteTrack): Boolean =
        blocks(track) || isExplicit(track.explicit, track.youtubeInfo?.videoId ?: track.sourceId, track.title, track.artist)

    fun hides(candidate: RecommendationCandidate): Boolean =
        blocks(candidate) || isExplicit(candidate.explicit == true, candidate.remoteId, candidate.title, candidate.artists.firstOrNull())

    /**
     * Remembers the explicit songs among [catalog], one answer of YouTube Music's song search. Other rows of the same
     * song carry no mark: its video, a concert, or an upload elsewhere. Those are hidden with it, only a version that
     * YouTube Music lists without a mark stays.
     */
    fun learnExplicit(catalog: List<RemoteTrack>) {
        val (marked, clean) = catalog.partition(RemoteTrack::explicit)
        clean.mapTo(cleanVideos) { it.sourceId }
        marked.forEach { track ->
            explicitVideos += track.sourceId
            val artist = comparable(track.artist.orEmpty().split(CREDIT_SEPARATOR).first())
            val title = coreTitle(track.title)
            if (artist.isNotEmpty() && title.isNotEmpty()) {
                explicitSongs.computeIfAbsent(artist) { ConcurrentHashMap.newKeySet() } += title
            }
        }
    }

    private fun isExplicit(marked: Boolean, videoId: String?, title: String, credit: String?): Boolean = when {
        !hidesExplicit -> false
        marked || videoId in explicitVideos || EXPLICIT_TITLE.containsMatchIn(title) -> true
        videoId in cleanVideos || CLEAN_TITLE.containsMatchIn(title) -> false
        else -> isExplicitSong(title, credit)
    }

    private fun isExplicitSong(title: String, credit: String?): Boolean {
        if (explicitSongs.isEmpty()) return false
        val names = namesIn(credit).toSet()
        val uncredited = names.isEmpty() || names.all { it in UNKNOWN_ARTISTS }
        val words = " ${comparable(title)} "
        val core = coreTitle(title)
        return explicitSongs.any { (artist, songs) ->
            (artist in names || artist.length >= MIN_NAME_IN_TITLE && " $artist " in words) &&
                songs.any { song -> song == core || song.length >= MIN_SONG_IN_TITLE && " $song " in words } ||
                // "Nikki Minaj" on an upload is Nicki Minaj.
                core in songs && (uncredited || names.any { searchWordsMatch(it, artist) })
        }
    }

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

        private const val EXPLICIT_FINGERPRINT = 0x5EC7
        private val EXPLICIT_TITLE = Regex("[(\\[]\\s*explicit\\b", RegexOption.IGNORE_CASE)

        private val CLEAN_TITLE = Regex("\\b(?:clean|censored)\\b|\\bradio (?:edit|version)\\b", RegexOption.IGNORE_CASE)
        private val TITLE_EXTRAS = Regex("\\s*[(\\[].*?[)\\]]|\\s+(?:feat\\.?|ft\\.?|featuring)\\s.*", RegexOption.IGNORE_CASE)

        /** Shorter ones turn up inside of other titles and names by chance. */
        private const val MIN_NAME_IN_TITLE = 3
        private const val MIN_SONG_IN_TITLE = 3
        private val UNKNOWN_ARTISTS = setOf("unknown", "unknown artist")

        private fun coreTitle(title: String): String = comparable(title.replace(TITLE_EXTRAS, ""))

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
