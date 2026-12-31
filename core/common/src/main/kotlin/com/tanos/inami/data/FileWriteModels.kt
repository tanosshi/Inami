package com.tanos.inami.data

import kotlinx.serialization.Serializable

/** The parts of a song's info that can be written into its file. */
@Serializable
enum class FileInfoField { COVER, LYRICS, GENRES, NAMES, YEAR }

/** What a person typed for several songs at once. Null leaves a field as it is in every song. */
@Serializable
data class SharedTagChange(
    val artist: String? = null,
    val album: String? = null,
    val genres: String? = null,
    val year: Int? = null,
) {
    val isEmpty: Boolean get() = artist == null && album == null && genres == null && year == null
}

@Serializable
data class FileWriteRequest(
    val fields: Set<FileInfoField> = FileInfoField.entries.toSet(),
    /** Null stands for every song on the phone that has info. */
    val folderIds: Set<Long>? = null,
    val keepOldInfo: Boolean = true,
    /** Writes this into [songIds] instead of what Inami found. */
    val change: SharedTagChange? = null,
    val songIds: List<Long> = emptyList(),
)

/** What Android wants to be asked before Inami may change a file. */
@Serializable
sealed interface FileWriteAccess {
    /** Files of the phone's media library. Android asks about all of them in one question. */
    @Serializable
    data class MediaFiles(val uris: List<String>) : FileWriteAccess

    /** Files in a folder that was added by hand. */
    @Serializable
    data object Folder : FileWriteAccess

    /** Android 9 and older have one permission for every file. */
    @Serializable
    data object PhoneStorage : FileWriteAccess
}

/** What files held before Inami wrote into them. */
data class OldFileInfo(val songs: Int = 0, val sizeBytes: Long = 0L)

/** Songs that were cut off while Inami wrote into them and can't be reached to finish them. */
data class UnfinishedFiles(val songs: Int = 0, val triedAgain: Boolean = false)

data class MetadataFileApplyState(
    val phase: MetadataFileApplyPhase = MetadataFileApplyPhase.Idle,
    val oldInfo: OldFileInfo = OldFileInfo(),
    val unfinished: UnfinishedFiles = UnfinishedFiles(),
)

sealed interface MetadataFileApplyPhase {
    data object Idle : MetadataFileApplyPhase

    data class Applying(
        val currentTitle: String?,
        val completed: Int,
        val total: Int,
        val applied: Int,
        val failed: Int,
        /** Puts the old info back instead of writing new info. */
        val restoring: Boolean = false,
    ) : MetadataFileApplyPhase

    data class PermissionDenied(
        val access: FileWriteAccess,
        val currentTitle: String,
        val completed: Int,
        val total: Int,
        val applied: Int,
        val failed: Int,
        val restoring: Boolean = false,
    ) : MetadataFileApplyPhase

    data class Completed(
        val applied: Int,
        val failed: Int,
        val total: Int,
        val restoring: Boolean = false,
        /** Why the first file that failed did so. */
        val problem: String? = null,
        /** The first songs that failed, for the person to look at. */
        val failedTitles: List<String> = emptyList(),
    ) : MetadataFileApplyPhase
}
