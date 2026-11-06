package com.tanos.inami.network.http

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteLanHostTest {

    @Test
    fun wrapsAndUnwrapsPrivateIpv4() {
        val name = RemoteLanHost.wrap("192.168.2.19")
        assertEquals("192-168-2-19.lan.inami.internal", name)
        assertEquals("192.168.2.19", RemoteLanHost.unwrap(name)?.hostAddress)
        assertEquals("10.0.0.5", RemoteLanHost.unwrap("10-0-0-5.LAN.inami.internal.")?.hostAddress)
    }

    @Test
    fun wrapsAndUnwrapsUniqueLocalIpv6() {
        val name = RemoteLanHost.wrap("[fd12:3456::1]")
        assertEquals("fd12:3456:0:0:0:0:0:1", RemoteLanHost.unwrap(name)?.hostAddress)
    }

    @Test
    fun leavesPublicAddressesAndNamesAlone() {
        assertEquals("8.8.8.8", RemoteLanHost.wrap("8.8.8.8"))
        assertEquals("my-pc.local", RemoteLanHost.wrap("my-pc.local"))
        assertEquals("2001:db8::1", RemoteLanHost.wrap("2001:db8::1"))
    }

    @Test
    fun neverUnwrapsPublicOrMalformedNames() {
        assertNull(RemoteLanHost.unwrap("8-8-8-8.lan.inami.internal"))
        assertNull(RemoteLanHost.unwrap("192-168-2-19.lan.inami.internal.evil.com"))
        assertNull(RemoteLanHost.unwrap("a.192-168-2-19.lan.inami.internal"))
        assertNull(RemoteLanHost.unwrap("192-168-2-256.lan.inami.internal"))
        assertNull(RemoteLanHost.unwrap("192-168-2.lan.inami.internal"))
        assertNull(RemoteLanHost.unwrap("lan.inami.internal"))
        assertNull(RemoteLanHost.unwrap("inami.app"))
    }
}
