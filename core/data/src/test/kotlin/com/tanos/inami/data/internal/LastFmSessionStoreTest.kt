package com.tanos.inami.data.internal

import android.app.Application
import android.content.Context
import io.mockk.confirmVerified
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LastFmSessionStoreTest {

    @Test
    fun `creating the store opens no files`() {
        val context = mockk<Context>()

        LastFmSessionStore(context)

        confirmVerified(context)
    }

    @Test
    fun `scrobbles queued by an old version survive signing out first`() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("lastfm_fallback", Context.MODE_PRIVATE).edit()
            .putString("pending_scrobbles", """[{"artist":"A","track":"T","timestampSec":10}]""")
            .commit()
        val store = LastFmSessionStore(context)

        store.clear()

        assertEquals(listOf("T"), store.pendingFor("someone").map { it.scrobble.track })
    }
}
