package com.tanos.inami.data.work

import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import kotlinx.coroutines.CancellationException

/** Android may refuse this from the background; the work then goes on without protection, which beats failing. */
internal suspend fun CoroutineWorker.tryForeground(info: ForegroundInfo) {
    try {
        setForeground(info)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w("WorkerForeground", "${javaClass.simpleName} runs without a foreground service", error)
    }
}
