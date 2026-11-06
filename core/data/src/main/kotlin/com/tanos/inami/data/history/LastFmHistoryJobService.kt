package com.tanos.inami.data.history

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.Build
import androidx.annotation.RequiresApi
import com.tanos.inami.data.LastFmImportNetworkPolicy
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@AndroidEntryPoint
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class LastFmHistoryJobService : JobService() {
    @Inject lateinit var engine: LastFmHistoryImportEngine
    @Inject lateinit var notifications: LastFmHistoryNotifications
    @Inject lateinit var autoPlaylists: dagger.Lazy<com.tanos.inami.data.AutoPlaylistRepository>

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var runningJob: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val username = params.extras.getString(LastFmHistoryWorker.KEY_USERNAME)?.trim().orEmpty()
        if (username.isEmpty()) return false
        val policy = runCatching {
            LastFmImportNetworkPolicy.valueOf(
                params.extras.getString(LastFmHistoryWorker.KEY_NETWORK_POLICY).orEmpty(),
            )
        }.getOrDefault(LastFmImportNetworkPolicy.ANY)
        setNotification(
            params,
            notifications.notificationId(username),
            notifications.preparing(username).notification,
            JOB_END_NOTIFICATION_POLICY_REMOVE,
        )
        runningJob = scope.launch {
            val result = engine.runFullImport(username, policy) { entity ->
                setNotification(
                    params,
                    notifications.notificationId(username),
                    notifications.notification(entity),
                    JOB_END_NOTIFICATION_POLICY_REMOVE,
                )
            }
            notifications.showFinal(username, result)
            if (result is LastFmImportRunResult.Completed) {
                runCatching { autoPlaylists.get().enableAfterLastFmImport(result.checkpoint.username) }
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        runningJob?.cancel()
        runningJob = null
        return params.stopReason != JobParameters.STOP_REASON_USER
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
