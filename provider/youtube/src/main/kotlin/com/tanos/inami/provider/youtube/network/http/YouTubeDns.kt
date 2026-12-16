package com.tanos.inami.provider.youtube.network.http

import okhttp3.Dns
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import com.tanos.inami.network.http.ProviderDns

/**
 * YouTube scores many residential IPv6 ranges as bots ("Sign in to confirm you're not a bot") while the same device
 * passes over IPv4, and its stream URLs are signed for the address that extracted them. IPv4 addresses are therefore
 * tried first for every host while IPv6 stays in the list, so an IPv6-only network still connects.
 */
object YouTubeDns : ProviderDns {
    private val YOUTUBE_DOMAINS = listOf(
        "youtube.com",
        "youtu.be",
        "googlevideo.com",
        "youtube-nocookie.com",
        "youtubei.googleapis.com",
    )

    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = Dns.SYSTEM.lookup(hostname)
        if (addresses.size < 2) return addresses
        return addresses.sortedBy { if (it is Inet4Address) 0 else 1 }
    }

    override fun isCaptchaWallHost(host: String): Boolean = isYouTubeHost(host)

    override fun isPerRequestRefusal(host: String, path: String): Boolean =
        host.lowercase().trimEnd('.') == INNERTUBE_API_HOST && path == INNERTUBE_PLAYER_PATH

    fun isYouTubeHost(host: String): Boolean {
        val normalized = host.lowercase().trimEnd('.')
        return YOUTUBE_DOMAINS.any { normalized == it || normalized.endsWith(".$it") }
    }

    private const val INNERTUBE_API_HOST = "youtubei.googleapis.com"
    private const val INNERTUBE_PLAYER_PATH = "/youtubei/v1/player"

    /** IPv6-only mobile data still counts: Android's CLAT interface carries IPv4 through NAT64. */
    fun hasIpv4Path(): Boolean = runCatching {
        NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty().any { networkInterface ->
            networkInterface.isUp && !networkInterface.isLoopback &&
                networkInterface.inetAddresses.asSequence().any { it is Inet4Address }
        }
    }.getOrDefault(false)
}
