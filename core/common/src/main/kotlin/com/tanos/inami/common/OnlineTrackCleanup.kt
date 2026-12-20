package com.tanos.inami.common

import com.tanos.inami.model.RemoteTrack

/** How much of the search clean-up an online list outside the search screen takes. */
enum class OnlineRowPurpose {
    /**
     * Lists Inami picks itself (radio, related, mixes): talks and other non-music uploads drop, credits are agreed
     * across the list and copies of one song version fold into one row.
     */
    DISCOVERY,

    /** Lists the listener built (playlists, likes, history): titles and credits read cleanly, every row stays. */
    COLLECTION,
}

/**
 * A search answer read the way the search screen reads it, flattened for a plain list: the song or act the query
 * names leads, copies of a row fold under it and unrelated hits follow.
 */
fun focusedSearchTracks(query: String, tracks: List<RemoteTrack>): List<RemoteTrack> {
    if (tracks.size < 2) return tracks
    val focused = focusResults(query, groupTrackVersions(tracks))
    return (focused.shown + focused.tail).map(TrackGroup::lead)
}

/**
 * The row in a search answer that is [title] by [artist] itself: same version, a credit naming the act, no preview
 * clip, and a length near [durationMs] when it is known. Null when none qualifies.
 */
fun List<RemoteTrack>.bestRecordingFor(title: String, artist: String?, durationMs: Long = 0L): RemoteTrack? =
    TrackMatching.best(
        targetTitle = title,
        targetArtist = artist,
        targetDurationMs = durationMs,
        candidates = this,
        title = RemoteTrack::title,
        artist = RemoteTrack::artist,
        durationMs = RemoteTrack::durationMs,
    )
