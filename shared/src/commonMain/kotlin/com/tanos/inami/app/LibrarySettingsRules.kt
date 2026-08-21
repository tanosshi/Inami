package com.tanos.inami.app

import com.tanos.inami.model.Song

internal fun List<Song>.withoutDuplicateSongs(): List<Song> {
    if (size < 2) return this
    val keepers = linkedMapOf<String, Song>()
    forEach { song ->
        val key = song.duplicateKey()
        val previous = keepers[key]
        if (previous == null || song.qualityScore() > previous.qualityScore()) keepers[key] = song
    }
    return keepers.values.toList()
}

private fun Song.duplicateKey(): String {
    fun String.normalized() = lowercase().filter(Char::isLetterOrDigit)
    val normalizedTitle = title.normalized()
    val normalizedArtist = artist.normalized()
    if (normalizedTitle.isBlank() || normalizedArtist.isBlank()) return "id:$id"
    val durationBucket = if (durationMs > 0L) durationMs / 2_000L else -1L
    return "$normalizedTitle|$normalizedArtist|${album.normalized()}|$durationBucket"
}

private fun Song.qualityScore(): Long {
    val lossless = mimeType?.lowercase()?.let { "flac" in it || "wav" in it || "aiff" in it || "alac" in it } == true
    return (if (lossless) 1_000_000_000_000L else 0L) +
        (bitrate?.toLong() ?: 0L) * 1_000_000L +
        (sampleRate?.toLong() ?: 0L) * 1_000L +
        sizeBytes.coerceAtMost(999L)
}
