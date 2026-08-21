package com.tanos.inami.platform

import kotlinx.coroutines.flow.Flow

data class PlatformCapabilities(
    val canEditTags: Boolean,
    val canDownloadWithYtDlp: Boolean,
    val supportsBackgroundService: Boolean,
    val supportsSystemMediaSession: Boolean,
    val supportsWidgets: Boolean,
    val supportsFileReveal: Boolean,
    val supportsDesktopContextMenu: Boolean,
)

data class InputCapabilities(
    val hasMouse: Boolean,
    val hasHardwareKeyboard: Boolean,
    val supportsHover: Boolean,
)

enum class InamiLayoutMode {
    Compact,
    Medium,
    Expanded,
}

fun inamiLayoutModeForWidth(widthDp: Float): InamiLayoutMode = when {
    widthDp < 600f -> InamiLayoutMode.Compact
    widthDp < 1_000f -> InamiLayoutMode.Medium
    else -> InamiLayoutMode.Expanded
}

@JvmInline
value class PathRef(val value: String) {
    init {
        require(value.isNotBlank()) { "PathRef cannot be blank" }
    }
}

interface PlatformPaths {
    val appDataDirectory: PathRef
    val cacheDirectory: PathRef
    val databasePath: PathRef
    val artworkCacheDirectory: PathRef
    val waveformCacheDirectory: PathRef
}

interface PlatformInfo {
    val name: String
    val capabilities: PlatformCapabilities
    val inputCapabilities: InputCapabilities
}

interface FileAccess {
    suspend fun exists(path: PathRef): Boolean
    suspend fun readBytes(path: PathRef): ByteArray
    suspend fun writeBytes(path: PathRef, bytes: ByteArray)
    suspend fun list(directory: PathRef): List<FileEntry>
}

data class FileEntry(
    val path: PathRef,
    val isDirectory: Boolean,
    val sizeBytes: Long,
)

interface LibraryScanner {
    fun scan(roots: Set<PathRef>): Flow<LibraryScanEvent>
}

sealed interface LibraryScanEvent {
    data class Started(val rootCount: Int) : LibraryScanEvent
    data class FileDiscovered(val path: PathRef) : LibraryScanEvent
    data class Completed(val discoveredFileCount: Int) : LibraryScanEvent
    data class Failed(val path: PathRef?, val message: String) : LibraryScanEvent
}

interface MetadataWriter {
    suspend fun write(request: MetadataWriteRequest): MetadataWriteResult
}

data class MetadataWriteRequest(
    val path: PathRef,
    val title: String?,
    val artist: String?,
    val album: String?,
    val artwork: ByteArray?,
)

sealed interface MetadataWriteResult {
    data object Success : MetadataWriteResult
    data class Failure(val message: String) : MetadataWriteResult
}

interface ExternalUrlLauncher {
    fun open(url: String): Boolean
}

interface FilePicker {
    suspend fun pickDirectory(initialDirectory: PathRef? = null): PathRef?
    suspend fun pickFile(extensions: Set<String> = emptySet()): PathRef?
}

interface ShareService {
    suspend fun shareText(title: String, text: String): Boolean
}

interface NotificationBridge {
    fun publish(notification: PlatformNotification)
    fun dismiss(id: String)
}

data class PlatformNotification(
    val id: String,
    val title: String,
    val body: String,
)

interface MediaIntegration {
    fun updateMetadata(title: String, artist: String?, album: String?)
    fun updatePlayback(isPlaying: Boolean, positionMs: Long)
    fun clear()
}
