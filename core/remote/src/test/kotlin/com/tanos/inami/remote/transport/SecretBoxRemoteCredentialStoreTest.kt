package com.tanos.inami.remote.transport

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SecretBoxRemoteCredentialStoreTest {
    private val entries = linkedMapOf<String, String>()
    private val box = object : RemoteSecretBox {
        override fun get(key: String) = entries[key]
        override fun put(key: String, value: String) { entries[key] = value }
        override fun remove(key: String) { entries.remove(key) }
    }
    private val store = SecretBoxRemoteCredentialStore(box)

    @Test fun tokensAreKeptUnderHashedKeysAndRemovedWithTheDevice() = runBlocking<Unit> {
        store.save(RemoteCredential("galaxy-s24", "t".repeat(43)))
        assertEquals(RemoteCredential("galaxy-s24", "t".repeat(43)), store.load("galaxy-s24"))
        assertNull(store.load("other"))
        // The box never names the device.
        assertTrue(entries.keys.none { "galaxy" in it })
        assertEquals(64, entries.keys.single().removePrefix("remote.token.").length)

        store.delete("galaxy-s24")
        assertNull(store.load("galaxy-s24"))
        assertTrue(entries.isEmpty())
    }
}
