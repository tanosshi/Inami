package com.tanos.inami.playback

import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.test.utils.FakeRenderer
import androidx.test.core.app.ApplicationProvider
import com.tanos.inami.playback.audio.GainAudioProcessor
import com.tanos.inami.playback.audio.PauseFade
import com.tanos.inami.playback.audio.VolumeNormalizationProcessor
import com.tanos.inami.playback.audio.equalizer.EqualizerAnalyzer
import com.tanos.inami.playback.audio.equalizer.EqualizerRuntime
import com.tanos.inami.playback.audio.equalizer.ParametricEqualizerAudioProcessor
import com.tanos.inami.playback.queue.items
import com.tanos.inami.playback.queue.queueDifference
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
class CrossfadePlaybackTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val analyzerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val file = silence(seconds = 20)
    private val heard = mutableListOf<Pair<String?, Int>>()
    private val jumps = mutableListOf<Int>()
    private var announced: CrossfadeTarget? = null
    private lateinit var deck: PlayerDeck
    private lateinit var crossfade: CrossfadeController
    private lateinit var first: ExoPlayer

    @Before
    fun setUp() {
        deck = PlayerDeck(create = ::player, setUp = {})
        first = deck.active.exoPlayer
        crossfade = CrossfadeController(deck, scope, onTargetChanged = { announced = it })
        deck.player.addListener(object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) crossfade.onQueueChanged()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                heard += mediaItem?.mediaId to reason
                crossfade.onTransition(mediaItem, reason)
            }

            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                jumps += reason
                crossfade.onPositionDiscontinuity(reason)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
                crossfade.onPlayWhenReadyChanged(playWhenReady)

            override fun onPlaybackStateChanged(playbackState: Int) = crossfade.onPlaybackStateChanged(playbackState)
        })
        crossfade.configure(enabled = true, durationMs = 2_000)
    }

    @After
    fun tearDown() {
        crossfade.release()
        deck.release()
        scope.cancel()
        analyzerScope.cancel()
    }

    @Test
    fun `the song that fades in stays on its player, song after song`() {
        play(songs(3), startMs = 14_500)
        waitUntil { crossfade.isBusy }
        val second = deck.spare!!.exoPlayer
        val secondJumps = mutableListOf<Int>()
        second.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                secondJumps += reason
            }
        })
        assertEquals("2", announced?.mediaId)

        waitUntil { !crossfade.isBusy }
        assertSame(second, deck.player.active)
        assertEquals("2", deck.player.currentMediaItem?.mediaId)
        assertEquals(1f, second.volume)
        assertEquals(0f, first.volume)
        assertTrue("at ${deck.player.currentPosition}", deck.player.currentPosition in 1_500L..3_500L)
        assertEquals(emptyList<Int>(), secondJumps)
        assertEquals(listOf<Pair<String?, Int>>("2" to Player.MEDIA_ITEM_TRANSITION_REASON_AUTO), heard)
        assertEquals(listOf(Player.DISCONTINUITY_REASON_AUTO_TRANSITION), jumps)

        waitUntil { first.playbackState == Player.STATE_IDLE }
        assertNull(announced)
        deck.player.seekTo(14_500)
        waitUntil { deck.player.currentMediaItem?.mediaId == "3" && !crossfade.isBusy }
        assertSame(first, deck.player.active)
        assertEquals("3" to Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, heard.last())
        assertEquals(1f, first.volume)
    }

    @Test
    fun `the app and the notification stay connected through the change of players`() {
        play(songs(3), startMs = 17_000)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val session = MediaSession.Builder(context, deck.player).build()
        val connecting = MediaController.Builder(context, session.token).buildAsync()
        waitUntil { connecting.isDone }
        val controller = connecting.get()
        try {
            val seen = mutableListOf<Pair<String?, Int>>()
            val stops = mutableListOf<Boolean>()
            controller.addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    seen += mediaItem?.mediaId to reason
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    stops += isPlaying
                }
            })
            waitUntil { crossfade.isBusy }
            waitUntil { !crossfade.isBusy }
            pass(300)
            assertEquals(listOf<Pair<String?, Int>>("2" to Player.MEDIA_ITEM_TRANSITION_REASON_AUTO), seen)
            assertEquals(emptyList<Boolean>(), stops)
            assertEquals(1, controller.currentMediaItemIndex)
            assertEquals(deck.player.currentPosition.toDouble(), controller.currentPosition.toDouble(), 200.0)
            controller.pause()
            waitUntil { !deck.player.playWhenReady }
            assertTrue(!deck.player.active.playWhenReady)
        } finally {
            controller.release()
            session.release()
        }
    }

    @Test
    fun `the queue, its order and later changes reach the other player`() {
        val queue = songs(1_000)
        deck.player.setMediaItems(queue, 0, 14_500)
        val order = intArrayOf(0) + IntArray(999) { 999 - it }
        deck.player.shuffleOrder = ShuffleOrder.DefaultShuffleOrder(order, 1L)
        deck.player.shuffleModeEnabled = true
        deck.player.repeatMode = Player.REPEAT_MODE_ALL
        deck.player.prepare()
        deck.player.play()
        waitUntil { crossfade.isBusy }
        val added = songs(1_002).takeLast(2)
        deck.player.addMediaItem(5, added[0])
        deck.player.addMediaItem(added[1])
        deck.player.removeMediaItem(8)
        val wanted = first.items()
        val wantedOrder = first.shuffled()
        waitUntil { !crossfade.isBusy }

        assertNotSame(first, deck.player.active)
        assertEquals("1000", deck.player.currentMediaItem?.mediaId)
        assertEquals(wanted.map { it.mediaId }, deck.player.items().map { it.mediaId })
        assertEquals(wantedOrder, deck.player.active.shuffled())
        assertTrue(deck.player.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, deck.player.repeatMode)
        assertEquals(Player.STATE_READY, deck.player.playbackState)
    }

    @Test
    fun `a pause halfway leaves the next song paused, and it goes on from there`() {
        play(songs(3), startMs = 17_000)
        waitUntil { crossfade.isBusy }
        pass(600)
        deck.player.pause()
        waitUntil { !crossfade.isBusy }
        assertEquals("2", deck.player.currentMediaItem?.mediaId)
        assertTrue(!deck.player.playWhenReady)
        val at = deck.player.currentPosition
        pass(1_000)
        assertEquals(at, deck.player.currentPosition)
        assertEquals(1f, deck.player.active.volume)
        deck.player.play()
        waitUntil { deck.player.currentPosition > at + 500 }
        assertEquals(listOf<Pair<String?, Int>>("2" to Player.MEDIA_ITEM_TRANSITION_REASON_AUTO), heard)
    }

    @Test
    fun `going back during a fade stays on the same player`() {
        play(songs(3), startMs = 17_000)
        waitUntil { crossfade.isBusy }
        pass(600)
        deck.player.seekTo(1_000)
        pass(500)
        assertTrue(!crossfade.isBusy)
        assertSame(first, deck.player.active)
        assertEquals("1", deck.player.currentMediaItem?.mediaId)
        assertEquals(1f, first.volume)
        assertNull(announced)
    }

    @Test
    fun `a volume set during a fade is kept and never shows the fade`() {
        play(songs(2), startMs = 17_000)
        waitUntil { crossfade.isBusy }
        deck.player.volume = 0.5f
        pass(1_000)
        assertEquals(0.5f, deck.player.volume)
        assertEquals(0.5f, first.volume + deck.spare!!.exoPlayer.volume, 0.01f)
        waitUntil { !crossfade.isBusy }
        assertEquals(0.5f, deck.player.active.volume)
    }

    @Test
    fun `only what differs between two queues is replaced`() {
        val queue = songs(5)
        val same = queueDifference(queue, queue.toList())
        assertEquals(0, same.removed)
        assertTrue(same.added.isEmpty())
        val extra = songs(6).last()
        val changed = queueDifference(queue.take(2) + extra + queue.drop(3), queue)
        assertEquals(2, changed.start)
        assertEquals(1, changed.removed)
        assertEquals(listOf(extra), changed.added)
        val doubled = queueDifference(listOf(queue[0], queue[0], queue[0]), listOf(queue[0]))
        assertEquals(0, doubled.removed)
        assertEquals(2, doubled.added.size)
    }

    private fun play(songs: List<MediaItem>, startMs: Long) {
        deck.player.setMediaItems(songs, 0, startMs)
        deck.player.prepare()
        deck.player.play()
        waitUntil { deck.player.isPlaying }
        heard.clear()
        jumps.clear()
    }

    private fun songs(count: Int) = (1..count).map { MediaItem.Builder().setMediaId("$it").setUri(Uri.fromFile(file)).build() }

    private fun player(role: PlayerRole) = InamiPlayer(
        role,
        ExoPlayer.Builder(ApplicationProvider.getApplicationContext()) { _, _, _, _, _ ->
            arrayOf(FakeRenderer(C.TRACK_TYPE_AUDIO))
        }.build(),
        GainAudioProcessor(),
        VolumeNormalizationProcessor(),
        ParametricEqualizerAudioProcessor(EqualizerRuntime(), EqualizerAnalyzer(analyzerScope)),
        PauseFade(),
    )

    private fun pass(durationMs: Long) {
        repeat((durationMs / STEP_MS).toInt()) { step() }
    }

    private fun waitUntil(condition: () -> Boolean) {
        repeat(6_000) {
            if (condition()) return
            step()
        }
        error("Still ${deck.player.playbackState} at ${deck.player.currentPosition} of ${deck.player.currentMediaItem?.mediaId}, ${deck.player.playerError}")
    }

    private fun step() {
        ShadowSystemClock.advanceBy(Duration.ofMillis(STEP_MS))
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(1)
    }

    private fun Player.shuffled(): List<Int> = generateSequence(currentTimeline.getFirstWindowIndex(true)) { index ->
        currentTimeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true).takeIf { it != C.INDEX_UNSET }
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

    private companion object {
        const val STEP_MS = 5L
    }
}
