package com.tanos.inami.data

import com.tanos.inami.model.SpotifyPlaylistSnapshot
import com.tanos.inami.model.SpotifyPlaylistSummary

/** Reads public Spotify playlists without an account, so the bulk importer can accept their links. */
interface SpotifyPlaylistSource {
    suspend fun readPlaylist(playlistId: String): Result<SpotifyPlaylistSnapshot>

    suspend fun readPlaylistSummary(playlistId: String): Result<SpotifyPlaylistSummary>
}
