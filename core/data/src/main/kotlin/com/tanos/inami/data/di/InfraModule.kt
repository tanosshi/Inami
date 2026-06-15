package com.tanos.inami.data.di

import android.content.Context
import com.tanos.inami.common.DefaultDispatcherProvider
import com.tanos.inami.common.DispatcherProvider
import com.tanos.inami.data.CommentSyncBackend
import com.tanos.inami.data.LocalOnlyCommentSync
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.data.internal.SoulseekCredentialStore
import com.tanos.inami.network.StreamExtractor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object InfraModule {

    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): androidx.work.WorkManager =
        androidx.work.WorkManager.getInstance(context)

    @Provides
    @Singleton
    fun provideLastFmSessionStore(@ApplicationContext context: Context): LastFmSessionStore =
        LastFmSessionStore(context)

    @Provides
    @Singleton
    fun provideSoulseekCredentialStore(@ApplicationContext context: Context): SoulseekCredentialStore =
        SoulseekCredentialStore(context)

    @Provides
    @Singleton
    fun provideDispatcherProvider(): DispatcherProvider = DefaultDispatcherProvider()

    @Provides
    @Singleton
    fun provideCommentSyncBackend(): CommentSyncBackend = LocalOnlyCommentSync()
}

@Module
@InstallIn(SingletonComponent::class)
internal interface StreamingBindingsModule {
    @Multibinds
    fun streamExtractors(): Set<StreamExtractor>
}
