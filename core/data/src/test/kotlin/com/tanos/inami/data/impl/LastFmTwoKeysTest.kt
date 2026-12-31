package com.tanos.inami.data.impl

import com.tanos.inami.data.AdaptiveRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.model.AdaptiveState
import com.tanos.inami.model.LastFmKeyCheck
import com.tanos.inami.model.LastFmKeyPlacement
import com.tanos.inami.model.LastFmKeyProblem
import com.tanos.inami.model.LastFmKeySlot
import com.tanos.inami.network.lastfm.LastFmCredentials
import com.tanos.inami.network.lastfm.LastFmGuard
import com.tanos.inami.network.lastfm.LastFmKeyRouter
import com.tanos.inami.network.lastfm.LastFmKeyStore
import com.tanos.inami.network.lastfm.LastFmKeyValidator
import com.tanos.inami.network.lastfm.LastFmStoredKeys
import com.tanos.inami.network.lastfm.MutableLastFmConfigProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LastFmTwoKeysTest {
    private val adapting = MutableStateFlow(AdaptiveState(enabled = true))
    private val adaptive = mockk<AdaptiveRepository> {
        every { state } returns adapting
        coEvery { setEnabled(any()) } answers { adapting.value = adapting.value.copy(enabled = firstArg()) }
    }
    private var stored = LastFmStoredKeys()
    private val keyStore = mockk<LastFmKeyStore> {
        every { read() } answers { stored }
        every { save(any()) } answers {
            stored = firstArg()
            true
        }
    }
    private val config = MutableLastFmConfigProvider("shared", "secret", keyStore)
    private val guard = LastFmGuard(RuntimeEnvironment.getApplication()) { adaptive }
    private val router = LastFmKeyRouter(config, guard)
    private val lastFm = mockk<LastFmRepository>(relaxed = true) {
        coEvery { signOut() } answers {
            config.updateSessionKey(null)
            config.signInWith(LastFmKeySlot.MAIN)
        }
    }
    private val validator = mockk<LastFmKeyValidator>()

    private fun TestScope.repository() = LastFmAccessRepositoryImpl(
        config, guard, router, validator, adaptive, lastFm, mockk(relaxed = true), backgroundScope, UnconfinedTestDispatcher(testScheduler),
    )

    private fun answer(scrobblesOnly: Boolean) = coEvery { validator.check(any()) } returns LastFmKeyCheck.Saved(scrobblesOnly)

    private fun signedInWithLimitedSharedKey() {
        config.updateSessionKey("session")
        guard.recordReads(allowed = false, LastFmKeySlot.MAIN)
    }

    @Test
    fun `an added key with Pro reads while the shared one keeps the sign-in`() = runTest {
        signedInWithLimitedSharedKey()
        answer(scrobblesOnly = false)
        val repository = repository()
        repository.useOwnKey("own", "s", LastFmKeyPlacement.ADD)

        coVerify(exactly = 0) { lastFm.signOut() }
        runCurrent()
        coVerify { lastFm.refreshProfile() }
        assertEquals(LastFmKeySlot.ADDED, router.slotFor("user.getInfo"))
        listOf("track.scrobble", "track.love", "auth.getSession").forEach { assertEquals(it, LastFmKeySlot.MAIN, router.slotFor(it)) }
        assertEquals("session", config.current(LastFmKeySlot.MAIN).sessionKey)
        assertNull("a session is refused with another key", config.current(LastFmKeySlot.ADDED).sessionKey)
        val access = repository.changes.first()
        assertFalse(access.scrobblesOnly)
        assertTrue("loves go through the key that signed in", access.lovesRefused)
    }

    @Test
    fun `without adapting the added key waits, and turning it on loads what opened up`() = runTest {
        adapting.value = AdaptiveState(enabled = false)
        signedInWithLimitedSharedKey()
        answer(scrobblesOnly = false)
        val repository = repository()
        repository.useOwnKey("own", "s", LastFmKeyPlacement.ADD)
        assertEquals(LastFmKeySlot.MAIN, router.slotFor("user.getInfo"))
        runCurrent()
        coVerify(exactly = 0) { lastFm.refreshProfile() }

        repository.startAdapting()
        assertEquals(LastFmKeySlot.ADDED, router.slotFor("user.getInfo"))
        runCurrent()
        coVerify { lastFm.refreshProfile() }
    }

    @Test
    fun `replacing the key that signed in signs out, and the added key stays`() = runTest {
        config.updateSessionKey("session")
        answer(scrobblesOnly = true)
        val repository = repository()
        repository.useOwnKey("second", "s", LastFmKeyPlacement.ADD)
        coVerify(exactly = 0) { lastFm.signOut() }
        repository.useOwnKey("own", "s", LastFmKeyPlacement.REPLACE)
        coVerify(exactly = 1) { lastFm.signOut() }
        assertEquals(LastFmStoredKeys(LastFmCredentials("own", "s"), LastFmCredentials("second", "s")), stored)
    }

    @Test
    fun `signing in uses the key that can love songs, and removing it signs out`() = runTest {
        guard.recordReads(allowed = false, LastFmKeySlot.MAIN)
        answer(scrobblesOnly = false)
        val repository = repository()
        repository.useOwnKey("own", "s", LastFmKeyPlacement.ADD)
        assertEquals(LastFmKeySlot.ADDED, router.slotFor("auth.getToken"))
        assertEquals("the approval page needs the same key", "own", config.current().apiKey)
        config.updateSessionKey("session")
        assertEquals(LastFmKeySlot.ADDED, router.slotFor("track.love"))

        repository.removeAddedKey()
        coVerify(exactly = 1) { lastFm.signOut() }
        assertEquals("shared", config.current().apiKey)
    }

    @Test
    fun `a refused added key hands its reads back without pausing Last fm`() = runTest {
        answer(scrobblesOnly = false)
        val repository = repository()
        repository.useOwnKey("own", "s", LastFmKeyPlacement.ADD)
        guard.recordFailure(26, null, null, LastFmKeySlot.ADDED, router.hasSpare(LastFmKeySlot.ADDED, "user.getInfo"))
        assertEquals(LastFmKeySlot.MAIN, router.slotFor("user.getInfo"))
        val access = repository.changes.first()
        assertEquals(LastFmKeyProblem.SUSPENDED, access.addedKeyProblem)
        assertNull(access.keyProblem)
        assertEquals(0, access.recentFailures)
    }

    @Test
    fun `a key without its secret reads, and signing in stays with the shared key`() = runTest {
        guard.recordReads(allowed = false, LastFmKeySlot.MAIN)
        answer(scrobblesOnly = false)
        val repository = repository()
        assertEquals(LastFmKeyCheck.Saved(scrobblesOnly = false), repository.useOwnKey("own", "", LastFmKeyPlacement.ADD))
        assertEquals(LastFmKeySlot.ADDED, router.slotFor("user.getInfo"))
        assertEquals(LastFmKeySlot.MAIN, router.slotFor("auth.getToken"))
        assertEquals("shared", config.current().apiKey)
        val access = repository.changes.first()
        assertTrue(access.addedKeyReadsOnly)
        assertFalse(access.scrobblesOnly)
        assertNull(access.keyProblem)
    }

    @Test
    fun `the main key isn't replaced by one that can't sign in`() = runTest {
        answer(scrobblesOnly = false)
        assertTrue(repository().useOwnKey("own", "", LastFmKeyPlacement.REPLACE) is LastFmKeyCheck.Failed)
        assertEquals(LastFmStoredKeys(), stored)
    }

    @Test
    fun `the key in use can't be added a second time`() = runTest {
        answer(scrobblesOnly = false)
        assertTrue(repository().useOwnKey("SHARED", "s", LastFmKeyPlacement.ADD) is LastFmKeyCheck.Failed)
        assertNull(stored.added)
    }
}
