package com.tanos.inami.network.http

import com.tanos.inami.model.DnsService
import okhttp3.Dns

/** Address and rate-limit quirks a streaming provider needs on the shared HTTP clients; absent in the play build. */
interface ProviderDns : Dns {
    /** Hosts whose 429 is a captcha wall rather than a busy server, so retrying inside the call only makes it worse. */
    fun isCaptchaWallHost(host: String): Boolean

    fun isPerRequestRefusal(host: String, path: String): Boolean = false

    /** Whether [service] can be reached from the network the phone is on right now. */
    suspend fun answers(service: DnsService): Boolean = true
}
