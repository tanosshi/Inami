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

    /** Covers and channel pictures; a network that blocks YouTube tends to block these with it. */
    private val PICTURE_DOMAINS = listOf("ytimg.com", "ggpht.com", "googleusercontent.com")

    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = Dns.SYSTEM.lookup(hostname)
        return if (addresses.size < 2) addresses else addresses.ipv4First()
    }

    fun List<InetAddress>.ipv4First(): List<InetAddress> = sortedBy { if (it is Inet4Address) 0 else 1 }

    override fun isCaptchaWallHost(host: String): Boolean = isYouTubeHost(host)

    /**
     * A refused player call or audio address says nothing about the next one: the same media host serves the address
     * another client gets, so resting the whole host would block songs that play fine.
     */
    override fun isPerRequestRefusal(host: String, path: String): Boolean {
        val name = host.lowercase().trimEnd('.')
        return name == INNERTUBE_API_HOST && path == INNERTUBE_PLAYER_PATH ||
            name.endsWith(".googlevideo.com") && path == MEDIA_PATH
    }

    fun isYouTubeHost(host: String): Boolean = host.isIn(YOUTUBE_DOMAINS)

    /** Every name a YouTube song needs, its picture included. */
    fun belongsToYouTube(host: String): Boolean = host.isIn(YOUTUBE_DOMAINS) || host.isIn(PICTURE_DOMAINS)

    private fun String.isIn(domains: List<String>): Boolean {
        val normalized = lowercase().trimEnd('.')
        return domains.any { normalized == it || normalized.endsWith(".$it") }
    }

    private const val INNERTUBE_API_HOST = "youtubei.googleapis.com"
    private const val INNERTUBE_PLAYER_PATH = "/youtubei/v1/player"
    private const val MEDIA_PATH = "/videoplayback"

    /** IPv6-only mobile data still counts: Android's CLAT interface carries IPv4 through NAT64. */
    fun hasIpv4Path(): Boolean = runCatching {
        NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty().any { networkInterface ->
            networkInterface.isUp && !networkInterface.isLoopback &&
                networkInterface.inetAddresses.asSequence().any { it is Inet4Address }
        }
    }.getOrDefault(false)
}
