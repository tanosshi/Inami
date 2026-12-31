package com.tanos.inami

import android.util.Log
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.diagnostics.ProfiledDiagnostics
import com.tanos.inami.diagnostics.fieldsOf
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.network.http.ConnectivityMonitor
import dagger.Lazy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Tells the testing log about settings, player, queue and connection: every change, and all of it when a bug is marked. */
internal class TestersWatch(
    private val settings: Lazy<SettingsRepository>,
    private val player: Lazy<PlayerController>,
    private val connectivity: Lazy<ConnectivityMonitor>,
    private val scope: CoroutineScope,
) {
    @Volatile private var latest: AppSettings? = null

    fun start() {
        ProfiledDiagnostics.provideState("settings") {
            latest?.let { fieldsOf(it.withoutPrivateValues().toString()).entries.joinToString("\n") { (name, value) -> "$name = $value" } }.orEmpty()
        }
        ProfiledDiagnostics.provideState("player") { describePlayer(player.get().state.value) }
        ProfiledDiagnostics.provideState("queue") { describeQueue(player.get().state.value) }
        ProfiledDiagnostics.provideState("connection") { connectivity.get().state.value.toString() }
        follow("settings") {
            settings.get().observeSettings().map { value ->
                latest = value
                fieldsOf(value.withoutPrivateValues().toString())
            }.changes { before, now ->
                for ((name, value) in now) {
                    val old = before[name]
                    if (old != value) {
                        PerfDiagnostics.event("settings_change") { "name=$name from=${PerfDiagnostics.quote(old?.take(300))} to=${PerfDiagnostics.quote(value.take(300))}" }
                    }
                }
            }
        }
        follow("connection") {
            connectivity.get().state.changes { before, now -> PerfDiagnostics.event("connection") { "now=${PerfDiagnostics.quote(now)} before=${PerfDiagnostics.quote(before)}" } }
        }
        follow("player") {
            player.get().structuralState.map { state ->
                "queue=${state.queue.size} index=${state.currentIndex} repeat=${state.repeatMode} shuffle=${state.shuffleEnabled} smart=${state.smartShuffleEnabled} " +
                    "songId=${state.currentSong?.id} source=${state.currentSong?.source} " +
                    "shownError=${PerfDiagnostics.quote(state.playbackError)} failures=${PerfDiagnostics.quote(state.streamErrors)}"
            }.changes { _, now -> PerfDiagnostics.event("player_shows") { now } }
        }
    }

    private suspend fun <T> Flow<T>.changes(report: (before: T, now: T) -> Unit) {
        var last: T? = null
        distinctUntilChanged().collect { now ->
            last?.let { report(it, now) }
            last = now
        }
    }

    private fun follow(name: String, block: suspend () -> Unit) {
        scope.launch(Dispatchers.Default) {
            runCatching { block() }.onFailure { Log.w("TestersWatch", "Stopped following $name", it) }
        }
    }
}

/** Names, addresses, folders and keys someone typed in stay out of the log. */
private fun AppSettings.withoutPrivateValues(): AppSettings = copy(
    soulseekUsername = if (soulseekUsername.isEmpty()) "" else "<set>",
    ytDlpCustomArguments = if (ytDlpCustomArguments.isEmpty()) "" else "<${ytDlpCustomArguments.length} characters>",
    customMetadataProviders = customMetadataProviders.map { it.copy(urlTemplate = "", requestBodyTemplate = "", headers = emptyMap()) },
    downloadTreeUri = downloadTreeUri?.let { "<set>" },
)

private fun describePlayer(state: PlaybackState): String = buildString {
    val song = state.currentSong
    appendLine("song = ${song?.let { "${it.artist} - ${it.title} (id ${it.id}, ${it.source}, ${it.streamSourceBackend}, ${it.mimeType}, ${it.durationMs} ms)" } ?: "none"}")
    appendLine("playing = ${state.isPlaying}, buffering = ${state.isBuffering}, position = ${state.positionMs} of ${state.durationMs} ms")
    appendLine("index = ${state.currentIndex} of ${state.queue.size}, repeat = ${state.repeatMode}, shuffle = ${state.shuffleEnabled}, smart shuffle = ${state.smartShuffleEnabled}")
    appendLine("radio = ${state.songRadioState}, online radio on hold = ${state.onlineRadioOnHold}, order preparing = ${state.smartQueuePreparing}")
    appendLine("shown error = ${state.playbackError}, notice = ${state.playbackNotice}")
    state.streamErrors.forEach { appendLine("source failure = $it") }
}

private fun describeQueue(state: PlaybackState): String = buildString {
    val order = state.playOrder.ifEmpty { state.queue.indices.toList() }
    val at = order.indexOf(state.currentIndex).coerceAtLeast(0)
    val shown = (at - QUEUE_AROUND).coerceAtLeast(0) until (at + QUEUE_AROUND).coerceAtMost(order.size)
    appendLine("${state.queue.size} songs, playing number ${at + 1}; showing ${shown.first + 1} to ${shown.last + 1} in play order")
    for (position in shown) {
        val song = state.queue.getOrNull(order[position]) ?: continue
        appendLine("${if (position == at) ">" else " "} ${position + 1}. ${song.artist} - ${song.title} (id ${song.id}, ${song.source}, ${song.streamSourceBackend}, ${song.durationMs} ms)")
    }
}

private const val QUEUE_AROUND = 100
