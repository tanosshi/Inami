package com.tanos.inami.provider.spotify

import androidx.compose.runtime.Composable
import com.tanos.inami.data.SpotifyPlaylistSource
import com.tanos.inami.data.SpotifyRepository
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ProviderPlugin
import com.tanos.inami.provider.spotify.data.EncryptedSpotifyAccountStore
import com.tanos.inami.provider.spotify.data.SpotifyAccountStore
import com.tanos.inami.provider.spotify.data.SpotifyPlaylistSourceImpl
import com.tanos.inami.provider.spotify.data.SpotifyRepositoryImpl
import com.tanos.inami.provider.ui.ProviderUi
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Singleton

internal object SpotifyPlugin : ProviderPlugin {
    override val id = ProviderIds.SPOTIFY
    override val displayName = "Spotify"
    override val capabilities = setOf(ProviderCapability.ACCOUNT, ProviderCapability.CROSS_SYNC)
}

internal class SpotifyUi @Inject constructor() : ProviderUi {
    override val providerId = ProviderIds.SPOTIFY
    override val order = 30

    @Composable
    override fun AccountLoginSheet(onDismiss: () -> Unit, onLoggedIn: (String) -> Unit) = SpotifyLoginSheet(onDismiss, onLoggedIn)
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SpotifyProviderModule {
    @Binds
    @Singleton
    fun bindSpotifyRepository(impl: SpotifyRepositoryImpl): SpotifyRepository

    @Binds
    @Singleton
    fun bindSpotifyPlaylistSource(impl: SpotifyPlaylistSourceImpl): SpotifyPlaylistSource

    @Binds
    @Singleton
    fun bindSpotifyAccountStore(impl: EncryptedSpotifyAccountStore): SpotifyAccountStore

    @Binds
    @IntoSet
    fun bindSpotifyUi(impl: SpotifyUi): ProviderUi

    companion object {
        @Provides
        @IntoSet
        fun provideSpotifyPlugin(): ProviderPlugin = SpotifyPlugin
    }
}
