package com.tanos.inami.model

private val INVISIBLE_CHARACTERS = Regex("[\\u115F\\u1160\\u3164\\uFFA0\\u2800\\u200B-\\u200F\\u2060-\\u2064\\uFEFF\\u180E\\u00AD]")

fun String.visibleTextOrNull(): String? = replace(INVISIBLE_CHARACTERS, "").trim().takeIf { it.isNotEmpty() }

private val TOPIC_CHANNEL_SUFFIX = Regex("\\s+-\\s+Topic$", RegexOption.IGNORE_CASE)
private val COLLABORATION_SUFFIX = Regex("\\s+and\\s+\\d+\\s+more$", RegexOption.IGNORE_CASE)
private val FILE_EXTENSION_SUFFIX = Regex("\\.(?:mp3|wav|flac|m4a|ogg|opus|aac)$", RegexOption.IGNORE_CASE)

fun String.uploaderArtistOrNull(): String? = visibleTextOrNull()
    ?.replace(TOPIC_CHANNEL_SUFFIX, "")
    ?.replace(COLLABORATION_SUFFIX, "")
    ?.replace(FILE_EXTENSION_SUFFIX, "")
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
