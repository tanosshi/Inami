package com.tanos.inami.network.http

import com.tanos.inami.network.health.ProviderCircuitOpenException
import com.tanos.inami.network.health.ProviderHealthRegistry
import okhttp3.Interceptor
import okhttp3.Response

/** The host a call has reached by now. */
internal class CallHop(@Volatile var host: String)

/**
 * Follows a call that is sent on to another host. The host that sent it on has answered, so only the one it leads to
 * can fail from there, and a host that is cooling down isn't reached through a detour either.
 */
internal class RedirectHops(private val health: ProviderHealthRegistry) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        val hop = request.tag(CallHop::class.java) ?: return response
        if (!response.isRedirect) return response
        val next = response.header("Location")?.let(request.url::resolve)?.host ?: return response
        if (next == request.url.host) return response
        health.recordSuccess(request.url.host, response.receivedResponseAtMillis - response.sentRequestAtMillis)
        val permit = health.requestPermit(next, askedByPerson = request.isAskedByPerson)
        if (!permit.allowed) {
            response.close()
            throw ProviderCircuitOpenException(next, permit.snapshot.cooldownUntilMillis)
        }
        hop.host = next
        return response
    }
}
