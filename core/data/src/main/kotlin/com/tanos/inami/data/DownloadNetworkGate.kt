package com.tanos.inami.data

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.network.http.ConnectivityMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** "Download on Wi-Fi only" for downloads that WorkManager doesn't schedule. */
@Singleton
class DownloadNetworkGate @Inject constructor(
    settingsRepository: SettingsRepository,
    connectivity: ConnectivityMonitor,
    @ApplicationScope scope: CoroutineScope,
) {
    private val mobileDataAllowed = MutableStateFlow(false)

    val mustWait: Flow<Boolean> = combine(
        settingsRepository.observeSettings().map { it.downloadOnWifiOnly }.distinctUntilChanged(),
        connectivity.isUnmetered,
        mobileDataAllowed,
    ) { wifiOnly, unmetered, allowed -> wifiOnly && !unmetered && !allowed }.distinctUntilChanged()

    init {
        // "Download now on mobile data" is meant for this trip, not for every later one.
        scope.launch { connectivity.isUnmetered.collect { if (it) mobileDataAllowed.value = false } }
    }

    suspend fun mustWaitNow(): Boolean = mustWait.first()

    suspend fun awaitAllowed() {
        mustWait.first { !it }
    }

    /** Lets waiting downloads start right away, until the phone is on Wi-Fi again. */
    fun useMobileData() {
        mobileDataAllowed.value = true
    }
}
