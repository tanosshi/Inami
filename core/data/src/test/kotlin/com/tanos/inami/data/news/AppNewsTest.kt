package com.tanos.inami.data.news

import android.app.Application
import android.content.Context
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.AppUpdateRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ReleaseHighlight
import com.tanos.inami.model.ReleaseNotes
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppNewsTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val settings = MutableStateFlow(AppSettings())
    private var time = 100.days.inWholeMilliseconds
    private var code = 2
    private var replaced = true
    private val installed = mockk<InstalledRelease> {
        every { version } answers { "1.$code" }
        every { versionCode } answers { code }
        every { replacedAnOlderOne() } answers { replaced }
        every { notes() } answers { (code downTo 1).map { it to notes("1.$it") } }
    }
    private val updates = mockk<AppUpdateRepository>()

    @Before
    fun clear() {
        context.getSharedPreferences(AppNews.PREFERENCES, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun notes(version: String, important: String? = null) =
        ReleaseNotes(version, important, highlights = listOf(ReleaseHighlight("Something new")))

    private fun TestScope.news() = AppNews(
        context = context,
        installed = installed,
        updates = updates,
        settings = mockk<SettingsRepository> { every { observeSettings() } returns settings },
        scope = backgroundScope,
        ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        now = { time },
    )

    private fun offer(version: String, important: String? = null) =
        AppUpdateCheck.Available(version, "https://example.org", notes(version, important)).also {
            coEvery { updates.checkForUpdate() } returns Result.success(it)
        }

    @Test
    fun `a new phone and a restored one have nothing to catch up on`() = runTest {
        replaced = false
        val news = news()
        assertEquals(emptyList<ReleaseNotes>(), news.unreadNotes())
        code = 3
        replaced = true
        assertEquals(listOf("1.3"), news.unreadNotes().map { it.version })
    }

    @Test
    fun `an update over two versions shows both once, newest first`() = runTest {
        val news = news()
        news.startFresh()
        code = 4
        assertEquals(listOf("1.4", "1.3"), news.unreadNotes().map { it.version })
        news.markNotesRead()
        assertEquals(emptyList<ReleaseNotes>(), news().unreadNotes())
    }

    @Test
    fun `an update from a version that kept no record shows only the newest notes`() = runTest {
        code = 5
        assertEquals(listOf("1.5"), news().unreadNotes().map { it.version })
    }

    @Test
    fun `Inami asks once a day, and not when offline or switched off`() = runTest {
        offer("1.3")
        val news = news()
        settings.value = AppSettings(automaticUpdateCheck = false)
        news.checkQuietly()
        settings.value = AppSettings().let { it.copy(networking = it.networking.copy(offlineMode = true)) }
        news.checkQuietly()
        coVerify(exactly = 0) { updates.checkForUpdate() }
        settings.value = AppSettings()
        news.checkQuietly()
        time += 1.days.inWholeMilliseconds - 1
        news.checkQuietly()
        coVerify(exactly = 1) { updates.checkForUpdate() }
        time += 1
        news.checkQuietly()
        coVerify(exactly = 2) { updates.checkForUpdate() }
    }

    @Test
    fun `a failed look is silent and tried again at the next opening`() = runTest {
        coEvery { updates.checkForUpdate() } returns Result.failure(IOException("No connection"))
        val news = news()
        news.checkQuietly()
        assertNull(news.updateToOffer())
        val update = offer("1.3")
        news.checkQuietly()
        assertEquals(update, news.updateToOffer())
    }

    @Test
    fun `Later asks once more after a week`() = runTest {
        val update = offer("1.3")
        val news = news().apply { check(); markOffered(update) }
        assertNull(news.updateToOffer())
        time += 7.days.inWholeMilliseconds
        assertEquals(update, news.updateToOffer())
        news.markOffered(update)
        time += 30.days.inWholeMilliseconds
        assertNull(news.updateToOffer())
        val next = offer("1.4")
        news.check()
        assertEquals(next, news.updateToOffer())
    }

    @Test
    fun `an important version asks again the next day until it is skipped`() = runTest {
        val update = offer("1.3", important = "Downloads work again")
        val news = news().apply { check() }
        repeat(4) {
            assertEquals(update, news.updateToOffer())
            news.markOffered(update)
            assertNull(news.updateToOffer())
            time += 1.days.inWholeMilliseconds
        }
        news.skip(update)
        assertNull(news.updateToOffer())
    }

    @Test
    fun `a version found earlier is remembered until it is installed`() = runTest {
        val update = offer("1.3")
        news().check()
        assertEquals(update, news().updateToOffer())
        code = 3
        assertNull(news().updateToOffer())
    }

    @Test
    fun `the first minute after setup stays quiet`() = runTest {
        val update = offer("1.3")
        val news = news().apply { startFresh(); check() }
        assertNull(news.updateToOffer())
        time += 1.minutes.inWholeMilliseconds
        assertEquals(update, news.updateToOffer())
    }
}
