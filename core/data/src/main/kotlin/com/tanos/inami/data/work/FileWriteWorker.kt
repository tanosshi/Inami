package com.tanos.inami.data.work

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.FileWriteEnd
import com.tanos.inami.data.MetadataFileApplyController
import com.tanos.inami.data.metadata.EnrichmentNotifications
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton
import androidx.work.ForegroundInfo

/** Keeps the app alive while files are written; what is written, and how far it got, is up to the controller. */
@HiltWorker
class FileWriteWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val controller: MetadataFileApplyController,
) : CoroutineWorker(appContext, params) {
    private val notifications = EnrichmentNotifications(appContext, EnrichmentNotifications.Subject.FILES)

    /** WorkManager asks for this before [doWork] starts on Android 11 and older, so the channels must exist here. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        notifications.createChannels()
        return notifications.foregroundInfo(0, 0)
    }

    override suspend fun doWork(): Result {
        notifications.createChannels()
        try {
            setForeground(getForegroundInfo())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Running without a foreground service", error)
        }
        try {
            when (val end = controller.run(notifications::showProgress)) {
                is FileWriteEnd.Finished -> notifications.showFiles(end)
                FileWriteEnd.NeedsAccess -> notifications.showNeedsAccess()
                FileWriteEnd.NothingToDo -> Unit
            }
        } finally {
            notifications.hideProgress()
        }
        return Result.success()
    }

    companion object {
        const val ACTION_OPEN_FILE_WRITE = "com.tanos.inami.action.OPEN_FILE_WRITE"
        private const val TAG = "FileWrite"
    }
}

/** Starts and ends the background work of [MetadataFileApplyController]. */
@Singleton
class FileWriteQueue @Inject constructor(private val workManager: WorkManager) {
    /** A run that ends to ask for access may still be finishing when the answer arrives, so this one waits for it. */
    fun start() = enqueue(ExistingWorkPolicy.APPEND_OR_REPLACE)

    /** After the app was ended the phone usually starts the work again itself. */
    fun resume() = enqueue(ExistingWorkPolicy.KEEP)

    private fun enqueue(policy: ExistingWorkPolicy) {
        workManager.enqueueUniqueWork(
            InamiConstants.WORK_FILE_WRITE,
            policy,
            OneTimeWorkRequestBuilder<FileWriteWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build(),
        )
    }

    fun stop() {
        workManager.cancelUniqueWork(InamiConstants.WORK_FILE_WRITE)
    }
}
