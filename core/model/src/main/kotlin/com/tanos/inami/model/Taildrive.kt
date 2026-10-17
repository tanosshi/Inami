package com.tanos.inami.model

data class TaildrivePath(val segments: List<String>) {
    val depth: Int get() = segments.size
    val name: String get() = segments.lastOrNull().orEmpty()
    val parent: TaildrivePath? get() = if (segments.isEmpty()) null else TaildrivePath(segments.dropLast(1))
    val machine: String? get() = segments.getOrNull(MACHINE_DEPTH - 1)
    val isInsideShare: Boolean get() = depth >= SHARE_DEPTH

    val pathInShare: List<String> get() = segments.drop(MACHINE_DEPTH)

    val key: String get() = segments.joinToString("/")

    fun child(name: String): TaildrivePath = TaildrivePath(segments + name)

    fun isAncestorOf(other: TaildrivePath): Boolean =
        other.depth > depth && other.segments.subList(0, depth) == segments

    companion object {
        const val MACHINE_DEPTH = 2
        const val SHARE_DEPTH = 3

        val ROOT = TaildrivePath(emptyList())

        fun fromKey(key: String): TaildrivePath = TaildrivePath(key.split('/').filter(String::isNotEmpty))
    }
}

enum class TaildriveFolderKind { TAILNET, MACHINE, SHARE, FOLDER }

data class TaildriveSongLabel(
    val title: String,
    val artist: String,
    val album: String,
)

// "01 Song", "01. Song", "1-01 Song", "3 - Song"; never "2 Unlimited", "10cc" or "1999".
private val TRACK_NUMBER = Regex("""^(?:\d{1,2}[-.])?(?:\d{2,3}(?!\d)(?:\s*[-._)]\s*|\s+)|\d(?!\d)\s*[-._)]\s*)""")
private val DISC_FOLDER = Regex("""^(?:cd|disc|disk)\s*\d+$""", RegexOption.IGNORE_CASE)

fun TaildrivePath.songLabel(): TaildriveSongLabel {
    val stem = name.substringBeforeLast('.', missingDelimiterValue = name).trim()
    val withoutNumber = stem.replaceFirst(TRACK_NUMBER, "").trim().ifEmpty { stem }
    val folders = segments.drop(TaildrivePath.SHARE_DEPTH).dropLast(1).filterNot { DISC_FOLDER.matches(it.trim()) }
    val split = withoutNumber.split(" - ", limit = 2).takeIf { it.size == 2 && it.all(String::isNotBlank) }
    return TaildriveSongLabel(
        title = split?.get(1)?.trim() ?: withoutNumber,
        artist = split?.get(0)?.trim() ?: folders.getOrNull(folders.size - 2) ?: machine.orEmpty(),
        album = folders.lastOrNull().orEmpty(),
    )
}

sealed interface TaildriveEntry {
    val path: TaildrivePath
    val name: String get() = path.name
}

data class TaildriveFolder(override val path: TaildrivePath) : TaildriveEntry {
    val kind: TaildriveFolderKind
        get() = when (path.depth) {
            1 -> TaildriveFolderKind.TAILNET
            TaildrivePath.MACHINE_DEPTH -> TaildriveFolderKind.MACHINE
            TaildrivePath.SHARE_DEPTH -> TaildriveFolderKind.SHARE
            else -> TaildriveFolderKind.FOLDER
        }
}

data class TaildriveFile(
    override val path: TaildrivePath,
    val sizeBytes: Long,
    val mimeType: String?,
    val modifiedAtMillis: Long?,
) : TaildriveEntry

data class TaildriveListing(
    val path: TaildrivePath,
    val folders: List<TaildriveFolder>,
    val songs: List<TaildriveFile>,
    val artworkUrl: String?,
)

enum class TaildriveTapAction { STREAM, DOWNLOAD_FIRST }

data class TaildriveSettings(
    val startFolder: TaildrivePath? = null,
    val tapAction: TaildriveTapAction = TaildriveTapAction.STREAM,
)

sealed interface TaildriveTransfer {
    data class Queued(val retrying: Boolean = false) : TaildriveTransfer

    data class Running(
        val progress: Float?,
        val filesDone: Int,
        val filesTotal: Int,
        val status: String?,
    ) : TaildriveTransfer

    data class Completed(val localUri: String, val skippedFiles: Int = 0) : TaildriveTransfer

    data class Failed(val message: String, val needsDownloadFolder: Boolean) : TaildriveTransfer
}
