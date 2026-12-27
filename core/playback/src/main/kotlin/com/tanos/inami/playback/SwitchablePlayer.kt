package com.tanos.inami.playback

import android.os.Looper
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder

/**
 * The one player the rest of the app knows. Each crossfade ends with another ExoPlayer playing the queue, and
 * [switchTo] puts it behind this one: listeners stay registered and hear about it as an ordinary step to the next song.
 *
 * [getVolume] is the volume that was asked for; what a fade does to it on the way is nobody else's business.
 */
@UnstableApi
class SwitchablePlayer(first: ExoPlayer) : Player {
    var active: ExoPlayer = first
        private set

    private val relays = LinkedHashMap<Player.Listener, Relay>()
    private var requestedVolume = first.volume
    private var volumeBeforeMute = requestedVolume

    /** The part of the volume a running fade leaves to this player. */
    internal var fade = 1f
        set(value) {
            field = value
            active.volume = requestedVolume * value
        }

    var shuffleOrder: ShuffleOrder
        get() = active.shuffleOrder
        set(value) = active.setShuffleOrder(value)

    internal fun switchTo(next: ExoPlayer) {
        val previous = active
        if (next === previous) return
        relays.values.forEach(previous::removeListener)
        active = next
        relays.values.forEach(next::addListener)

        val events = FlagSet.Builder()
        fun tell(event: Int, call: (Relay) -> Unit) {
            events.add(event)
            relays.values.toList().forEach { relay -> if (relay in relays.values) call(relay) }
        }
        val sameSong = previous.currentMediaItem?.mediaId == next.currentMediaItem?.mediaId &&
            previous.currentMediaItemIndex == next.currentMediaItemIndex
        val from = previous.positionInfo()
        val to = next.positionInfo()
        tell(Player.EVENT_TIMELINE_CHANGED) {
            it.onTimelineChanged(next.currentTimeline, Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
        }
        tell(Player.EVENT_POSITION_DISCONTINUITY) {
            it.onPositionDiscontinuity(
                from,
                to,
                if (sameSong) Player.DISCONTINUITY_REASON_INTERNAL else Player.DISCONTINUITY_REASON_AUTO_TRANSITION,
            )
        }
        if (!sameSong) {
            tell(Player.EVENT_MEDIA_ITEM_TRANSITION) {
                it.onMediaItemTransition(next.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
            }
        }
        if (previous.currentTracks != next.currentTracks) {
            tell(Player.EVENT_TRACKS_CHANGED) { it.onTracksChanged(next.currentTracks) }
        }
        if (previous.mediaMetadata != next.mediaMetadata) {
            tell(Player.EVENT_MEDIA_METADATA_CHANGED) { it.onMediaMetadataChanged(next.mediaMetadata) }
        }
        if (previous.isLoading != next.isLoading) {
            tell(Player.EVENT_IS_LOADING_CHANGED) { it.onIsLoadingChanged(next.isLoading) }
        }
        if (previous.playbackState != next.playbackState) {
            tell(Player.EVENT_PLAYBACK_STATE_CHANGED) { it.onPlaybackStateChanged(next.playbackState) }
        }
        if (previous.isPlaying != next.isPlaying) {
            tell(Player.EVENT_IS_PLAYING_CHANGED) { it.onIsPlayingChanged(next.isPlaying) }
        }
        if (previous.audioSessionId != next.audioSessionId) {
            tell(Player.EVENT_AUDIO_SESSION_ID) { it.onAudioSessionIdChanged(next.audioSessionId) }
        }
        if (previous.availableCommands != next.availableCommands) {
            tell(Player.EVENT_AVAILABLE_COMMANDS_CHANGED) { it.onAvailableCommandsChanged(next.availableCommands) }
        }
        val told = Player.Events(events.build())
        relays.values.toList().forEach { relay -> if (relay in relays.values) relay.onEvents(next, told) }
    }

    private fun ExoPlayer.positionInfo(): Player.PositionInfo {
        val timeline = currentTimeline
        val window = currentMediaItemIndex.takeIf { it in 0 until timeline.windowCount }
            ?.let { timeline.getWindow(it, Timeline.Window()).uid }
        val period = currentPeriodIndex.takeIf { it in 0 until timeline.periodCount }?.let(timeline::getUidOfPeriod)
        return Player.PositionInfo(
            window, currentMediaItemIndex, currentMediaItem, period, currentPeriodIndex,
            currentPosition, contentPosition, C.INDEX_UNSET, C.INDEX_UNSET,
        )
    }

    override fun addListener(listener: Player.Listener) {
        if (listener in relays) return
        val relay = Relay(listener)
        relays[listener] = relay
        active.addListener(relay)
    }

    override fun removeListener(listener: Player.Listener) {
        relays.remove(listener)?.let(active::removeListener)
    }

    override fun setVolume(volume: Float) {
        if (volume == requestedVolume) return
        requestedVolume = volume
        active.volume = volume * fade
        relays.values.toList().forEach { it.onRequestedVolumeChanged(volume) }
    }

    override fun getVolume(): Float = requestedVolume

    override fun mute() {
        if (requestedVolume == 0f) return
        volumeBeforeMute = requestedVolume
        setVolume(0f)
    }

    override fun unmute() {
        if (requestedVolume == 0f) setVolume(volumeBeforeMute)
    }

    override fun getApplicationLooper(): Looper = active.getApplicationLooper()

    override fun setMediaItems(mediaItems: List<MediaItem>) = active.setMediaItems(mediaItems)

    override fun setMediaItems(mediaItems: List<MediaItem>, value: Boolean) = active.setMediaItems(mediaItems, value)

    override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, positionMs: Long) = active.setMediaItems(mediaItems, startIndex, positionMs)

    override fun setMediaItem(mediaItem: MediaItem) = active.setMediaItem(mediaItem)

    override fun setMediaItem(mediaItem: MediaItem, positionMs: Long) = active.setMediaItem(mediaItem, positionMs)

    override fun setMediaItem(mediaItem: MediaItem, value: Boolean) = active.setMediaItem(mediaItem, value)

    override fun addMediaItem(mediaItem: MediaItem) = active.addMediaItem(mediaItem)

    override fun addMediaItem(index: Int, mediaItem: MediaItem) = active.addMediaItem(index, mediaItem)

    override fun addMediaItems(mediaItems: List<MediaItem>) = active.addMediaItems(mediaItems)

    override fun addMediaItems(index: Int, mediaItems: List<MediaItem>) = active.addMediaItems(index, mediaItems)

    override fun moveMediaItem(from: Int, to: Int) = active.moveMediaItem(from, to)

    override fun moveMediaItems(from: Int, to: Int, newIndex: Int) = active.moveMediaItems(from, to, newIndex)

    override fun replaceMediaItem(index: Int, mediaItem: MediaItem) = active.replaceMediaItem(index, mediaItem)

    override fun replaceMediaItems(from: Int, to: Int, mediaItems: List<MediaItem>) = active.replaceMediaItems(from, to, mediaItems)

    override fun removeMediaItem(index: Int) = active.removeMediaItem(index)

    override fun removeMediaItems(from: Int, to: Int) = active.removeMediaItems(from, to)

    override fun clearMediaItems() = active.clearMediaItems()

    override fun isCommandAvailable(command: Int): Boolean = active.isCommandAvailable(command)

    override fun canAdvertiseSession(): Boolean = active.canAdvertiseSession()

    override fun getAvailableCommands(): Player.Commands = active.getAvailableCommands()

    override fun prepare() = active.prepare()

    override fun getPlaybackState(): Int = active.getPlaybackState()

    override fun getPlaybackSuppressionReason(): Int = active.getPlaybackSuppressionReason()

    override fun isPlaying(): Boolean = active.isPlaying()

    override fun getPlayerError(): PlaybackException? = active.getPlayerError()

    override fun play() = active.play()

    override fun pause() = active.pause()

    override fun setPlayWhenReady(value: Boolean) = active.setPlayWhenReady(value)

    override fun getPlayWhenReady(): Boolean = active.getPlayWhenReady()

    override fun setRepeatMode(mode: Int) = active.setRepeatMode(mode)

    override fun getRepeatMode(): Int = active.getRepeatMode()

    override fun setShuffleModeEnabled(value: Boolean) = active.setShuffleModeEnabled(value)

    override fun getShuffleModeEnabled(): Boolean = active.getShuffleModeEnabled()

    override fun isLoading(): Boolean = active.isLoading()

    override fun seekToDefaultPosition() = active.seekToDefaultPosition()

    override fun seekToDefaultPosition(index: Int) = active.seekToDefaultPosition(index)

    override fun seekTo(positionMs: Long) = active.seekTo(positionMs)

    override fun seekTo(index: Int, positionMs: Long) = active.seekTo(index, positionMs)

    override fun getSeekBackIncrement(): Long = active.getSeekBackIncrement()

    override fun seekBack() = active.seekBack()

    override fun getSeekForwardIncrement(): Long = active.getSeekForwardIncrement()

    override fun seekForward() = active.seekForward()

    override fun hasPreviousMediaItem(): Boolean = active.hasPreviousMediaItem()

    override fun seekToPreviousMediaItem() = active.seekToPreviousMediaItem()

    override fun getMaxSeekToPreviousPosition(): Long = active.getMaxSeekToPreviousPosition()

    override fun seekToPrevious() = active.seekToPrevious()

    override fun hasNextMediaItem(): Boolean = active.hasNextMediaItem()

    override fun seekToNextMediaItem() = active.seekToNextMediaItem()

    override fun seekToNext() = active.seekToNext()

    override fun setPlaybackParameters(parameters: PlaybackParameters) = active.setPlaybackParameters(parameters)

    override fun setPlaybackSpeed(value: Float) = active.setPlaybackSpeed(value)

    override fun getPlaybackParameters(): PlaybackParameters = active.getPlaybackParameters()

    override fun stop() = active.stop()

    override fun release() = active.release()

    override fun getCurrentTracks(): Tracks = active.getCurrentTracks()

    override fun getTrackSelectionParameters(): TrackSelectionParameters = active.getTrackSelectionParameters()

    override fun setTrackSelectionParameters(parameters: TrackSelectionParameters) = active.setTrackSelectionParameters(parameters)

    override fun getMediaMetadata(): MediaMetadata = active.getMediaMetadata()

    override fun getPlaylistMetadata(): MediaMetadata = active.getPlaylistMetadata()

    override fun setPlaylistMetadata(metadata: MediaMetadata) = active.setPlaylistMetadata(metadata)

    override fun getCurrentManifest(): Any? = active.getCurrentManifest()

    override fun getCurrentTimeline(): Timeline = active.getCurrentTimeline()

    override fun getCurrentPeriodIndex(): Int = active.getCurrentPeriodIndex()

    @Deprecated("Deprecated in Player")
    override fun getCurrentWindowIndex(): Int = active.getCurrentWindowIndex()

    override fun getCurrentMediaItemIndex(): Int = active.getCurrentMediaItemIndex()

    @Deprecated("Deprecated in Player")
    override fun getNextWindowIndex(): Int = active.getNextWindowIndex()

    override fun getNextMediaItemIndex(): Int = active.getNextMediaItemIndex()

    @Deprecated("Deprecated in Player")
    override fun getPreviousWindowIndex(): Int = active.getPreviousWindowIndex()

    override fun getPreviousMediaItemIndex(): Int = active.getPreviousMediaItemIndex()

    override fun getCurrentMediaItem(): MediaItem? = active.getCurrentMediaItem()

    override fun getMediaItemCount(): Int = active.getMediaItemCount()

    override fun getMediaItemAt(index: Int): MediaItem = active.getMediaItemAt(index)

    override fun getDuration(): Long = active.getDuration()

    override fun getCurrentPosition(): Long = active.getCurrentPosition()

    override fun getBufferedPosition(): Long = active.getBufferedPosition()

    override fun getBufferedPercentage(): Int = active.getBufferedPercentage()

    override fun getTotalBufferedDuration(): Long = active.getTotalBufferedDuration()

    @Deprecated("Deprecated in Player")
    override fun isCurrentWindowDynamic(): Boolean = active.isCurrentWindowDynamic()

    override fun isCurrentMediaItemDynamic(): Boolean = active.isCurrentMediaItemDynamic()

    @Deprecated("Deprecated in Player")
    override fun isCurrentWindowLive(): Boolean = active.isCurrentWindowLive()

    override fun isCurrentMediaItemLive(): Boolean = active.isCurrentMediaItemLive()

    override fun getCurrentLiveOffset(): Long = active.getCurrentLiveOffset()

    @Deprecated("Deprecated in Player")
    override fun isCurrentWindowSeekable(): Boolean = active.isCurrentWindowSeekable()

    override fun isCurrentMediaItemSeekable(): Boolean = active.isCurrentMediaItemSeekable()

    override fun isPlayingAd(): Boolean = active.isPlayingAd()

    override fun getCurrentAdGroupIndex(): Int = active.getCurrentAdGroupIndex()

    override fun getCurrentAdIndexInAdGroup(): Int = active.getCurrentAdIndexInAdGroup()

    override fun getContentDuration(): Long = active.getContentDuration()

    override fun getContentPosition(): Long = active.getContentPosition()

    override fun getContentBufferedPosition(): Long = active.getContentBufferedPosition()

    override fun getAudioAttributes(): AudioAttributes = active.getAudioAttributes()

    override fun getAudioSessionId(): Int = active.getAudioSessionId()

    override fun clearVideoSurface() = active.clearVideoSurface()

    override fun clearVideoSurface(surface: Surface?) = active.clearVideoSurface(surface)

    override fun setVideoSurface(surface: Surface?) = active.setVideoSurface(surface)

    override fun setVideoSurfaceHolder(holder: SurfaceHolder?) = active.setVideoSurfaceHolder(holder)

    override fun clearVideoSurfaceHolder(holder: SurfaceHolder?) = active.clearVideoSurfaceHolder(holder)

    override fun setVideoSurfaceView(view: SurfaceView?) = active.setVideoSurfaceView(view)

    override fun clearVideoSurfaceView(view: SurfaceView?) = active.clearVideoSurfaceView(view)

    override fun setVideoTextureView(view: TextureView?) = active.setVideoTextureView(view)

    override fun clearVideoTextureView(view: TextureView?) = active.clearVideoTextureView(view)

    override fun getVideoSize(): VideoSize = active.getVideoSize()

    override fun getSurfaceSize(): Size = active.getSurfaceSize()

    override fun getCurrentCues(): CueGroup = active.getCurrentCues()

    override fun getDeviceInfo(): DeviceInfo = active.getDeviceInfo()

    override fun getDeviceVolume(): Int = active.getDeviceVolume()

    override fun isDeviceMuted(): Boolean = active.isDeviceMuted()

    @Deprecated("Deprecated in Player")
    override fun setDeviceVolume(volume: Int) = active.setDeviceVolume(volume)

    override fun setDeviceVolume(volume: Int, flags: Int) = active.setDeviceVolume(volume, flags)

    @Deprecated("Deprecated in Player")
    override fun increaseDeviceVolume() = active.increaseDeviceVolume()

    override fun increaseDeviceVolume(flags: Int) = active.increaseDeviceVolume(flags)

    @Deprecated("Deprecated in Player")
    override fun decreaseDeviceVolume() = active.decreaseDeviceVolume()

    override fun decreaseDeviceVolume(flags: Int) = active.decreaseDeviceVolume(flags)

    @Deprecated("Deprecated in Player")
    override fun setDeviceMuted(value: Boolean) = active.setDeviceMuted(value)

    override fun setDeviceMuted(value: Boolean, flags: Int) = active.setDeviceMuted(value, flags)

    override fun setAudioAttributes(attributes: AudioAttributes, value: Boolean) = active.setAudioAttributes(attributes, value)

    private inner class Relay(private val listener: Player.Listener) : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = listener.onEvents(this@SwitchablePlayer, events)

        fun onRequestedVolumeChanged(volume: Float) = listener.onVolumeChanged(volume)

        override fun onTimelineChanged(timeline: Timeline, reason: Int) = listener.onTimelineChanged(timeline, reason)

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = listener.onMediaItemTransition(mediaItem, reason)

        override fun onTracksChanged(value: Tracks) = listener.onTracksChanged(value)

        override fun onMediaMetadataChanged(value: MediaMetadata) = listener.onMediaMetadataChanged(value)

        override fun onPlaylistMetadataChanged(value: MediaMetadata) = listener.onPlaylistMetadataChanged(value)

        override fun onIsLoadingChanged(value: Boolean) = listener.onIsLoadingChanged(value)

        override fun onAvailableCommandsChanged(value: Player.Commands) = listener.onAvailableCommandsChanged(value)

        override fun onTrackSelectionParametersChanged(value: TrackSelectionParameters) = listener.onTrackSelectionParametersChanged(value)

        override fun onPlaybackStateChanged(value: Int) = listener.onPlaybackStateChanged(value)

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = listener.onPlayWhenReadyChanged(playWhenReady, reason)

        override fun onPlaybackSuppressionReasonChanged(value: Int) = listener.onPlaybackSuppressionReasonChanged(value)

        override fun onIsPlayingChanged(value: Boolean) = listener.onIsPlayingChanged(value)

        override fun onRepeatModeChanged(value: Int) = listener.onRepeatModeChanged(value)

        override fun onShuffleModeEnabledChanged(value: Boolean) = listener.onShuffleModeEnabledChanged(value)

        override fun onPlayerError(value: PlaybackException) = listener.onPlayerError(value)

        override fun onPlayerErrorChanged(value: PlaybackException?) = listener.onPlayerErrorChanged(value)

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) = listener.onPositionDiscontinuity(oldPosition, newPosition, reason)

