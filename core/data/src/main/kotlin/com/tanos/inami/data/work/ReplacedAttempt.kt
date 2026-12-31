package com.tanos.inami.data.work

import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.tanos.inami.data.impl.DownloadRepositoryImpl

/**
 * Whether a newer attempt of the same download waits elsewhere. That happens when the number of downloads at once
 * changes: a waiting one can't leave its lane without taking everything behind it along, so it stays and only makes
 * way for the next one when its turn comes.
 */
internal fun CoroutineWorker.isReplaced(): Boolean {
    val download = tags.firstOrNull { it.startsWith(DownloadRepositoryImpl.DOWNLOAD_TAG_PREFIX) } ?: return false
    val own = DownloadRepositoryImpl.generationOf(tags)
    return runCatching {
        WorkManager.getInstance(applicationContext).getWorkInfosByTag(download).get()
            .any { DownloadRepositoryImpl.generationOf(it.tags) > own }
    }.onFailure { Log.w("DownloadWorker", "Couldn't look for a newer attempt", it) }.getOrDefault(false)
}

internal fun replaced(): Result = Result.success(workDataOf(DownloadWorker.KEY_CANCELLED to true))
