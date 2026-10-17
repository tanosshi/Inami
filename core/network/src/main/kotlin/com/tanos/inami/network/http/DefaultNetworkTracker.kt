package com.tanos.inami.network.http

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Counts switches of the device's default network (Wi-Fi to mobile data, one Wi-Fi to another). Anything bound to the
 * address it was fetched from, such as a YouTube stream URL, is only trustworthy within one [generation].
 */
@Singleton
class DefaultNetworkTracker @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val switches = AtomicLong(0L)

    @Volatile private var current: Network? = null

    private val registered by lazy {
        runCatching {
            context.getSystemService(ConnectivityManager::class.java)
                ?.registerDefaultNetworkCallback(
                    object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            val previous = current
                            current = network
                            if (previous != null && previous != network) switches.incrementAndGet()
                        }
                    },
                )
        }.isSuccess
    }

    val generation: Long
        get() {
            registered
            return switches.get()
        }
}
