package com.tanos.inami.data.internal

import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpResult
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Replaces the yt-dlp binary without waiting for the user to press Update. The copy bundled with youtubedl-android
 * falls behind YouTube within weeks, after which every resolve ends in "Sign in to confirm you're not a bot" or
 * missing formats; the fix almost always ships in a newer yt-dlp release.
 */
@Singleton
internal class YtDlpAutoUpdater @Inject constructor(
    private val engine: YtDlpEngine,
    private val settingsRepository: SettingsRepository,
    @ApplicationScope private val applicationScope: CoroutineScope,
) {
    private val updateLock = Mutex()
    private val lastCheckAtMs = AtomicLong(0L)

    /** Checks for a newer yt-dlp in the background after an extraction failure, at most once per interval. */
    fun onExtractionFailed() {
        val now = System.currentTimeMillis()
        val lastCheck = lastCheckAtMs.get()
        if (now - lastCheck < CHECK_INTERVAL_MS) return
        applicationScope.launch {
            if (settingsRepository.observeSettings().first().networking.offlineMode) return@launch
            if (!lastCheckAtMs.compareAndSet(lastCheck, now)) return@launch
            Log.i(TAG, "yt-dlp extraction failed; checking for a newer yt-dlp")
            update()
        }
    }

    suspend fun update(): YtDlpResult<String> = updateLock.withLock {
        val nightly = runCatching { settingsRepository.observeSettings().first().streamingFallbacks.ytDlpNightly }
            .getOrDefault(false)
        engine.selfUpdate(nightly).also { result ->
            if (result is YtDlpResult.Ok) {
                val version = runCatching { engine.version() }.getOrNull()
                settingsRepository.setYtDlpEngineInfo(version, System.currentTimeMillis())
            }
        }
    }

    private companion object {
        const val TAG = "YtDlpAutoUpdater"
        const val CHECK_INTERVAL_MS = 60 * 60_000L
    }
}
