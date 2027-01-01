package com.tanos.inami.common

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource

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
 * clip, and the length [durationMs] when it is known. Null when none qualifies.
 */
fun List<RemoteTrack>.bestRecordingFor(
    title: String,
    artist: String?,
    durationMs: Long = 0L,
    minimum: Float = TrackMatching.DefaultMinimum,
): RemoteTrack? =
    TrackMatching.best(
        targetTitle = title,
        targetArtist = artist,
        targetDurationMs = durationMs,
        candidates = filterNot { it.isOtherVersionOf(title) || !it.lengthFits(durationMs) },
        title = RemoteTrack::title,
        artist = RemoteTrack::artist,
        durationMs = RemoteTrack::durationMs,
        minimum = minimum,
    )

/** Whether this upload is a sped-up, live or otherwise different take than [title] asks for. */
fun RemoteTrack.isOtherVersionOf(title: String): Boolean =
    TrackMatching.isOtherVersion(title, "${this.title} ${soundCloudLinkWords()}")

/** Only YouTube Music's own songs may differ in length: an edit under the same name. Any other upload may be altered. */
fun RemoteTrack.lengthFits(wantedMs: Long): Boolean =
    youtubeInfo?.resultType.equals("song", ignoreCase = true) || TrackMatching.sameLength(wantedMs, durationMs)

/** Puts a speed or pitch change only the link names into the title, so no list, match or player can miss it. */
fun RemoteTrack.withVersionFromLink(): RemoteTrack {
    val hidden = TrackMatching.variantsOf(soundCloudLinkWords()) - TrackMatching.variantsOf(title)
    val tags = AlteredTags.filterKeys(hidden::contains).values
    return if (tags.isEmpty()) this else copy(title = "$title (${tags.joinToString(" + ")})")
}

private val AlteredTags = linkedMapOf(
    "sped" to "sped up", "slowed" to "slowed", "nightcore" to "nightcore", "reverb" to "reverb", "pitch" to "pitched", "8d" to "8D",
)

/** SoundCloud links often name the version the title leaves out (`hole-petals-sped-up` titled "hole - petals"). */
fun RemoteTrack.soundCloudLinkWords(): String {
    if (backend != StreamSource.SOUNDCLOUD) return ""
    return sourceUrl.substringBefore('?').trimEnd('/').substringAfterLast('/').replace('-', ' ')
}
