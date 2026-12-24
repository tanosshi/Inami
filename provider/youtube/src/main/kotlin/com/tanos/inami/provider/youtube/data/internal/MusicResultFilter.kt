package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource

internal object MusicResultFilter {

    fun apply(tracks: List<RemoteTrack>, enabled: Boolean, query: String = ""): List<RemoteTrack> {
        if (!enabled) return tracks
        val gamesWanted = GAME_CLIP.containsMatchIn(query) || GAME_QUERY.containsMatchIn(query)
        return tracks.filter { isMusic(it, gamesWanted) }
    }

    fun isMusic(track: RemoteTrack, gamesWanted: Boolean = false): Boolean {
        if (track.backend == StreamSource.SOULSEEK || track.backend == StreamSource.SOUNDCLOUD) return true
        val info = track.youtubeInfo
        info?.resultType?.trim()?.lowercase()?.let { return it == "song" }
        info?.category?.trim()?.lowercase()?.let { return it == "songs" }
        if (info?.videoId.isNullOrBlank()) return false
        return (gamesWanted || !GAME_CLIP.containsMatchIn(track.title)) && !looksLikeTalk(track)
    }

    /**
     * A talk, lecture, reaction or similar upload. Unlike [isMusic] a row without search metadata (related videos,
     * playlist items) is judged by its title and length alone instead of being dropped.
     */
    fun isTalk(track: RemoteTrack): Boolean {
        if (track.backend == StreamSource.SOULSEEK || track.backend == StreamSource.SOUNDCLOUD) return false
        if (track.namedByCatalog || track.youtubeInfo?.resultType?.trim()?.lowercase() == "song") return false
        return GAME_CLIP.containsMatchIn(track.title) || looksLikeTalk(track)
    }

    private fun looksLikeTalk(track: RemoteTrack): Boolean {
        val title = track.title
        val words = WORD.findAll(title.lowercase()).map { it.value }.toList()
        val channel = track.artist.orEmpty()
        val musicWords = words.count { it in MUSIC_WORDS }
        if (TALK_CHANNEL.containsMatchIn(channel) || words.any { it in TALK_WORDS }) return true
        if (musicWords > 0) return false
        if (track.durationMs > MAX_SONG_MS) return true
        if ('?' in title && words.size >= QUESTION_MIN_WORDS) return true
        if (track.durationMs >= COMPILATION_MIN_MS && readsAsSentence(title, words.size)) return true
        // "6 Signs You Might Have Impostor Syndrome", "Why Smart People Struggle With ...": listicles and questions.
        val lead = words.firstOrNull().orEmpty()
        if (words.size >= QUESTION_MIN_WORDS && (lead.all(Char::isDigit) || lead in INTERROGATIVES)) return true
        // Song titles are short ("Lean Into Imposter Syndrome, Don't Give In to It" reads as a talk); a dash only
        val sides = title.split(DASH)
        return words.size >= SENTENCE_MIN_WORDS && sides.none { WORD.findAll(it).count() in 1..NAME_MAX_WORDS }
    }

    /**
     * "ILLIT forgot that they're idols", "every member of ILLIT is weird": a fan compilation titled as a plain
     * sentence (mostly lowercase words, no song separator or quote), unlike a title-cased long track.
     */
    private fun readsAsSentence(title: String, wordCount: Int): Boolean {
        if (wordCount < COMPILATION_MIN_WORDS || SONG_MARK.containsMatchIn(title)) return false
        val lettered = WORD.findAll(title).map { it.value }.filter { it.first().isLetter() }.toList()
        return lettered.count { it.first().isLowerCase() } * 2 > lettered.size
    }

    // Rhythm game score clips: "Kero ⑨ Destiny [Klester's Lunatic] FC 99.76% +HD", "Camellia - Ghost | 91.6% Expert Plus".
    private val GAME_CLIP = Regex(
        "\\+(?:HD|HR|DT|NC|EZ|FL|HT){1,3}\\b|\\bFC\\s+\\d{2,3}[.,]\\d+\\s?%|\\bfull\\s?combo\\b|\\bbeat\\s?saber\\b|\\bSS Rank\\b|" +
            "\\bexpert\\s?(?:\\+|plus\\b)",
        RegexOption.IGNORE_CASE,
    )
    private val GAME_QUERY = Regex("\\bosu\\b", RegexOption.IGNORE_CASE)
    private val WORD = Regex("[\\p{L}\\p{N}']+")
    private val DASH = Regex("\\s[-–—]\\s")
    private val TALK_CHANNEL = Regex("\\bTED(x|-Ed)?\\b|podcast|business review|\\bnews\\b", RegexOption.IGNORE_CASE)
    private val TALK_WORDS = setOf(
        "tedx", "podcast", "interview", "explained", "explainer", "documentary", "lecture", "webinar", "vlog",
        "reaction", "reacts", "tutorial", "lesson", "playthrough", "walkthrough", "gameplay", "trailer", "panel",
        "analysis", "motivations",
    )
    private val INTERROGATIVES = setOf("how", "why", "what", "when")
    private val MUSIC_WORDS = setOf(
        "lyrics", "lyric", "audio", "mv", "remix", "mix", "cover", "ost", "soundtrack", "instrumental", "karaoke",
        "slowed", "sped", "nightcore", "reverb", "acoustic", "live", "version", "ver", "feat", "ft", "prod", "loop",
        "remaster", "remastered", "edit", "extended", "clean", "explicit", "visualizer", "song", "official",
    )
    private const val MAX_SONG_MS = 15 * 60_000L
    private const val COMPILATION_MIN_MS = 450_000L
    private const val COMPILATION_MIN_WORDS = 5
    // An apostrophe inside a word ("they’re") is no quote.
    private val SONG_MARK = Regex("\\s[-–—|~]\\s|(?<!\\p{L})['’]|[‘\"“”「」『』(\\[]")
    private const val QUESTION_MIN_WORDS = 6
    private const val SENTENCE_MIN_WORDS = 8
    private const val NAME_MAX_WORDS = 4
}
