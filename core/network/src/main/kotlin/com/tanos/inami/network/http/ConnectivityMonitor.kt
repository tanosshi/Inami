package com.tanos.inami.network.http

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the device's default network can currently reach the internet. Follows the default network only, so a
 * Wi-Fi without internet that Android routes around does not count, and a network blocked for the app (data saver,
 * background restrictions) counts as offline.
 */
@Singleton
class ConnectivityMonitor @Inject constructor(
    @param:ApplicationContext context: Context,
) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val _isConnected = MutableStateFlow(initialState())
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    @Volatile private var hasInternet = _isConnected.value
    @Volatile private var blocked = false

    init {
        runCatching {
            manager?.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                        hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        publish()
                    }

                    override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                        this@ConnectivityMonitor.blocked = blocked
                        publish()
                    }

                    override fun onLost(network: Network) {
                        hasInternet = false
                        blocked = false
                        publish()
                    }
                },
            )
        }.onFailure { _isConnected.value = true }
    }

    private fun publish() {
        _isConnected.value = hasInternet && !blocked
    }

    private fun initialState(): Boolean {
        val cm = manager ?: return true
        return runCatching {
            cm.getNetworkCapabilities(cm.activeNetwork)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }.getOrDefault(true)
    }
}
