package com.tanos.inami.data

import com.tanos.inami.model.SpotifyPlaylistSnapshot

/** Reads public Spotify playlists without an account, so the bulk importer can accept their links. */
interface SpotifyPlaylistSource {
    suspend fun readPlaylist(playlistId: String): Result<SpotifyPlaylistSnapshot>
}
