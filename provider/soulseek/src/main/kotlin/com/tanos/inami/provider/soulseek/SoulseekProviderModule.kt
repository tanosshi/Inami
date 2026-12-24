package com.tanos.inami.provider.soulseek

import com.tanos.inami.provider.soulseek.share.SoulseekGate
import com.tanos.inami.provider.soulseek.share.SoulseekShareSettings
import com.tanos.inami.data.SoulseekStandingSource
import com.tanos.inami.data.FolderGrantHolder
import com.tanos.inami.data.BackupContributor
import com.tanos.inami.provider.soulseek.share.SoulseekBackupContributor
import android.content.Context
import com.tanos.inami.data.LibraryUpgradeController
import com.tanos.inami.provider.soulseek.data.LibraryUpgradeControllerImpl
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.provider.soulseek.data.SoulseekDownloadControllerImpl
import com.tanos.inami.data.SoulseekStreamEngine
import com.tanos.inami.provider.soulseek.data.SoulseekStreamEngineImpl
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.provider.soulseek.data.impl.SoulseekRepositoryImpl
import com.tanos.inami.provider.soulseek.data.internal.SoulseekCredentialStore
import com.tanos.inami.provider.soulseek.network.SoulseekClient
import com.tanos.inami.provider.soulseek.network.soulseek.RealSoulseekClient
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ProviderPlugin
import com.tanos.inami.provider.soulseek.ui.SoulseekUi
import com.tanos.inami.provider.ui.ProviderUi
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

internal object SoulseekPlugin : ProviderPlugin {
    override val id = ProviderIds.SOULSEEK
    override val displayName = "Soulseek"
    override val capabilities = setOf(
        ProviderCapability.SEARCH,
        ProviderCapability.STREAM,
        ProviderCapability.DOWNLOAD,
        ProviderCapability.ACCOUNT,
        ProviderCapability.LIBRARY_UPGRADE,
    )
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SoulseekProviderModule {
    @Binds
    @Singleton
    fun bindSoulseekClient(impl: RealSoulseekClient): SoulseekClient

    @Binds
    @Singleton
    fun bindSoulseekRepository(impl: SoulseekRepositoryImpl): SoulseekRepository

    @Binds
    @Singleton
    fun bindSoulseekDownloadController(impl: SoulseekDownloadControllerImpl): SoulseekDownloadController

    @Binds
    @Singleton
    fun bindSoulseekStreamEngine(impl: SoulseekStreamEngineImpl): SoulseekStreamEngine

    @Binds
    @Singleton
    fun bindSoulseekStanding(impl: SoulseekGate): SoulseekStandingSource

    @Binds
    @Singleton
    fun bindLibraryUpgradeController(impl: LibraryUpgradeControllerImpl): LibraryUpgradeController

    @Binds
    @IntoSet
    fun bindSoulseekUi(impl: SoulseekUi): ProviderUi

    @Binds
    @IntoSet
    fun bindSoulseekBackup(impl: SoulseekBackupContributor): BackupContributor

    @Binds
    @IntoSet
    fun bindSharedFolders(impl: SoulseekShareSettings): FolderGrantHolder

    companion object {
        @Provides
        @IntoSet
        fun provideSoulseekPlugin(): ProviderPlugin = SoulseekPlugin

        @Provides
        @Singleton
        fun provideSoulseekCredentialStore(@ApplicationContext context: Context): SoulseekCredentialStore =
            SoulseekCredentialStore(context)
    }
}
