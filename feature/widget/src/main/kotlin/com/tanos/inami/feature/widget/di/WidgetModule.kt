package com.tanos.inami.feature.widget.di

import android.content.Context
import com.tanos.inami.data.BackupContributor
import com.tanos.inami.feature.widget.data.WidgetBackupContributor
import com.tanos.inami.feature.widget.data.WidgetStudioRepository
import com.tanos.inami.feature.widget.render.WidgetArtwork
import com.tanos.inami.feature.widget.sync.PlaybackSessionBridge
import com.tanos.inami.feature.widget.sync.WidgetCommands
import com.tanos.inami.feature.widget.sync.WidgetSyncEngine
import com.tanos.inami.playback.PlaybackSessionListener
import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class WidgetModule {
    @Binds
    @IntoSet
    abstract fun bindSessionBridge(bridge: PlaybackSessionBridge): PlaybackSessionListener

    @Binds
    @IntoSet
    abstract fun bindBackup(contributor: WidgetBackupContributor): BackupContributor
}

/** Glance receivers, sessions and action callbacks are created by the framework, not Hilt. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun engine(): WidgetSyncEngine

    fun repository(): WidgetStudioRepository

    fun artwork(): WidgetArtwork

    fun commands(): WidgetCommands
}

internal fun Context.widgetEntryPoint(): WidgetEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, WidgetEntryPoint::class.java)
