package com.tanos.inami.provider.soulseek.data.impl

import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.DownloadFolderAccess
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.SoulseekUploaderFilter
import com.tanos.inami.provider.soulseek.data.internal.SoulseekCredentialStore
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult
import com.tanos.inami.provider.soulseek.chat.SoulseekChatRepository
import com.tanos.inami.provider.soulseek.network.SoulseekClient
import com.tanos.inami.provider.soulseek.presence.SoulseekPresence
import com.tanos.inami.provider.soulseek.share.SoulseekGate
import com.tanos.inami.provider.soulseek.share.SoulseekShareIndex
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekLoginException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SoulseekRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: SoulseekClient,
    private val credentialStore: SoulseekCredentialStore,
    private val libraryRepository: LibraryRepository,
    private val uploaderFilter: SoulseekUploaderFilter,
    private val tagCleaner: com.tanos.inami.data.DownloadedFileTagCleaner,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val gate: SoulseekGate,
    private val downloadFolder: DownloadFolderAccess,
    private val chat: SoulseekChatRepository,
    private val shareIndex: SoulseekShareIndex,
    private val presence: dagger.Lazy<SoulseekPresence>,
) : SoulseekRepository {
    private val accountState = MutableStateFlow<String?>(null)
    private val accountLoaded = AtomicBoolean(false)

    override fun savedUsername(): String? = credentialStore.get()?.username

    override fun savedLogin(): Pair<String, String>? = credentialStore.get()?.let { it.username to it.password }

    override val account: Flow<String?> = flow {
        if (accountLoaded.compareAndSet(false, true)) {
            accountState.value = credentialStore.get()?.username?.takeIf(String::isNotBlank)
        }
        emitAll(accountState)
    }.flowOn(ioDispatcher)

    override suspend fun login(username: String, password: String): SoulseekLoginResult = try {
        client.login(username.trim(), password).also { result ->
            credentialStore.save(result.username, password)
            accountLoaded.set(true)
            accountState.value = result.username.ifBlank { username.trim() }
            presence.get().accountChanged()
        }
    } catch (error: SoulseekLoginException) {
        throw clearInvalidSoulseekCredentials(error)
    }

    override suspend fun logout() {
        credentialStore.clear()
        accountLoaded.set(true)
        accountState.value = null
        presence.get().accountChanged()
        client.disconnect()
    }

    override suspend fun demoSearch(query: String, limit: Int): SoulseekSearchResult =
        search(query, limit).last()

    override fun search(query: String, limit: Int): Flow<SoulseekSearchResult> = flow {
        val credentials = credentialStore.get()
            ?: error("Log in to Soulseek before searching")
        gate.require()
        val hidden = uploaderFilter.currentHidden()
        emitAll(
            client.search(credentials.username, credentials.password, query.trim(), limit)
                .map { result ->
                    if (hidden.isEmpty()) result else result.copy(items = result.items.filterNot { it.username.lowercase() in hidden })
                }
                .catch { error ->
                    throw if (error is SoulseekLoginException) clearInvalidSoulseekCredentials(error) else error
                },
        )
    }

    override suspend fun download(item: SoulseekSearchItem, destTreeUri: String?): SoulseekDownloadResult {
        val credentials = credentialStore.get()
            ?: error("Log in to Soulseek before downloading")
        gate.require()
        chat.noteTransferAttempt(item.username)
        val sanitized = sanitizedName(item, "soulseek_download")
        val wanted = destTreeUri?.takeIf { it.isNotBlank() }
        val tree = wanted?.let { downloadFolder.usableFolder(it) }
        if (wanted != null && tree == null) {
            val problem = downloadFolder.problem.value ?: DownloadFolderProblem.NO_ACCESS
            return SoulseekDownloadResult(ok = false, message = problem.message)
        }

        if (tree == null) {
            val directory = context.getExternalFilesDir("SoulseekDownloads")
                ?: error("Soulseek download directory is unavailable")
            val destFile = File(directory, sanitized)
            destFile.parentFile?.mkdirs()
            val result = withSoulseekAuthentication {
                client.download(credentials.username, credentials.password, item, destFile, waitInQueue = true)
            }
            if (result.ok && result.localFile != null) {
                tagCleaner.clean(File(result.localFile))
                MediaScannerConnection.scanFile(context, arrayOf(result.localFile), null, null)
                shareIndex.refreshDownloads()
            }
            return withCheckHint(item, result)
        }

        val cacheDir = File(context.cacheDir, "soulseek").apply { mkdirs() }
        val cacheFile = File(cacheDir, sanitized)
        val result = withSoulseekAuthentication {
            client.download(credentials.username, credentials.password, item, cacheFile, waitInQueue = true)
        }
        if (!result.ok || !cacheFile.exists()) {
            runCatching { cacheFile.delete() }
            return withCheckHint(item, result)
        }

        tagCleaner.clean(cacheFile)
        val libraryUri = copyIntoTree(tree, cacheFile, sanitized)
        runCatching { cacheFile.delete() }
        if (libraryUri == null) {
            return result.copy(ok = false, message = "Could not copy into download folder")
        }
        MediaScannerConnection.scanFile(context, arrayOf(libraryUri), null, null)
        runCatching { libraryRepository.addDownloadedFiles(tree, listOf(libraryUri)) }
        Log.i(TAG, "Soulseek saved $sanitized to $libraryUri")
        return result.copy(localFile = libraryUri)
    }

    override suspend fun warmUp() {
        val credentials = credentialStore.get()
            ?: error("Log in to Soulseek before streaming")
        gate.require()
        withSoulseekAuthentication { client.warmUp(credentials.username, credentials.password) }
    }

    override fun streamCacheFile(name: String, item: SoulseekSearchItem): File {
        val cacheDir = File(context.cacheDir, STREAM_CACHE_DIR).apply { mkdirs() }
        return File(cacheDir, "$name-${sanitizedName(item, "soulseek_stream")}")
    }

    override suspend fun streamTransfer(
        item: SoulseekSearchItem,
        file: File,
        offset: Long,
        onProgress: (bytes: Long, total: Long) -> Unit,
    ): SoulseekDownloadResult {
        val credentials = credentialStore.get()
            ?: error("Log in to Soulseek before streaming")
        gate.require()
        chat.noteTransferAttempt(item.username)
        return withSoulseekAuthentication {
            client.download(
                credentials.username,
                credentials.password,
                item,
                file,
                offset = offset,
                keepPartial = true,
                onProgress = onProgress,
            )
        }
    }

    override suspend fun saveStreamedFile(item: SoulseekSearchItem, file: File, destTreeUri: String?): String? =
        withContext(ioDispatcher) {
            val name = sanitizedName(item, "soulseek_stream")
            // A song that was streamed to the end is kept in app storage when the chosen folder is out of reach.
            val tree = destTreeUri?.takeIf { it.isNotBlank() }?.let { downloadFolder.usableFolder(it) }
            val libraryUri = if (tree != null) {
                val workDir = File(context.cacheDir, "soulseek_save")
                // [file] is the live stream cache, so the tags are cleaned on a copy.
                val cleaned = runCatching { tagCleaner.cleanedCopy(file, workDir) }.getOrNull()?.takeIf(File::isFile)
                try {
                    runCatching { copyIntoTree(tree, cleaned ?: file, name) }.getOrNull()
                } finally {
                    cleaned?.delete()
                }
            } else {
                context.getExternalFilesDir("SoulseekDownloads")?.let { directory ->
                    runCatching {
                        val finalFile = File(directory, name)
                        finalFile.parentFile?.mkdirs()
                        file.copyTo(finalFile, overwrite = true)
                        tagCleaner.clean(finalFile)
                        finalFile.absolutePath
                    }.getOrNull()
                }
            }
            if (libraryUri != null) {
                MediaScannerConnection.scanFile(context, arrayOf(libraryUri), null, null)
                if (tree != null) runCatching { libraryRepository.addDownloadedFiles(tree, listOf(libraryUri)) }
                Log.i(TAG, "Soulseek stream saved $name to $libraryUri")
            }
            libraryUri
        }

    override fun clearStreamCache() {
        File(context.cacheDir, STREAM_CACHE_DIR).listFiles()?.forEach { runCatching { it.delete() } }
        File(context.cacheDir, REPLAY_CACHE_DIR).listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun withCheckHint(item: SoulseekSearchItem, result: SoulseekDownloadResult): SoulseekDownloadResult {
        if (result.ok || !chat.hasOpenCheck(item.username)) return result
        return result.copy(message = "${item.username} needs a check. Reply in Messages, then try again.")
    }

    private fun sanitizedName(item: SoulseekSearchItem, fallback: String): String {
        val baseName = item.fileName.substringAfterLast('\\').substringAfterLast('/')
        return baseName.replace(ILLEGAL_NAME_CHARS, "_").ifBlank { fallback }
    }

    private suspend fun <T> withSoulseekAuthentication(block: suspend () -> T): T = try {
        block()
    } catch (error: SoulseekLoginException) {
        throw clearInvalidSoulseekCredentials(error)
    }

    private fun clearInvalidSoulseekCredentials(error: SoulseekLoginException): IllegalStateException {
        credentialStore.clear()
        accountLoaded.set(true)
        accountState.value = null
        return IllegalStateException(
            "Your Soulseek login is no longer valid. Reconnect to continue.",
            error,
        )
    }

    private fun copyIntoTree(treeUri: String, cacheFile: File, name: String): String? {
        val parent = DocumentFile.fromTreeUri(context, Uri.parse(treeUri)) ?: return null
        val mime = if (name.substringAfterLast('.', "").lowercase() == "flac") "audio/flac" else "audio/mpeg"
        val target = parent.createFile(mime, name) ?: return null
        val copied = runCatching {
            context.contentResolver.openOutputStream(target.uri)?.use { output ->
                cacheFile.inputStream().use { input -> input.copyTo(output) }
            } != null
        }.getOrDefault(false)
        if (!copied) {
            runCatching { target.delete() }
            return null
        }
        return target.uri.toString()
    }

    override suspend fun rankMatches(
        artist: String,
        title: String,
        preferLossless: Boolean,
    ): SoulseekRanked {
        val query = SoulseekMatching.buildQuery(artist, title)
        if (query.isBlank()) return SoulseekRanked(query, emptyList(), null)
        val results = runCatching { demoSearch(query, limit = SoulseekMatching.SEARCH_LIMIT) }
            .getOrElse { error ->
                Log.w(TAG, "rankMatches search failed for \"$query\"", error)
                return SoulseekRanked(query, emptyList(), null)
            }
        val tokens = SoulseekMatching.tokenize("$artist $title")
        val ranked = results.items.sortedByDescending { SoulseekMatching.score(it, tokens, preferLossless) }
        val confident = ranked.filter { item ->
            SoulseekMatching.isAcceptableFormat(item, preferLossless) &&
                SoulseekMatching.matchRatio(item, tokens) >= SoulseekMatching.CONFIDENT_RATIO
        }
        val best = confident.firstOrNull()
        Log.i(TAG, "rankMatches query=\"$query\" items=${ranked.size} best=${best != null} users=${results.userCount}")
        return SoulseekRanked(query = query, items = ranked, best = best, alternates = confident)
    }

    private companion object {
        const val TAG = "Soulseek"
        const val STREAM_CACHE_DIR = "soulseek_stream"
        const val REPLAY_CACHE_DIR = "soulseek_replay"
        val ILLEGAL_NAME_CHARS = Regex("[\\\\/:*?\"<>|]")
    }
}
