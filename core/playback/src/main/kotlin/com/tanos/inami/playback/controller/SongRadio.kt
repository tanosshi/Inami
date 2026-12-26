package com.tanos.inami.playback.controller

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.DistributionFeatures
import com.tanos.inami.data.AiMusicBlocklist
import com.tanos.inami.data.OnlineMixRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.SongRadioState
import com.tanos.inami.model.applyMinimalQuickFilter
import com.tanos.inami.playback.freshmix.FreshMixSeedPicker
import com.tanos.inami.playback.queue.MediaItemMapper
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Adds similar songs to the queue, and runs the shuffle that plays only songs you don't have yet. */
@UnstableApi
internal class SongRadio(
    private val session: PlayerSession,
    private val preferences: PlayerPreferences,
    private val songDetails: QueueSongDetails,
    private val streamingRepository: StreamingRepository,
    private val recommendationRepository: Lazy<RecommendationRepository>,
    private val onlineMixRepository: OnlineMixRepository,
    private val freshMixSeedPicker: FreshMixSeedPicker,
    private val distributionFeatures: DistributionFeatures,
    private val aiMusicBlocklist: AiMusicBlocklist,
) {
    private val scope = session.scope
    private var refillJob: Job? = null
    private var lastRefillAttemptMs = 0L
    private var onlineJob: Job? = null
    private var playsOnlyUnknownSongs = false
    private var onlineRadioRequested = false
    private var onlineRetryAtMs = 0L

    fun onRadioStateChanged(radio: SongRadioState) {
        if (radio == SongRadioState.Idle && onlineJob?.isActive != true) playsOnlyUnknownSongs = false
    }

    fun onShuffleTurnedOff() {
        onlineRadioRequested = false
    }

    val isRefilling: Boolean get() = refillJob?.isActive == true

    fun stopRefill() {
        refillJob?.cancel()
        refillJob = null
    }

    fun append(items: List<RecommendationCandidate>) {
        if (items.isEmpty() || !streamingRepository.isAvailable) return
        session.whenConnected { player ->
            val existingIds = (0 until player.mediaItemCount)
                .mapTo(hashSetOf()) { player.getMediaItemAt(it).mediaId }
            val additions = items
                .filter { it.remoteId !in existingIds && aiMusicBlocklist.filter.value?.hides(it) != true }
                .mapNotNull { it.applyMinimalQuickFilter(preferences.minimalQuickFilterEnabled) }
                .map { MediaItemMapper.fromSpec(it.toPendingSpec()) }
            if (additions.isNotEmpty()) {
                player.addMediaItems(additions)
                songDetails.polishUpcoming(player)
            }
        }
    }

    fun insert(item: RecommendationCandidate, next: Boolean) {
        if (!streamingRepository.isAvailable) return
        session.whenConnected { player ->
            val existing = (0 until player.mediaItemCount)
                .firstOrNull { player.getMediaItemAt(it).mediaId == item.remoteId }
            if (existing != null && existing == player.currentMediaItemIndex) return@whenConnected
            val target = if (next) player.currentMediaItemIndex + 1 else player.mediaItemCount
            if (existing != null) {
                val to = (if (existing < target) target - 1 else target).coerceIn(0, player.mediaItemCount - 1)
                player.moveMediaItem(existing, to)
                return@whenConnected
            }
            player.addMediaItem(
                target.coerceIn(0, player.mediaItemCount),
                MediaItemMapper.fromSpec(item.toPendingSpec()),
            )
            songDetails.polishUpcoming(player)
        }
    }

    fun retry() {
        scope.launch {
            val unknownOnly = playsOnlyUnknownSongs
            recommendationRepository.get().retrySongRadio(RADIO_TARGET_SIZE, requireAutoplay = !unknownOnly)
                ?.candidates
                ?.let { if (unknownOnly) onlineMixRepository.notInLibrary(it) else it }
                ?.let(::append)
        }
    }

    fun refillIfNeeded(player: Player) {
        val itemsAhead = player.mediaItemCount - player.currentMediaItemIndex - 1
        if (itemsAhead >= RADIO_LOW_WATER_MARK || refillJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (now - lastRefillAttemptMs < RADIO_REFILL_RETRY_COOLDOWN_MS) return
        lastRefillAttemptMs = now
        refillJob = scope.launch {
            val unknownOnly = playsOnlyUnknownSongs
            recommendationRepository.get().continueSongRadio(RADIO_TARGET_SIZE - itemsAhead, requireAutoplay = !unknownOnly)
                ?.candidates
                ?.let { if (unknownOnly) onlineMixRepository.notInLibrary(it) else it }
                ?.take(RADIO_TARGET_SIZE - itemsAhead)
                ?.let(::append)
        }
    }

    fun isOnlineMixActive(player: Player): Boolean =
        distributionFeatures.onlineMusic && preferences.onlineMixSettings.enabled && !playsOnlyUnknownSongs &&
            !preferences.offlineMode && preferences.isSmartShuffling(player)

    fun isOnlineRadioAvailable(): Boolean =
        distributionFeatures.onlineMusic && preferences.onlineMixSettings.holdToStart && preferences.smartShuffleEnabled && !preferences.offlineMode &&
            streamingRepository.isAvailable

    fun isOnlineRadioActive(player: Player): Boolean =
        isOnlineRadioAvailable() && onlineRadioRequested && preferences.isSmartShuffling(player)

    fun publishOnlineRadioState() {
        val active = session.controller?.let(::isOnlineRadioActive) ?: false
        val onHold = isOnlineRadioAvailable()
        val current = session.state.value
        if (current.onlineRadioShuffle != active || current.onlineRadioOnHold != onHold) {
            session.state.value = current.copy(onlineRadioShuffle = active, onlineRadioOnHold = onHold)
        }
    }

    fun startOnlineRadioShuffle() {
        if (!isOnlineRadioAvailable()) return
        onlineRadioRequested = true
        session.whenConnected { player ->
            if (player.repeatMode == Player.REPEAT_MODE_ONE) player.repeatMode = Player.REPEAT_MODE_OFF
            if (!player.shuffleModeEnabled) player.shuffleModeEnabled = true
            publishOnlineRadioState()
            startOnlineRadioIfNeeded(player)
        }
    }

    fun endOnlineRadio() {
        onlineJob?.cancel()
        onlineJob = null
        playsOnlyUnknownSongs = false
        onlineRetryAtMs = 0L
    }

    fun startOnlineRadioIfNeeded(player: Player) {
        if (playsOnlyUnknownSongs || !isOnlineRadioActive(player)) return
        // A start that failed (no connection, no match) is tried again a little later instead of never.
        val radioState = session.state.value.songRadioState
        val retrying = radioState is SongRadioState.Failed || radioState is SongRadioState.WaitingForConnection
        if (radioState != SongRadioState.Idle && !retrying) return
        if (SystemClock.elapsedRealtime() < onlineRetryAtMs) return
        val item = player.currentMediaItem ?: return
        if (MediaItemMapper.isPendingStream(item) || MediaItemMapper.isPendingRemote(item)) return
        val title = item.mediaMetadata.title?.toString().orEmpty()
        val artist = item.mediaMetadata.artist?.toString().orEmpty()
        if (title.isBlank() || artist.isBlank()) return
        val seedMediaId = item.mediaId
        val localSongId = MediaItemMapper.songIdOf(seedMediaId).takeUnless { MediaItemMapper.isStream(item) }
        playsOnlyUnknownSongs = true
        onlineJob?.cancel()
        onlineJob = scope.launch {
            val unknown = try {
                val radio = recommendationRepository.get()
                val seed = freshMixSeedPicker.radioSeed(title, artist, item.mediaMetadata.albumTitle?.toString(), localSongId)
                var found = radio.startSongRadio(seed, RADIO_TARGET_SIZE, requireAutoplay = false)
                    ?.candidates?.let { onlineMixRepository.notInLibrary(it) }
                // A page made only of library songs moves on to the next page instead of starting nothing.
                repeat(ONLINE_RADIO_EXTRA_PAGES) {
                    if (found?.isEmpty() == true) {
                        found = radio.continueSongRadio(RADIO_TARGET_SIZE, requireAutoplay = false)
                            ?.candidates?.let { onlineMixRepository.notInLibrary(it) }
                    }
                }
                found
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Online radio failed", error)
                null
            }
            val live = session.controller ?: return@launch
            if (unknown.isNullOrEmpty()) {
                onlineRetryAtMs = SystemClock.elapsedRealtime() + ONLINE_RADIO_RETRY_MS
                playsOnlyUnknownSongs = false
                if (session.state.value.songRadioState is SongRadioState.Ready) recommendationRepository.get().clearSongRadio()
                return@launch
            }
            if (live.currentMediaItem?.mediaId != seedMediaId) return@launch
            val current = live.currentMediaItemIndex
            if (current + 1 < live.mediaItemCount) live.removeMediaItems(current + 1, live.mediaItemCount)
            if (current > 0) live.removeMediaItems(0, current)
            append(unknown)
        }
    }

    companion object {
        const val RADIO_TARGET_SIZE = 25
        private const val TAG = "PlayerController"
        private const val RADIO_LOW_WATER_MARK = 8
        private const val RADIO_REFILL_RETRY_COOLDOWN_MS = 30_000L
        private const val ONLINE_RADIO_RETRY_MS = 10_000L
        private const val ONLINE_RADIO_EXTRA_PAGES = 2
    }
}
