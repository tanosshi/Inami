package com.tanos.inami.data

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SongSource
import java.lang.reflect.Proxy
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class DesktopResolutionRaceTest {
    @Test fun `late resolution of a repeated selection cannot overwrite its newer generation`() = runBlocking {
        val requests = LinkedBlockingQueue<Pair<RemoteTrack, Continuation<Result<MediaItemSpec>>>>()
        val streaming = Proxy.newProxyInstance(StreamingService::class.java.classLoader, arrayOf(StreamingService::class.java)) { _, method, args ->
            if (method.name.startsWith("resolve")) {
                @Suppress("UNCHECKED_CAST")
                requests.put(args[0] as RemoteTrack to (args.last() as Continuation<Result<MediaItemSpec>>))
                COROUTINE_SUSPENDED
            } else error("Unexpected method ${method.name}")
        } as StreamingService
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val player = DesktopPlaybackController(streamingService = streaming, scope = scope)
        val source = MediaItemSpec("A", "https://soundcloud.com/test/a", "A", "Test", source = SongSource.STREAM, sourceUrl = "https://soundcloud.com/test/a", sourceBackend = "SOUNDCLOUD")
        try {
            player.setPendingStreamQueue(listOf(source), 0)
            val first = requests.poll(5, TimeUnit.SECONDS) ?: error("First resolution did not start")
            player.setPendingStreamQueue(listOf(source.copy(id = "B", title = "B")), 0)
            val second = requests.poll(5, TimeUnit.SECONDS) ?: error("Second resolution did not start")
            player.setPendingStreamQueue(listOf(source), 0)
            val third = requests.poll(5, TimeUnit.SECONDS) ?: error("Third resolution did not start")
            player.pause()
            third.second.resume(Result.success(source.copy(uri = "https://cdn.test/current")))
            withTimeout(5_000) { while (player.state.value.currentSong?.sourceUri != "https://cdn.test/current") delay(10) }
            first.second.resume(Result.success(source.copy(uri = "https://cdn.test/obsolete")))
            second.second.resume(Result.failure(IllegalStateException("obsolete failure")))
            delay(100)
            assertEquals("https://cdn.test/current", player.state.value.currentSong?.sourceUri)
            assertFalse(player.state.value.isPlaying)
            assertFalse(player.state.value.isBuffering)
            assertNull(player.state.value.playbackError)
        } finally { player.release(); scope.cancel() }
    }
}
