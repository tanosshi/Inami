package com.tanos.inami.data.impl

import com.tanos.inami.data.SongLinks
import com.tanos.inami.database.PlaylistDao
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SongLinksImpl @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val favorites: FavoritesRepositoryImpl,
) : SongLinks {
    override suspend fun move(fromId: Long, toId: Long): Int {
        if (fromId == toId) return 0
        val playlists = playlistDao.moveSongLinks(oldSongId = fromId, newSongId = toId)
        favorites.moveFavorite(fromId, toId)
        return playlists
    }
}
