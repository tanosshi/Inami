package com.tanos.inami.feature.widget.sync

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import android.widget.RemoteViews
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.tanos.inami.feature.widget.glance.DirectWidgetRenderer
import com.tanos.inami.feature.widget.glance.WidgetPanel
import com.tanos.inami.feature.widget.glance.decodeSnapshot
import com.tanos.inami.feature.widget.glance.panel
import com.tanos.inami.feature.widget.glance.ui.WidgetContent
import androidx.glance.appwidget.state.updateAppWidgetState
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.ArtworkColorRepository
import com.tanos.inami.feature.widget.data.WidgetStudioRepository
import com.tanos.inami.feature.widget.data.WidgetStudioSettings
import com.tanos.inami.feature.widget.data.defaultLayout
import com.tanos.inami.feature.widget.glance.InamiMusicWidget
import com.tanos.inami.feature.widget.glance.WidgetReceivers
import com.tanos.inami.feature.widget.glance.WidgetStateKeys
import com.tanos.inami.feature.widget.glance.encodeSnapshot
import com.tanos.inami.feature.widget.glance.encodeStyle
import com.tanos.inami.feature.widget.glance.writeRender
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.OutputInfo
import com.tanos.inami.feature.widget.model.OutputKind
import com.tanos.inami.feature.widget.model.WidgetElement
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetLayout
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.model.WidgetStyle
import com.tanos.inami.feature.widget.render.WidgetArtwork
import com.tanos.inami.model.Lyrics
import com.tanos.inami.playback.audio.AndroidOutputKind
import com.tanos.inami.playback.audio.AndroidOutputRoute
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import com.tanos.inami.common.InamiResult

