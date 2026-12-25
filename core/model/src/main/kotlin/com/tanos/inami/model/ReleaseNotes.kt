package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** What changed in one version, written in `release-notes/<versionCode>.md` and reused as the text of the GitHub release. */
@Serializable
data class ReleaseNotes(
    val version: String,
    /** Why this version shouldn't wait, such as "Downloads work again". */
    val important: String? = null,
    val highlights: List<ReleaseHighlight> = emptyList(),
    val sections: List<ReleaseSection> = emptyList(),
) {
    val isEmpty: Boolean get() = highlights.isEmpty() && sections.isEmpty()

    companion object {
        /**
         * Reads the Markdown a person writes. Extras hide in comments, so GitHub shows only the text:
         * `<!-- version=1.1 important="Downloads work again" -->` and, after a highlight, `<!-- icon=library open=settings:LIBRARY -->`.
         * A line marked `<!-- needs=online -->` is left out unless this build has [onlineMusic].
         * Null when nothing in [markdown] can be shown, as with a release written by hand.
         */
        fun parse(markdown: String, version: String? = null, onlineMusic: Boolean = true): ReleaseNotes? {
            var named = version
            var important: String? = null
            var heading: String? = null
            val highlights = mutableListOf<ReleaseHighlight>()
            val sections = linkedMapOf<ReleaseSectionKind, MutableList<String>>()
            markdown.lineSequence().map(String::trim).filter(String::isNotEmpty).forEach { line ->
                val extras = extrasOf(line)
                when {
                    line.startsWith("<!--") -> {
                        named = version ?: extras["version"] ?: named
                        important = extras["important"] ?: important
                    }
                    line.startsWith("#") -> heading = line.trimStart('#').trim().lowercase()
                    line.startsWith("- ") || line.startsWith("* ") -> {
                        if (!onlineMusic && extras["needs"] == "online") return@forEach
                        val text = line.drop(2).replace(COMMENT, "").trim()
                        if (heading == HIGHLIGHTS) {
                            highlights += highlightOf(text, extras)
                        } else {
                            val kind = ReleaseSectionKind.entries.firstOrNull { it.title.lowercase() == heading } ?: return@forEach
                            sections.getOrPut(kind, ::mutableListOf) += text.withoutMarkup()
                        }
                    }
                }
            }
            return ReleaseNotes(
                version = named ?: return null,
                important = important,
                highlights = highlights,
                sections = sections.map { (kind, lines) -> ReleaseSection(kind, lines) }.sortedBy { it.kind },
            ).takeUnless(ReleaseNotes::isEmpty)
        }

        private fun highlightOf(text: String, extras: Map<String, String>): ReleaseHighlight {
            val bold = BOLD_START.find(text)
            val title = bold?.groupValues?.get(1) ?: text
            return ReleaseHighlight(
                title = title.withoutMarkup().removeSuffix("."),
                text = bold?.let { text.substring(it.range.last + 1).withoutMarkup() }.orEmpty(),
                icon = extras["icon"],
                open = extras["open"],
            )
        }

        private fun extrasOf(line: String): Map<String, String> {
            val comment = COMMENT.find(line)?.groupValues?.get(1) ?: return emptyMap()
            return EXTRA.findAll(comment).associate { it.groupValues[1] to it.groupValues[2].trim('"') }
        }

        private fun String.withoutMarkup(): String =
            replace(LINK, "$1").replace("**", "").replace("`", "").trim()

        private const val HIGHLIGHTS = "highlights"
        private val COMMENT = Regex("<!--(.*?)-->")
        private val EXTRA = Regex("""(\w+)=("[^"]*"|\S+)""")
        private val BOLD_START = Regex("""^\*\*(.+?)\*\*""")
        private val LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
    }
}

@Serializable
data class ReleaseHighlight(
    val title: String,
    val text: String = "",
    val icon: String? = null,
    /** A place in the app, such as `settings:PLAYER` or `settings:PLAYER/LIKE_DOWNLOADS`. */
    val open: String? = null,
)

@Serializable
data class ReleaseSection(val kind: ReleaseSectionKind, val lines: List<String>)

enum class ReleaseSectionKind(val title: String) {
    NEW("New"),
    BETTER("Better"),
    FIXED("Fixed"),
}
