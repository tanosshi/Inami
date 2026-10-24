package com.tanos.inami.feature.lyrics.di

import com.tanos.inami.feature.lyrics.overlay.FloatingLyricsOverlay
import com.tanos.inami.playback.PlaybackSessionListener
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class FloatingLyricsModule {
    @Binds
    @IntoSet
    abstract fun bindOverlay(overlay: FloatingLyricsOverlay): PlaybackSessionListener
}
