package com.tanos.inami.provider.soulseek.share

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.SoulseekStanding
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekCodec
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

enum class SharePhase { NO_SOURCES, SCANNING, READY, ERROR }

data class ShareState(
    val phase: SharePhase = SharePhase.SCANNING,
    val files: Int = 0,
    val folders: Int = 0,
    val bytes: Long = 0L,
    val scanned: Int = 0,
    val error: String? = null,
    val unreadable: List<String> = emptyList(),
    val preview: List<String> = emptyList(),
    val builtAt: Long = 0L,
    val skipped: Int = 0,
    val excluded: Int = 0,
    val included: Int = 0,
    /** Soulseek downloads shared because there are too few own songs; part of [files]. */
    val starter: Int = 0,
) {
    val own: Int get() = files - starter
    val hasEnoughOwn: Boolean get() = own >= SoulseekStanding.SONGS_TO_SHARE

    companion object {
        const val MAX_SHARED_FILES = 50_000
    }
}

internal class ShareEntry(
    val virtualPath: String,
    val location: String,
    val size: Long,
    val kbps: Int = 0,
    val seconds: Int = 0,
) {
    val attributes: IntArray = ShareQuality.attributes(if (kbps > 0) ShareQuality.Probe(kbps, seconds) else null)
    val lowerPath: String = virtualPath.lowercase()
    val folder: String get() = virtualPath.substringBeforeLast('\\')
    val name: String get() = virtualPath.substringAfterLast('\\')
}

internal class ShareCandidate(val entry: ShareEntry, val meetsBar: Boolean)

/** The same file can be reached through two folder grants, so documents are compared by their id. */
internal fun fileIdentity(location: String): String =
    if (location.startsWith("content:")) {
        runCatching { Uri.parse(location).let { "${it.authority}/${DocumentsContract.getDocumentId(it)}" } }.getOrDefault(location)
    } else {
        location
    }

/**
 * Good Soulseek downloads that fill the share up to [SoulseekStanding.SONGS_TO_SHARE] songs while there are fewer [own]
 * ones. Songs the person left out on purpose stay out.
 */
internal fun starterSongs(own: List<ShareEntry>, saved: List<ShareCandidate>, excluded: Set<String>): List<ShareEntry> {
    val missing = SoulseekStanding.SONGS_TO_SHARE - own.size
    if (missing <= 0) return emptyList()
    val taken = own.mapTo(HashSet()) { fileIdentity(it.location) }
    return saved.asSequence()
        .filter { it.meetsBar && it.entry.location !in excluded && taken.add(fileIdentity(it.entry.location)) }
        .map(ShareCandidate::entry)
        .take(missing)
        .toList()
}

internal class ShareSnapshot(
    val entries: List<ShareEntry>,
    val builtAt: Long,
    val skipped: Int = 0,
    val excluded: Int = 0,
    val included: Int = 0,
    val starters: List<ShareEntry> = emptyList(),
) {
    private val byPath = HashMap<String, ShareEntry>(entries.size * 2).apply { this@ShareSnapshot.entries.forEach { put(it.lowerPath, it) } }

    val folders: List<SoulseekCodec.SharedFolder> = entries.groupBy { it.folder }
        .toSortedMap(String.CASE_INSENSITIVE_ORDER)
        .map { (path, files) ->
            SoulseekCodec.SharedFolder(
                path = path,
                files = files.map { SoulseekCodec.SharedFile(it.name, it.size, it.attributes) },
            )
        }

    val bytes: Long = entries.sumOf { it.size }

    val compressedFileList: ByteArray by lazy { SoulseekCodec.compressSharedFileList(folders) }

    fun find(path: String): ShareEntry? = byPath[path.replace('/', '\\').lowercase()]

    fun folder(path: String): List<SoulseekCodec.SharedFolder> {
        val prefix = path.trimEnd('\\') + '\\'
        return folders.filter { it.path.equals(path.trimEnd('\\'), ignoreCase = true) || it.path.startsWith(prefix, ignoreCase = true) }
    }

    fun search(query: String, limit: Int): List<SoulseekCodec.SharedSearchHit> {
        val words = query.lowercase().split(WHITESPACE).filter(String::isNotBlank)
        val excluded = words.filter { it.length > 1 && it.startsWith('-') }.map { it.drop(1) }
        val required = words.filterNot { it.startsWith('-') }.map { it.trim('*') }.filter { it.length >= MIN_WORD }
        if (required.isEmpty()) return emptyList()
        val hits = ArrayList<SoulseekCodec.SharedSearchHit>()
        for (entry in entries) {
            val path = entry.lowerPath
            if (required.all(path::contains) && excluded.none(path::contains)) {
                hits += SoulseekCodec.SharedSearchHit(entry.virtualPath, SoulseekCodec.SharedFile(entry.name, entry.size, entry.attributes))
                if (hits.size >= limit) break
            }
        }
        return hits
    }

    private companion object {
        val WHITESPACE = Regex("\\s+")
        const val MIN_WORD = 2
    }
}

