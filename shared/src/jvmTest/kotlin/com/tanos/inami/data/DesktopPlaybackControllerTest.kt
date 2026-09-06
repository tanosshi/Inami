package com.tanos.inami.data

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RepeatMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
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
                withTimeout(10_000) { controller.state.filter { it.isPlaying }.first() }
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
