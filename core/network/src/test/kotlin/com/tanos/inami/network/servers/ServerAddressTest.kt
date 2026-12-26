package com.tanos.inami.network.servers

import com.tanos.inami.data.MusicServerException
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.common.causeChain
import java.net.InetAddress
import okhttp3.Dns
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAddressTest {
    private fun addresses(typed: String) = serverAddresses(typed).map { it.toString() }

    @Test
    fun `a home address is tried encrypted, plain and on the usual ports`() {
        assertEquals(
            listOf("https://192.168.1.20/", "http://192.168.1.20/", "http://192.168.1.20:4533/", "http://192.168.1.20:8096/", "http://192.168.1.20:4040/"),
            addresses(" 192.168.1.20 "),
        )
    }

    @Test
    fun `a typed port or scheme is respected`() {
        assertEquals(listOf("https://nas:4533/", "http://nas:4533/"), addresses("nas:4533"))
        assertEquals(listOf("http://nas:4533/"), addresses("http://nas:4533"))
        assertEquals(listOf("https://music.example.com/", "http://music.example.com/"), addresses("music.example.com"))
    }

    @Test
    fun `a copied browser address loses the web app and keeps the server's folder`() {
        assertEquals(listOf("https://example.com/jelly/"), addresses("https://example.com/jelly/web/index.html#!/home"))
        assertEquals(listOf("https://example.com/"), addresses("https://me:secret@example.com/app/?x=1"))
    }

    @Test
    fun `nonsense gives nothing to try`() {
        assertEquals(emptyList<String>(), addresses("  "))
        assertEquals(emptyList<String>(), addresses("my music server"))
    }

    @Test
    fun `plain requests go out under the allowed name with the real host header`() {
        val wrapped = CleartextServerHost.wrap(Request.Builder().url("http://192.168.1.20:4533/rest/ping").build())
        assertEquals("http://192.168.1.20.server.inami.internal:4533/rest/ping", wrapped.url.toString())
        assertEquals("192.168.1.20:4533", wrapped.header("Host"))
        val encrypted = Request.Builder().url("https://example.com/").build()
        assertSame(encrypted, CleartextServerHost.wrap(encrypted))
    }

    @Test
    fun `an IPv6 host survives the round trip`() {
        val host = CleartextServerHost.unwrap(CleartextServerHost.wrap("fd00::12"))!!
        assertEquals(listOf(InetAddress.getByName("fd00::12")), CleartextServerHost.resolve(host, NoDns))
        assertNull(CleartextServerHost.unwrap("example.com"))
    }

    @Test
    fun `plain addresses outside the own network are refused`() {
        listOf("10.0.2.2", "192.168.0.4", "172.16.0.1", "127.0.0.1", "100.100.1.1", "fe80::1").forEach {
            assertTrue(it, CleartextServerHost.isOwnNetwork(InetAddress.getByName(it)))
        }
        listOf("8.8.8.8", "100.128.0.1", "172.32.0.1", "2001:4860:4860::8888").forEach {
            assertFalse(it, CleartextServerHost.isOwnNetwork(InetAddress.getByName(it)))
        }
        val public = object : Dns {
            override fun lookup(hostname: String) = listOf(InetAddress.getByName("8.8.8.8"))
        }
        val error = assertThrows(java.io.IOException::class.java) { CleartextServerHost.resolve("example.com", public) }
        assertEquals(
            MusicServerFailure.NOT_ENCRYPTED_PUBLIC,
            error.causeChain().firstNotNullOf { it as? MusicServerException }.failure,
        )
    }

    @Test
    fun `the token matches the example in the Subsonic documentation`() {
        assertEquals("26719a1196d2a940705a59634eb18eab", subsonicToken("sesame", "c19b2d"))
    }

    private object NoDns : Dns {
        override fun lookup(hostname: String): List<InetAddress> = error("no lookup expected for $hostname")
    }
}
