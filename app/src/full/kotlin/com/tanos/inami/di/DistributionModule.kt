package com.tanos.inami.di

import com.tanos.inami.common.DistributionFeatures
import com.tanos.inami.data.AppUpdateRepository
import com.tanos.inami.data.PluginPolicy
import com.tanos.inami.data.impl.AppUpdateRepositoryImpl
import com.tanos.inami.data.update.AppUpdateInstaller
import com.tanos.inami.data.update.AppUpdateInstallerImpl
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
    fun provideDistributionChannel(): DistributionChannel = DistributionChannel.FULL

    @Provides
    fun provideDistributionFeatures(): DistributionFeatures = DistributionFeatures(onlineMusic = true)

    @Provides
    fun provideAppUpdates(github: AppUpdateRepositoryImpl): AppUpdateRepository = github

    @Provides
    fun provideAppUpdateInstaller(installer: AppUpdateInstallerImpl): AppUpdateInstaller = installer

    /** The full repository, pre-added once and removable, next to any repository or plugin link the user adds. */
    @Provides
    fun providePluginPolicy(): PluginPolicy = PluginPolicy(
        defaultRepository = PluginRepositorySource(url = "https://inami.app/repo/full", name = "Inami (full)"),
        customRepositories = true,
        formerDefaultUrls = setOf("https://tanosshi.github.io/inami.app/repo/full"),
    )
}
