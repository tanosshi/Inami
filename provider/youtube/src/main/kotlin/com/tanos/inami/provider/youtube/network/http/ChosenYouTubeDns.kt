package com.tanos.inami.provider.youtube.network.http

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.DnsService
import com.tanos.inami.network.http.OfflineModeInterceptor
import com.tanos.inami.network.http.ProviderDns
import dagger.Lazy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** [YouTubeDns] with the service picked in settings for YouTube's own names. Every other host keeps the phone's lookup. */
@Singleton
class ChosenYouTubeDns @Inject constructor(
    private val settings: Lazy<SettingsRepository>,
    private val sharedClient: Lazy<OkHttpClient>,
    private val offlineMode: OfflineModeInterceptor,
    @ApplicationScope scope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ProviderDns by YouTubeDns {
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .addInterceptor(offlineMode)
            .build()
    }
    private val secure = SecureLookup(phone = YouTubeDns, open = ::open)
    private val settingKnown = CountDownLatch(1)

    init {
        scope.launch(ioDispatcher) {
            settings.get().observeSettings().map { it.youTubeDns }.distinctUntilChanged().collect { service ->
                secure.use(service)
                // Open connections still go to the addresses the previous service gave.
                if (settingKnown.count == 0L) sharedClient.get().connectionPool.evictAll()
                settingKnown.countDown()
            }
        }
    }

    override fun lookup(hostname: String): List<InetAddress> {
        if (!YouTubeDns.belongsToYouTube(hostname)) return YouTubeDns.lookup(hostname)
        settingKnown.await(SETTING_WAIT_SECONDS, TimeUnit.SECONDS)
        return secure.lookup(hostname)
    }

    override suspend fun answers(service: DnsService): Boolean = runInterruptible(ioDispatcher) {
        val dns = open(service)
        (1..PROBE_TRIES).any {
            try {
                dns.lookup(PROBE_HOST).isNotEmpty()
            } catch (_: UnknownHostException) {
                false
            }
        }
    }

    private fun open(service: DnsService): Dns {
        val (url, addresses) = when (service) {
            DnsService.PHONE -> return YouTubeDns
            DnsService.CLOUDFLARE -> "https://cloudflare-dns.com/dns-query" to
                listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001")
            DnsService.GOOGLE -> "https://dns.google/dns-query" to
                listOf("8.8.8.8", "8.8.4.4", "2001:4860:4860::8888", "2001:4860:4860::8844")
            DnsService.QUAD9 -> "https://dns.quad9.net/dns-query" to
                listOf("9.9.9.9", "149.112.112.112", "2620:fe::fe", "2620:fe::9")
        }
        // Its own addresses are built in: asking the phone for them would fail on the very networks this is for.
        return DnsOverHttps.Builder()
            .client(client)
            .url(url.toHttpUrl())
            .bootstrapDnsHosts(addresses.map(InetAddress::getByName))
            .build()
    }

    private companion object {
        const val PROBE_HOST = "music.youtube.com"
        const val PROBE_TRIES = 2
        const val CONNECT_TIMEOUT_SECONDS = 3L
        const val CALL_TIMEOUT_SECONDS = 5L
        const val SETTING_WAIT_SECONDS = 2L
    }
}
