package com.tanos.inami.remote.host

import com.tanos.inami.remote.protocol.RemoteFolderDto
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Host-only resolved location. Never serialized or displayed as a path. */
class RemoteFolderLocation internal constructor(
    internal val storage: String,
    internal val segments: List<String>,
) {
    override fun toString() = "RemoteFolderLocation"
}

object RemoteFolderLocations {
    fun mediaStore(volume: String?, relativeDirectory: String?): RemoteFolderLocation {
        if (relativeDirectory == null) return unknown("media:" + volume.orEmpty())
        return location("media:" + volume.orEmpty(), relativeDirectory)
    }

    /** DocumentsContract supplies a decoded document ID; do not percent-decode a second time. */
    fun saf(authority: String?, documentId: String?): RemoteFolderLocation {
        if (authority != "com.android.externalstorage.documents" || documentId == null || ':' !in documentId)
            return unknown("saf:" + authority.orEmpty())
        val volume = documentId.substringBefore(':')
        val path = documentId.substringAfter(':')
        if (volume.isBlank() || path.startsWith('/') || volume == "raw")
            return unknown("saf:" + authority.orEmpty())
        val directory = path.substringBeforeLast('/', "")
        return location("saf:" + authority.orEmpty() + ":" + volume, directory)
    }

    fun legacyMediaStore(absoluteFile: String?): RemoteFolderLocation {
        val directory = absoluteFile?.substringBeforeLast('/', "") ?: return unknown("media:legacy")
        val parts = directory.split('/').filter(String::isNotEmpty)
        return when {
            parts.take(3) == listOf("storage", "emulated", "0") ->
                location("media:external_primary", parts.drop(3).joinToString("/"))
            parts.size >= 2 && parts[0] == "storage" ->
                location("media:" + parts[1], parts.drop(2).joinToString("/"))
            parts.firstOrNull() == "sdcard" ->
                location("media:external_primary", parts.drop(1).joinToString("/"))
            else -> unknown("media:legacy")
        }
    }

    /**
     * A Windows file (`C:\Music\Album\song.flac` or its `file:` URI): the drive is the storage root and the
     * song's directories are its folders (R04). Network shares and anything else go to "Other music".
     */
    fun windowsFile(file: String?): RemoteFolderLocation {
        val path = when {
            file == null -> return unknown("windows")
            file.startsWith("file:", ignoreCase = true) -> runCatching { java.net.URI(file) }.getOrNull()
                ?.takeIf { it.authority.isNullOrEmpty() }?.path?.removePrefix("/") ?: return unknown("windows")
            else -> file
        }.replace('/', '\\')
        if (path.length < 3 || !path[0].isLetter() || path[0].code > 127 || path[1] != ':' || path[2] != '\\') return unknown("windows")
        val directory = path.substring(3).substringBeforeLast('\\', "")
        return location("drive:" + path[0].uppercaseChar(), directory.replace('\\', '/'))
    }

    fun unknown(provider: String = "unknown") = RemoteFolderLocation("unknown:" + provider, listOf("Other music"))

    private fun location(storage: String, path: String): RemoteFolderLocation {
        if (path.startsWith('/')) return unknown(storage)
        val parts = path.trim('/').split('/').filter(String::isNotEmpty)
        if (parts.size > 128 || parts.any { it == "." || it == ".." || it.length > 255 ||
                it.any { char -> char.isISOControl() || char == '\\' } }) return unknown(storage)
        return RemoteFolderLocation(storage, parts.ifEmpty { listOf("") })
    }
}

/** Stable opaque IDs, private to this installation; dictionary guesses cannot recover host paths. */
class RemoteFolderTree(secret: ByteArray) {
    private val key = secret.copyOf().also { require(it.size >= KEY_BYTES) }
    fun folderId(location: RemoteFolderLocation): String = id(location.storage, location.segments)

    companion object {
        const val KEY_BYTES = 32
        /** A stored key is used only when intact; anything else is replaced, which changes every folder ID. */
        fun storedKeyOrNull(bytes: ByteArray?): ByteArray? = bytes?.takeIf { it.size == KEY_BYTES }
    }

    private fun id(storage: String, segments: List<String>): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        // Length-prefixing keeps volume/segment boundaries unambiguous.
        for (part in listOf(storage) + segments) {
            val bytes = part.toByteArray(Charsets.UTF_8)
            mac.update(bytes.size.toString().toByteArray(Charsets.US_ASCII))
            mac.update(0.toByte())
            mac.update(bytes)
        }
        return mac.doFinal().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun builder(): Builder = Builder()

    inner class Builder internal constructor() {
        private val nodes = linkedMapOf<String, RemoteFolderDto>()
        private val rootStorage = hashMapOf<String, String>()
        /** Caller walks bounded song pages. Only folder nodes/counts are retained. */
        fun add(location: RemoteFolderLocation) {
            var parent: String? = null
            for (depth in 1..location.segments.size) {
                val id = id(location.storage, location.segments.take(depth))
                val node = nodes.getOrPut(id) {
                    RemoteFolderDto(id, location.segments[depth - 1].ifEmpty { "Storage" }, parent)
                }
                if (depth == 1) rootStorage[id] = location.storage
                if (depth == location.segments.size) nodes[id] = node.copy(songCount = node.songCount + 1)
                parent = id
            }
        }

        /**
         * With music on more than one volume, each volume gets a named root, so two "Music" folders are
         * told apart. Folder IDs never change; only the top folders' parent does.
         */
        fun build(revision: Long): List<RemoteFolderDto> {
            val volumes = rootStorage.values.filterNot { it.startsWith("unknown:") }.toSortedSet()
            val grouped = volumes.size > 1
            val labels = volumeLabels(volumes)
            val roots = if (!grouped) emptyList() else volumes.map { RemoteFolderDto(id(it, emptyList()), labels.getValue(it), null) }
            val folders = nodes.values.map { node ->
                val storage = rootStorage[node.id]
                if (grouped && node.parentId == null && storage in volumes) node.copy(parentId = id(storage!!, emptyList())) else node
            }
            return (roots + folders).map { it.copy(revision = revision) }.sortedBy { it.id }
        }
    }

    private fun volumeLabels(volumes: Set<String>): Map<String, String> {
        var removable = 0
        return volumes.associateWith { storage ->
            val volume = storage.substringAfterLast(':')
            when {
                storage.startsWith("file:") -> storage.removePrefix("file:").take(3)
                storage.startsWith("drive:") -> "Drive $volume:"
                volume == "external_primary" || volume == "primary" -> "Internal storage"
                else -> if (++removable == 1) "SD card" else "SD card $removable"
            }
        }
    }
}
