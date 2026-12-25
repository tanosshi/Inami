package com.tanos.inami.data

import android.content.Context
import androidx.work.WorkManager
import androidx.work.ExistingWorkPolicy
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.internal.LyricsIndexer
import com.tanos.inami.data.work.LyricsIndexWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.launch

@Singleton
class LyricsIndexController @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val lyricsIndexer: LyricsIndexer,
    private val settingsRepository: SettingsRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private var switching: Job? = null

    /** Runs to the end even when the screen closes, one tap after the other, so the last one decides. */
    fun setEnabled(enabled: Boolean) {
        val previous = switching
        switching = scope.launch {
            previous?.join()
            settingsRepository.setLyricsPreIndexEnabled(enabled)
            if (enabled) {
                settingsRepository.setSearchByLyricsEnabled(true)
                start(appContext, rebuild = true)
            } else {
                stop(appContext)
            }
        }
    }

    fun observeState(): Flow<IndexState> = lyricsIndexer.observeState()

    fun pauseIndexing() = lyricsIndexer.pauseIndexing()

    fun resumeIndexing() = lyricsIndexer.resumeIndexing()

    suspend fun cancelIndexing(context: Context = appContext) {
        WorkManager.getInstance(context).cancelUniqueWork(LyricsIndexWorker.WORK_NAME)
        lyricsIndexer.cancelIndexing()
    }

    suspend fun clearLyricsIndex() = lyricsIndexer.clearIndex()

    fun start(context: Context, rebuild: Boolean = false) {
        LyricsIndexWorker.enqueue(context, rebuild = rebuild, policy = ExistingWorkPolicy.KEEP)
    }

    suspend fun stop(context: Context) {
        cancelIndexing(context)
    }

    suspend fun scheduleIfEnabled(context: Context = appContext) {
        val settings = settingsRepository.observeSettings().first()
        if (settings.lyricsPreIndexEnabled) {
            start(context)
        }
    }

    suspend fun onLyricsChanged(songId: Long) = onLyricsChanged(listOf(songId))

    suspend fun onLyricsChanged(songIds: Collection<Long>) {
        if (songIds.isEmpty()) return
        val settings = settingsRepository.observeSettings().first()
        if (!settings.lyricsPreIndexEnabled) return
        songIds.forEach { lyricsIndexer.invalidateSong(it) }
        LyricsIndexWorker.enqueue(appContext, rebuild = false, policy = ExistingWorkPolicy.REPLACE)
    }
}
