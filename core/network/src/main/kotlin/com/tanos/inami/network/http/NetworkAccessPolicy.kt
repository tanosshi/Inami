package com.tanos.inami.network.http

import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.Interceptor
import okhttp3.Response

@Singleton
class NetworkAccessPolicy @Inject constructor() {
    private val offline = AtomicBoolean(false)

    val isOffline: Boolean
        get() = offline.get()

    fun setOffline(enabled: Boolean) {
        offline.set(enabled)
    }

    /** Data saver is on and the network counts data: only what the user asked for is fetched. */
    @Volatile
    var isSavingData: Boolean = false

    fun requireOnline() {
        if (isOffline) throw IOException(OFFLINE_MESSAGE)
    }

    companion object {
        const val OFFLINE_MESSAGE = "Inami is in offline mode"
    }
}

@Singleton
class OfflineModeInterceptor @Inject constructor(
    private val policy: NetworkAccessPolicy,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        policy.requireOnline()
        return chain.proceed(chain.request())
    }
}
