package com.tanos.inami.di

import com.tanos.inami.common.DistributionFeatures
import com.tanos.inami.data.PluginPolicy
import com.tanos.inami.model.PluginRepositorySource
import com.tanos.inami.provider.DistributionChannel
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object DistributionModule {
    @Provides
    fun provideDistributionChannel(): DistributionChannel = DistributionChannel.PLAY

    @Provides
    fun provideDistributionFeatures(): DistributionFeatures = DistributionFeatures(onlineMusic = false, vendorLooks = false)

    /** A fixed repository of the sources that are safe to ship on Google Play; nothing can be added. */
    @Provides
    fun providePluginPolicy(): PluginPolicy = PluginPolicy(
        defaultRepository = PluginRepositorySource(url = "https://tanosshi.github.io/inami.app/repo/play", name = "Inami"),
        customRepositories = false,
    )
}
