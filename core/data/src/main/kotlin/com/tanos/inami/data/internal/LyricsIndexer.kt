package com.tanos.inami.data.internal

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.IndexState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.scan.LocalLyricsReader
import com.tanos.inami.data.metadata.SimpleLrcParser
import com.tanos.inami.data.metadata.translation.LyricsLanguageDetector
import com.tanos.inami.database.LyricsIndexStateEntity
import com.tanos.inami.database.LyricsSearchIndexEntity
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.LyricsIndexSnapshot
import com.tanos.inami.model.LyricsIndexStatus
import com.tanos.inami.model.Lyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LyricsIndexer @Inject constructor(
    private val songDao: SongDao,
    private val metadataCacheDao: MetadataCacheDao,
    private val localLyricsReader: LocalLyricsReader,
    private val settingsRepository: SettingsRepository,
    private val languageDetector: LyricsLanguageDetector,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
    @ApplicationScope private val applicationScope: CoroutineScope,
) {
    private val _state = MutableStateFlow<IndexState>(IndexState.Idle)

    @Volatile
    private var pauseRequested = false

    @Volatile
    private var cancelRequested = false

    private var resumeFromIndex = 0

    private var lastSavedState: IndexState? = null
    private var lastSavedAtNs = 0L

    fun observeState(): Flow<IndexState> = _state.asStateFlow()

    fun snapshotState(): IndexState = _state.value

    /** Cheap check for unprocessed songs. Lets the worker skip going foreground when idle. */
    suspend fun pendingCount(): Int = (songDao.activeCount() - metadataCacheDao.getProcessedCount()).coerceAtLeast(0)

    private suspend fun publishState(state: IndexState) {
        _state.value = state
        // Each save rewrites the settings file and re-emits AppSettings app-wide; progress ticks are capped.
        val now = System.nanoTime()
        val progressTick = state is IndexState.Indexing || state is IndexState.Paused
        if (progressTick && state == lastSavedState) return
        if (progressTick && lastSavedState?.let { it::class } == state::class && now - lastSavedAtNs < SNAPSHOT_SAVE_INTERVAL_NS) return
        lastSavedState = state
        lastSavedAtNs = now
        when (state) {
            is IndexState.Idle -> settingsRepository.setLyricsIndexSnapshot(LyricsIndexSnapshot())
            is IndexState.Indexing -> settingsRepository.setLyricsIndexSnapshot(
                LyricsIndexSnapshot(
                    status = LyricsIndexStatus.INDEXING,
                    currentSong = state.currentSong,
                    progress = state.progress,
                    indexedCount = state.indexedCount,
                    totalCount = state.totalCount,
                    estimatedTimeRemainingMs = state.estimatedTimeRemainingMs,
                ),
            )
            is IndexState.Paused -> settingsRepository.setLyricsIndexSnapshot(
                LyricsIndexSnapshot(
                    status = LyricsIndexStatus.PAUSED,
                    progress = state.progress,
                    indexedCount = state.indexedCount,
                    totalCount = state.totalCount,
                ),
            )
            is IndexState.Completed -> settingsRepository.setLyricsIndexSnapshot(
                LyricsIndexSnapshot(
                    status = LyricsIndexStatus.COMPLETED,
                    indexedCount = state.indexedCount,
                    durationMs = state.durationMs,
                    progress = 1f,
                ),
            )
            is IndexState.Error -> settingsRepository.setLyricsIndexSnapshot(
                LyricsIndexSnapshot(
                    status = LyricsIndexStatus.ERROR,
                    error = state.error,
                ),
            )
        }
    }

    fun pauseIndexing() {
        pauseRequested = true
    }

    fun resumeIndexing() {
        pauseRequested = false
    }

    suspend fun cancelIndexing() {
        cancelRequested = true
        pauseRequested = false
        metadataCacheDao.clearLyricsIndex()
        metadataCacheDao.clearAllIndexState()
        publishState(IndexState.Idle)
        resumeFromIndex = 0
        cancelRequested = false
    }

    suspend fun clearIndex() {
        cancelIndexing()
    }

    suspend fun invalidateSong(songId: Long) {
        metadataCacheDao.clearLyricsIndexForSong(songId)
        // Drop the processed marker so a song that gained/changed lyrics is reprocessed.
        metadataCacheDao.clearIndexStateForSong(songId)
    }

    /** A [quiet] run, which follows a few new or changed songs, reports only its result. */
    suspend fun runIndexing(
        clearFirst: Boolean,
        quiet: Boolean = false,
        onProgress: suspend (IndexState.Indexing) -> Unit = {},
    ) {
        cancelRequested = false
        val startedAt = System.currentTimeMillis()
        try {
            val songs = songDao.getAllActive()
            if (songs.isEmpty()) {
                if (clearFirst) {
                    metadataCacheDao.clearLyricsIndex()
                    metadataCacheDao.clearAllIndexState()
                }
                publishState(IndexState.Completed(indexedCount = 0, durationMs = 0))
                return
            }

            // "Processed" includes lyricless songs (marked in lyrics_index_state), so they are
            // skipped on subsequent runs instead of being re-resolved every launch.
            val alreadyProcessed = if (clearFirst) emptySet() else metadataCacheDao.getProcessedSongIds().toSet()
            val pendingSongs = if (clearFirst) songs else songs.filter { it.id !in alreadyProcessed }
            if (pendingSongs.isEmpty()) {
                publishState(IndexState.Completed(indexedCount = alreadyProcessed.size, durationMs = 0))
                return
            }

            val total = pendingSongs.size
            var startIndex = resumeFromIndex.coerceIn(0, total)
            if (clearFirst) {
                metadataCacheDao.clearLyricsIndex()
                metadataCacheDao.clearAllIndexState()
                startIndex = 0
                resumeFromIndex = 0
            }

            val recentDurations = ArrayDeque<Long>()

            for (index in startIndex until total) {
                if (cancelRequested) {
                    metadataCacheDao.clearLyricsIndex()
                    metadataCacheDao.clearAllIndexState()
                    resumeFromIndex = 0
                    cancelRequested = false
                    return
                }

                while (pauseRequested) {
                    val progress = index.toFloat() / total.toFloat()
                    publishState(IndexState.Paused(
                        progress = progress,
                        indexedCount = index,
                        totalCount = total,
                    ))
                    delay(200)
                }

                val song = pendingSongs[index]
                val songStartedAt = System.currentTimeMillis()
                indexSong(song)
                recentDurations.addLast(System.currentTimeMillis() - songStartedAt)
                if (recentDurations.size > RECENT_SAMPLE_SIZE) recentDurations.removeFirst()

                val avgDuration = if (recentDurations.isEmpty()) 0L else recentDurations.average().toLong()
                val remainingMs = avgDuration * (total - index - 1)
                val indexingState = IndexState.Indexing(
                    currentSong = song.title,
                    progress = (index + 1).toFloat() / total.toFloat(),
                    indexedCount = index + 1,
                    totalCount = total,
                    estimatedTimeRemainingMs = remainingMs,
                )
                if (!quiet) publishState(indexingState)
                onProgress(indexingState)
                resumeFromIndex = index + 1
            }

            publishState(IndexState.Completed(
                indexedCount = alreadyProcessed.size + total,
                durationMs = System.currentTimeMillis() - startedAt,
            ))
            resumeFromIndex = 0
        } catch (error: CancellationException) {
            resumeFromIndex = 0
            if (cancelRequested) {
                metadataCacheDao.clearLyricsIndex()
                metadataCacheDao.clearAllIndexState()
                resumeFromIndex = 0
                cancelRequested = false
            }
            throw error
        } catch (error: Throwable) {
            publishState(IndexState.Error(error.toUserMessage("Lyrics indexing failed")))
        }
    }

    private suspend fun indexSong(song: SongEntity) {
        // Idempotent: drop any prior rows so a re-index can never duplicate entries.
        metadataCacheDao.clearLyricsIndexForSong(song.id)

        val lines = resolveLyrics(song)?.indexableLines().orEmpty()
        val entries = buildList {
            lines.forEachIndexed { lineNumber, lineText ->
                LyricsSearchUtils.tokenizeLine(lineText).forEach { word ->
                    add(
                        LyricsSearchIndexEntity(
                            word = word,
                            songId = song.id,
                            lineNumber = lineNumber,
                            lineText = lineText,
                        ),
                    )
                }
            }
        }
        if (entries.isNotEmpty()) {
            metadataCacheDao.insertIndexEntries(entries)
        }
        val languages = if (lines.isEmpty()) {
            emptyList()
        } else {
            languageDetector.detectTopLanguages(lines.joinToString("\n")).take(2)
        }
        val primary = languages.getOrNull(0)?.code
        val secondary = languages.getOrNull(1)?.code?.takeIf { it != primary }
        // Always mark the song processed — INCLUDING lyricless songs (hasLyrics = false) — so it
        // is not re-resolved on every launch. invalidateSong() clears this if lyrics later change.
        // hasLyrics tracks whether lyric text was present (even if tokenization produced no Latin words).
        metadataCacheDao.upsertIndexState(
            LyricsIndexStateEntity(
                songId = song.id,
                hasLyrics = lines.isNotEmpty(),
                indexedAtMs = System.currentTimeMillis(),
                primaryLanguage = primary,
                secondaryLanguage = secondary,
            ),
        )
    }

    private suspend fun resolveLyrics(song: SongEntity): Lyrics? {
        val cached = metadataCacheDao.get(song.id)?.lyrics?.takeIf { it.isNotBlank() }
        if (cached != null) return SimpleLrcParser.parse(cached)

        val local = localLyricsReader.read(song.mediaUri)?.text?.takeIf { it.isNotBlank() }
        return local?.let(SimpleLrcParser::parse)
    }

    private fun Lyrics.indexableLines(): List<String> = when (this) {
        is Lyrics.Synced -> lines.map { it.text }.filter { it.isNotBlank() }
        is Lyrics.Plain -> text.lines().filter { it.isNotBlank() }
        else -> emptyList()
    }

    private companion object {
        const val RECENT_SAMPLE_SIZE = 8
        const val SNAPSHOT_SAVE_INTERVAL_NS = 1_000_000_000L
    }
}
