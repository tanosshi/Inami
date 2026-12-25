package com.tanos.inami.data.storage

import android.content.Context
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StorageCleaner
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Holds every cache to the size the user chose, for as long as the app runs. */
class CacheLimitKeeper @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val caches: Set<@JvmSuppressWildcards StorageCleaner>,
    @param:Dispatcher(InamiDispatcher.IO) private val io: CoroutineDispatcher,
) {
    suspend fun run() {
        withContext(io) { File(context.cacheDir, SECOND_COVER_CACHE).deleteRecursively() }
        settingsRepository.observeSettings()
            .map { it.cacheLimits }
            .distinctUntilChanged()
            .conflate()
            .collect { limits ->
                caches.forEach { cache ->
                    try {
                        cache.limitTo(limits)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // A cache that can't shrink now is tried again on the next start.
                    }
                }
            }
    }

    private companion object {
        /** Where the app's screens kept a second copy of the covers before all loaders shared one cache. */
        const val SECOND_COVER_CACHE = "coil3_disk_cache"
    }
}
