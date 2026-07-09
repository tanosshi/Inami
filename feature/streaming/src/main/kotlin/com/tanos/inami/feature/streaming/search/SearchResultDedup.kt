package com.tanos.inami.feature.streaming.search

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song

/**
 * A lyric-matched local song is also returned by online providers for the same query text. Drop
 * remote tracks that duplicate a song already shown in the local section so each song appears once.
 */
internal fun dedupeRemoteTracks(tracks: List<RemoteTrack>, localResults: List<Song>): List<RemoteTrack> =
    tracks.filterNot { track -> localResults.any { song -> track.matches(song) } }

internal fun RemoteTrack.matches(song: Song): Boolean {
    if (title.normalizedTrackText() != song.title.normalizedTrackText()) return false
    val remoteArtist = artist?.normalizedTrackText().orEmpty()
    return remoteArtist.isEmpty() || remoteArtist == song.artist.normalizedTrackText()
}

internal fun String.normalizedTrackText(): String =
    trim().lowercase().replace(WHITESPACE, " ")

private val WHITESPACE = Regex("\\s+")
