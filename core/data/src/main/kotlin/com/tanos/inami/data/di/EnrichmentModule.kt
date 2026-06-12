package com.tanos.inami.data.di

import com.tanos.inami.data.impl.EnrichmentSettingsImpl
import com.tanos.inami.data.impl.EnrichmentSongSourceImpl
import com.tanos.inami.data.metadata.EnrichmentSettings
import com.tanos.inami.data.metadata.EnrichmentSongSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface EnrichmentModule {

    @Binds @Singleton
    fun bindEnrichmentSettings(impl: EnrichmentSettingsImpl): EnrichmentSettings

    @Binds @Singleton
    fun bindEnrichmentSongSource(impl: EnrichmentSongSourceImpl): EnrichmentSongSource
}
