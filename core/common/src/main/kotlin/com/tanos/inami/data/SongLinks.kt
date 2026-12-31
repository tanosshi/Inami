package com.tanos.inami.data

/** What the user made around a song: its places in playlists, its like and its plays. */
interface SongLinks {
    /** Hands everything of [fromId] to [toId], for when another file takes the song's place. Returns the playlists it was in. */
    suspend fun move(fromId: Long, toId: Long): Int
}
