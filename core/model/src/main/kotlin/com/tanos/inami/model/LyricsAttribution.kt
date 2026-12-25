package com.tanos.inami.model

/**
 * Who to name under lyrics whose source asks for it. It is stored as LRC header tags inside the lyrics, so it stays
 * with them in the cache, in backups, in files and on other devices.
 */
data class LyricsAttribution(
    val source: String,
    val sourceUrl: String,
    val submitter: String? = null,
    val submitterUrl: String? = null,
) {
    val tags: String
        get() = listOfNotNull(
            "[re:$source $sourceUrl]",
            submitter?.let { name -> "[by:${listOfNotNull(name, submitterUrl).joinToString(" ")}]" },
        ).joinToString("\n")

    fun attachTo(lyrics: String): String = "$tags\n$lyrics"

    companion object {
        private const val UNISON = "Unison"
        private const val UNISON_URL = "https://unison.betterlyrics.org"
        private val ID = Regex("[\\w-]+")
        private val TAG_BREAKERS = Regex("[\\[\\]\\s]+")

        // Lyrics files come from anywhere, so only links to a known source are ever shown.
        private val SOURCE_TAG = Regex("""^\[re:Unison (https://unison\.betterlyrics\.org/song/[\w-]+)][ \t]*\r?\n?""", RegexOption.MULTILINE)
        private val SUBMITTER_TAG =
            Regex("""^\[by:([^\[\]\n]+?)(?: (https://unison\.betterlyrics\.org/curator/[\w-]+))?][ \t]*\r?\n?""", RegexOption.MULTILINE)

        fun unison(videoId: String, submitter: String?, submitterId: String?): LyricsAttribution? {
            if (!ID.matches(videoId)) return null
            val name = submitter?.replace(TAG_BREAKERS, " ")?.trim()?.takeIf(String::isNotEmpty)
            return LyricsAttribution(
                source = UNISON,
                sourceUrl = "$UNISON_URL/song/$videoId",
                submitter = name,
                submitterUrl = submitterId?.takeIf { name != null && ID.matches(it) }?.let { "$UNISON_URL/curator/$it" },
            )
        }

        fun of(lyrics: String?): LyricsAttribution? {
            val source = lyrics?.let(SOURCE_TAG::find) ?: return null
            val submitter = SUBMITTER_TAG.find(lyrics)
            return LyricsAttribution(
                source = UNISON,
                sourceUrl = source.groupValues[1],
                submitter = submitter?.groupValues?.get(1),
                submitterUrl = submitter?.groupValues?.get(2)?.takeIf(String::isNotEmpty),
            )
        }

        /** The lyrics without the tags [attachTo] added. */
        fun strip(lyrics: String): String =
            if (SOURCE_TAG.containsMatchIn(lyrics)) lyrics.replace(SOURCE_TAG, "").replaceFirst(SUBMITTER_TAG, "") else lyrics
    }
}
