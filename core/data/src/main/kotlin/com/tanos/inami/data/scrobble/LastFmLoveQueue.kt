package com.tanos.inami.data.scrobble

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.onlineTrackKey
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class LoveChange(val artist: String, val title: String, val loved: Boolean) {
    val key: String get() = onlineTrackKey(title, artist)
}

/** Likes Last.fm hasn't heard about yet, on disk so that a closed app or a lost connection doesn't drop them. */
@Singleton
class LastFmLoveQueue @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val preferences by lazy { context.getSharedPreferences("lastfm_love_queue", Context.MODE_PRIVATE) }

    fun put(change: LoveChange) =
        preferences.edit().putString(change.key, Json.encodeToString(LoveChange.serializer(), change)).apply()

    /** Leaves a newer change of the same song alone. */
    fun remove(change: LoveChange) = synchronized(this) {
        if (read(preferences.getString(change.key, null)) == change) preferences.edit().remove(change.key).apply()
    }

    fun all(): List<LoveChange> = preferences.all.values.mapNotNull { read(it as? String) }

    fun sendLater() {
        val request = OneTimeWorkRequestBuilder<LastFmLoveWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("inami_lastfm_love", ExistingWorkPolicy.KEEP, request)
    }

    private fun read(saved: String?): LoveChange? =
        saved?.let { runCatching { Json.decodeFromString(LoveChange.serializer(), it) }.getOrNull() }
}

@HiltWorker
class LastFmLoveWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val queue: LastFmLoveQueue,
    private val lastFmRepository: LastFmRepository,
    private val settingsRepository: SettingsRepository,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        // Offline mode is the person's choice; the next start of the app asks again.
        if (settingsRepository.observeSettings().first().networking.isOffline) return Result.success()
        var failed = false
        queue.all().forEach { change ->
            if (lastFmRepository.setLoved(change.artist, change.title, change.loved) is InamiResult.Success) {
                queue.remove(change)
            } else {
                failed = true
            }
        }
        return if (failed && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    private companion object {
        const val MAX_ATTEMPTS = 8
    }
}
