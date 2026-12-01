package com.tanos.inami.provider.soulseek.data

import android.util.Log
import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import com.tanos.inami.data.SoulseekRepository

@OptIn(ExperimentalCoroutinesApi::class)
class SoulseekLiveStreamTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.i(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        dir = Files.createTempDirectory("slsk-live").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
        unmockkStatic(Log::class)
    }

    @Test
    fun `alternate overtakes a silent uploader long before its timeout`() = runTest {
        val silent = item("silent", freeSlot = true)
        val fast = item("fast")
        val peers = FakePeers(mapOf("silent" to Behavior.SILENT, "fast" to Behavior.SEND))
        val stream = stream(listOf(silent, fast), pool = listOf(silent, fast), peers)

        stream.run()

        assertEquals(SoulseekStreamStatus.COMPLETED, stream.completion.value?.status)
        assertTrue("hedge must start the alternate within seconds", testScheduler.currentTime < 10_000L)
        assertArrayEquals(expectedBytes(), stream.cacheFile.readBytes())
        assertEquals(SIZE, stream.watermark.value)
    }

    @Test
    fun `dropped transfer resumes from an identical copy at the received offset`() = runTest {
        val dropping = item("dropping", freeSlot = true)
        val backup = item("backup")
        val peers = FakePeers(mapOf("dropping" to Behavior.DROP_HALFWAY, "backup" to Behavior.SEND))
        val stream = stream(listOf(dropping), pool = listOf(dropping, backup), peers)

        stream.run()

        assertEquals(SoulseekStreamStatus.COMPLETED, stream.completion.value?.status)
        assertEquals(listOf(0L, SIZE / 2), peers.offsets)
        assertArrayEquals(expectedBytes(), stream.cacheFile.readBytes())
    }

    @Test
    fun `copy of another size never resumes a dropped transfer`() = runTest {
        val dropping = item("dropping", freeSlot = true)
        val other = item("other", size = SIZE + 1)
        val peers = FakePeers(mapOf("dropping" to Behavior.DROP_HALFWAY, "other" to Behavior.SEND))
        val stream = stream(listOf(dropping), pool = listOf(dropping, other), peers)

        stream.run()

        assertEquals(SoulseekStreamStatus.FAILED, stream.completion.value?.status)
        assertEquals(listOf(0L), peers.offsets)
    }

    @Test
    fun `every uploader refusing ends the stream with the last reason`() = runTest {
        val first = item("first", freeSlot = true)
        val second = item("second")
        val peers = FakePeers(mapOf("first" to Behavior.DENY, "second" to Behavior.DENY))
        val stream = stream(listOf(first, second), pool = listOf(first, second), peers)

        stream.run()

        val completion = stream.completion.value
        assertEquals(SoulseekStreamStatus.FAILED, completion?.status)
        assertEquals("second denied", completion?.message)
    }

    private fun TestScope.stream(
        candidates: List<SoulseekSearchItem>,
        pool: List<SoulseekSearchItem>,
        peers: FakePeers,
    ) = SoulseekLiveStream(
        id = "test",
        candidates = candidates,
        pool = pool,
        destTreeUri = null,
        repository = peers,
        timeSource = testScheduler.timeSource,
    ) { }

    private fun item(username: String, freeSlot: Boolean = false, size: Long = SIZE) = SoulseekSearchItem(
        username = username,
        fileName = "Music\\Artist - Album\\01 - Artist - Song Title.flac",
        sizeBytes = size,
        durationSeconds = 200,
        freeUploadSlot = freeSlot,
    )

    private fun expectedBytes() = ByteArray(SIZE.toInt()) { (it % 251).toByte() }

    private enum class Behavior { SEND, SILENT, DROP_HALFWAY, DENY }

    private inner class FakePeers(private val behaviors: Map<String, Behavior>) : SoulseekRepository {
        val offsets = mutableListOf<Long>()

        override fun savedUsername() = "me"

        override suspend fun login(username: String, password: String) = SoulseekLoginResult(username)

        override suspend fun warmUp() = Unit

        override suspend fun demoSearch(query: String, limit: Int) = SoulseekSearchResult(emptyList())

        override suspend fun download(item: SoulseekSearchItem, destTreeUri: String?) = SoulseekDownloadResult(ok = false)

        override fun streamCacheFile(name: String, item: SoulseekSearchItem) = File(dir, "$name.flac")

        override suspend fun saveStreamedFile(item: SoulseekSearchItem, file: File, destTreeUri: String?): String? = null

        override suspend fun rankMatches(artist: String, title: String, preferLossless: Boolean) =
            SoulseekRanked("", emptyList(), null)

        override suspend fun streamTransfer(
            item: SoulseekSearchItem,
            file: File,
            offset: Long,
            onProgress: (bytes: Long, total: Long) -> Unit,
        ): SoulseekDownloadResult {
            val behavior = behaviors.getValue(item.username)
            if (behavior != Behavior.SILENT && behavior != Behavior.DENY) offsets += offset
            when (behavior) {
                Behavior.SILENT -> awaitCancellation()
                Behavior.DENY -> {
                    delay(300)
                    return SoulseekDownloadResult(ok = false, message = "${item.username} denied")
                }
                else -> Unit
            }
            delay(500)
            val stopAt = if (behavior == Behavior.DROP_HALFWAY) item.sizeBytes / 2 else item.sizeBytes
            if (offset > 0L) RandomAccessFile(file, "rw").use { it.setLength(offset) }
            var position = offset
            FileOutputStream(file, offset > 0L).use { out ->
                while (position < stopAt) {
                    val chunk = minOf(CHUNK, stopAt - position).toInt()
                    out.write(ByteArray(chunk) { ((position + it) % 251).toByte() })
                    out.flush()
                    position += chunk
                    onProgress(position, item.sizeBytes)
                    delay(20)
                }
            }
            return if (position < item.sizeBytes) {
                SoulseekDownloadResult(ok = false, receivedBytes = position, message = "connection reset")
            } else {
                SoulseekDownloadResult(ok = true, localFile = file.absolutePath, receivedBytes = position)
            }
        }
    }

    private companion object {
        const val SIZE = 40_000L
        const val CHUNK = 4_000L
    }
}
