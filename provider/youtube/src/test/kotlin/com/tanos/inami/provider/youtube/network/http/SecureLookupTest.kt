package com.tanos.inami.provider.youtube.network.http

import com.tanos.inami.model.DnsService
import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException

class SecureLookupTest {
    private val phoneAddress = InetAddress.getByName("10.0.0.1")
    private val address4 = InetAddress.getByName("142.250.1.1")
    private val address6 = InetAddress.getByName("2a00:1450::1")
    private var now = 0L
    private var asked = 0
    private var opened = mutableListOf<DnsService>()
    private var service: () -> List<InetAddress> = { listOf(address6, address4) }
    private val secure = SecureLookup(
        phone = object : Dns { override fun lookup(hostname: String) = listOf(phoneAddress) },
        open = { opened += it; object : Dns { override fun lookup(hostname: String) = service().also { asked++ } } },
        nowMs = { now },
    )

    private fun silent(): List<InetAddress> {
        asked++
        throw UnknownHostException(HOST).apply { initCause(IOException("timeout")) }
    }

    @Test
    fun `off leaves everything to the phone`() {
        secure.use(DnsService.PHONE)
        assertEquals(listOf(phoneAddress), secure.lookup(HOST))
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `the service answers once per name and IPv4 comes first`() {
        secure.use(DnsService.CLOUDFLARE)
        repeat(3) { assertEquals(listOf(address4, address6), secure.lookup(HOST)) }
        assertEquals(1, asked)
        now += 600_000
        secure.lookup(HOST)
        assertEquals(2, asked)
    }

    @Test
    fun `a silent service is asked once and then again after a while`() {
        service = ::silent
        secure.use(DnsService.QUAD9)
        repeat(5) { assertEquals(listOf(phoneAddress), secure.lookup("$it.googlevideo.com")) }
        assertEquals(1, asked)
        now += 60_000
        service = { listOf(address4) }
        assertEquals(listOf(address4), secure.lookup(HOST))
    }

    @Test
    fun `a name the service doesn't know is no silence`() {
        service = { throw UnknownHostException("$HOST: NXDOMAIN") }
        secure.use(DnsService.GOOGLE)
        assertEquals(listOf(phoneAddress), secure.lookup(HOST))
        service = { listOf(address4) }
        assertEquals(listOf(address4), secure.lookup("www.youtube.com"))
    }

    @Test
    fun `a cancelled call is no silence`() {
        service = { throw UnknownHostException(HOST).apply { initCause(InterruptedException()) } }
        secure.use(DnsService.GOOGLE)
        secure.lookup(HOST)
        service = { listOf(address4) }
        assertEquals(listOf(address4), secure.lookup(HOST))
    }

    @Test
    fun `switching off and on starts fresh`() {
        service = ::silent
        secure.use(DnsService.CLOUDFLARE)
        secure.lookup(HOST)
        secure.use(DnsService.PHONE)
        assertEquals(listOf(phoneAddress), secure.lookup(HOST))
        service = { listOf(address4) }
        secure.use(DnsService.CLOUDFLARE)
        assertEquals(listOf(address4), secure.lookup(HOST))
        secure.use(DnsService.CLOUDFLARE)
        assertEquals(2, opened.size)
    }

    private companion object {
        const val HOST = "music.youtube.com"
    }
}
