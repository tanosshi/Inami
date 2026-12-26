package com.tanos.inami.network.servers

import com.tanos.inami.data.MusicServerException
import com.tanos.inami.data.MusicServerFailure
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.Request

/**
 * Many home servers only speak plain HTTP, which the app's network security config blocks everywhere except for the
 * names it lists. An `http://` server is therefore reached under [DOMAIN] (allowed there), and [ServerDns] turns the
 * name back and refuses every address outside the user's own network, so the exception never reaches the internet.
 */
internal object CleartextServerHost {
    const val DOMAIN = "server.inami.internal"
    private const val V6_PREFIX = "v6-"

    fun wrap(request: Request): Request {
        val url = request.url
        if (url.isHttps || unwrap(url.host) != null) return request
        return request.newBuilder()
            .url(url.newBuilder().host(wrap(url.host)).build())
            .header("Host", hostHeader(url))
            .build()
    }

    fun wrap(host: String): String {
        val label = if (':' in host) {
            V6_PREFIX + InetAddress.getByName(host).address.let { if (it.size == 16) it else mapped(it) }.toHex()
        } else {
            host.removeSuffix(".")
        }
        return "$label.$DOMAIN"
    }

    /** The real host behind a wrapped name, or null for any other name. */
    fun unwrap(hostname: String): String? =
        hostname.lowercase().takeIf { it.endsWith(".$DOMAIN") }?.removeSuffix(".$DOMAIN")?.takeIf(String::isNotEmpty)

    fun resolve(host: String, dns: Dns): List<InetAddress> {
        val hex = host.removePrefix(V6_PREFIX).takeIf { host.startsWith(V6_PREFIX) && it.length == 32 && it.all(HEX::contains) }
        val addresses = if (hex != null) {
            listOf(InetAddress.getByAddress(ByteArray(16) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }))
        } else {
            dns.lookup(host)
        }
        return addresses.filter(::isOwnNetwork).ifEmpty { throw MusicServerFailure.NOT_ENCRYPTED_PUBLIC.asIo() }
    }

    fun isOwnNetwork(address: InetAddress): Boolean =
        address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress ||
            (address is Inet6Address && (address.address[0].toInt() and 0xFE) == 0xFC) ||
            (address is Inet4Address && address.address.let { it[0].toInt() == 100 && (it[1].toInt() and 0xC0) == 64 })

    private fun hostHeader(url: HttpUrl): String {
        val host = if (':' in url.host) "[${url.host}]" else url.host
        return if (url.port == HttpUrl.defaultPort(url.scheme)) host else "$host:${url.port}"
    }

    private fun mapped(v4: ByteArray): ByteArray = ByteArray(10) + byteArrayOf(-1, -1) + v4

    private const val HEX = "0123456789abcdef"
}

internal class ServerDns(private val fallback: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        CleartextServerHost.unwrap(hostname)?.let { CleartextServerHost.resolve(it, fallback) } ?: fallback.lookup(hostname)
}

/** A proxy would get the wrapped name, which means nothing to it. */
internal class ServerProxies(private val system: ProxySelector? = ProxySelector.getDefault()) : ProxySelector() {
    override fun select(uri: URI?): List<Proxy> =
        if (uri?.host?.let(CleartextServerHost::unwrap) != null || system == null) listOf(Proxy.NO_PROXY) else system.select(uri)

    override fun connectFailed(uri: URI?, address: SocketAddress?, error: IOException?) {
        system?.connectFailed(uri, address, error)
    }
}

/** [this] failure as something OkHttp and the player can pass on; the readable reason stays in the cause chain. */
internal fun MusicServerFailure.asIo(cause: Throwable? = null, detail: String? = null): IOException =
    MusicServerException(this, cause, detail).let { IOException(it.message, it) }
