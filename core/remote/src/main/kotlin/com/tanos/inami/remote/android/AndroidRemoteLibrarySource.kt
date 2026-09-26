package com.tanos.inami.remote.android

import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.database.*
import com.tanos.inami.remote.host.RoomRemoteLibrarySource
import javax.inject.Inject
import javax.inject.Singleton

/** The shared host catalog over this phone's database, with its smart playlists and MediaStore/SAF folders. */
@Singleton
class AndroidRemoteLibrarySource @Inject constructor(
    database: InamiDatabase,
    songs: SongDao,
    albums: AlbumDao,
    artists: ArtistDao,
    genres: GenreDao,
    playlists: PlaylistDao,
    history: PlayStatsDao,
    metadata: MetadataCacheDao,
    @LocalBackend favorites: FavoritesRepository,
    playlistRevisions: AndroidPlaylistRevisions,
    smart: AndroidRemoteSmartPlaylists,
    folderResolver: AndroidRemoteFolderResolver,
) : RoomRemoteLibrarySource(database, songs, albums, artists, genres, playlists, history, metadata, favorites,
    playlistRevisions, smart, folderResolver)
