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
    private val matchedLyricsMutable = MutableStateFlow<Map<Long, List<String>>>(emptyMap())
    private var indexingJob: Job? = null
    private var searchJob: Job? = null
    @Volatile private var paused = false
    @Volatile private var cancelled = false

    override val state: StateFlow<IndexState> = stateMutable.asStateFlow()
    override val matchedSongIds: StateFlow<Set<Long>> = matchesMutable.asStateFlow()
    override val matchedLyrics: StateFlow<Map<Long, List<String>>> = matchedLyricsMutable.asStateFlow()

    override fun start(rebuild: Boolean) {
        if (indexingJob?.isActive == true) return
        cancelled = false
        paused = false
        indexingJob = scope.launch {
            val started = System.currentTimeMillis()
            runCatching {
                if (rebuild) {
                    metadataCacheDao.clearLyricsIndex()
                    metadataCacheDao.clearAllIndexState()
                }

                val totalPending = metadataCacheDao.countPendingLyrics()
                if (totalPending == 0) {
                    val processedCount = metadataCacheDao.getProcessedCount()
                    stateMutable.value = IndexState.Completed(processedCount, 0)
                    return@launch
                }

                val timings = ArrayDeque<Long>()
                var totalDone = 0
                val processedAtStart = metadataCacheDao.getProcessedCount()

                while (true) {
                    if (cancelled) throw CancellationException("Indexing cancelled")
                    val chunk = metadataCacheDao.getNextPendingWithLyrics(10)
                    if (chunk.isEmpty()) break

                    chunk.forEach { row ->
                        if (cancelled) throw CancellationException("Indexing cancelled")
                        while (paused && !cancelled) {
                            stateMutable.value = IndexState.Paused(
                                totalDone.toFloat() / totalPending,
                                processedAtStart + totalDone,
                                processedAtStart + totalPending,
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
                        val languages = detectDesktopLyricLanguages(lines.joinToString("\n"))
                        metadataCacheDao.upsertIndexState(
                            LyricsIndexStateEntity(
                                songId = row.song.id,
                                hasLyrics = lines.isNotEmpty(),
                                indexedAtMs = System.currentTimeMillis(),
                                primaryLanguage = languages.getOrNull(0),
                                secondaryLanguage = languages.getOrNull(1),
                            ),
                        )
                        timings += System.currentTimeMillis() - itemStarted
                        if (timings.size > 8) timings.removeFirst()
                        totalDone++
                        stateMutable.value = IndexState.Indexing(
                            currentSong = row.song.title,
                            progress = totalDone.toFloat() / totalPending,
                            indexedCount = processedAtStart + totalDone,
                            totalCount = processedAtStart + totalPending,
                            estimatedTimeRemainingMs = (timings.average() * (totalPending - totalDone)).roundToLong(),
                        )
                    }
                }
                stateMutable.value = IndexState.Completed(processedAtStart + totalDone, System.currentTimeMillis() - started)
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
            matchedLyricsMutable.value = emptyMap()
            return
        }
        searchJob = scope.launch {
            val entries = metadataCacheDao.searchByWords(words).take(MAX_SEARCH_INDEX_ENTRIES)
            val lineMatches = entries.groupBy { it.songId to it.lineNumber }
                .filterValues { line -> words.all { word -> line.any { it.word == word } } }

            matchesMutable.value = lineMatches.keys.mapTo(mutableSetOf()) { it.first }
            matchedLyricsMutable.value = lineMatches.entries
                .groupBy({ it.key.first }, { it.value.first().lineText })
                .mapValues { it.value.distinct().take(3) }
        }
    }

    override fun close() {
        indexingJob?.cancel()
        searchJob?.cancel()
        matchesMutable.value = emptySet()
        matchedLyricsMutable.value = emptyMap()
        scope.cancel()
    }
}

private fun Lyrics.indexableLines(): List<String> = when (this) {
    is Lyrics.Synced -> lines.map { it.text }.filter(String::isNotBlank)
    is Lyrics.Plain -> text.lines().filter(String::isNotBlank)
    else -> emptyList()
}

private const val MAX_SEARCH_INDEX_ENTRIES = 5_000

/**
 * Lightweight script-share detector for Desktop (shared cannot depend on :core:metadata).
 * Mirrors the Android indexer’s top-2 ISO codes for non-Latin scripts; Latin defaults to en.
 */
private fun detectDesktopLyricLanguages(text: String): List<String> {
    if (text.isBlank()) return emptyList()
    var kana = 0
    var han = 0
    var hangul = 0
    var cyrillic = 0
    var greek = 0
    var thai = 0
    var hebrew = 0
    var arabic = 0
    var devanagari = 0
    var latin = 0
    for (ch in text) {
        val code = ch.code
        when {
            code in 0x3040..0x309F || code in 0x30A0..0x30FF -> kana++
            code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF -> han++
            code in 0xAC00..0xD7AF || code in 0x1100..0x11FF || code in 0x3130..0x318F -> hangul++
            code in 0x0400..0x04FF -> cyrillic++
            code in 0x0370..0x03FF -> greek++
            code in 0x0E00..0x0E7F -> thai++
            code in 0x0590..0x05FF -> hebrew++
            code in 0x0600..0x06FF || code in 0x0750..0x077F -> arabic++
            code in 0x0900..0x097F -> devanagari++
            ch.isLetter() -> latin++
        }
    }
    val total = kana + han + hangul + cyrillic + greek + thai + hebrew + arabic + devanagari + latin
    if (total == 0) return emptyList()
    val shares = buildList {
        if (kana > 0) add("ja" to (kana + han).toFloat() / total)
        else if (han > 0) add("zh" to han.toFloat() / total)
        if (hangul > 0) add("ko" to hangul.toFloat() / total)
        if (cyrillic > 0) add("ru" to cyrillic.toFloat() / total)
        if (greek > 0) add("el" to greek.toFloat() / total)
        if (thai > 0) add("th" to thai.toFloat() / total)
        if (hebrew > 0) add("he" to hebrew.toFloat() / total)
        if (arabic > 0) add("ar" to arabic.toFloat() / total)
        if (devanagari > 0) add("hi" to devanagari.toFloat() / total)
        if (latin > 0) add("en" to latin.toFloat() / total)
    }.sortedByDescending { it.second }
    val primary = shares.firstOrNull()?.takeIf { it.second >= 0.60f } ?: return emptyList()
    val secondary = shares.drop(1).firstOrNull { it.first != primary.first && it.second >= 0.15f }
    return listOfNotNull(primary.first, secondary?.first)
}
