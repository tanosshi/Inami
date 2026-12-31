package com.tanos.inami.provider.soulseek.data.impl

import android.app.Application
import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.provider.soulseek.data.internal.SoulseekCredentialStore
import com.tanos.inami.provider.soulseek.network.SoulseekClient
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekLoginException
import com.tanos.inami.provider.soulseek.share.SoulseekGate
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SoulseekRepositoryImplTest {
    private val context = RuntimeEnvironment.getApplication()
    private val client = mockk<SoulseekClient>(relaxed = true)
    private val store = mockk<SoulseekCredentialStore>(relaxed = true)
    private val gate = mockk<SoulseekGate> { every { login() } returns SoulseekCredentialStore.Credentials("me", "test") }
    private val repository = SoulseekRepositoryImpl(
        context, client, store, mockk(relaxed = true), mockk(relaxed = true),
        mockk(relaxed = true) { coEvery { cleanedCopy(any(), any()) } answers { firstArg<File>().copyTo(File(secondArg<File>(), "copy")) } },
        Dispatchers.IO, gate, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
    )

    @Test
    fun `a full server doesn't cost the saved login`() = runBlocking {
        coEvery { client.warmUp(any(), any()) } throws SoulseekLoginException("SVRFULL")
        assertTrue(runCatching { repository.warmUp() }.isFailure)
        verify(exactly = 0) { store.clear() }
    }

    @Test
    fun `a wrong password signs out`() = runBlocking {
        coEvery { client.warmUp(any(), any()) } throws SoulseekLoginException("INVALIDPASS")
        assertTrue(runCatching { repository.warmUp() }.isFailure)
        verify(exactly = 1) { store.clear() }
    }

    @Test
    fun `different songs with one name both stay whole`() = runBlocking {
        coEvery { client.download(any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            val text = arg<SoulseekSearchItem>(2).username
            val target = arg<File>(3)
            target.appendText(text)
            Thread.sleep(50)
            target.appendText(text)
            SoulseekDownloadResult(ok = true, localFile = target.path, receivedBytes = 1, message = null)
        }

        val saved = listOf("one", "two").map { async(Dispatchers.IO) { repository.download(item(it), null).localFile!! } }.awaitAll()

        assertEquals(listOf("oneone", "twotwo"), saved.map { File(it).readText() })
        assertTrue(File(context.cacheDir, "soulseek").list().orEmpty().isEmpty())
    }

    @Test
    fun `saving a streamed song twice keeps one copy and never another song's`() = runBlocking {
        val stream = File(context.cacheDir, "live").apply { writeText("first") }
        val first = repository.saveStreamedFile(item("one"), stream, null)
        assertEquals(first, repository.saveStreamedFile(item("one"), stream, null))

        stream.writeText("other")
        val other = repository.saveStreamedFile(item("two"), stream, null)

        assertEquals("first", File(first!!).readText())
        assertEquals("other", File(other!!).readText())
        assertEquals("01 - Intro (2).flac", File(other).name)
    }

    private fun item(user: String) = mockk<SoulseekSearchItem>(relaxed = true) {
        every { username } returns user
        every { fileName } returns "Music\\$user\\01 - Intro.flac"
    }
}
