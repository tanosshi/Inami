package com.tanos.inami.data.impl

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.data.work.RecyclingBinCleanupWorker
import com.tanos.inami.database.SongDao
import com.tanos.inami.model.Song
import dagger.Lazy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class RecyclingBinRepositoryImpl @Inject constructor(
    private val songDao: SongDao,
    private val workManager: Lazy<WorkManager>,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : RecyclingBinRepository {

    override fun observeRecycled(): Flow<List<Song>> =
        songDao.observeRecycled().map { rows -> rows.map { it.toSong() } }

    override suspend fun recycle(songIds: List<Long>): Unit = withContext(ioDispatcher) {
        if (songIds.isNotEmpty()) songDao.recycle(songIds, nowSec())
    }

    override suspend fun restore(songIds: List<Long>): Unit = withContext(ioDispatcher) {
        if (songIds.isNotEmpty()) songDao.restore(songIds)
    }

    override suspend fun purge(songIds: List<Long>): Unit = withContext(ioDispatcher) {
        if (songIds.isNotEmpty()) songDao.purgeRecycled(songIds)
    }

    override suspend fun emptyExpired(retentionDays: Int): Int = withContext(ioDispatcher) {
        songDao.purgeExpired(recyclingCutoffSec(nowSec(), retentionDays))
    }

    override fun scheduleCleanup() {
        val request = PeriodicWorkRequestBuilder<RecyclingBinCleanupWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        workManager.get().enqueueUniquePeriodicWork(
            RecyclingBinCleanupWorker.UNIQUE_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    private fun nowSec(): Long = System.currentTimeMillis() / 1000L
}

internal fun recyclingCutoffSec(nowSec: Long, retentionDays: Int): Long =
    nowSec - retentionDays.coerceAtLeast(0).toLong() * 86_400L
