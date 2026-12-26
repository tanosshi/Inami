package com.tanos.inami.playback.freshmix

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.FreshMixChoice
import com.tanos.inami.model.FreshMixPrompt
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongRadioState
import com.tanos.inami.model.SongSource
import com.tanos.inami.network.youtubeVideoIdOf
import com.tanos.inami.playback.controller.PlayerPreferences
import com.tanos.inami.playback.controller.PlayerSession
import com.tanos.inami.playback.controller.SongRadio
import com.tanos.inami.playback.controller.UnplayableSongs
import com.tanos.inami.playback.controller.localSongId
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Offers a new mix when someone keeps skipping, and builds the mix they pick. */
@UnstableApi
internal class FreshMixPlayer(
    private val session: PlayerSession,
    private val preferences: PlayerPreferences,
    private val songRadio: SongRadio,
    private val unplayable: UnplayableSongs,
    private val streamingRepository: StreamingRepository,
    private val recommendationRepository: Lazy<RecommendationRepository>,
    private val freshMixSeedPicker: FreshMixSeedPicker,
    private val playSeed: (MediaItemSpec) -> Unit,
    private val play: () -> Unit,
) {
    private val scope = session.scope
    private var mixJob: Job? = null
    private var offerId = 0L
    private var repeatAffinityArtist: String? = null
    val listeningStreak = ListeningStreakTracker()
    private var streakItemIndex = C.INDEX_UNSET
    @Volatile private var surfaceVisible = false

    fun onDurationKnown(player: Player) {
        if (player.currentMediaItemIndex == streakItemIndex) listeningStreak.onDurationChanged(player.duration)
    }

    fun release() {
        mixJob?.cancel()
    }

    fun start(choice: FreshMixChoice) {
        if (!isAvailable()) {
            session.state.value = session.state.value.copy(
                freshMixPrompt = FreshMixPrompt.Hidden,
                playbackNotice = "Fresh mixes need an online music source and a connection",
            )
            return
        }
        val recent = recentQueueSongs()
        session.state.value = session.state.value.copy(freshMixPrompt = choice.startingPrompt())
        mixJob?.cancel()
        mixJob = scope.launch {
            val built = try {
                buildFreshMix(choice, recent)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Fresh mix failed", error)
                FreshMixBuild.Failed("Couldn't build a fresh mix. Check your connection and try again.")
            }
            when (built) {
                is FreshMixBuild.Failed -> {
                    recommendationRepository.get().clearSongRadio()
                    session.state.value = session.state.value.copy(freshMixPrompt = FreshMixPrompt.Failed(built.message, ++offerId))
                }
                is FreshMixBuild.Ready -> {
                    playSeed(built.seed)
                    play()
                    built.radio?.let(songRadio::append)
                    session.state.value = session.state.value.copy(
                        freshMixPrompt = FreshMixPrompt.Hidden,
                        playbackNotice = if (built.radio == null) {
                            "Couldn't find similar songs, so only “${built.seed.title}” will play"
                        } else {
                            session.state.value.playbackNotice
                        },
                    )
                }
            }
        }
    }

    /** Finds the seed, then waits for its radio, so the mix starts whole instead of trickling in. */
    private suspend fun buildFreshMix(choice: FreshMixChoice, recent: List<Song>): FreshMixBuild = coroutineScope {
        when (choice) {
            FreshMixChoice.Surprise -> {
                val song = freshMixSeedPicker.pick(
                    recentArtists = recent.map(Song::artist),
                    recentSongIds = recent.mapTo(hashSetOf(), Song::id),
                    preferredArtist = repeatAffinityArtist,
                )
                    ?: return@coroutineScope FreshMixBuild.Failed("Play or favourite a few songs from your library first")
                session.state.value = session.state.value.copy(freshMixPrompt = FreshMixPrompt.Starting(song.title, song.artworkUri))
                buildLibraryMix(song)
            }
            is FreshMixChoice.Library -> buildLibraryMix(choice.song)
            is FreshMixChoice.Online -> {
                val track = choice.track
                val radio = async { freshMixRadio(track.toFreshMixSeed()) }
                val resolved = withTimeoutOrNull(FRESH_MIX_RESOLVE_TIMEOUT_MS) { streamingRepository.resolveToSpec(track) }
                val spec = (resolved as? InamiResult.Success)?.data
                if (spec == null) {
                    radio.cancel()
                    return@coroutineScope FreshMixBuild.Failed("Couldn't play “${track.title}”. Try another song.")
                }
                FreshMixBuild.Ready(
                    seed = spec.copy(
                        title = track.title.ifBlank { spec.title },
                        artist = track.artist?.takeIf(String::isNotBlank) ?: spec.artist,
                        artworkUri = track.thumbnailUrl ?: spec.artworkUri,
                    ),
                    radio = radio.await(),
                )
            }
        }
    }

    private suspend fun buildLibraryMix(song: Song): FreshMixBuild {
        val seed = try {
            freshMixSeedPicker.radioSeed(song)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Fresh mix YouTube match failed", error)
            RecommendationSeed(videoId = null, title = song.title, artist = song.artist, localSongId = song.id)
        }
        return FreshMixBuild.Ready(song.toFreshMixSpec(), freshMixRadio(seed))
    }

    private suspend fun freshMixRadio(seed: RecommendationSeed): List<RecommendationCandidate>? = try {
        recommendationRepository.get().startSongRadio(seed, SongRadio.RADIO_TARGET_SIZE, requireAutoplay = false)
            ?.candidates?.takeIf(List<*>::isNotEmpty)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Log.w(TAG, "Fresh mix radio failed", error)
        null
    }

    fun cancel() {
        if (session.state.value.freshMixPrompt !is FreshMixPrompt.Starting) return
        mixJob?.cancel()
        mixJob = null
        recommendationRepository.get().clearSongRadio()
        session.state.value = session.state.value.copy(freshMixPrompt = FreshMixPrompt.Hidden)
    }

    fun dismiss() {
        val prompt = session.state.value.freshMixPrompt
        if (prompt is FreshMixPrompt.Offer || prompt is FreshMixPrompt.Failed) {
            session.state.value = session.state.value.copy(freshMixPrompt = FreshMixPrompt.Hidden)
        }
    }

    fun queueSimilarSongs(song: Song) {
        if (!isAvailable()) {
            session.state.value = session.state.value.copy(
                freshMixPrompt = FreshMixPrompt.Hidden,
                playbackNotice = "Queueing similar songs needs an online music source and a connection",
            )
            return
        }
        mixJob?.cancel()
        mixJob = scope.launch {
            session.state.value = session.state.value.copy(
                freshMixPrompt = FreshMixPrompt.Starting(song.title, song.artworkUri, similar = true),
            )
            val radio = try {
                freshMixRadio(song.similarSongsSeed())
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Similar songs radio failed", error)
                null
            }
            radio?.let(songRadio::append)
            session.state.value = session.state.value.copy(
                freshMixPrompt = FreshMixPrompt.Hidden,
                playbackNotice = when {
                    radio == null -> "Couldn't find songs similar to “${song.title}”"
                    radio.size == 1 -> "Found 1 similar song and added it to the queue"
                    else -> "Found ${radio.size} similar songs and added them to the queue"
                },
            )
        }
    }

    private suspend fun Song.similarSongsSeed(): RecommendationSeed = if (source == SongSource.STREAM) {
        RecommendationSeed(
            videoId = null,
            title = title,
            artist = artist,
            album = album.takeIf(String::isNotBlank),
            sourceUrl = streamSourceUrl,
        )
    } else {
        try {
            freshMixSeedPicker.radioSeed(this)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Similar songs seed match failed", error)
            RecommendationSeed(videoId = null, title = title, artist = artist, localSongId = id)
        }
    }

    private fun FreshMixChoice.startingPrompt(): FreshMixPrompt.Starting = when (this) {
        FreshMixChoice.Surprise -> FreshMixPrompt.Starting()
        is FreshMixChoice.Library -> FreshMixPrompt.Starting(song.title, song.artworkUri)
        is FreshMixChoice.Online -> FreshMixPrompt.Starting(track.title, track.thumbnailUrl)
    }

    private fun RemoteTrack.toFreshMixSeed() = RecommendationSeed(
        videoId = youtubeInfo?.videoId ?: youtubeVideoIdOf(sourceUrl),
        title = title,
        artist = artist.orEmpty(),
        album = album,
        sourceUrl = sourceUrl,
    )

    private sealed interface FreshMixBuild {
        data class Ready(val seed: MediaItemSpec, val radio: List<RecommendationCandidate>?) : FreshMixBuild
        data class Failed(val message: String) : FreshMixBuild
    }

    fun hideOffer() {
        if (session.state.value.freshMixPrompt is FreshMixPrompt.Offer) {
            session.state.value = session.state.value.copy(freshMixPrompt = FreshMixPrompt.Hidden)
        }
    }

    fun onNewQueue() {
        listeningStreak.reset(SystemClock.elapsedRealtime())
        streakItemIndex = C.INDEX_UNSET
        repeatAffinityArtist = null
        hideOffer()
    }

    fun onSongChanged(mediaItem: MediaItem?, reason: Int) {
        val player = session.controller ?: return
        val index = player.currentMediaItemIndex
        val previousIndex = streakItemIndex
        streakItemIndex = index
        if (mediaItem == null || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
        val maskedAutoSkip = mediaItem.mediaId == unplayable.skippedToMediaId
        val kind = when (reason) {
            Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> ListeningStreakTracker.Transition.REPEAT
            Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> ListeningStreakTracker.Transition.COMPLETED
            else -> when {
                previousIndex == C.INDEX_UNSET || previousIndex == index -> return
                maskedAutoSkip -> ListeningStreakTracker.Transition.COMPLETED
                forwardInPlayOrder(player, previousIndex, index) -> ListeningStreakTracker.Transition.FORWARD_SKIP
                else -> ListeningStreakTracker.Transition.JUMP
            }
        }
        val streak = listeningStreak.onTransition(
            kind = kind,
            nowMs = SystemClock.elapsedRealtime(),
            consumesGrace = !maskedAutoSkip,
        )
        if (streak.sameTrackRepeats >= REPEAT_AFFINITY_REPEATS) {
            repeatAffinityArtist = mediaItem.mediaMetadata.artist?.toString()?.takeIf(String::isNotBlank)
        }
        if (kind == ListeningStreakTracker.Transition.FORWARD_SKIP) offerFreshMix(streak)
    }

    private fun forwardInPlayOrder(player: Player, from: Int, to: Int): Boolean {
        if (player.previousMediaItemIndex == from) return true
        val timeline = player.currentTimeline.takeUnless { it.isEmpty } ?: return false
        val next = timeline.getNextWindowIndex(from, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
        if (next == C.INDEX_UNSET) return false
        return timeline.getNextWindowIndex(next, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled) == to
    }

    private fun offerFreshMix(streak: ListeningStreakTracker.Streak) {
        if (!streak.canOffer || !surfaceVisible || !preferences.freshMixSuggestions || !isAvailable()) return
        if (session.state.value.freshMixPrompt != FreshMixPrompt.Hidden) return
        if (session.state.value.songRadioState is SongRadioState.Building) return
        val signal = recommendationRepository.get().evaluateBored(
            skipsInWindow = streak.skipsInWindow,
            spanMs = streak.spanMs,
            rage = streak.rage,
        )
        if (signal == BoredSignal.NONE) return
        listeningStreak.markOffered(SystemClock.elapsedRealtime())
        session.state.value = session.state.value.copy(freshMixPrompt = FreshMixPrompt.Offer(signal, ++offerId))
    }

    fun setSurfaceVisible(visible: Boolean) {
        if (surfaceVisible == visible) return
        surfaceVisible = visible
        if (!visible) hideOffer()
    }

    private fun recentQueueSongs(): List<Song> {
        val state = session.state.value
        val current = state.currentIndex.takeIf { it >= 0 } ?: return listOfNotNull(state.currentSong)
        val window = state.playOrder.takeIf { current in it }?.let { order ->
            val at = order.indexOf(current)
            order.subList((at - RECENT_QUEUE_WINDOW).coerceAtLeast(0), (at + 2).coerceAtMost(order.size))
                .mapNotNull(state.queue::getOrNull)
        } ?: state.queue.subList(
            (current - RECENT_QUEUE_WINDOW).coerceAtLeast(0),
            (current + 2).coerceAtMost(state.queue.size),
        )
        return (window + listOfNotNull(state.currentSong)).distinctBy(Song::id)
    }

    private fun Song.toFreshMixSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
    )

    fun isAvailable(): Boolean =
        !preferences.offlineMode && streamingRepository.isAvailable

    private companion object {
        const val TAG = "PlayerController"
        const val FRESH_MIX_RESOLVE_TIMEOUT_MS = 30_000L
        const val RECENT_QUEUE_WINDOW = 8
        const val REPEAT_AFFINITY_REPEATS = 4
    }
}
