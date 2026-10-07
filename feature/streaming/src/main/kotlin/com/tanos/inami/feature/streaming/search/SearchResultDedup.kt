package com.tanos.inami.feature.streaming.search

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource

/**
 * A lyric-matched local song is also returned by online providers for the same query text. Drop
 * remote tracks that duplicate a song already shown in the local section so each song appears once.
 */
internal class LocalTrackIndex private constructor(
    private val artistsByTitle: Map<String, Set<String>>,
) {
    fun contains(track: RemoteTrack): Boolean {
        val localArtists = artistsByTitle[track.title.normalizedTrackText()] ?: return false
        val remoteArtist = track.artist?.normalizedTrackText().orEmpty()
        return remoteArtist.isEmpty() || remoteArtist in localArtists
    }

    companion object {
        fun from(songs: List<Song>): LocalTrackIndex {
            val artistsByTitle = HashMap<String, MutableSet<String>>(songs.size)
            songs.forEach { song ->
                artistsByTitle
                    .getOrPut(song.title.normalizedTrackText(), ::mutableSetOf)
                    .add(song.artist.normalizedTrackText())
            }
            return LocalTrackIndex(artistsByTitle)
        }
    }
}

internal fun dedupeRemoteTracks(tracks: List<RemoteTrack>, localResults: List<Song>): List<RemoteTrack> =
    dedupeRemoteTracks(tracks, LocalTrackIndex.from(localResults))

internal fun dedupeRemoteTracks(tracks: List<RemoteTrack>, localTracks: LocalTrackIndex): List<RemoteTrack> =
    tracks.filterNot { it.backend != StreamSource.SOULSEEK && localTracks.contains(it) }

internal fun String.normalizedTrackText(): String =
    trim().lowercase().replace(WHITESPACE, " ")

private val WHITESPACE = Regex("\\s+")
