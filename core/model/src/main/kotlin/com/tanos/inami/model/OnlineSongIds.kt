package com.tanos.inami.model

import java.util.Locale

/** A song's identity apart from any library row: artist and title, case and punctuation ignored. */
fun onlineTrackKey(title: String, artist: String): String =
    "${artist.trackKeyText()}|${title.trackKeyText()}"

/**
 * Id for a song shown or queued without a library row (streamed, scrobbled, opened from another app, removed from the
 * library). It lies far below every library id and stays stable across refreshes. The sign alone proves nothing:
 * files of picked folders are library songs with a small negative id.
 */
fun onlineSongId(key: String): Long = -(key.hashCode().toLong() and 0x7fffffffL) + LAST_ONLINE_SONG_ID

fun isOnlineSongId(id: Long): Boolean = id <= LAST_ONLINE_SONG_ID

private fun String.trackKeyText(): String = lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

/** The highest id a song without a library row can have. */
const val LAST_ONLINE_SONG_ID = -1_000_000_000_000L
