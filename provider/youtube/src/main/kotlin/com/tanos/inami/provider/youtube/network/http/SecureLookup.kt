package com.tanos.inami.provider.youtube.network.http

import com.tanos.inami.model.DnsService
import com.tanos.inami.provider.youtube.network.http.YouTubeDns.ipv4First
import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/**
 * Asks the chosen service first and the phone when it stays silent. A silent service is left alone for a while, so a
 * network that blocks it costs one wait and not one for every song.
 */
internal class SecureLookup(
    private val phone: Dns,
    private val open: (DnsService) -> Dns,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) : Dns {
    private class Answer(val addresses: List<InetAddress>, val goodUntilMs: Long)

    private class Session(val service: DnsService, val dns: Dns) {
        val answers = ConcurrentHashMap<String, Answer>()

        @Volatile
        var silentUntilMs = Long.MIN_VALUE
    }

    @Volatile
    private var session: Session? = null

    fun use(service: DnsService) {
        if (service == (session?.service ?: DnsService.PHONE)) return
        session = if (service == DnsService.PHONE) null else Session(service, open(service))
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val current = session ?: return phone.lookup(hostname)
        val now = nowMs()
        current.answers[hostname]?.takeIf { it.goodUntilMs > now }?.let { return it.addresses }
        if (now < current.silentUntilMs) return phone.lookup(hostname)
        val addresses = try {
            current.dns.lookup(hostname).ipv4First()
        } catch (failure: UnknownHostException) {
            // No cause: the service answered and doesn't know the name. An interrupt is a cancelled call, not silence.
            val cause = failure.cause
            if (cause != null && cause !is InterruptedException) current.silentUntilMs = now + SILENT_MS
            return phone.lookup(hostname)
        }
        if (current.answers.size >= MAX_ANSWERS) current.answers.clear()
        current.answers[hostname] = Answer(addresses, now + ANSWER_MS)
        return addresses
    }

    private companion object {
        const val SILENT_MS = 30_000L
        const val ANSWER_MS = 300_000L
        const val MAX_ANSWERS = 128
    }
}
