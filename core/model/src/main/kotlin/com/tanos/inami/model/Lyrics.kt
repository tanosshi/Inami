package com.tanos.inami.model

sealed interface Lyrics {
    val attribution: LyricsAttribution? get() = null

    data class Synced(val lines: List<LyricLine>, override val attribution: LyricsAttribution? = null) : Lyrics

    data class Plain(val text: String, override val attribution: LyricsAttribution? = null) : Lyrics

    data object Instrumental : Lyrics

    data object None : Lyrics
}

data class LyricLine(
    val startMs: Long,
    val text: String,
    val words: List<WordTiming> = emptyList(),
    /** True when [words] were predicted from line timing rather than provided by the lyrics. */
    val wordsEstimated: Boolean = false,
)

/** A song picked only for its [lines], to show what lyrics look like. */
data class LyricsSample(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val lines: List<LyricLine>,
)

data class WordTiming(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

/**
 * Some providers answer with their raw timed-lyrics JSON (`{"t":-1,…}`) instead of lyrics text. That is never
 * something to show, so it counts as no lyrics.
 */
fun isRawLyricsPayload(raw: String?): Boolean =
    raw != null && raw.trimStart { it.isWhitespace() || it == BYTE_ORDER_MARK }.startsWith("{\"t\"")

private const val BYTE_ORDER_MARK = '\uFEFF'

/**
 * Stand-ins some providers send for songs without words instead of nothing: NetEase and Kugou "纯音乐，请欣赏"
 * ("pure music, please enjoy"), QQ Music "此歌曲为没有填词的纯音乐，请您欣赏", in simplified or traditional script.
 */
private val INSTRUMENTAL_PLACEHOLDERS = setOf(
    "纯音乐请欣赏",
    "純音樂請欣賞",
    "此歌曲为没有填词的纯音乐请您欣赏",
    "此歌曲為沒有填詞的純音樂請您欣賞",
    "纯音乐",
    "純音樂",
)
private val PLACEHOLDER_NOISE = Regex("""[\s\p{P}\p{S}]+""")
private val LINE_STAMPS = Regex("""\[[^\]]*]|<\d{1,2}:\d{2}(?:[.:]\d{1,3})?>""")
private val CREDIT_LINE = Regex("^[^:：]{1,16}[:：]")

fun isInstrumentalPlaceholder(line: String): Boolean =
    line.replace(PLACEHOLDER_NOISE, "").let { it.isNotEmpty() && it in INSTRUMENTAL_PLACEHOLDERS }

/**
 * True when lyrics hold nothing but an instrumental stand-in, apart from credit lines ("作曲: …") and raw
 * timing payload lines; such lyrics mean the song is instrumental, never that it has words.
 */
fun isInstrumentalPlaceholderLyrics(raw: String?): Boolean {
    if (raw.isNullOrBlank()) return false
    var placeholder = false
    for (line in raw.lineSequence()) {
        val text = line.replace(LINE_STAMPS, "").trim().trimStart(BYTE_ORDER_MARK)
        when {
            text.isEmpty() || text.startsWith("{") || CREDIT_LINE.containsMatchIn(text) -> Unit
            isInstrumentalPlaceholder(text) -> placeholder = true
            else -> return false
        }
    }
    return placeholder
}
