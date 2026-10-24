package com.tanos.inami.network.http

import okhttp3.Dns
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * YouTube scores many residential IPv6 ranges as bots ("Sign in to confirm you're not a bot") while the same device
 * passes over IPv4, and its stream URLs are signed for the address that extracted them. YouTube hosts therefore
 * resolve to IPv4 whenever the device has an IPv4 path, so extraction and playback leave from the same address.
 * Every other host keeps the system order.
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
        if (!isYouTubeHost(hostname) || !hasIpv4Path()) return addresses
        return addresses.filter { it is Inet4Address }.ifEmpty { addresses }
    }

    override fun isCaptchaWallHost(host: String): Boolean = isYouTubeHost(host)

    fun isYouTubeHost(host: String): Boolean {
        val normalized = host.lowercase().trimEnd('.')
        return YOUTUBE_DOMAINS.any { normalized == it || normalized.endsWith(".$it") }
    }

    /** IPv6-only mobile data still counts: Android's CLAT interface carries IPv4 through NAT64. */
    fun hasIpv4Path(): Boolean = runCatching {
        NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty().any { networkInterface ->
            networkInterface.isUp && !networkInterface.isLoopback &&
                networkInterface.inetAddresses.asSequence().any { it is Inet4Address }
        }
    }.getOrDefault(false)
}
