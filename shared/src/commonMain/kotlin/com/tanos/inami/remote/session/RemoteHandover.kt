package com.tanos.inami.remote.session

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.remote.backend.RemoteUris
import com.tanos.inami.remote.transport.RemoteResult
import com.tanos.inami.remote.ui.RemoteErrorMessages
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "Continue here" and "Continue on <device>" (D1): the only way the current song moves between devices. The
 * queue carries over from the same position and the device that hands over stops playing. Switching between
 * Control and Play here without these actions never starts, pauses or seeks either player.
 */
class RemoteHandover(
    private val manager: InamiSessionManager,
    private val switchTimeoutMs: Long = SWITCH_TIMEOUT_MS,
) {
    /** Control → Play here: this device carries on the other device's queue. Returns a failure message or null. */
    suspend fun continueHere(): String? {
        val control = active(RemoteSessionMode.CONTROL) ?: return "Connect to another device first"
        val deviceId = control.context.deviceId
        val name = deviceName(deviceId)
        val state = control.playback.state.value
        if (state.currentIndex !in state.queue.indices) return "Nothing is playing on $name"
        val positionMs = control.playback.positionState.value.positionMs
        val (songs, index) = window(state.queue, state.currentIndex)
        val here = switchTo(deviceId, RemoteSessionMode.PLAY_HERE) ?: return "Couldn't start playing $name's library here"
        here.playback.setQueueAt(songs.map { it.handoverSpec() }, index, positionMs)
        return when (val paused = here.context.transport.pause()) {
            is RemoteResult.Success -> null
            is RemoteResult.Failure -> "Playing here · " + RemoteErrorMessages.forCode(paused.code, name)
        }
    }

    /** Play here → Control: the other device carries on this device's queue of its songs. */
    suspend fun continueOn(): String? {
        val here = active(RemoteSessionMode.PLAY_HERE) ?: return "Play another device's library here first"
        val deviceId = here.context.deviceId
        val name = deviceName(deviceId)
        val state = here.playback.state.value
        val current = state.queue.getOrNull(state.currentIndex) ?: return "Nothing is playing here"
        if (!current.isFrom(deviceId)) return "This song isn't in $name's library"
        // Only the other device's songs can move there; this device's own songs stay here.
        val theirs = state.queue.withIndex().filter { it.value.isFrom(deviceId) }
        val (songs, index) = window(theirs.map { it.value }, theirs.indexOfFirst { it.index == state.currentIndex })
        val positionMs = here.playback.positionState.value.positionMs
        val local = here.playback
        val control = switchTo(deviceId, RemoteSessionMode.CONTROL) ?: return "Couldn't connect to $name"
        control.playback.setQueueAt(songs.map { it.handoverSpec() }, index, positionMs)
        local.pause()
        return null
    }

    private fun active(mode: RemoteSessionMode): RemoteBackendServices? =
        (manager.activeServices.value as? RemoteBackendServices)?.takeIf { it.mode == mode }

    /** The other mode's services once its connection is up, so the first command isn't refused. */
    private suspend fun switchTo(deviceId: String, mode: RemoteSessionMode): RemoteBackendServices? {
        manager.connect(deviceId, mode)
        return withTimeoutOrNull(switchTimeoutMs) {
            manager.activeSession.first { it is InamiSession.RemoteConnected && it.device.id == deviceId && it.mode == mode }
            manager.activeServices.first { it is RemoteBackendServices && it.context.deviceId == deviceId && it.mode == mode }
        } as RemoteBackendServices?
    }

    private fun deviceName(deviceId: String): String =
        manager.knownDevices.value.firstOrNull { it.id == deviceId }?.displayName ?: "the other device"

    private fun Song.isFrom(deviceId: String) = RemoteUris.parseSong(sourceUri)?.first == deviceId

    private fun Song.handoverSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        album = album,
        artworkUri = artworkUri,
        durationMs = durationMs,
        source = SongSource.REMOTE,
        mimeType = mimeType,
    )

    companion object {
        private const val SWITCH_TIMEOUT_MS = 15_000L
        private const val MAX_SONGS = 10_000

        /** At most [MAX_SONGS] around [index], and where [index] lands in them. */
        internal fun <T> window(items: List<T>, index: Int, max: Int = MAX_SONGS): Pair<List<T>, Int> {
            if (items.size <= max) return items to index
            val start = (index - max / 2).coerceIn(0, items.size - max)
            return items.subList(start, start + max) to index - start
        }
    }
}
