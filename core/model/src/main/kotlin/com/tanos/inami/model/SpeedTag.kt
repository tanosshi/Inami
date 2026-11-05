package com.tanos.inami.model

private const val SPEED_WORD =
    """(?:(?:but|even|super|extra)\s+)?(?:sped[\s-]*up|speed[\s-]*up|slowed|slower|faster|nightcore|daycore)"""

/**
 * Speed variants an upload marks on its title: "(sped up)", "[Nightcore]", "(but slower)", "(slowed + reverb)",
 * "- Slowed", "- Sped Up". They name a different recording than the catalog's, so cleaning never drops them.
 */
private val speedTag = Regex(
    """\s*[(\[]\s*$SPEED_WORD\b[^)\]]*[)\]]|\s+[-–—]\s+$SPEED_WORD\b[^-–—()\[\]]*$""",
    RegexOption.IGNORE_CASE,
)

fun String.speedTags(): List<String> = speedTag.findAll(this).map { it.value.trim() }.toList()

fun String.withoutSpeedTags(): String {
    val stripped = replace(speedTag, "").trim()
    return stripped.ifEmpty { trim() }
}

fun String.hasSpeedTag(): Boolean = speedTag.containsMatchIn(this)

/** Gives a cleaned or catalog title back the speed tags [original] carried, unless it already has one. */
fun String.withSpeedTagsFrom(original: String): String {
    if (hasSpeedTag()) return this
    val tags = original.speedTags()
    if (tags.isEmpty()) return this
    return (listOf(trim()) + tags).joinToString(" ")
}
