package com.tanos.inami.data.di

import android.content.Context
import com.tanos.inami.data.history.LastFmHistoryArchive
import com.tanos.inami.database.LastFmHistoryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object LastFmHistoryModule {

    @Provides
    @Singleton
    fun provideLastFmHistoryArchive(
        @ApplicationContext context: Context,
        dao: LastFmHistoryDao,
    ): LastFmHistoryArchive = LastFmHistoryArchive(
        rootDirectory = File(context.filesDir, "lastfm-history"),
        dao = dao,
    )
}
