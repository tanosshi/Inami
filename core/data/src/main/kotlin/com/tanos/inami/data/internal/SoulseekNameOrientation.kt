package com.tanos.inami.data.internal

import com.tanos.inami.model.SoulseekSearchItem

/**
 * Most shares name files "Artist - Title", some "Title - Artist", and a lone "Pain - PinkPantheress" cannot say which.
 * A result list can: files in one uploader's folder share their artist, so the side that keeps repeating is the
 * artist; and an act that several other results name as artist is the artist wherever it appears.
 */
internal object SoulseekNameOrientation {

    fun parseAll(items: List<SoulseekSearchItem>): List<SoulseekTrackInfo> {
        val parsed = items.map { SoulseekMatching.parseName(it.fileName, swapNameOrder = null) }
        val asWritten = items.mapIndexed { index, item ->
            if (parsed[index].twoPart) SoulseekMatching.parseTrackInfo(item.fileName, swapNameOrder = false) else null
        }
        val decided = arrayOfNulls<Boolean>(items.size)
        items.indices
            .filter { asWritten[it] != null }
            .groupBy { folderOf(items[it]) }
            .values
            .filter { it.size >= MIN_SHARED }
            .forEach { group ->
                folderReadsTitleFirst(group.map { asWritten[it]!! })?.let { swap -> group.forEach { decided[it] = swap } }
            }

        val infos = items.mapIndexed { index, item ->
            decided[index]?.let { SoulseekMatching.parseTrackInfo(item.fileName, it) } ?: parsed[index].info
        }
        val knownArtists = infos.mapNotNull { it.artist?.takeIf(String::isNotBlank) }
            .groupingBy { SoulseekMatching.cleanForMatch(it) }
            .eachCount()
            .filter { (name, count) -> count >= MIN_SHARED && name.isNotBlank() }
            .keys
        if (knownArtists.isEmpty()) return infos
        return infos.mapIndexed { index, info ->
            val written = asWritten[index] ?: return@mapIndexed info
            if (decided[index] != null) return@mapIndexed info
            val firstIsArtist = knownArtists.any { SoulseekMatching.containsName(written.artist.orEmpty(), it) }
            val lastIsArtist = knownArtists.any { SoulseekMatching.containsName(written.title, it) }
            when {
                lastIsArtist && !firstIsArtist -> SoulseekMatching.parseTrackInfo(items[index].fileName, swapNameOrder = true)
                firstIsArtist && !lastIsArtist -> written
                else -> info
            }
        }
    }

    /** True when the name's second half repeats across the folder (the artist), false for the first, null if unclear. */
    private fun folderReadsTitleFirst(asWritten: List<SoulseekTrackInfo>): Boolean? {
        val firstShared = mostShared(asWritten.map { SoulseekMatching.tokenize(it.artist.orEmpty()) })
        val lastShared = mostShared(asWritten.map { SoulseekMatching.tokenize(it.title) })
        return when {
            lastShared >= MIN_SHARED && lastShared > firstShared -> true
            firstShared >= MIN_SHARED && firstShared > lastShared -> false
            else -> null
        }
    }

    private fun mostShared(tokenSets: List<List<String>>): Int =
        tokenSets.flatMap { it.toSet() }.groupingBy { it }.eachCount().values.maxOrNull() ?: 0

    private fun folderOf(item: SoulseekSearchItem): String =
        item.username.lowercase() + "\u0000" + item.fileName.replace('/', '\\').substringBeforeLast('\\', "").lowercase()

    private const val MIN_SHARED = 2
}
