package com.tanos.inami.data.scan

import com.tanos.inami.database.SongEntity

internal data class RawScanItem(
    val id: Long,
    val displayName: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val trackNumber: Int,
    val year: Int,
    val sourceUri: String,
    val artworkUri: String?,
    val dateModifiedSec: Long,
    val sizeBytes: Long,
    /** 0 when the phone doesn't say. */
    val dateAddedSec: Long = 0,
    val trackGainDb: Double? = null,
    val albumGainDb: Double? = null,
    val genre: String? = null,
    val bitrate: Int? = null,
    val sampleRate: Int? = null,
    val mimeType: String? = null,
    val discNumber: Int? = null,
    /** MediaStore names an untagged file's album after its folder ("Music/Inami" gives "Inami"); the tag decides. */
    val albumFromFolder: Boolean = false,
) {
    val diffKey: String get() = "$sourceUri|$dateModifiedSec|$sizeBytes"

    fun toEntity(): SongEntity = SongEntity(
        id = id,
        mediaUri = sourceUri,
        displayName = displayName,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        trackNumber = trackNumber,
        discNumber = discNumber,
        year = year,
        dateModifiedSec = dateModifiedSec,
        dateAddedSec = dateAddedSec,
        sizeBytes = sizeBytes,
        artworkUri = artworkUri,
        trackGainDb = trackGainDb,
        albumGainDb = albumGainDb,
        bitrate = bitrate,
        sampleRate = sampleRate,
        mimeType = audioMimeType(displayName, mimeType) ?: "",
    )
}