@Singleton
internal class SoulseekShareIndex @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SoulseekShareSettings,
    private val savedSongs: SoulseekSavedSongs,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val stateFlow = MutableStateFlow(ShareState())
    private val scanMutex = Mutex()
    private val cacheFile = File(context.filesDir, "soulseek_share_index")
    private val probeFile = File(context.filesDir, "soulseek_share_quality")
    private var scanJob: Job? = null

    @Volatile
    var snapshot: ShareSnapshot? = null
        private set

    private val candidatesFlow = MutableStateFlow<List<ShareCandidate>?>(null)

    val candidates: StateFlow<List<ShareCandidate>?> = candidatesFlow.asStateFlow()
    private var unreadableNow: List<String> = emptyList()

    private val startersFlow = MutableStateFlow<List<ShareEntry>>(emptyList())

    /** Soulseek downloads shared because there are too few own songs. */
    val starters: StateFlow<List<ShareEntry>> = startersFlow.asStateFlow()

    /** Soulseek downloads still on the phone; null until they are needed. Guarded by [scanMutex]. */
    private var savedNow: List<ShareCandidate>? = null

    val state: StateFlow<ShareState> = stateFlow.asStateFlow()

    @Volatile
    var onChanged: (() -> Unit)? = null

    init {
        appScope.launch(ioDispatcher) {
            val sources = settings.config.value
            val cached = if (sources.hasSources) loadCache(sourcesKey(sources)) else null
            scanMutex.withLock {
                when {
                    !sources.hasSources -> applyChoices(null, System.currentTimeMillis(), emptyList())
                    cached != null -> applyChoices(cached.second, cached.first, emptyList())
                }
            }
            val fresh = !sources.hasSources || (cached != null && System.currentTimeMillis() - cached.first < CACHE_FRESH_MS)
            launch {
                settings.config
                    .map { it.excludedFiles to it.includedFiles }
                    .distinctUntilChanged()
                    .collect {
                        scanMutex.withLock {
                            val found = candidatesFlow.value ?: return@withLock
                            applyChoices(found, snapshot?.builtAt ?: System.currentTimeMillis(), unreadableNow)
                        }
                    }
            }
            var first = true
            settings.config
                .map { sourcesKey(it) }
                .distinctUntilChanged()
                .collect {
                    if (!(first && fresh)) rescan()
                    first = false
                }
        }
    }

    fun setShared(candidate: ShareCandidate, shared: Boolean) {
        val location = candidate.entry.location
        settings.update { config ->
            config.copy(
                excludedFiles = if (!shared && candidate.meetsBar) config.excludedFiles + location else config.excludedFiles - location,
                includedFiles = if (shared && !candidate.meetsBar) config.includedFiles + location else config.includedFiles - location,
            )
        }
    }

    fun setShared(targets: List<ShareCandidate>, shared: Boolean) {
        settings.update { config ->
            val excluded = config.excludedFiles.toMutableSet()
            val included = config.includedFiles.toMutableSet()
            targets.forEach { candidate ->
                val location = candidate.entry.location
                if (!shared && candidate.meetsBar) excluded += location else excluded -= location
                if (shared && !candidate.meetsBar) included += location else included -= location
            }
            config.copy(excludedFiles = excluded, includedFiles = included)
        }
    }

    fun isShared(candidate: ShareCandidate, config: SoulseekShareConfig = settings.config.value): Boolean {
        val location = candidate.entry.location
        return location !in config.excludedFiles && (candidate.meetsBar || location in config.includedFiles)
    }

    /** [found] is null while nothing of their own is shared. */
    private fun applyChoices(found: List<ShareCandidate>?, builtAt: Long, unreadable: List<String>) {
        val config = settings.config.value
        val kept = ArrayList<ShareEntry>(found?.size ?: 0)
        var skipped = 0
        var excluded = 0
        var included = 0
        found?.forEach { candidate ->
            val location = candidate.entry.location
            when {
                location in config.excludedFiles -> if (candidate.meetsBar) excluded++ else skipped++
                candidate.meetsBar -> kept += candidate.entry
                location in config.includedFiles -> {
                    kept += candidate.entry
                    included++
                }
                else -> skipped++
            }
        }
        if (kept.size > ShareState.MAX_SHARED_FILES) {
            publish(
                null,
                ShareState(phase = SharePhase.ERROR, error = "Over ${ShareState.MAX_SHARED_FILES} files. Pick smaller folders.", unreadable = unreadable),
            )
            return
        }
        candidatesFlow.value = found
        unreadableNow = unreadable
        val starters = if (kept.size < SoulseekStanding.SONGS_TO_SHARE) {
            starterSongs(kept, savedOnPhone(), config.excludedFiles)
        } else {
            emptyList()
        }
        if (found == null && starters.isEmpty()) {
            publish(null, ShareState(phase = SharePhase.NO_SOURCES))
            return
        }
        val built = ShareSnapshot(kept + starters, builtAt, skipped, excluded, included, starters)
        publish(built, readyState(built, unreadable))
    }

    fun rescan() {
        synchronized(this) {
            scanJob?.cancel()
            scanJob = appScope.launch(ioDispatcher) { scan() }
        }
    }

    fun downloadsDirectory(): File? = context.getExternalFilesDir(DOWNLOADS_DIR)

    fun openStream(entry: ShareEntry, offset: Long): InputStream {
        if (entry.location.startsWith("content:")) {
            val descriptor = context.contentResolver.openFileDescriptor(Uri.parse(entry.location), "r")
                ?: error("File is not readable")
            val input = FileInputStream(descriptor.fileDescriptor)
            input.channel.position(offset)
            return DescriptorStream(input, descriptor)
        }
        return FileInputStream(entry.location).also { it.channel.position(offset) }
    }

    fun currentSize(entry: ShareEntry): Long = runCatching {
        if (entry.location.startsWith("content:")) {
            context.contentResolver.openFileDescriptor(Uri.parse(entry.location), "r")?.use { it.statSize } ?: -1L
        } else {
            File(entry.location).length()
        }
    }.getOrDefault(-1L)

    private suspend fun scan() = scanMutex.withLock {
        val config = settings.config.value
        savedNow = null
        if (!config.hasSources) {
            applyChoices(null, System.currentTimeMillis(), emptyList())
            cacheFile.delete()
            return@withLock
        }
        stateFlow.update { it.copy(phase = if (snapshot == null) SharePhase.SCANNING else it.phase, scanned = 0, error = null) }
        try {
            val candidates = ArrayList<ShareEntry>()
            val unreadable = ArrayList<String>()
            val labels = HashSet<String>()
            fun uniqueLabel(raw: String): String {
                val base = sanitize(raw).ifBlank { "Music" }
                var label = base
                var index = 2
                while (!labels.add(label.lowercase())) label = "$base (${index++})"
                return label
            }
            if (config.shareDownloads) {
                downloadsDirectory()?.let { root -> walkFiles(root, uniqueLabel(DOWNLOADS_LABEL), candidates) }
            }
            val granted = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
            config.folders.forEach { source ->
                val label = uniqueLabel(source.label)
                if (source.treeUri !in granted || !walkTree(Uri.parse(source.treeUri), label, candidates)) unreadable += source.label
            }
            if (candidates.size > ShareState.MAX_SHARED_FILES * 2) {
                publish(
                    null,
                    ShareState(
                        phase = SharePhase.ERROR,
                        error = "Over ${ShareState.MAX_SHARED_FILES} files. Pick smaller folders.",
                        unreadable = unreadable,
                    ),
                )
                return@withLock
            }
            val classified = classify(candidates)
            if (config.shareDownloads) {
                val seen = classified.mapTo(HashSet()) { fileIdentity(it.entry.location) }
                savedOnPhone().filterTo(classified) { seen.add(fileIdentity(it.entry.location)) }
            }
            val builtAt = System.currentTimeMillis()
            applyChoices(classified, builtAt, unreadable)
            saveCache(sourcesKey(config), builtAt, classified)
            val state = stateFlow.value
            Log.i(TAG, "share index ready files=${state.files} folders=${state.folders} belowBar=${state.skipped} excluded=${state.excluded}")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "share scan failed", error)
            publish(null, ShareState(phase = SharePhase.ERROR, error = "Couldn't read the shared folders. Try again."))
        }
    }

    private fun readyState(built: ShareSnapshot, unreadable: List<String>) = ShareState(
        phase = SharePhase.READY,
        files = built.entries.size,
        folders = built.folders.size,
        bytes = built.bytes,
        scanned = built.entries.size,
        unreadable = unreadable,
        preview = built.folders.asSequence().map { it.path.replace("\\", " / ") }.take(PREVIEW_ROWS).toList(),
        builtAt = built.builtAt,
        skipped = built.skipped,
        excluded = built.excluded,
        included = built.included,
        starter = built.starters.size,
    )

    private suspend fun classify(found: List<ShareEntry>): MutableList<ShareCandidate> {
        val known = loadProbes()
        val seen = HashMap<String, ShareQuality.Probe?>(found.size)
        val classified = ArrayList<ShareCandidate>(found.size)
        found.forEachIndexed { index, entry ->
            currentCoroutineContext().ensureActive()
            val extension = entry.virtualPath.substringAfterLast('.', "").lowercase()
            classified += when {
                ShareQuality.isLossless(extension) -> ShareCandidate(entry, meetsBar = true)
                ShareQuality.minimumKbps(extension) == null -> ShareCandidate(entry, meetsBar = false)
                else -> {
                    val key = "${entry.location}|${entry.size}"
                    val probe = if (known.containsKey(key)) known[key] else ShareQuality.probe(context, entry.location)
                    seen[key] = probe
                    ShareCandidate(
                        ShareEntry(entry.virtualPath, entry.location, entry.size, probe?.kbps ?: 0, probe?.seconds ?: 0),
                        ShareQuality.accepts(extension, probe),
                    )
                }
            }
            if ((index + 1) % PROGRESS_STEP == 0) stateFlow.update { it.copy(scanned = index + 1) }
        }
        saveProbes(seen)
        return classified
    }

    private fun loadProbes(): Map<String, ShareQuality.Probe?> = runCatching {
        if (!probeFile.isFile) return emptyMap()
        DataInputStream(probeFile.inputStream().buffered()).use { input ->
            if (input.readInt() != PROBE_VERSION) return emptyMap()
            val count = input.readInt()
            HashMap<String, ShareQuality.Probe?>(count).apply {
                repeat(count) {
                    val key = input.readUTF()
                    val kbps = input.readInt()
                    val seconds = input.readInt()
                    put(key, if (kbps < 0) null else ShareQuality.Probe(kbps, seconds))
                }
            }
        }
    }.getOrDefault(emptyMap())

    private fun saveProbes(probes: Map<String, ShareQuality.Probe?>) = runCatching {
        val temp = File(probeFile.path + ".tmp")
        DataOutputStream(temp.outputStream().buffered()).use { out ->
            out.writeInt(PROBE_VERSION)
            out.writeInt(probes.size)
            probes.forEach { (key, probe) ->
                out.writeUTF(key)
                out.writeInt(probe?.kbps ?: -1)
                out.writeInt(probe?.seconds ?: 0)
            }
        }
        temp.renameTo(probeFile)
    }

    private fun publish(built: ShareSnapshot?, state: ShareState) {
        snapshot = built
        startersFlow.value = built?.starters.orEmpty()
        stateFlow.value = state
        onChanged?.invoke()
    }

    private fun walkFiles(root: File, label: String, into: MutableList<ShareEntry>) {
        if (!root.isDirectory) return
        val stack = ArrayDeque<Pair<File, String>>().apply { add(root to label) }
        while (stack.isNotEmpty()) {
            val (dir, virtual) = stack.removeLast()
            val children = dir.listFiles() ?: continue
            if (children.any { it.name == NO_MEDIA }) continue
            children.forEach { child ->
                if (child.name.startsWith('.')) return@forEach
                if (child.isDirectory) {
                    stack.add(child to "$virtual\\${sanitize(child.name)}")
                } else if (child.extension.lowercase() in ShareQuality.AUDIO_EXTENSIONS && child.length() > 0L) {
                    into += ShareEntry("$virtual\\${sanitize(child.name)}", child.absolutePath, child.length())
                    progress(into.size)
                }
            }
        }
    }

    private fun walkTree(tree: Uri, label: String, into: MutableList<ShareEntry>): Boolean {
        val resolver = context.contentResolver
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return false
        val stack = ArrayDeque<Pair<String, String>>().apply { add(rootId to label) }
        var readable = false
        while (stack.isNotEmpty()) {
            val (documentId, virtual) = stack.removeLast()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
            val cursor = runCatching { resolver.query(children, PROJECTION, null, null, null) }.getOrNull() ?: continue
            readable = true
            val folderFiles = ArrayList<ShareEntry>()
            val subfolders = ArrayList<Pair<String, String>>()
            var hidden = false
            cursor.use {
                while (it.moveToNext()) {
                    val id = it.getString(0) ?: continue
                    val name = it.getString(1) ?: continue
                    if (name == NO_MEDIA) hidden = true
                    if (name.startsWith('.')) continue
                    if (it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        subfolders += id to "$virtual\\${sanitize(name)}"
                    } else if (name.substringAfterLast('.', "").lowercase() in ShareQuality.AUDIO_EXTENSIONS) {
                        val size = if (it.isNull(3)) 0L else it.getLong(3)
                        if (size > 0L) {
                            folderFiles += ShareEntry(
                                "$virtual\\${sanitize(name)}",
                                DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(),
                                size,
                            )
                        }
                    }
                }
            }
            if (!hidden) {
                into += folderFiles
                stack.addAll(subfolders)
                progress(into.size)
            }
        }
        return readable
    }

    private fun progress(count: Int) {
        if (count % PROGRESS_STEP == 0) stateFlow.update { it.copy(scanned = count) }
    }

    private fun sanitize(name: String): String =
        name.replace(UNSAFE_CHARS, "_").trim().trimStart('.').ifBlank { "_" }

    private fun sourcesKey(config: SoulseekShareConfig): String =
        if (!config.hasSources) "" else "${config.shareDownloads}|" + config.folders.joinToString("|") { "${it.treeUri}=${it.label}" }

    private fun saveCache(key: String, builtAt: Long, found: List<ShareCandidate>) = runCatching {
        val temp = File(cacheFile.path + ".tmp")
        DataOutputStream(temp.outputStream().buffered()).use { out ->
            out.writeInt(CACHE_VERSION)
            out.writeUTF(key)
            out.writeLong(builtAt)
            out.writeInt(found.size)
            found.forEach { candidate ->
                val entry = candidate.entry
                out.writeUTF(entry.virtualPath)
                out.writeUTF(entry.location)
                out.writeLong(entry.size)
                out.writeInt(entry.kbps)
                out.writeInt(entry.seconds)
                out.writeBoolean(candidate.meetsBar)
            }
        }
        temp.renameTo(cacheFile)
    }

    private fun loadCache(key: String): Pair<Long, List<ShareCandidate>>? = runCatching {
        if (!cacheFile.isFile) return null
        DataInputStream(cacheFile.inputStream().buffered()).use { input ->
            if (input.readInt() != CACHE_VERSION || input.readUTF() != key) return null
            val builtAt = input.readLong()
            val count = input.readInt()
            if (count !in 0..ShareState.MAX_SHARED_FILES * 2) return null
            builtAt to List(count) {
                val entry = ShareEntry(input.readUTF(), input.readUTF(), input.readLong(), input.readInt(), input.readInt())
                ShareCandidate(entry, input.readBoolean())
            }
        }
    }.getOrNull()

    /** Remembers a song that came from Soulseek, so it can go back to the network from any folder. */
    suspend fun rememberDownload(location: String, name: String) = withContext(ioDispatcher) {
        val extension = name.substringAfterLast('.', "").lowercase()
        if (extension !in ShareQuality.AUDIO_EXTENSIONS) return@withContext
        val probe = if (ShareQuality.isLossless(extension)) null else ShareQuality.probe(context, location)
        savedSongs.add(
            SavedSong(
                location = location,
                name = sanitize(name),
                meetsBar = ShareQuality.accepts(extension, probe),
                kbps = probe?.kbps ?: 0,
                seconds = probe?.seconds ?: 0,
            ),
        )
        scanMutex.withLock {
            savedNow = null
            val config = settings.config.value
            val found = candidatesFlow.value
            when {
                !config.hasSources -> applyChoices(null, System.currentTimeMillis(), emptyList())
                // The first scan is still to come, or failed; it reads the saved songs itself.
                found == null -> Unit
                config.shareDownloads -> {
                    val seen = found.mapTo(HashSet()) { fileIdentity(it.entry.location) }
                    val added = savedOnPhone().filter { seen.add(fileIdentity(it.entry.location)) }
                    if (added.isEmpty()) return@withLock
                    val builtAt = snapshot?.builtAt ?: System.currentTimeMillis()
                    applyChoices(found + added, builtAt, unreadableNow)
                    saveCache(sourcesKey(config), builtAt, found + added)
                }
                !stateFlow.value.hasEnoughOwn -> applyChoices(found, snapshot?.builtAt ?: System.currentTimeMillis(), unreadableNow)
            }
        }
    }

    /** Songs shared to get started may have been deleted while Inami was away. */
    fun refreshStarters() {
        if (stateFlow.value.starter == 0) return
        appScope.launch(ioDispatcher) {
            scanMutex.withLock {
                val shared = snapshot?.starters.orEmpty().map(ShareEntry::location)
                savedNow = null
                val onPhone = savedOnPhone().mapTo(HashSet()) { it.entry.location }
                if (!onPhone.containsAll(shared)) {
                    applyChoices(candidatesFlow.value, snapshot?.builtAt ?: System.currentTimeMillis(), unreadableNow)
                }
            }
        }
    }

    private fun savedOnPhone(): List<ShareCandidate> = savedNow ?: readSaved().also { savedNow = it }

    private fun readSaved(): List<ShareCandidate> {
        val gone = HashSet<String>()
        val folders = HashMap<String, Map<String, Long>?>()
        val present = savedSongs.all().mapNotNull { song ->
            val size = if (song.location.startsWith("content:")) {
                val uri = Uri.parse(song.location)
                val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return@mapNotNull null
                val folder = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return@mapNotNull null
                // Without access nobody knows whether the song is still there, so it isn't forgotten.
                val files = folders.getOrPut("${uri.authority}/$folder") { filesIn(uri, folder) } ?: return@mapNotNull null
                files[documentId] ?: 0L
            } else {
                File(song.location).length()
            }
            if (size <= 0L) {
                gone += song.location
                return@mapNotNull null
            }
            ShareCandidate(
                ShareEntry("$DOWNLOADS_LABEL\\${song.name}", song.location, size, song.kbps, song.seconds),
                song.meetsBar,
            )
        }
        savedSongs.forget(gone)
        return present
    }

    /** Sizes by document id for the files right inside [folder]; null when it can't be read. */
    private fun filesIn(tree: Uri, folder: String): Map<String, Long>? = runCatching {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder)
        context.contentResolver.query(children, PROJECTION, null, null, null)?.use { cursor ->
            HashMap<String, Long>(cursor.count).apply {
                while (cursor.moveToNext()) {
                    if (!cursor.isNull(0) && !cursor.isNull(3)) put(cursor.getString(0), cursor.getLong(3))
                }
            }
        }
    }.getOrNull()

    private class DescriptorStream(
        private val input: FileInputStream,
        private val descriptor: android.os.ParcelFileDescriptor,
    ) : InputStream() {
        override fun read(): Int = input.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int = input.read(b, off, len)
        override fun close() {
            runCatching { input.close() }
            runCatching { descriptor.close() }
        }
    }

    private companion object {
        const val TAG = "SoulseekShare"
        const val DOWNLOADS_DIR = "SoulseekDownloads"
        const val DOWNLOADS_LABEL = "Inami Downloads"
        const val NO_MEDIA = ".nomedia"
        const val CACHE_VERSION = 3
        const val PROBE_VERSION = 1
        const val CACHE_FRESH_MS = 6 * 60 * 60_000L
        const val PROGRESS_STEP = 250
        const val PREVIEW_ROWS = 6
        val UNSAFE_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
        val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
    }
}
