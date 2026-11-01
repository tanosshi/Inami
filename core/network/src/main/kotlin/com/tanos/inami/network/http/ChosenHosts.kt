package com.tanos.inami.network.http

import android.util.Log
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.Interceptor
import okhttp3.Response

/** What happens to a metadata request whose host the user never chose; builds without a policy don't check. */
enum class HostGuardMode {
    /** Logged only, for checking a build by hand. */
    LOG,

    /** Refused; the play build, so no source contacts a server before its plugin is installed. */
    BLOCK,
}

/** Lets a build switch the guard on with a [HostGuardMode]. */
data class HostGuardPolicy(val mode: HostGuardMode)

class UndeclaredHostException(host: String) : IOException("$host isn't a source you installed")

/**
 * Every host the user chose: the hosts installed plugins declare and the hosts of custom providers they typed.
 * Entries may start with `*.` to cover subdomains. Requests wait up to [READY_TIMEOUT_MS] for the first list at
 * start-up, so nothing slips through before the installed plugins are read.
 */
@Singleton
class ChosenHosts @Inject constructor() {
    @Volatile
    private var hosts: Set<String> = emptySet()
    private val ready = CountDownLatch(1)

    fun update(chosen: Set<String>) {
        hosts = chosen.mapTo(HashSet()) { it.trim().lowercase() }
        ready.countDown()
    }

    /** [waitForList] blocks the calling network thread until the first list arrives; only a blocking guard needs it. */
    fun allows(host: String, waitForList: Boolean = true): Boolean {
        if (waitForList) ready.await(READY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        val wanted = host.lowercase()
        return hosts.any { allowed ->
            if (allowed.startsWith("*.")) wanted.endsWith(allowed.substring(1)) else wanted == allowed
        }
    }

    private companion object {
        const val READY_TIMEOUT_MS = 5_000L
    }
}

/**
 * A network interceptor, so every redirect hop is checked too: a source that redirects to an undeclared host is
 * caught the same way as a direct request.
 */
class ChosenHostsInterceptor(
    private val chosen: ChosenHosts,
    private val mode: HostGuardMode,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val host = chain.request().url.host
        if (!chosen.allows(host, waitForList = mode == HostGuardMode.BLOCK)) {
            Log.w(TAG, "Request to undeclared host $host (${mode.name.lowercase()})")
            if (mode == HostGuardMode.BLOCK) throw UndeclaredHostException(host)
        }
        return chain.proceed(chain.request())
    }

    private companion object {
        const val TAG = "InamiHostGuard"
    }
}
