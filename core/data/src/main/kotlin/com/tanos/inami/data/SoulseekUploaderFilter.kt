package com.tanos.inami.data

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.model.SoulseekHiddenUploaders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import javax.inject.Inject
import javax.inject.Singleton

/** Uploaders the user ignored for a while or blocked; their files are left out of every Soulseek result. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SoulseekUploaderFilter @Inject constructor(
    private val settings: SettingsRepository,
    @param:ApplicationScope appScope: CoroutineScope,
) {
    val lists: StateFlow<SoulseekHiddenUploaders> = settings.observeSettings()
        .map { it.soulseekHiddenUploaders }
        .distinctUntilChanged()
        .stateIn(appScope, SharingStarted.Eagerly, SoulseekHiddenUploaders())

    /** Lowercased names hidden right now; an ignore drops out the moment its hour is over. */
    val hidden: StateFlow<Set<String>> = lists
        .transformLatest { current ->
            while (true) {
                val now = System.currentTimeMillis()
                emit(hiddenNames(current, now))
                val nextExpiry = current.ignoredUntil.values.filter { it > now }.minOrNull() ?: break
                delay(nextExpiry - now)
            }
        }
        .distinctUntilChanged()
        .stateIn(appScope, SharingStarted.Eagerly, emptySet())

    /** Read from storage, so a search started right after launch never shows a blocked uploader. */
    suspend fun currentHidden(): Set<String> =
        hiddenNames(settings.observeSettings().first().soulseekHiddenUploaders, System.currentTimeMillis())

    suspend fun ignoreForAnHour(username: String) = update { current ->
        val now = System.currentTimeMillis()
        current.copy(ignoredUntil = current.ignoredUntil.filterValues { it > now } + (username to now + IGNORE_MS))
    }

    suspend fun stopIgnoring(username: String) = update { current ->
        current.copy(ignoredUntil = current.ignoredUntil.filterKeys { !it.equals(username, ignoreCase = true) })
    }

    suspend fun block(username: String) = update { current ->
        current.copy(
            blocked = current.blocked.filterNot { it.equals(username, ignoreCase = true) }.toSet() + username,
            ignoredUntil = current.ignoredUntil.filterKeys { !it.equals(username, ignoreCase = true) },
        )
    }

    suspend fun unblock(username: String) = update { current ->
        current.copy(blocked = current.blocked.filterNot { it.equals(username, ignoreCase = true) }.toSet())
    }

    private suspend fun update(transform: (SoulseekHiddenUploaders) -> SoulseekHiddenUploaders) {
        settings.updateSoulseekHiddenUploaders(transform)
    }

    companion object {
        const val IGNORE_MS = 60 * 60 * 1000L

        fun hiddenNames(lists: SoulseekHiddenUploaders, nowMs: Long): Set<String> =
            (lists.blocked + lists.ignoredUntil.filterValues { it > nowMs }.keys).mapTo(HashSet()) { it.lowercase() }
    }
}
