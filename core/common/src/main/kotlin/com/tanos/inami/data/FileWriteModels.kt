package com.tanos.inami.data

import kotlinx.serialization.Serializable

/** The parts of a song's info that can be written into its file. */
@Serializable
enum class FileInfoField { COVER, LYRICS, GENRES, NAMES, YEAR }

@Serializable
data class FileWriteRequest(
    val fields: Set<FileInfoField> = FileInfoField.entries.toSet(),
    /** Null stands for every song on the phone that has info. */
    val folderIds: Set<Long>? = null,
    val keepOldInfo: Boolean = true,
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

data class MetadataFileApplyState(
    val phase: MetadataFileApplyPhase = MetadataFileApplyPhase.Idle,
    val oldInfo: OldFileInfo = OldFileInfo(),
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
    ) : MetadataFileApplyPhase
}