        override fun onPlaybackParametersChanged(value: PlaybackParameters) = listener.onPlaybackParametersChanged(value)

        override fun onSeekBackIncrementChanged(value: Long) = listener.onSeekBackIncrementChanged(value)

        override fun onSeekForwardIncrementChanged(value: Long) = listener.onSeekForwardIncrementChanged(value)

        override fun onMaxSeekToPreviousPositionChanged(value: Long) = listener.onMaxSeekToPreviousPositionChanged(value)

        override fun onAudioSessionIdChanged(value: Int) = listener.onAudioSessionIdChanged(value)

        override fun onAudioAttributesChanged(value: AudioAttributes) = listener.onAudioAttributesChanged(value)

        override fun onSkipSilenceEnabledChanged(value: Boolean) = listener.onSkipSilenceEnabledChanged(value)

        override fun onDeviceInfoChanged(value: DeviceInfo) = listener.onDeviceInfoChanged(value)

        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) = listener.onDeviceVolumeChanged(volume, muted)

        override fun onVideoSizeChanged(value: VideoSize) = listener.onVideoSizeChanged(value)

        override fun onSurfaceSizeChanged(width: Int, height: Int) = listener.onSurfaceSizeChanged(width, height)

        override fun onRenderedFirstFrame() = listener.onRenderedFirstFrame()

        override fun onCues(value: CueGroup) = listener.onCues(value)

        override fun onMetadata(value: Metadata) = listener.onMetadata(value)
    }
}
