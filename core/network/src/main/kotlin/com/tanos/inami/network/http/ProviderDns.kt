package com.tanos.inami.network.http

import okhttp3.Dns

/** Address and rate-limit quirks a streaming provider needs on the shared HTTP clients; absent in the play build. */
interface ProviderDns : Dns {
    /** Hosts whose 429 is a captcha wall rather than a busy server, so retrying inside the call only makes it worse. */
    fun isCaptchaWallHost(host: String): Boolean

    fun isPerRequestRefusal(host: String, path: String): Boolean = false
}
