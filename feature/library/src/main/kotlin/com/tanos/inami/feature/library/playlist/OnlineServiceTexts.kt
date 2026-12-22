package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.OnlineService

private const val SONGS_STAY = "Downloaded songs stay in your library."

/** Spotify deletes nothing: a playlist only leaves the account's own list, also one the user made. */
internal fun OnlineService.deleteEverywhereText(): String = when (this) {
    OnlineService.YOUTUBE_MUSIC -> "This deletes the playlist here and on YouTube Music for good. $SONGS_STAY"
    OnlineService.SPOTIFY -> "This deletes the playlist here and takes it out of your Spotify account. $SONGS_STAY"
}

internal fun OnlineService.deleteOnlineText(localStays: Boolean): String {
    val rest = if (localStays) "Your playlist on this phone stays, with its songs." else SONGS_STAY
    return when (this) {
        OnlineService.YOUTUBE_MUSIC -> "This deletes the playlist on YouTube Music for good. $rest"
        OnlineService.SPOTIFY -> "This takes the playlist out of your Spotify account. $rest"
    }
}
