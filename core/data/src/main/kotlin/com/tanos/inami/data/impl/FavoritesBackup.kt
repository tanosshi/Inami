package com.tanos.inami.data.impl

import com.tanos.inami.data.BackupFavoriteAlbum
import com.tanos.inami.data.BackupFavoriteArtist
import com.tanos.inami.data.BackupFavorites
import com.tanos.inami.data.FavoriteArtist
import com.tanos.inami.data.internal.BackupSongMatcher
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.SongEntity
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** Likes are saved by number, which means nothing on another phone, so a backup carries what they stand for. */
internal class FavoritesBackup @Inject constructor(
    private val favorites: FavoritesRepositoryImpl,
    private val albumDao: AlbumDao,
    private val artistDao: ArtistDao,
    private val playlistDao: PlaylistDao,
) {
    suspend fun export(songById: Map<Long, SongEntity>): BackupFavorites? {
        val playlistIds = favorites.observeFavoritePlaylists().first()
        val saved = BackupFavorites(
            songPaths = favorites.observeFavorites().first().mapNotNull { songById[it]?.mediaUri },
            albums = favorites.observeFavoriteAlbums().first().mapNotNull { id ->
                albumDao.observeById(id).first()?.let { album ->
                    BackupFavoriteAlbum(album.name, album.artistId?.let { artistDao.observeById(it).first()?.name })
                }
            },
            artists = favorites.observeFavoriteArtists().first().map { BackupFavoriteArtist(it.name, it.imageUrl) },
            playlists = playlistDao.observePlaylists().first().filter { it.id in playlistIds }.map { it.name },
        )
        return saved.takeIf { it != BackupFavorites() }
    }

    /** Adds to what is liked already. */
    suspend fun restore(backup: BackupFavorites, matcher: BackupSongMatcher) {
        val playlistNames = backup.playlists.toSet()
        favorites.addAll(
            songs = backup.songPaths.mapNotNull(matcher::resolve),
            albums = backup.albums.mapNotNull { album ->
                val artistId = album.artist?.let { artistDao.getByName(it)?.id ?: return@mapNotNull null }
                albumDao.getByNameAndArtist(album.name, artistId)?.id
            },
            playlists = playlistDao.observePlaylists().first().filter { it.name in playlistNames }.map { it.id },
            artists = backup.artists.map { FavoriteArtist(it.name, it.imageUrl) },
        )
    }
}
