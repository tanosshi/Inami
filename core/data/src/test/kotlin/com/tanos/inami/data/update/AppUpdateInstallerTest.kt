package com.tanos.inami.data.update

import android.app.Application
import android.content.Context
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.AppUpdateFile
import com.tanos.inami.data.news.InstalledRelease
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppUpdateInstallerTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob())
    private val folder get() = File(context.cacheDir, "app-update").apply { mkdirs() }
    private val answer = CountDownLatch(1)
    private val update = AppUpdateCheck.Available("2027.1", "https://example.org", file = AppUpdateFile("https://example.org/a.apk", 4))

    private fun installer() = AppUpdateInstallerImpl(
        context = context,
        installed = mockk<InstalledRelease> { every { version } returns "2026.12" },
        okHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
            answer.await()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
                .body("nope".toResponseBody()).build()
        }.build(),
        scope = scope,
        ioDispatcher = Dispatchers.IO,
    )

    @After
    fun stop() {
        answer.countDown()
        scope.cancel()
    }

    private suspend fun AppUpdateInstallerImpl.await(what: (UpdateInstall) -> Boolean) = withTimeout(10_000) { state.first(what) }

    @Test
    fun `a file that is no app is refused and thrown away`() = runBlocking {
        answer.countDown()
        val installer = installer().apply { install(update) }
        val failed = installer.await { it is UpdateInstall.Failed } as UpdateInstall.Failed
        assertEquals(UpdatePackage.DAMAGED, failed.message)
        assertFalse(File(folder, "2027.1.apk").exists())
    }

    @Test
    fun `cancelling frees the way for another try`() = runBlocking {
        val installer = installer().apply { install(update) }
        assertTrue(installer.state.value.isBusy)
        installer.cancel()
        assertEquals(UpdateInstall.Idle, installer.state.value)
        answer.countDown()
        installer.install(update)
        assertTrue(installer.await { !it.isBusy } is UpdateInstall.Failed)
    }

    @Test
    fun `the file of the installed version is cleaned up, a newer one stays`() = runBlocking {
        val old = File(folder, "2026.12.apk").apply { writeText("old") }
        val next = File(folder, "2027.1.apk.part").apply { writeText("ne") }
        installer()
        withTimeout(10_000) { while (old.exists()) kotlinx.coroutines.delay(10) }
        assertTrue(next.exists())
    }
}