@Singleton
class WidgetSyncEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val scope: CoroutineScope,
    private val bridge: PlaybackSessionBridge,
    private val repository: WidgetStudioRepository,
    private val outputMonitor: AndroidOutputRouteMonitor,
    private val lyricsRepository: LyricsRepository,
    @param:LocalBackend private val favorites: FavoritesRepository,
    private val settingsRepository: SettingsRepository,
    private val artworkColors: ArtworkColorRepository,
    private val artwork: WidgetArtwork,
) {
    private val started = AtomicBoolean(false)
    private val installed = MutableStateFlow<Map<Int, WidgetFamily>>(emptyMap())
    private val screenOn = MutableStateFlow(true)
    private val pushRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val live = MutableStateFlow(NowPlayingSnapshot())
    private val lastPushed = ConcurrentHashMap<Int, Int>()
    private val lyricLoadsAttempted = ConcurrentHashMap.newKeySet<Long>()
    private val leanRetries = ConcurrentHashMap.newKeySet<Int>()
    private val pushMutex = Mutex()

    val snapshot: StateFlow<NowPlayingSnapshot> = live.asStateFlow()

    val installedWidgets: StateFlow<Map<Int, WidgetFamily>> = installed.asStateFlow()

    fun currentSnapshot(): NowPlayingSnapshot = live.value

    fun start() {
        if (!started.compareAndSet(false, true)) return
        installed.value = WidgetReceivers.installed(context)
        screenOn.value = context.getSystemService(PowerManager::class.java)?.isInteractive != false
        registerSystemReceiver()
        scope.launch { runSafely("sync") { run() } }
        scope.launch { runSafely("previews") { publishPreviews() } }
    }

    fun onWidgetsChanged() {
        start()
        scope.launch { runSafely("refresh") { refreshInstalled() } }
    }

    fun onWidgetsRemoved(appWidgetIds: List<Int>) {
        appWidgetIds.forEach(lastPushed::remove)
        scope.launch {
            runSafely("remove") {
                repository.removeInstances(appWidgetIds)
                refreshInstalled()
            }
        }
    }

    fun requestPush() {
        lastPushed.clear()
        pushRequests.tryEmit(Unit)
    }

    suspend fun redraw(appWidgetId: Int) = pushMutex.withLock {
        lastPushed.remove(appWidgetId)
        val glanceId = runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) }.getOrNull() ?: return@withLock
        val family = installed.value[appWidgetId] ?: WidgetReceivers.familyOf(context, appWidgetId)
        runSafely("redraw") {
            val prefs = getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
            val frame = Frame(
                style = repository.styleFor(appWidgetId, family),
                snapshot = decodeSnapshot(prefs[WidgetStateKeys.Snapshot]) ?: live.value,
                panel = prefs.panel(),
                lean = prefs[WidgetStateKeys.Lean] == true,
            )
            publish(appWidgetId, glanceId, family, frame)
        }
    }

    /**
     * A Glance session hit an error. The first time, the widget keeps its last frame and is redrawn
     * lean in case bitmaps were the cause; returns false once that retry was already spent.
     */
    fun onRenderFailed(appWidgetId: Int): Boolean {
        if (!leanRetries.add(appWidgetId)) return false
        lastPushed.remove(appWidgetId)
        scope.launch {
            runSafely("recover") {
                val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
                updateAppWidgetState(context, glanceId) { prefs -> prefs[WidgetStateKeys.Lean] = true }
                redraw(appWidgetId)
            }
        }
        return true
    }

    private suspend fun refreshInstalled() {
        val current = WidgetReceivers.installed(context)
        repository.ensureInstances(current)
        installed.value = current
        pushRequests.tryEmit(Unit)
    }

    private suspend fun run() {
        val restored = repository.snapshot().lastSnapshot?.idle(sessionActive = false) ?: NowPlayingSnapshot()
        live.value = restored
        installed.value.takeIf { it.isNotEmpty() }?.let { widgets ->
            repository.ensureInstances(widgets)
            repository.retainInstances(widgets.keys)
        }
        installed.map { it.isNotEmpty() }.distinctUntilChanged().collectLatestSafely { active ->
            if (active) sync(restored)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private suspend fun sync(restored: NowPlayingSnapshot) = coroutineScope {
        var lastKnown = restored
        val styles = repository.instances.stateIn(this)
        val playback = combine(
            bridge.reads(),
            outputMonitor.path.map { it.route.toOutputInfo() }.distinctUntilChanged(),
            favorites.observeFavorites(),
        ) { read, output, liked ->
            val snapshot = when {
                read == null -> lastKnown.idle(sessionActive = false)
                !read.hasMedia -> lastKnown.idle(sessionActive = true)
                else -> read.also { lastKnown = it }
            }
            snapshot.copy(output = output, liked = snapshot.songId in liked)
        }
            .distinctUntilChanged()
            .mapLatest { snapshot -> snapshot.copy(artSeed = snapshot.artworkUri?.let { artworkColors.colorFor(it) }) }
            .onEach { live.value = it }
            .stateIn(this, SharingStarted.Eagerly, live.value)

        launch {
            playback.filter { it.hasMedia }
                .distinctUntilChangedBy { Triple(it.songId, it.title, it.artworkUri) }
                .debounce(PERSIST_DEBOUNCE_MS)
                .collectLatestSafely { repository.saveLastSnapshot(it.idle(sessionActive = false).copy(lyrics = null)) }
        }

        val lyrics = combine(
            playback.map { it.songId }.distinctUntilChanged(),
            styles.map { map -> map.values.any { it.layout.needsLyrics } }.distinctUntilChanged(),
        ) { songId, needed -> songId.takeIf { needed } }
            .distinctUntilChanged()
            .flatMapLatest { songId -> if (songId == null) flowOf<Lyrics>(Lyrics.None) else observeLyrics(songId) }

        val inputs = combine(
            playback,
            styles,
            lyrics,
            settingsRepository.observeSettings().map { it.lyricsTimingOffsetMs.toLong() }.distinctUntilChanged(),
            repository.settings,
        ) { snapshot, styleMap, songLyrics, offset, settings -> RenderInputs(snapshot, styleMap, songLyrics, offset, settings, installed.value) }

        combine(inputs, screenOn, pushRequests.onStart { emit(Unit) }) { input, on, _ -> input to on }
            .collectLatestSafely { (input, on) -> if (on) renderLoop(input) }
    }

    private fun observeLyrics(songId: Long): Flow<Lyrics> = lyricsRepository.observeLyrics(songId).onEach { lyrics ->
        if (lyrics == Lyrics.None && lyricLoadsAttempted.add(songId)) {
            val snapshot = live.value
            scope.launch {
                var failed = true
                runSafely("lyrics") {
                    failed = lyricsRepository.load(songId, snapshot.title, snapshot.artist, snapshot.album) is InamiResult.Error
                }
                // Without a connection, for example: asked again when the song plays the next time.
                if (failed) lyricLoadsAttempted.remove(songId)
            }
        }
    }

    private suspend fun renderLoop(input: RenderInputs) {
        withContext(NonCancellable) { push(input, installed.value.keys) }
        val progressIds = installed.value.keys.filter { id -> input.styleFor(id).needsProgressTicks() }
        val lyricIds = installed.value.keys.filter { id -> input.styleFor(id).layout.needsLyrics }
        val interval = input.settings.progressRefreshSec * 1000L
        var nextProgress = if (progressIds.isNotEmpty() && interval > 0) SystemClock.elapsedRealtime() + interval else Long.MAX_VALUE
        while (input.snapshot.isPlaying && (nextProgress != Long.MAX_VALUE || lyricIds.isNotEmpty())) {
            val now = SystemClock.elapsedRealtime()
            val position = (bridge.positionMs() ?: input.snapshot.livePositionMs(now)) + input.lyricOffsetMs
            val nextLyric = if (lyricIds.isNotEmpty()) nextLyricChange(input.lyrics, position)?.let { now + it } ?: Long.MAX_VALUE else Long.MAX_VALUE
            val wake = minOf(nextProgress, nextLyric)
            if (wake == Long.MAX_VALUE) return
            delay((wake - now).coerceAtLeast(MIN_TICK_MS))
            val woke = SystemClock.elapsedRealtime()
            val targets = buildSet {
                if (woke >= nextProgress) addAll(progressIds)
                if (woke >= nextLyric) addAll(lyricIds)
            }
            if (woke >= nextProgress) nextProgress = woke + interval
            push(input, targets)
        }
    }

    private suspend fun push(input: RenderInputs, targets: Collection<Int>) = pushMutex.withLock {
        if (targets.isEmpty()) return@withLock
        val now = SystemClock.elapsedRealtime()
        val position = if (input.snapshot.sessionActive) bridge.positionMs() ?: input.snapshot.positionMs else input.snapshot.positionMs
        val base = input.snapshot.copy(positionMs = position, sampledAtElapsedMs = now)
        if (input.lyrics != Lyrics.None) live.value = base.copy(lyrics = lyricWindow(input.lyrics, position + input.lyricOffsetMs))
        artwork.load(base.artworkUri)
        val manager = GlanceAppWidgetManager(context)
        val families = installed.value
        // Widgets render side by side so a tap reaches every one of them at once, not one after another.
        coroutineScope {
            for (appWidgetId in targets) {
                val style = input.styleFor(appWidgetId)
                val snapshot = base.trimmedFor(style, input, position)
                val snapshotJson = encodeSnapshot(snapshot)
                val styleJson = encodeStyle(style)
                val key = 31 * snapshotJson.hashCode() + styleJson.hashCode()
                if (lastPushed[appWidgetId] == key) continue
                val glanceId = runCatching { manager.getGlanceIdBy(appWidgetId) }.getOrNull() ?: continue
                launch {
                    try {
                        var panel = WidgetPanel.NONE
                        var lean = false
                        updateAppWidgetState(context, glanceId) { prefs ->
                            if (prefs.writeRender(snapshotJson, styleJson)) leanRetries.remove(appWidgetId)
                            panel = prefs.panel()
                            lean = prefs[WidgetStateKeys.Lean] == true
                        }
                        publish(appWidgetId, glanceId, families[appWidgetId] ?: WidgetFamily.LARGE, Frame(style, snapshot, panel, lean))
                        lastPushed[appWidgetId] = key
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w(TAG, "Widget $appWidgetId update failed", error)
                    }
                }
            }
        }
    }

    /**
     * Composes in this process and hands the views straight to the launcher. A Glance session runs as
     * a WorkManager job, which Android defers in the background, so a pause or a song change could sit
     * unseen for minutes. Pre-12 list widgets still need a session to serve their rows.
     */
    private suspend fun publish(appWidgetId: Int, glanceId: GlanceId, family: WidgetFamily, frame: Frame) {
        val widget = InamiMusicWidget(family)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && frame.style.layout == WidgetLayout.QUEUE) {
            widget.update(context, glanceId)
            return
        }
        val manager = AppWidgetManager.getInstance(context) ?: return widget.update(context, glanceId)
        val options = manager.getAppWidgetOptions(appWidgetId)
        artwork.load(frame.snapshot.artworkUri)
        suspend fun views(lean: Boolean): RemoteViews =
            DirectWidgetRenderer.render(context, options) {
                WidgetContent(frame.style, frame.snapshot, frame.panel, artwork, interactive = true, lean = lean, appWidgetId = appWidgetId)
            } ?: widget.compose(context, glanceId, options)
        try {
            manager.updateAppWidget(appWidgetId, views(frame.lean))
        } catch (tooLarge: IllegalArgumentException) {
            // The launcher's bitmap budget scales with its screen and size buckets; halve the bitmaps once and retry.
            var leanApplied = false
            updateAppWidgetState(context, glanceId) { prefs ->
                leanApplied = prefs[WidgetStateKeys.Lean] != true
                prefs[WidgetStateKeys.Lean] = true
            }
            if (!leanApplied) throw tooLarge
            Log.w(TAG, "Widget $appWidgetId too large, rendering lean", tooLarge)
            manager.updateAppWidget(appWidgetId, views(lean = true))
        }
    }

    private fun NowPlayingSnapshot.trimmedFor(style: WidgetStyle, input: RenderInputs, positionMs: Long): NowPlayingSnapshot {
        val timed = style.needsProgressTicks() || style.shows(WidgetElement.TIMES)
        return copy(
            positionMs = if (timed) positionMs else 0L,
            sampledAtElapsedMs = if (timed) sampledAtElapsedMs else 0L,
            history = if (style.layout.needsQueue) history else emptyList(),
            upNext = if (style.layout.needsQueue) upNext else emptyList(),
            lyrics = if (style.layout.needsLyrics) lyricWindow(input.lyrics, positionMs + input.lyricOffsetMs) else null,
        )
    }

    private suspend fun publishPreviews() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        if (repository.snapshot().previewsVersion >= PREVIEWS_VERSION) return
        val manager = GlanceAppWidgetManager(context)
        val allPublished = WidgetReceivers.byFamily.values.all { receiver ->
            manager.setWidgetPreviews(receiver.kotlin) == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS
        }
        if (allPublished) repository.markPreviewsPublished(PREVIEWS_VERSION)
    }

    private fun registerSystemReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON -> screenOn.value = true
                    Intent.ACTION_SCREEN_OFF -> screenOn.value = false
                    Intent.ACTION_CONFIGURATION_CHANGED -> requestPush()
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private suspend fun <T> Flow<T>.collectLatestSafely(action: suspend (T) -> Unit) {
        collectLatest { value -> runSafely("collect") { action(value) } }
    }

    private suspend fun runSafely(label: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Widget $label failed", error)
        }
    }

    private class Frame(val style: WidgetStyle, val snapshot: NowPlayingSnapshot, val panel: WidgetPanel, val lean: Boolean)

    private data class RenderInputs(
        val snapshot: NowPlayingSnapshot,
        val styles: Map<Int, WidgetStyle>,
        val lyrics: Lyrics,
        val lyricOffsetMs: Long,
        val settings: WidgetStudioSettings,
        val families: Map<Int, WidgetFamily>,
    ) {
        fun styleFor(appWidgetId: Int): WidgetStyle =
            styles[appWidgetId] ?: WidgetPresets.defaultFor((families[appWidgetId] ?: WidgetFamily.LARGE).defaultLayout())
    }

    private companion object {
        const val TAG = "InamiWidgets"
        const val PERSIST_DEBOUNCE_MS = 1_500L
        const val MIN_TICK_MS = 250L
        const val PREVIEWS_VERSION = 1
    }
}

private fun WidgetStyle.needsProgressTicks(): Boolean = shows(WidgetElement.PROGRESS) || layout == WidgetLayout.BAR

private fun NowPlayingSnapshot.idle(sessionActive: Boolean): NowPlayingSnapshot =
    copy(isPlaying = false, isBuffering = false, sessionActive = sessionActive, sampledAtElapsedMs = 0L)

private fun AndroidOutputRoute.toOutputInfo(): OutputInfo = when (kind) {
    AndroidOutputKind.SPEAKER -> OutputInfo("This phone", OutputKind.PHONE)
    AndroidOutputKind.BLUETOOTH -> OutputInfo(name, OutputKind.BLUETOOTH)
    AndroidOutputKind.WIRED -> OutputInfo(name, OutputKind.HEADPHONES)
    AndroidOutputKind.USB -> OutputInfo(name, OutputKind.USB)
    AndroidOutputKind.OTHER -> OutputInfo(name, OutputKind.OTHER)
}
