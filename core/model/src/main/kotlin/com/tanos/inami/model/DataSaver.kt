package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** Traffic Inami starts without being asked. What a person taps always loads, whatever is held back here. */
enum class SaverTopic {
    /** Covers and artist photos that aren't on the phone yet. */
    COVERS,

    /** The smaller stream of a song, and no lossless copies from other Soulseek users. */
    STREAMS,

    /** Links and openings of songs that may play next. */
    PRELOADING,

    /** Comments before anyone opens them, and the pictures of the people who wrote them. */
    COMMENTS,

    /** Song info, names, better covers, missing album songs, new releases and automatic translations. Lyrics are tiny. */
    LOOKUPS,

    /** Playlists, online libraries and the Last.fm history. */
    SYNC,

    /** The daily look for a new version of Inami. */
    UPDATES,
}

/**
 * When Data saver saves and what it holds back. The defaults are what it did before there was a choice, so nothing
 * changes for someone who already had it on.
 */
@Serializable
data class DataSaverChoices(
    /** Saves on every network, not only where data is counted. */
    val always: Boolean = false,
    val covers: Boolean = true,
    val smallerStreams: Boolean = true,
    val preloading: Boolean = true,
    val comments: Boolean = true,
    val lookups: Boolean = false,
    val sync: Boolean = false,
    val updates: Boolean = false,
) {
    fun holds(topic: SaverTopic): Boolean = when (topic) {
        SaverTopic.COVERS -> covers
        SaverTopic.STREAMS -> smallerStreams
        SaverTopic.PRELOADING -> preloading
        SaverTopic.COMMENTS -> comments
        SaverTopic.LOOKUPS -> lookups
        SaverTopic.SYNC -> sync
        SaverTopic.UPDATES -> updates
    }

    fun with(topic: SaverTopic, held: Boolean): DataSaverChoices = when (topic) {
        SaverTopic.COVERS -> copy(covers = held)
        SaverTopic.STREAMS -> copy(smallerStreams = held)
        SaverTopic.PRELOADING -> copy(preloading = held)
        SaverTopic.COMMENTS -> copy(comments = held)
        SaverTopic.LOOKUPS -> copy(lookups = held)
        SaverTopic.SYNC -> copy(sync = held)
        SaverTopic.UPDATES -> copy(updates = held)
    }
}
