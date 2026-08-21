package com.tanos.inami.data

import com.tanos.inami.data.internal.LrcParser
import com.tanos.inami.database.LyricsIndexStateEntity
import com.tanos.inami.database.LyricsSearchIndexEntity
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.model.Lyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

class DesktopLyricsIndexService(
    private val metadataCacheDao: MetadataCacheDao,
) : LyricsIndexService {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stateMutable = MutableStateFlow<IndexState>(IndexState.Idle)
    private val matchesMutable = MutableStateFlow<Set<Long>>(emptySet())
    private var indexingJob: Job? = null
    private var searchJob: Job? = null
    @Volatile private var paused = false
    @Volatile private var cancelled = false

    override val state: StateFlow<IndexState> = stateMutable.asStateFlow()
    override val matchedSongIds: StateFlow<Set<Long>> = matchesMutable.asStateFlow()

    override fun start(rebuild: Boolean) {
        if (indexingJob?.isActive == true) return
        cancelled = false
        paused = false
        indexingJob = scope.launch {
            val started = System.currentTimeMillis()
            runCatching {
                val rows = metadataCacheDao.getAllWithLyrics()
                val processed = if (rebuild) emptySet() else metadataCacheDao.getProcessedSongIds().toSet()
                if (rebuild) {
                    metadataCacheDao.clearLyricsIndex()
                    metadataCacheDao.clearAllIndexState()
                }
                val pending = rows.filter { it.song.id !in processed }
                if (pending.isEmpty()) {
                    stateMutable.value = IndexState.Completed(processed.size, 0)
                    return@launch
                }
                val timings = ArrayDeque<Long>()
                pending.forEachIndexed { index, row ->
                    if (cancelled) throw CancellationException("Indexing cancelled")
                    while (paused && !cancelled) {
                        stateMutable.value = IndexState.Paused(
                            index.toFloat() / pending.size,
                            processed.size + index,
                            processed.size + pending.size,
                        )
                        delay(100)
                    }
                    val itemStarted = System.currentTimeMillis()
                    metadataCacheDao.clearLyricsIndexForSong(row.song.id)
                    val lines = LrcParser.parse(row.lyrics).indexableLines()
                    val entries = lines.flatMapIndexed { lineNumber, line ->
                        tokenizeLyricsSearch(line).map { word ->
                            LyricsSearchIndexEntity(word = word, songId = row.song.id, lineNumber = lineNumber, lineText = line)
                        }
                    }
                    entries.chunked(500).forEach { metadataCacheDao.insertIndexEntries(it) }
                    metadataCacheDao.upsertIndexState(
                        LyricsIndexStateEntity(row.song.id, entries.isNotEmpty(), System.currentTimeMillis()),
                    )
                    timings += System.currentTimeMillis() - itemStarted
                    if (timings.size > 8) timings.removeFirst()
                    val done = index + 1
                    stateMutable.value = IndexState.Indexing(
                        currentSong = row.song.title,
                        progress = done.toFloat() / pending.size,
                        indexedCount = processed.size + done,
                        totalCount = processed.size + pending.size,
                        estimatedTimeRemainingMs = (timings.average() * (pending.size - done)).roundToLong(),
                    )
                }
                stateMutable.value = IndexState.Completed(processed.size + pending.size, System.currentTimeMillis() - started)
            }.onFailure { error ->
                if (error is CancellationException && cancelled) stateMutable.value = IndexState.Idle
                else stateMutable.value = IndexState.Error(error.message ?: "Lyrics indexing failed")
            }
        }
    }

    override fun pause() { paused = true }
    override fun resume() { paused = false }

    override fun cancel() {
        cancelled = true
        paused = false
        indexingJob?.cancel()
        indexingJob = scope.launch {
            metadataCacheDao.clearLyricsIndex()
            metadataCacheDao.clearAllIndexState()
            stateMutable.value = IndexState.Idle
        }
    }

    override fun clear() = cancel()

    override fun search(query: String) {
        searchJob?.cancel()
        val words = tokenizeLyricsSearch(query)
        if (words.isEmpty()) {
            matchesMutable.value = emptySet()
            return
        }
        searchJob = scope.launch {
            val entries = metadataCacheDao.searchByWords(words)
            matchesMutable.value = entries.groupBy { it.songId to it.lineNumber }
                .filterValues { line -> words.all { word -> line.any { it.word == word } } }
                .keys.mapTo(mutableSetOf()) { it.first }
        }
    }

    override fun close() = scope.cancel()
}

private fun Lyrics.indexableLines(): List<String> = when (this) {
    is Lyrics.Synced -> lines.map { it.text }.filter(String::isNotBlank)
    is Lyrics.Plain -> text.lines().filter(String::isNotBlank)
    else -> emptyList()
}
