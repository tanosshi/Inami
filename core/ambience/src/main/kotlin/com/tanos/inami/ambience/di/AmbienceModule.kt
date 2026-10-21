package com.tanos.inami.ambience.di

import com.tanos.inami.ambience.AmbienceController
import com.tanos.inami.ambience.AmbienceEngine
import com.tanos.inami.data.AmbienceToggle
import com.tanos.inami.playback.PlaybackSessionListener
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
internal abstract class AmbienceModule {
    @Binds
    abstract fun bindController(engine: AmbienceEngine): AmbienceController

    @Binds
    abstract fun bindToggle(engine: AmbienceEngine): AmbienceToggle

    @Binds
    @IntoSet
    abstract fun bindSessionListener(engine: AmbienceEngine): PlaybackSessionListener
}
