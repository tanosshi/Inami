package com.tanos.inami.provider.youtube.network.ytdlp

import com.tanos.inami.provider.youtube.network.recovery.YouTubeTrial
import io.mockk.coEvery
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class YtDlpCopiesTest {
    private val store = YtDlpBinaryStore(RuntimeEnvironment.getApplication())
    private var playable = emptySet<String>()
    private val trial = mockk<YouTubeTrial> { coEvery { toolWorks() } answers { store.binary.readText() in playable } }
    private val copies = YtDlpCopies(store, trial)
    private val old = YtDlpCopy("2026.01.01", user = false)
    private val new = YtDlpCopy("2026.02.02", user = true, automatic = true)

    @Before
    fun setUp() {
        store.binary.parentFile?.mkdirs()
        store.binary.writeText("old")
        store.record(old.version, old.user)
    }

    @Test
    fun `the old copy comes back when only it plays songs`() {
        playable = setOf("old")
        assertFalse(update())
        assertInUse("old", old)
        assertEquals(new.version, store.turnedDownVersion)
    }

    @Test
    fun `a new copy that plays songs stays`() {
        playable = setOf("old", "new")
        assertTrue(update())
        assertInUse("new", new)
    }

    @Test
    fun `the new copy stays when neither plays songs`() {
        assertTrue(update())
        assertInUse("new", new)
        assertNull(store.turnedDownVersion)
    }

    @Test
    fun `a new copy that doesn't start is replaced at once`() {
        assertTrue(runCatching { update(reported = null) }.exceptionOrNull() is IOException)
        assertInUse("old", old)
    }

    private fun update(reported: String? = new.version): Boolean = runBlocking {
        val download = File(store.binary.parentFile, "download").apply { writeText("new") }
        val before = copies.current
        copies.install(download, new) { reported }
        copies.keepTheOneThatPlays(before, new)
    }

    private fun assertInUse(content: String, copy: YtDlpCopy) {
        assertEquals(content, store.binary.readText())
        assertEquals(copy, copies.current)
        assertEquals(listOf(store.binary.name), store.binary.parentFile?.list()?.toList())
    }
}
