package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.MetadataService
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface EnrichmentModule {

    @Binds
    @Singleton
    fun bindMetadataService(impl: AndroidMetadataService): MetadataService
}
