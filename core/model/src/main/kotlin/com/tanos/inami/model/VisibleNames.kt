package com.tanos.inami.model

/**
 * Characters that render as nothing: Hangul fillers, zero-width spaces and joiners, blank braille. Some uploaders use
 * them as their whole name to look nameless.
 */
private val INVISIBLE_CHARACTERS = Regex("[\\u115F\\u1160\\u3164\\uFFA0\\u2800\\u200B-\\u200F\\u2060-\\u2064\\uFEFF\\u180E\\u00AD]")

fun String.visibleTextOrNull(): String? = replace(INVISIBLE_CHARACTERS, "").trim().takeIf { it.isNotEmpty() }

private val TOPIC_CHANNEL_SUFFIX = Regex("\\s+-\\s+Topic$", RegexOption.IGNORE_CASE)

/** An uploader as an artist: YouTube's auto-generated "Artist - Topic" channels are named after the artist. */
fun String.uploaderArtistOrNull(): String? = visibleTextOrNull()?.replace(TOPIC_CHANNEL_SUFFIX, "")?.trim()?.takeIf { it.isNotEmpty() }
