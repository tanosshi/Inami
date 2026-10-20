package com.tanos.inami.model

import java.util.Locale

/** A song's identity apart from any library row: artist and title, case and punctuation ignored. */
fun onlineTrackKey(title: String, artist: String): String =
    "${artist.trackKeyText()}|${title.trackKeyText()}"

/**
 * Id for a song shown or queued without a library row (streamed, scrobbled, removed from the library). Negative ids
 * never collide with library rows and stay stable across refreshes.
 */
fun onlineSongId(key: String): Long = -(key.hashCode().toLong() and 0x7fffffffL) - ONLINE_ID_OFFSET

fun isOnlineSongId(id: Long): Boolean = id <= -ONLINE_ID_OFFSET

private fun String.trackKeyText(): String = lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

private const val ONLINE_ID_OFFSET = 1_000_000_000_000L
