package com.tanos.inami.network.http

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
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
    private val _isUnmetered = MutableStateFlow(initialUnmetered())

    /** Wi-Fi or Ethernet (or a carrier plan Android marks unmetered). Unknown counts as metered. */
    val isUnmetered: StateFlow<Boolean> = _isUnmetered.asStateFlow()

    @Volatile private var hasInternet = _isConnected.value
    @Volatile private var blocked = false

    init {
        runCatching {
            manager?.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                        hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        _isUnmetered.value = capabilities.isUnmetered()
                        publish()
                    }

                    override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                        this@ConnectivityMonitor.blocked = blocked
                        publish()
                    }

                    override fun onLost(network: Network) {
                        hasInternet = false
                        blocked = false
                        _isUnmetered.value = false
                        publish()
                    }
                },
            )
        }.onFailure { _isConnected.value = true }
    }

    private fun publish() {
        _isConnected.value = hasInternet && !blocked
    }

    private fun initialUnmetered(): Boolean {
        val cm = manager ?: return false
        return runCatching { cm.getNetworkCapabilities(cm.activeNetwork)?.isUnmetered() == true }.getOrDefault(false)
    }

    private fun NetworkCapabilities.isUnmetered(): Boolean =
        hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED))

    private fun initialState(): Boolean {
        val cm = manager ?: return true
        return runCatching {
            cm.getNetworkCapabilities(cm.activeNetwork)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }.getOrDefault(true)
    }
}
