package com.tanos.inami.provider.di

import com.tanos.inami.data.AppUpdateRepository
import com.tanos.inami.data.LibraryUpgradeController
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.SoulseekStandingSource
import com.tanos.inami.data.SoulseekStreamEngine
import com.tanos.inami.data.StoreUpdates
import com.tanos.inami.provider.ProviderPlugin
import com.tanos.inami.provider.ProviderStartup
import com.tanos.inami.provider.ui.ProviderUi
import com.tanos.inami.provider.ui.QrCodeScanner
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

/** Empty slots the :provider:* modules fill in the full build; the play build leaves them empty. */
@Module
@InstallIn(SingletonComponent::class)
interface ProviderSlotsModule {
    @Multibinds
    fun providerPlugins(): Set<ProviderPlugin>

    @Multibinds
    fun providerUis(): Set<ProviderUi>

    @Multibinds
    fun providerStartups(): Set<ProviderStartup>

    @BindsOptionalOf
    fun qrCodeScanner(): QrCodeScanner

    @BindsOptionalOf
    fun soulseekRepository(): SoulseekRepository

    @BindsOptionalOf
    fun soulseekDownloadController(): SoulseekDownloadController

    @BindsOptionalOf
    fun soulseekStanding(): SoulseekStandingSource

    @BindsOptionalOf
    fun libraryUpgradeController(): LibraryUpgradeController

    @BindsOptionalOf
    fun soulseekStreamEngine(): SoulseekStreamEngine

    /** One of these two is filled: the project's own releases, or an app store. */
    @BindsOptionalOf
    fun appUpdateRepository(): AppUpdateRepository

    @BindsOptionalOf
    fun storeUpdates(): StoreUpdates
}
