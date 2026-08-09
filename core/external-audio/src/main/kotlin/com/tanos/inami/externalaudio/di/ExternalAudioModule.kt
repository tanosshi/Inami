package com.tanos.inami.externalaudio.di

import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.ExternalAudioManagerImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ExternalAudioModule {
    @Binds
    @Singleton
    abstract fun bindExternalAudioManager(implementation: ExternalAudioManagerImpl): ExternalAudioManager
}
