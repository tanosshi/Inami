package com.tanos.inami.remote.discovery

import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class DesktopRemoteDiscoveryTest {
    private val nicA = InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 2))
    private val nicB = InetAddress.getByAddress(byteArrayOf(10, 0, 0, 2))

    private class Browser(val listener: MdnsListener) : AutoCloseable {
        val closes = AtomicInteger()
        override fun close() { closes.incrementAndGet() }
    }

    private class Factory : MdnsBrowserFactory {
        val opened = CopyOnWriteArrayList<Browser>()
        override fun open(address: InetAddress, listener: MdnsListener): AutoCloseable =
            Browser(listener).also { opened += it }
    }

    private fun record(
        id: String = "phone-id",
        host: String = "192.168.1.10",
        name: String = "Phone",
        properties: Map<String, String> = mapOf("id" to id, "name" to name, "version" to "1", "pairingRequired" to "true"),
    ) = MdnsRecord(name, listOf(host), 3001, properties)

    private suspend fun eventually(condition: () -> Boolean) = withTimeout(5_000) {
        while (!condition()) delay(5)
    }

    @Test fun announcementsSayWhichKindOfDeviceItIsWithOlderHostsBeingPhones() {
        fun platform(value: String?) = RemoteMdns.parse(record(properties = buildMap {
            put("id", "host-id"); put("name", "Host")
            value?.let { put("platform", it) }
        }))?.platform
        assertEquals("WINDOWS", platform("WINDOWS"))
        assertEquals("ANDROID", platform("ANDROID"))
        assertEquals("ANDROID", platform(null))
        assertEquals("ANDROID", platform("TOASTER"))
    }

    @Test fun startsOnlyOnRequestAndStopsIdempotently() = runBlocking<Unit> {
        val factory = Factory()
        val enumerations = AtomicInteger()
        val discovery = DesktopRemoteDiscovery({ enumerations.incrementAndGet(); listOf(nicA) }, factory, Dispatchers.IO)
        try {
            assertEquals(0, enumerations.get())
            assertTrue(factory.opened.isEmpty())
            discovery.stop()
            discovery.start()
            discovery.start()
            eventually { factory.opened.size == 1 }
            val browser = factory.opened.single()
            browser.listener.resolved(record())
            assertEquals("phone-id", discovery.nearby.value.single().id)
            assertEquals(1, enumerations.get())
            discovery.stop()
            discovery.stop()
            assertTrue(discovery.nearby.value.isEmpty())
            eventually { browser.closes.get() == 1 }
            browser.listener.resolved(record())
            assertTrue(discovery.nearby.value.isEmpty())
            discovery.start()
            eventually { factory.opened.size == 2 }
            discovery.close()
            discovery.close()
            eventually { factory.opened.all { it.closes.get() == 1 } }
            discovery.start()
            assertEquals(2, factory.opened.size)
        } finally { discovery.close() }
    }

    @Test fun lateCreationAndCallbacksCannotReviveAnOldScan() = runBlocking<Unit> {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val opened = CopyOnWriteArrayList<Browser>()
        val factory = MdnsBrowserFactory { _, listener ->
            val browser = Browser(listener)
            opened += browser
            if (opened.size == 1) {
                entered.countDown()
                check(release.await(5, TimeUnit.SECONDS))
            }
            browser
        }
        val discovery = DesktopRemoteDiscovery({ listOf(nicA) }, factory, Dispatchers.IO)
        try {
            discovery.start()
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            discovery.stop()
            opened[0].listener.resolved(record())
            assertTrue(discovery.nearby.value.isEmpty())
            discovery.start()
            release.countDown()
            eventually { opened.size == 2 && opened[0].closes.get() == 1 }
            opened[1].listener.resolved(record(id = "new-device"))
            opened[0].listener.resolved(record(id = "stale-device"))
            opened[0].listener.removed("Phone")
            assertEquals("new-device", discovery.nearby.value.single().id)
            discovery.close()
            eventually { opened.all { it.closes.get() == 1 } }
        } finally {
            release.countDown()
            discovery.close()
        }
    }

    @Test fun deduplicatesDeviceIdsAndKeepsAnotherInterfaceOnRemoval() = runBlocking<Unit> {
        val factory = Factory()
        val discovery = DesktopRemoteDiscovery({ listOf(nicA, nicB) }, factory, Dispatchers.IO)
        try {
            discovery.start()
            eventually { factory.opened.size == 2 }
            val a = factory.opened[0].listener
            val b = factory.opened[1].listener
            a.resolved(record())
            b.resolved(record(host = "10.0.0.10"))
            assertEquals(1, discovery.nearby.value.size)
            a.resolved(record(host = "192.168.1.11"))
            assertEquals("192.168.1.11", discovery.nearby.value.single().target.host)
            a.removed("PHONE")
            assertEquals("10.0.0.10", discovery.nearby.value.single().target.host)
            b.removed("Phone")
            assertTrue(discovery.nearby.value.isEmpty())
        } finally {
            discovery.close()
            eventually { factory.opened.all { it.closes.get() == 1 } }
        }
    }

    @Test fun rejectsMalformedKnownFieldsAndIgnoresUnknownTxt() {
        val valid = record()
        assertEquals("phone-id", DesktopRemoteDiscovery.parse(valid)?.id)
        assertEquals(3001, DesktopRemoteDiscovery.parse(valid)?.target?.port)
        assertNull(DesktopRemoteDiscovery.parse(valid.copy(port = 0)))
        assertNull(DesktopRemoteDiscovery.parse(valid.copy(addresses = listOf("https://evil.invalid/path"))))
        assertNull(DesktopRemoteDiscovery.parse(valid.copy(addresses = listOf("127.0.0.1", "224.0.0.1", "0.0.0.0"))))
        for ((key, value) in listOf("id" to "bad id", "id" to "x".repeat(129),
            "name" to "x".repeat(181), "name" to "bad\nname", "version" to "one",
            "version" to "0", "pairingRequired" to "yes", "pairingRequired" to "x".repeat(900))) {
            assertNull(key, DesktopRemoteDiscovery.parse(valid.copy(properties = valid.properties + (key to value))))
        }
        assertNotNull(DesktopRemoteDiscovery.parse(valid.copy(properties = valid.properties + ("ignored" to "x".repeat(10_000)))))
        val unknownVersion = DesktopRemoteDiscovery.parse(valid.copy(properties = valid.properties - "version"))
        assertNull(unknownVersion?.protocolVersion)
        assertEquals(999, DesktopRemoteDiscovery.parse(valid.copy(properties = valid.properties + ("version" to "999")))?.protocolVersion)
        assertFalse(DesktopRemoteDiscovery.parse(valid.copy(properties = valid.properties + ("pairingRequired" to "false")))!!.pairingRequired)
        assertTrue(DesktopRemoteDiscovery.parse(valid.copy(properties = valid.properties - "pairingRequired"))!!.pairingRequired)
    }

    @Test fun discoveredEndpointsNeverLeavePrivateOrLinkLocalNetworks() {
        val public = record(host = "8.8.8.8")
        assertNull(DesktopRemoteDiscovery.parse(public))
        val mixed = public.copy(addresses = listOf("8.8.8.8", "172.20.1.40"))
        assertEquals("172.20.1.40", DesktopRemoteDiscovery.parse(mixed)?.target?.host)
        assertEquals("169.254.10.20", DesktopRemoteDiscovery.parse(record(host = "169.254.10.20"))?.target?.host)
        assertNull(DesktopRemoteDiscovery.parse(record(host = "172.32.0.1")))
        assertNull(DesktopRemoteDiscovery.parse(record(host = "192.169.0.1")))
        assertNull(DesktopRemoteDiscovery.parse(record(host = "100.64.0.1")))
    }
    @Test fun boundsAdvertisementsAndRemovesInvalidReplacement() = runBlocking<Unit> {
        val factory = Factory()
        val discovery = DesktopRemoteDiscovery({ listOf(nicA) }, factory, Dispatchers.IO)
        try {
            discovery.start()
            eventually { factory.opened.size == 1 }
            val listener = factory.opened.single().listener
            repeat(300) { index -> listener.resolved(record(id = "device-" + index, name = "Phone-" + index)) }
            assertEquals(DesktopRemoteDiscovery.MAX_RECORDS, discovery.nearby.value.size)
            listener.resolved(record(id = "device-0", name = "Phone-0").copy(port = -1))
            assertEquals(DesktopRemoteDiscovery.MAX_RECORDS - 1, discovery.nearby.value.size)
            assertFalse(discovery.nearby.value.any { it.id == "device-0" })
        } finally {
            discovery.close()
            eventually { factory.opened.all { it.closes.get() == 1 } }
        }
    }

    @Test fun discoveryFailureDoesNotThrowOrDisableManualTargets() = runBlocking<Unit> {
        val attempts = AtomicInteger()
        val discovery = DesktopRemoteDiscovery({ listOf(nicA) }, MdnsBrowserFactory { _, _ ->
            attempts.incrementAndGet()
            throw java.io.IOException("Private network details must not be displayed")
        }, Dispatchers.IO)
        try {
            discovery.start()
            eventually { discovery.error.value != null }
            assertTrue(discovery.nearby.value.isEmpty())
            assertFalse(discovery.error.value!!.contains("Private network details"))
            // Manual validation/connection is independent of discovery's lifecycle and failure.
            val target = com.tanos.inami.remote.session.RemoteTargetValidator.validate("192.168.1.10", 3001)
            assertTrue(target is com.tanos.inami.remote.session.RemoteTargetValidation.Valid)
            discovery.stop()
            assertNull(discovery.error.value)
            discovery.start()
            eventually { attempts.get() == 2 && discovery.error.value != null }
        } finally { discovery.close() }
    }
}
