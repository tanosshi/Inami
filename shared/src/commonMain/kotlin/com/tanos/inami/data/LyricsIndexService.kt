package com.tanos.inami.data

import kotlinx.coroutines.flow.StateFlow

interface LyricsIndexService : AutoCloseable {
    val state: StateFlow<IndexState>
    val matchedSongIds: StateFlow<Set<Long>>
    val matchedLyrics: StateFlow<Map<Long, List<String>>>
    fun start(rebuild: Boolean = false)
    fun pause()
    fun resume()
    fun cancel()
    fun clear()
    fun search(query: String)
}

private val lyricsWordSplit = Regex("\\s+")
private val lyricsPunctuation = Regex("[^\\p{L}\\p{N}']")

fun tokenizeLyricsSearch(value: String): List<String> = value.trim().lowercase()
    .split(lyricsWordSplit)
    .map { it.replace(lyricsPunctuation, "") }
    .filter { it.length >= 2 }
    .distinct()
