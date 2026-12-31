package com.tanos.inami.provider.youtube.network.recovery

import android.content.Context
import com.tanos.inami.provider.youtube.network.newpipe.BUNDLED_RECIPE
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class YouTubeClientMemoryTest {
    private var nowMs = 1_000_000_000L
    private val clients = BUNDLED_RECIPE.clients
    private val first = clients[0]
    private val second = clients[1]

    @Test
    fun `a refused client goes last, survives a restart and returns after its rest`() {
        memory().served(second, refused = listOf(first))
        assertEquals(clients.drop(1) + first, memory().order(clients))

        nowMs += 6 * MINUTE_MS
        assertEquals(clients, memory().order(clients))
    }

    @Test
    fun `each refusal makes the rest longer and one success ends it`() {
        repeat(3) { memory().refuse(first) }
        nowMs += 30 * MINUTE_MS
        assertEquals(first, memory().order(clients).last())

        memory().served(first, refused = emptyList())
        assertEquals(clients, memory().order(clients))
    }

    private fun memory() = YouTubeClientMemory(
        RuntimeEnvironment.getApplication().getSharedPreferences("memory-test", Context.MODE_PRIVATE),
    ) { nowMs }

    private companion object {
        const val MINUTE_MS = 60_000L
    }
}
