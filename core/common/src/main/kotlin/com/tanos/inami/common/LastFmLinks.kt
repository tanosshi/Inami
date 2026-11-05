package com.tanos.inami.common

import java.net.URLEncoder

/** Last.fm pages the API terms ask apps to link back to wherever Last.fm data is shown. */
object LastFmLinks {
    const val HOME = "https://www.last.fm"
    private const val LAST_7_DAYS = "?date_preset=LAST_7_DAYS"

    fun user(username: String): String? = username.segment()?.let { "$HOME/user/$it" }

    fun userWeeklyTracks(username: String): String? = user(username)?.let { "$it/library/tracks$LAST_7_DAYS" }

    fun userWeeklyArtists(username: String): String? = user(username)?.let { "$it/library/artists$LAST_7_DAYS" }

    fun userLoved(username: String): String? = user(username)?.let { "$it/loved" }

    const val RECOMMENDED = "$HOME/music/+recommended"

    fun artist(name: String): String? = name.segment()?.let { "$HOME/music/$it" }

    fun track(artist: String, title: String): String? {
        val artistPage = artist(artist) ?: return null
        return title.segment()?.let { "$artistPage/_/$it" }
    }

    private fun String.segment(): String? {
        val trimmed = trim()
        if (trimmed.isEmpty()) return null
        return URLEncoder.encode(trimmed, Charsets.UTF_8.name()).replace("+", "%20")
    }
}
