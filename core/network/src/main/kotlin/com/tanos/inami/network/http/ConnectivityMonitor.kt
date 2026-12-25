package com.tanos.inami.network.http

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Whether the device's default network can currently reach the internet. Follows the default network only, so a
 * Wi-Fi without internet that Android routes around does not count, and a network blocked for the app (data saver,
 * background restrictions) counts as offline.
 */
@Singleton
class ConnectivityMonitor @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val tracker = NetworkTracker(initialFacts())
    private val _state = MutableStateFlow(tracker.state())
    private val _isConnected = MutableStateFlow(_state.value.connected)
    private val _isUnmetered = MutableStateFlow(!_state.value.metered)

    val state: StateFlow<NetworkState> = _state.asStateFlow()
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    /** Wi-Fi or Ethernet (or a carrier plan Android marks unmetered). Unknown counts as metered. */
    val isUnmetered: StateFlow<Boolean> = _isUnmetered.asStateFlow()

    init {
        runCatching {
            manager?.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
                        publish(tracker.changed(capabilities.facts()))

                    override fun onBlockedStatusChanged(network: Network, blocked: Boolean) = publish(tracker.blocked(blocked))

                    override fun onLost(network: Network) = publish(tracker.lost())
                },
            )
        }.onFailure { publish(_state.value.copy(connected = true)) }
    }

    /**
     * Android's own Data Saver is on and Inami isn't exempt from it: Android then blocks mobile data whenever Inami is
     * in the background. Read only while somebody looks at it.
     */
    val androidDataSaver: Flow<Boolean> = callbackFlow {
        val connectivity = manager
        if (connectivity == null) {
            trySend(false)
            awaitClose()
            return@callbackFlow
        }
        fun read() = runCatching {
            connectivity.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
        }.getOrDefault(false)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(read())
            }
        }
        val changes = IntentFilter(ConnectivityManager.ACTION_RESTRICT_BACKGROUND_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, changes, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, changes)
        }
        trySend(read())
        awaitClose { runCatching { context.unregisterReceiver(receiver) } }
    }.conflate().distinctUntilChanged()

    private fun publish(next: NetworkState) {
        _state.value = next
        _isUnmetered.value = !next.metered
        _isConnected.value = next.connected
    }

    /** Without the service nothing can be known, so the internet is tried. */
    private fun initialFacts(): NetworkFacts? {
        val connectivity = manager ?: return NetworkFacts(internet = true, notMetered = false)
        return runCatching { connectivity.getNetworkCapabilities(connectivity.activeNetwork)?.facts() }
            .getOrDefault(NetworkFacts(internet = true, notMetered = false))
    }

    private fun NetworkCapabilities.facts() = NetworkFacts(
        internet = hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
        notMetered = hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
        temporarilyNotMetered = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED),
        wifi = hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
        cellular = hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
        ethernet = hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
        vpn = hasTransport(NetworkCapabilities.TRANSPORT_VPN),
    )
}
