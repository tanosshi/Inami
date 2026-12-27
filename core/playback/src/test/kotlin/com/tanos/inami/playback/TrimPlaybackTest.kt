package com.tanos.inami.playback

import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.test.utils.FakeRenderer
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.test.core.app.ApplicationProvider
import com.tanos.inami.data.SongTrimRepository
import com.tanos.inami.model.SongTrim
import com.tanos.inami.playback.queue.trimmed
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class TrimPlaybackTest {
    private val trims = FakeTrims()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var player: ExoPlayer

    @Before
    fun setUp() {
        val file = silence(seconds = 20)
        player = TestExoPlayerBuilder(ApplicationProvider.getApplicationContext())
            .setRenderers(FakeRenderer(C.TRACK_TYPE_AUDIO))
            .setMediaSourceFactory(TrimmingFactory(trims))
            .build()
        TrimPlayback(player, trims) { null }.start(scope)
        player.setMediaItems(
            (1..3).map { MediaItem.Builder().setMediaId("$it").setUri(Uri.fromFile(file)).build() },
            0,
            C.TIME_UNSET,
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        player.release()
    }

    @Test
    fun `a trimmed song starts and ends at its marks and the next one follows`() {
        trims.put(1L, SongTrim(8_000, 14_000, 20_000))
        trims.put(2L, SongTrim(5_000, 20_000, 20_000))
        trims.saved.value = trims.trims.value
        val starts = mutableListOf<Pair<String, Long>>()
        val ends = mutableListOf<Long>()
        player.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                if (reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) return
                ends += old.positionMs
                starts += new.mediaItem!!.mediaId to new.positionMs
            }
        })
        player.prepare()
        runUntil { player.playbackState == Player.STATE_READY }
        assertEquals(8_000L, player.currentPosition)
        assertEquals(14_000L, player.duration)

        player.play()
        runUntil { player.playbackState == Player.STATE_ENDED }
        assertEquals(listOf("2" to 5_000L, "3" to 0L), starts)
        assertEquals(listOf(14_000L, 20_000L), ends)
    }

    @Test
    fun `a seek to the next song as this one ends is reported again as a repeat`() {
        // The test player's clock runs its threads one after the other, so this needs the real one.
        val live = ExoPlayer.Builder(ApplicationProvider.getApplicationContext()) { _, _, _, _, _ -> arrayOf(FakeRenderer(C.TRACK_TYPE_AUDIO)) }
            .setMediaSourceFactory(TrimmingFactory(trims))
            .build()
        try {
            live.setMediaItems((0 until 3).map(player::getMediaItemAt), 0, 19_800L)
            val transitions = mutableListOf<Pair<String?, Int>>()
            live.prepare()
            live.play()
            pass(live) { live.playbackState == Player.STATE_READY }
            live.addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    transitions += mediaItem?.mediaId to reason
                }
            })
            // The playback thread moves on to song 2 while the main thread hasn't heard of it.
            repeat(60) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(10))
                Thread.sleep(3)
            }
            live.seekTo(1, 3_000)
            pass(live) { transitions.size >= 2 }
            assertEquals(listOf("2" to Player.MEDIA_ITEM_TRANSITION_REASON_SEEK, "2" to Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT), transitions)
            assertTrue(CrossfadeHandoffPolicy.isEchoOfHandoff(handoff = true, toTarget = true, reason = transitions[1].second))
        } finally {
            live.release()
        }
    }

    private fun pass(live: ExoPlayer, condition: () -> Boolean) {
        repeat(800) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            ShadowSystemClock.advanceBy(Duration.ofMillis(5))
            Thread.sleep(2)
        }
        error("Still ${live.playbackState} at ${live.currentPosition}, ${live.playerError}")
    }

    @Test
    fun `changing a trim keeps the queue, the shuffle order and the place`() {
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(intArrayOf(0, 2, 1), 1L))
        player.shuffleModeEnabled = true
        player.prepare()
        runUntil { player.playbackState == Player.STATE_READY }
        player.seekTo(10_000)
        shadowOf(Looper.getMainLooper()).idle()
        val order = shuffled()
        val songs = mutableSetOf<String?>()
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                songs += mediaItem?.mediaId
            }
        })

        trims.put(1L, SongTrim(8_000, 14_000, 20_000))
        shadowOf(Looper.getMainLooper()).idle()
        runUntil { player.playbackState == Player.STATE_READY }
        assertEquals(10_000L, player.currentPosition)
        assertEquals(listOf("1", "2", "3"), (0 until 3).map { player.getMediaItemAt(it).mediaId })
        assertEquals(order, shuffled())
        assertEquals(setOf<String?>("1"), songs)

        player.seekTo(1_000)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(8_000L, player.currentPosition)
    }

    @Test
    fun `a trim for one play goes when the song does, and only the edited song loops`() {
        player.repeatMode = Player.REPEAT_MODE_ALL
        trims.put(1L, SongTrim(8_000, 14_000, 20_000))
        trims.setEditing(1L)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode)
        trims.setEditing(null)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Player.REPEAT_MODE_ALL, player.repeatMode)

        player.seekToDefaultPosition(1)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(trims.trims.value.isEmpty())
    }

    private fun runUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 15_000_000_000L
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Still ${player.playbackState} at ${player.currentPosition}, ${player.playerError}" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(1)
        }
    }

    private fun shuffled(): List<Int> = generateSequence(player.currentTimeline.getFirstWindowIndex(true)) { index ->
        player.currentTimeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true).takeIf { it != C.INDEX_UNSET }
    }.toList()

    private fun silence(seconds: Int): File = File.createTempFile("silence", ".wav").apply {
        deleteOnExit()
        val data = 8_000 * 2 * seconds
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(8_000).putInt(16_000).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(data).array()
        RandomAccessFile(this, "rw").use {
            it.write(header)
            it.setLength(44L + data)
        }
    }

    private class TrimmingFactory(private val trims: SongTrimRepository) : MediaSource.Factory {
        private val files = ProgressiveMediaSource.Factory(DefaultDataSource.Factory(ApplicationProvider.getApplicationContext()))
        override fun createMediaSource(mediaItem: MediaItem): MediaSource =
            files.createMediaSource(mediaItem).trimmed(trims.trims.value[mediaItem.mediaId.toLong()])
        override fun getSupportedTypes(): IntArray = files.supportedTypes
        override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory = this
        override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory = this
    }

    private class FakeTrims : SongTrimRepository {
        override val trims = MutableStateFlow(emptyMap<Long, SongTrim>())
        override val saved = MutableStateFlow(emptyMap<Long, SongTrim>())
        override val editing = MutableStateFlow<Long?>(null)

        fun put(songId: Long, trim: SongTrim) {
            trims.value += songId to trim
        }

        override fun setEditing(songId: Long?) {
            editing.value = songId
        }

        override fun set(songId: Long, trim: SongTrim?, remember: Boolean) = Unit

        override fun endPlaysExcept(songId: Long?) {
            trims.value = trims.value.filterKeys { it == songId || it in saved.value }
        }
    }
}
