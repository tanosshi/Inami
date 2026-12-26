package com.tanos.inami.feature.lyrics.overlay

import android.app.AppOpsManager
import android.content.Context
import android.util.Log
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.core.app.NotificationManagerCompat
import androidx.media3.common.Player
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.LyricsRomanizer
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SponsorBlockRepository
import com.tanos.inami.feature.lyrics.cachedTranslationUsable
import com.tanos.inami.feature.lyrics.canAutoTranslate
import com.tanos.inami.feature.lyrics.lyricsLanguageOf
import com.tanos.inami.feature.lyrics.translationDiffers
import com.tanos.inami.feature.lyrics.withLineTexts
import com.tanos.inami.model.FloatingLyricsTranslation
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.FloatingLyricsLayout
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsRomanization
import com.tanos.inami.model.LyricsSample
import com.tanos.inami.model.activeTranslationProviders
import com.tanos.inami.playback.PlaybackSessionListener
import com.tanos.inami.playback.queue.MediaItemMapper
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Floating lyrics live inside the playback service's lifetime instead of a foreground service of their own. They
 * follow the service's own player, so they work without the app ever being opened, and do nothing until it plays:
 * Android also binds the service on its own, for example after a restart to fill the media controls.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class FloatingLyricsOverlay @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val lyricsRepository: Lazy<LyricsRepository>,
    private val sponsorBlock: Lazy<SponsorBlockRepository>,
    private val romanizer: Lazy<LyricsRomanizer>,
) : PlaybackSessionListener {
    private var scope: CoroutineScope? = null
    private var window: FloatingLyricsWindow? = null

    /** Counted, because a recreated screen can start its demo before the old one has finished stopping. */
    private val demos = MutableStateFlow(0)

    override fun onSessionCreated(player: Player) {
        if (scope != null) return
        val sessionScope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main)
        scope = sessionScope
        sessionScope.launch { observe(sessionScope, player) }
    }

    override fun onSessionReleased() {
        scope?.cancel()
        scope = null
        window?.destroy()
        window = null
    }

    /**
     * Shows [sample] in the real window, one line every [DEMO_STEP_MS], until the caller is cancelled. The lyrics of
     * the playing song step aside meanwhile. Needs the overlay permission.
     */
    suspend fun demo(
        sample: LyricsSample,
        look: Flow<FloatingLyricsSettings>,
        onMoved: (FloatingLyricsLayout) -> Unit,
    ) {
        withContext(AndroidUiDispatcher.Main) {
            demos.update { it + 1 }
            val host = FloatingLyricsWindow(context, this, onMoved)
            try {
                val configured = combine(settingsRepository.observeSettings(), look) { settings, shown ->
                    settings.copy(floatingLyrics = shown)
                }.distinctUntilChanged()
                host.configure(configured.first())
                launch { configured.collect(host::configure) }
                val translated = if (sample == LoremLyrics) {
                    flowOf(LoremTranslation)
                } else {
                    translationOf(
                        NowPlaying(sample.songId, sample.title, sample.artist, sample.album),
                        Lyrics.Synced(sample.lines),
                    )
                }
                combine(demoSteps(), translated, look) { step, translation, shown ->
                    demoLyricLines(sample.lines, translation, step, shown)
                }.distinctUntilChanged().collect(host::show)
            } finally {
                host.destroy()
                demos.update { it - 1 }
            }
        }
    }

    private fun demoSteps(): Flow<Int> = flow {
        var step = 0
        while (true) {
            emit(step++)
            delay(DEMO_STEP_MS)
        }
    }

    private suspend fun observe(sessionScope: CoroutineScope, player: Player) {
        player.watch(*PLAYING_EVENTS) { playWhenReady && playbackState != Player.STATE_ENDED && playbackState != Player.STATE_IDLE }
            .distinctUntilChanged()
            .flatMapLatest { playing -> if (playing) allowed() else flowOf(false) }
            .distinctUntilChanged()
            .collectLatest { wanted ->
                if (!wanted) {
                    window?.hide()
                    return@collectLatest
                }
                val host = window ?: createWindow(sessionScope).also { window = it }
                coroutineScope {
                    host.configure(settingsRepository.observeSettings().first())
                    launch { settingsRepository.observeSettings().collect(host::configure) }
                    shownLines(player).collect { lines -> if (lines.isEmpty()) host.hide() else host.show(lines) }
                }
            }
    }

    private fun createWindow(sessionScope: CoroutineScope): FloatingLyricsWindow {
        // Channel of the removed floating-lyrics service; deleted so it doesn't linger in system settings.
        NotificationManagerCompat.from(context).deleteNotificationChannel(LEGACY_CHANNEL_ID)
        return FloatingLyricsWindow(context, sessionScope) { moved ->
            sessionScope.launch {
                settingsRepository.updateFloatingLyrics {
                    it.copy(layout = it.layout.copy(side = moved.side, verticalPermille = moved.verticalPermille))
                }
            }
        }
    }

    private fun allowed(): Flow<Boolean> = combine(
        settingsRepository.observeSettings().map { it.floatingLyricsEnabled }.distinctUntilChanged(),
        overlayPermission(),
        demos,
    ) { enabled, permitted, demos -> enabled && permitted && demos == 0 }

    private fun overlayPermission(): Flow<Boolean> = callbackFlow {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val listener = AppOpsManager.OnOpChangedListener { _, _ -> trySend(OverlayPermission.canDrawOverlays(context)) }
        appOps.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, context.packageName, listener)
        send(OverlayPermission.canDrawOverlays(context))
        awaitClose { appOps.stopWatchingMode(listener) }
    }.distinctUntilChanged()

    private data class NowPlaying(val songId: Long, val title: String, val artist: String, val album: String)

    private data class SongLyrics(val songId: Long, val lines: List<LyricLine>, val translated: Map<Long, String>)

    private fun shownLines(player: Player): Flow<List<FloatingLyricLine>> = combine(
        nowPlaying(player)
            .distinctUntilChanged { a, b -> a?.songId == b?.songId }
            .flatMapLatest { song -> if (song == null) flowOf(null) else lyricsOf(song) }
            .distinctUntilChanged()
            .flatMapLatest { lyrics ->
                if (lyrics == null) flowOf(null) else activeIndex(player, lyrics.lines).map { lyrics to it }
            },
        settingsRepository.observeSettings().map { it.floatingLyrics }.distinctUntilChanged(),
    ) { active, look ->
        active?.let { (lyrics, index) -> floatingLyricLines(lyrics.lines, lyrics.translated, index, look, lyrics.songId) }.orEmpty()
    }.distinctUntilChanged()

    private fun nowPlaying(player: Player): Flow<NowPlaying?> = player.watch(*SONG_EVENTS) {
        currentMediaItem?.let { item ->
            NowPlaying(
                songId = MediaItemMapper.songIdOf(item.mediaId),
                title = (mediaMetadata.title ?: item.mediaMetadata.title)?.toString().orEmpty(),
                artist = (mediaMetadata.artist ?: item.mediaMetadata.artist)?.toString().orEmpty(),
                album = (mediaMetadata.albumTitle ?: item.mediaMetadata.albumTitle)?.toString().orEmpty(),
            )
        }
    }

    /** Emits null until synced lyrics are there. Nobody else loads them while the app is closed, so this asks for them. */
    private fun lyricsOf(song: NowPlaying): Flow<SongLyrics?> = channelFlow {
        val repository = lyricsRepository.get()
        var requested = false
        repository.observeLyrics(song.songId)
            .distinctUntilChanged()
            .collectLatest { lyrics ->
                if (lyrics !is Lyrics.Synced) {
                    send(null)
                    if (!requested) {
                        requested = true
                        this@channelFlow.launch { quietly("load") { repository.load(song.songId, song.title, song.artist, song.album) } }
                    }
                } else {
                    combine(linesOf(lyrics), translationOf(song, lyrics)) { lines, translated -> SongLyrics(song.songId, lines, translated) }
                        .collect { send(it) }
                }
            }
    }

    /** There is no room for a third line here, so Latin letters only show when they replace the original. */
    private fun linesOf(original: Lyrics.Synced): Flow<List<LyricLine>> = settingsRepository.observeSettings()
        .map { it.lyricsRomanization == LyricsRomanization.REPLACE }
        .distinctUntilChanged()
        .flatMapLatest { replaced ->
            if (!replaced) return@flatMapLatest flowOf(original.lines)
            romanizer.get().observe(original)
                .map { letters -> if (letters == null) original.lines else original.withLineTexts(letters.lines).lines }
                .onStart { emit(original.lines) }
        }
        .distinctUntilChanged()

    private fun translationOf(song: NowPlaying, original: Lyrics.Synced): Flow<Map<Long, String>> =
        settingsRepository.observeSettings()
            .map { it.floatingLyrics.layout.translation != FloatingLyricsTranslation.OFF }
            .distinctUntilChanged()
            .transformLatest { wanted ->
                emit(emptyMap())
                if (!wanted) return@transformLatest
                val repository = lyricsRepository.get()
                coroutineScope {
                    launch { requestTranslation(song, original) }
                    combine(repository.observeTranslation(song.songId), repository.observeTargetLanguage()) { found, target ->
                        found?.lyrics?.takeIf {
                            found.language.equals(target, ignoreCase = true) && cachedTranslationUsable(it) && translationDiffers(original, it)
                        }
                    }.collect { translated ->
                        emit((translated as? Lyrics.Synced)?.lines.orEmpty().associate { it.startMs to it.text })
                    }
                }
            }
            .distinctUntilChanged()

    private suspend fun requestTranslation(song: NowPlaying, original: Lyrics.Synced) = quietly("translate") {
        val repository = lyricsRepository.get()
        val target = repository.observeTargetLanguage().first()
        val cached = repository.observeTranslation(song.songId).first()
        val wanted = canAutoTranslate(
            hasProviders = settingsRepository.observeSettings().first().activeTranslationProviders().isNotEmpty(),
            lyrics = original,
            detectedLang = lyricsLanguageOf(original),
            targetLang = target,
            hasTranslation = false,
        )
        if (wanted && cached?.language?.equals(target, ignoreCase = true) != true) {
            repository.translate(song.songId, song.title, song.artist)
        } else {
            null
        }
    }

    /** Sleeps until the next line is due instead of polling; the cap re-reads the clock for drift and skipped parts. */
    private fun activeIndex(player: Player, lines: List<LyricLine>): Flow<Int> = combine(
        player.watch(*POSITION_EVENTS) { isPlaying to playbackParameters.speed },
        settingsRepository.observeSettings().map { it.lyricsTimingOffsetMs }.distinctUntilChanged(),
    ) { (moving, speed), offsetMs -> Triple(moving, speed, offsetMs) }
        .transformLatest { (moving, speed, offsetMs) ->
            while (true) {
                val positionMs = sponsorBlock.get().lyricsPosition(player.currentPosition.coerceAtLeast(0L)) + offsetMs
                val index = activeLyricIndex(lines, positionMs)
                emit(index)
                if (!moving) return@transformLatest
                val next = lines.getOrNull(index + 1) ?: return@transformLatest
                delay(((next.startMs - positionMs) / speed.coerceAtLeast(0.1f)).toLong().coerceIn(MIN_WAIT_MS, MAX_WAIT_MS))
            }
        }
        .distinctUntilChanged()

    private suspend fun quietly(what: String, block: suspend () -> InamiResult<*>?) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "$what failed", failure)
        }
    }

    private fun <T> Player.watch(vararg events: Int, read: Player.() -> T): Flow<T> = callbackFlow {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, fired: Player.Events) {
                if (fired.containsAny(*events)) trySend(read())
            }
        }
        addListener(listener)
        awaitClose { removeListener(listener) }
    }.onStart { emit(read()) }.buffer(Channel.CONFLATED)

    private companion object {
        const val TAG = "FloatingLyrics"
        const val LEGACY_CHANNEL_ID = "floating_lyrics"
        const val DEMO_STEP_MS = 2_000L
        const val MIN_WAIT_MS = 16L
        const val MAX_WAIT_MS = 1_000L
        val PLAYING_EVENTS = intArrayOf(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)
        val SONG_EVENTS = intArrayOf(
            Player.EVENT_MEDIA_ITEM_TRANSITION,
            Player.EVENT_MEDIA_METADATA_CHANGED,
            Player.EVENT_TIMELINE_CHANGED,
        )
        val POSITION_EVENTS = intArrayOf(
            Player.EVENT_IS_PLAYING_CHANGED,
            Player.EVENT_POSITION_DISCONTINUITY,
            Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
            Player.EVENT_MEDIA_ITEM_TRANSITION,
        )
    }
}
