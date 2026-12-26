package com.tanos.inami.provider.scrapers

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.tanos.inami.provider.scrapers.fetchers.AppleMusicLyricsSource
import com.tanos.inami.provider.scrapers.fetchers.BandcampArtistImages
import com.tanos.inami.provider.scrapers.fetchers.BandcampCovers
import com.tanos.inami.provider.scrapers.fetchers.BetterLyricsSource
import com.tanos.inami.provider.scrapers.fetchers.GeniusLyricsSource
import com.tanos.inami.provider.scrapers.fetchers.GoogleChromeTranslation
import com.tanos.inami.provider.scrapers.fetchers.GoogleGtxTranslation
import com.tanos.inami.provider.scrapers.fetchers.KugouLyricsSource
import com.tanos.inami.provider.scrapers.fetchers.LrcRedLyricsSource
import com.tanos.inami.provider.scrapers.fetchers.LastFmProfilePictures
import com.tanos.inami.provider.scrapers.fetchers.LyricsPlusSource
import com.tanos.inami.provider.scrapers.fetchers.MozhiTranslation
import com.tanos.inami.provider.scrapers.fetchers.MusixmatchLyricsSource
import com.tanos.inami.provider.scrapers.fetchers.MusixmatchSession
import com.tanos.inami.provider.scrapers.fetchers.MusixmatchTranslation
import com.tanos.inami.provider.scrapers.fetchers.NeteaseLyricsSource
import com.tanos.inami.provider.scrapers.fetchers.QqLyricsSource
import com.tanos.inami.provider.scrapers.fetchers.ShoutboxCommentsFetcher
import com.tanos.inami.provider.scrapers.fetchers.WebViewShoutboxBrowser
import com.tanos.inami.network.http.NetworkAccessPolicy
import com.tanos.inami.provider.scrapers.fetchers.SoundCloudFollowers
import com.tanos.inami.provider.scrapers.fetchers.WordSyncedSources
import com.tanos.inami.data.metadata.sources.AlbumCoverSource
import com.tanos.inami.data.metadata.sources.ArtistPageImageSource
import com.tanos.inami.data.metadata.sources.LastFmPageCommentsSource
import com.tanos.inami.data.metadata.sources.LastFmProfilePictureSource
import com.tanos.inami.data.metadata.sources.ListenerCountSource
import com.tanos.inami.data.metadata.sources.LyricsSource
import com.tanos.inami.data.metadata.sources.TranslationSource
import com.tanos.inami.data.recognition.SongRecognizer
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ProviderPlugin
import com.tanos.inami.provider.scrapers.recognition.Microphone
import com.tanos.inami.provider.scrapers.recognition.ShazamClient
import com.tanos.inami.provider.scrapers.recognition.ShazamSongRecognizer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ElementsIntoSet
import dagger.multibindings.IntoSet
import javax.inject.Singleton
import okhttp3.OkHttpClient

internal object ScrapersPlugin : ProviderPlugin {
    override val id = ProviderIds.SCRAPERS
    override val displayName = "Extra lyrics and metadata sources"
    override val capabilities = setOf(
        ProviderCapability.LYRICS,
        ProviderCapability.TRANSLATION,
        ProviderCapability.ARTWORK,
        ProviderCapability.COMMENTS,
        ProviderCapability.RECOGNITION,
    )
}

/** Sources without a public API that allows this use: full build only, never offered through a plugin repository. */
@Module
@InstallIn(SingletonComponent::class)
internal object ScrapersProviderModule {
    @Provides
    @IntoSet
    fun providePlugin(): ProviderPlugin = ScrapersPlugin

    @Provides
    @Singleton
    fun provideMusixmatchSession(): MusixmatchSession = MusixmatchSession()

    @Provides
    @Singleton
    fun provideWordSyncedSources(): WordSyncedSources = WordSyncedSources()

    @Provides
    @ElementsIntoSet
    fun provideLyricsSources(musixmatch: MusixmatchSession, wordSynced: WordSyncedSources): Set<LyricsSource> = setOf(
        NeteaseLyricsSource(),
        QqLyricsSource(),
        KugouLyricsSource(),
        LrcRedLyricsSource(),
        GeniusLyricsSource(),
        MusixmatchLyricsSource(musixmatch),
        BetterLyricsSource(wordSynced),
        LyricsPlusSource(wordSynced),
        AppleMusicLyricsSource(wordSynced),
    )

    @Provides
    @ElementsIntoSet
    fun provideTranslationSources(musixmatch: MusixmatchSession): Set<TranslationSource> = setOf(
        GoogleGtxTranslation(),
        GoogleChromeTranslation(),
        MozhiTranslation(),
        MusixmatchTranslation(musixmatch),
    )

    @Provides
    @IntoSet
    fun provideBandcampCovers(): AlbumCoverSource = BandcampCovers()

    @Provides
    @IntoSet
    fun provideBandcampArtistImages(): ArtistPageImageSource = BandcampArtistImages()

    @Provides
    @Singleton
    fun provideSongRecognizer(client: OkHttpClient): SongRecognizer = ShazamSongRecognizer(Microphone(), ShazamClient(client))

    @Provides
    fun provideListenerCounts(): ListenerCountSource = SoundCloudFollowers()

    @Provides
    @Singleton
    fun provideShoutboxBrowser(
        @ApplicationContext context: Context,
        networkAccess: NetworkAccessPolicy,
    ): WebViewShoutboxBrowser = WebViewShoutboxBrowser(context, networkAccess)

    @Provides
    @Singleton
    fun provideLastFmPageComments(browser: WebViewShoutboxBrowser): LastFmPageCommentsSource = ShoutboxCommentsFetcher(browser)

    @Provides
    fun provideLastFmProfilePictures(browser: WebViewShoutboxBrowser): LastFmProfilePictureSource = LastFmProfilePictures(browser)
}
