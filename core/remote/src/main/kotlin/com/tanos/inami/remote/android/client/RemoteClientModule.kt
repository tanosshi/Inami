package com.tanos.inami.remote.android.client

import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Screens get the switching player and repositories, which follow the device picked in the selector (D12). */
@Module
@InstallIn(SingletonComponent::class)
object RemoteClientModule {
    @Provides @Singleton
    fun playerController(active: ActiveBackend): PlayerController = active.switching.playback

    @Provides @Singleton
    fun musicRepository(active: ActiveBackend): MusicRepository = active.switching.music

    @Provides @Singleton
    fun playlistRepository(active: ActiveBackend): PlaylistRepository = active.switching.playlists

    @Provides @Singleton
    fun favoritesRepository(active: ActiveBackend): FavoritesRepository = active.switching.favorites

    @Provides @Singleton
    fun lyricsRepository(active: ActiveBackend): LyricsRepository = active.switching.lyrics

    @Provides @Singleton
    fun listeningHistory(active: ActiveBackend): com.tanos.inami.data.ListeningHistorySource = active.history

    @Provides @Singleton
    fun homeStatsRepository(active: ActiveBackend): HomeStatsRepository = active.switching.homeStats
}
