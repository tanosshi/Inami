package com.tanos.inami.data

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RepeatMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.net.InetSocketAddress
import com.sun.net.httpserver.HttpServer
import com.tanos.inami.model.SongSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

class DesktopPlaybackControllerTest {
    private lateinit var controller: DesktopPlaybackController
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Before
    fun createController() {
        packagedVlcDirectory()?.let { System.setProperty("inami.vlc.dir", it.toString()) }
        controller = DesktopPlaybackController(scope = scope)
        assumeTrue("VLC 3.x is required for the Windows playback integration test", controller.engineAvailable)
    }

    @After
    fun releaseController() {
        if (::controller.isInitialized) controller.release()
        scope.cancel()
        System.clearProperty("inami.vlc.dir")
    }

    @Test
    fun `vlc plays seeks and advances a local wav queue`() {
        val directory = Files.createTempDirectory("inami-vlc-")
        val audio = directory.resolve("tone.wav")
        Files.write(audio, pcmWave(durationSeconds = 2))
        val queue = listOf("First", "Second").mapIndexed { index, title ->
            MediaItemSpec(
                id = (index + 1).toString(),
                uri = audio.toUri().toString(),
                title = title,
                artist = "Inami",
                durationMs = 2_000,
            )
        }

        try {
            controller.setQueue(queue, 0)
            controller.setRepeatMode(RepeatMode.ALL)
            controller.play()

            runBlocking {
                val started = try {
                    withTimeout(30_000) { controller.state.filter { it.isPlaying || it.playbackError != null }.first() }
                } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
                    throw AssertionError("Playback did not start: ${controller.state.value}", error)
                }
                assertTrue("Playback failed: ${started.playbackError}", started.isPlaying)
                controller.seekTo(500)
                assertEquals(500L, controller.positionState.value.positionMs)
                controller.skipToNext()
                withTimeout(10_000) { controller.state.filter { it.currentIndex == 1 }.first() }
            }

            assertEquals("Second", controller.state.value.currentSong?.title)
            assertEquals(2, controller.state.value.queue.size)
            assertTrue(controller.state.value.playbackError == null)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `rapid local and HTTP switching remains responsive and resumes after pause`() = runBlocking {
        val directory = Files.createTempDirectory("inami-switch-")
        val audio = directory.resolve("silence.wav")
        val bytes = pcmWave(30).also { it.fill(0, 44) }
        Files.write(audio, bytes)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/audio.wav") { exchange ->
            try {
                exchange.responseHeaders.add("Content-Type", "audio/wav")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            } catch (_: java.io.IOException) {
                // Replaced sessions close their HTTP connection before the response finishes.
            } finally { exchange.close() }
        }
        server.start()
        val local = MediaItemSpec("1", audio.toUri().toString(), "Local", "Test", durationMs = 30_000)
        val remoteUrl = "http://127.0.0.1:${server.address.port}/audio.wav"
        val remote = local.copy(id = "2", title = "HTTP", uri = remoteUrl, sourceUrl = remoteUrl, source = SongSource.STREAM)
        var slowestCallMs = 0L
        try {
            controller.setPendingStreamQueue(listOf(local), 0)
            withTimeout(30_000) { controller.state.first { it.isPlaying || it.playbackError != null } }
            assertNull(controller.state.value.playbackError)
            // Keep the original native listener to deliver callbacks after a later selection.
            val bindingsField = controller.javaClass.getDeclaredField("bindings").apply { isAccessible = true }
            val binding = (bindingsField.get(controller) as Map<*, *>).entries.single()
            val originalPlayer = binding.key as uk.co.caprica.vlcj.player.base.MediaPlayer
            val listenerField = binding.value!!.javaClass.getDeclaredField("listener").apply { isAccessible = true }
            val originalListener = listenerField.get(binding.value) as uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
            repeat(100) { index ->
                val started = System.nanoTime()
                controller.setPendingStreamQueue(listOf(if (index % 2 == 0) remote else local), 0)
                if (index % 5 == 0) { controller.pause(); controller.play() }
                slowestCallMs = maxOf(slowestCallMs, (System.nanoTime() - started) / 1_000_000)
                delay(35)
            }
            controller.setPendingStreamQueue(listOf(local), 0)
            withTimeout(15_000) { controller.state.first { it.isPlaying && it.currentSong?.id == 1L } }
            withTimeout(5_000) { controller.positionState.first { it.positionMs > 250 } }
            controller.pause()
            delay(500)
            assertFalse(controller.state.value.isPlaying)
            val pausedAt = controller.positionState.value.positionMs
            originalListener.playing(originalPlayer)
            originalListener.error(originalPlayer)
            originalListener.finished(originalPlayer)
            originalListener.timeChanged(originalPlayer, 29_000)
            originalListener.lengthChanged(originalPlayer, 99_000)
            delay(500)
            assertFalse(controller.state.value.isPlaying)
            assertNull(controller.state.value.playbackError)
            assertEquals(30_000L, controller.state.value.durationMs)
            assertTrue(controller.positionState.value.positionMs <= pausedAt + 100)
            controller.play()
            withTimeout(5_000) { controller.positionState.first { it.positionMs > pausedAt + 250 } }
            assertTrue(controller.state.value.isPlaying)
            assertNull(controller.state.value.playbackError)
            assertTrue("Slowest caller operation was ${slowestCallMs}ms", slowestCallMs < 250)
            println("100 local/HTTP switches passed; slowest caller operation=${slowestCallMs}ms")
            controller.removeRecycledSongs(setOf(1))
            delay(300)
            assertFalse(controller.state.value.isPlaying)
            assertNull(controller.state.value.currentSong)
            assertEquals(0, controller.state.value.queue.size)
        } finally {
            controller.release()
            server.stop(0)
            delay(200)
            directory.toFile().deleteRecursively()
        }
    }
}

private fun packagedVlcDirectory(): java.nio.file.Path? {
    val workingDirectory = java.nio.file.Path.of(System.getProperty("user.dir"))
    return sequenceOf(workingDirectory, workingDirectory.parent)
        .filterNotNull()
        .map { it.resolve("desktopApp/build/compose/tmp/prepareAppResources/vlc") }
        .firstOrNull { Files.isRegularFile(it.resolve("libvlc.dll")) }
}

private fun pcmWave(durationSeconds: Int, sampleRate: Int = 44_100): ByteArray {
    val samples = sampleRate * durationSeconds
    val dataSize = samples * Short.SIZE_BYTES
    return ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".encodeToByteArray())
        putInt(36 + dataSize)
        put("WAVEfmt ".encodeToByteArray())
        putInt(16)
        putShort(1)
        putShort(1)
        putInt(sampleRate)
        putInt(sampleRate * Short.SIZE_BYTES)
        putShort(Short.SIZE_BYTES.toShort())
        putShort(16)
        put("data".encodeToByteArray())
        putInt(dataSize)
        repeat(samples) { index ->
            val sample = (kotlin.math.sin(2.0 * Math.PI * 440.0 * index / sampleRate) * 4_000).toInt().toShort()
            putShort(sample)
        }
    }.array()
}
