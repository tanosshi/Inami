package com.tanos.inami.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

@HiltWorker
internal class RecyclingBinCleanupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val recyclingBin: RecyclingBinRepository,
    private val settingsRepository: SettingsRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        val retentionDays = settingsRepository.observeSettings().first().recycleBinRetentionDays
        recyclingBin.emptyExpired(retentionDays)
        Result.success()
    }.getOrElse { Result.retry() }

    companion object {
        const val UNIQUE_PERIODIC = "inami_recycling_bin_cleanup"
    }
}
