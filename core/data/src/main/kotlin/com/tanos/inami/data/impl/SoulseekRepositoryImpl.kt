package com.tanos.inami.data.impl

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.SoulseekStreamCompletion
import com.tanos.inami.data.SoulseekStreamHandle
import com.tanos.inami.data.SoulseekStreamStatus
import com.tanos.inami.data.internal.SoulseekCredentialStore
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult
import com.tanos.inami.network.SoulseekClient
import com.tanos.inami.network.soulseek.SoulseekLoginException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SoulseekRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: SoulseekClient,
    private val credentialStore: SoulseekCredentialStore,
    private val libraryRepository: LibraryRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SoulseekRepository {
    override fun savedUsername(): String? = credentialStore.get()?.username

    override suspend fun login(username: String, password: String): SoulseekLoginResult = try {
        client.login(username.trim(), password).also { result ->
            credentialStore.save(result.username, password)
        }
    } catch (error: SoulseekLoginException) {
        throw clearInvalidSoulseekCredentials(error)
    }

    override suspend fun logout() {
        credentialStore.clear()
        client.disconnect()
    }

    override suspend fun demoSearch(query: String, limit: Int): SoulseekSearchResult =
        search(query, limit).last()

    override fun search(query: String, limit: Int): Flow<SoulseekSearchResult> = flow {
        val credentials = credentialStore.get()
            ?: error("Log in to Soulseek before searching")
        emitAll(
            client.search(credentials.username, credentials.password, query.trim(), limit)
                .catch { error ->
                    throw if (error is SoulseekLoginException) clearInvalidSoulseekCredentials(error) else error
                },
        )
    }

    override suspend fun download(item: SoulseekSearchItem, destTreeUri: String?): SoulseekDownloadResult {
        val credentials = credentialStore.get()
            ?: error("Log in to Soulseek before downloading")
        val baseName = item.fileName.substringAfterLast('\\').substringAfterLast('/')
        val sanitized = baseName.replace(ILLEGAL_NAME_CHARS, "_").ifBlank { "soulseek_download" }
        val tree = destTreeUri?.takeIf { it.isNotBlank() }

        if (tree == null) {
            val directory = context.getExternalFilesDir("SoulseekDownloads")
                ?: error("Soulseek download directory is unavailable")
            val destFile = File(directory, sanitized)
            destFile.parentFile?.mkdirs()
            val result = withSoulseekAuthentication {
                client.download(credentials.username, credentials.password, item, destFile)
            }
            if (result.ok && result.localFile != null) {
                MediaScannerConnection.scanFile(context, arrayOf(result.localFile), null, null)
            }
            return result
        }

        val cacheDir = File(context.cacheDir, "soulseek").apply { mkdirs() }
        val cacheFile = File(cacheDir, sanitized)
        val result = withSoulseekAuthentication {
            client.download(credentials.username, credentials.password, item, cacheFile)
        }
        if (!result.ok || !cacheFile.exists()) {
            runCatching { cacheFile.delete() }
            return result
        }

        val libraryUri = copyIntoTree(tree, cacheFile, sanitized)
        runCatching { cacheFile.delete() }
        if (libraryUri == null) {
            return result.copy(ok = false, message = "Could not copy into download folder")
        }
        MediaScannerConnection.scanFile(context, arrayOf(libraryUri), null, null)
        runCatching { libraryRepository.addSafTree(tree) }
        Log.i(TAG, "Soulseek saved $sanitized to $libraryUri")
        return result.copy(localFile = libraryUri)
    }

    override fun streamDownload(
        id: String,
        item: SoulseekSearchItem,
        destTreeUri: String?,
    ): SoulseekStreamHandle {
        val credentials = credentialStore.get()
            ?: error("Log in to Soulseek before streaming")
        val baseName = item.fileName.substringAfterLast('\\').substringAfterLast('/')
        val sanitized = baseName.replace(ILLEGAL_NAME_CHARS, "_").ifBlank { "soulseek_stream" }
        val cacheDir = File(context.cacheDir, STREAM_CACHE_DIR).apply { mkdirs() }
        val cacheFile = File(cacheDir, "$id-$sanitized")
        runCatching { if (cacheFile.exists()) cacheFile.delete() }
        val total = item.sizeBytes
        val tree = destTreeUri?.takeIf { it.isNotBlank() }

        val watermark = MutableStateFlow(0L)
        val completion = MutableStateFlow<SoulseekStreamCompletion?>(null)
        val handle = StreamHandle(id, cacheFile, total, watermark, completion)

        val job = appScope.launch(ioDispatcher) {
            val result = runCatching {
                withSoulseekAuthentication {
                    client.download(
                        credentials.username,
                        credentials.password,
                        item,
                        cacheFile,
                    ) { received, _ -> watermark.value = received }
                }
            }.getOrElse { error ->
                completion.value = SoulseekStreamCompletion(
                    status = SoulseekStreamStatus.FAILED,
                    libraryUri = null,
                    message = error.message ?: "Soulseek stream failed",
                )
                return@launch
            }
            if (!result.ok || !cacheFile.exists()) {
                completion.value = SoulseekStreamCompletion(
                    status = SoulseekStreamStatus.FAILED,
                    libraryUri = null,
                    message = result.message ?: "Soulseek stream failed",
                )
                return@launch
            }
            watermark.value = cacheFile.length()
            val libraryUri = if (tree != null) {
                runCatching { copyIntoTree(tree, cacheFile, sanitized) }.getOrNull()
            } else {
                val directory = context.getExternalFilesDir("SoulseekDownloads")
                if (directory != null) {
                    val finalFile = File(directory, sanitized)
                    runCatching {
                        finalFile.parentFile?.mkdirs()
                        cacheFile.copyTo(finalFile, overwrite = true)
                        finalFile.absolutePath
                    }.getOrNull()
                } else {
                    null
                }
            }
            if (libraryUri != null) {
                MediaScannerConnection.scanFile(context, arrayOf(libraryUri), null, null)
                if (tree != null) runCatching { libraryRepository.addSafTree(tree) }
                Log.i(TAG, "Soulseek stream saved $sanitized to $libraryUri")
            }
            completion.value = SoulseekStreamCompletion(
                status = SoulseekStreamStatus.COMPLETED,
                libraryUri = libraryUri,
                message = null,
            )
        }
        handle.attachJob(job)
        return handle
    }

    override fun clearStreamCache() {
        File(context.cacheDir, STREAM_CACHE_DIR).listFiles()?.forEach { runCatching { it.delete() } }
    }

    private class StreamHandle(
        override val id: String,
        override val cacheFile: File,
        override val total: Long,
        private val watermarkFlow: MutableStateFlow<Long>,
        private val completionFlow: MutableStateFlow<SoulseekStreamCompletion?>,
    ) : SoulseekStreamHandle {
        private var job: Job? = null

        override val watermark: StateFlow<Long> = watermarkFlow.asStateFlow()

        override val completion: StateFlow<SoulseekStreamCompletion?> = completionFlow.asStateFlow()

        fun attachJob(value: Job) {
            job = value
        }

        override fun cancel() {
            job?.cancel()
            if (completionFlow.value == null) {
                completionFlow.value = SoulseekStreamCompletion(
                    status = SoulseekStreamStatus.FAILED,
                    libraryUri = null,
                    message = "Cancelled",
                )
            }
        }
    }

    private suspend fun <T> withSoulseekAuthentication(block: suspend () -> T): T = try {
        block()
    } catch (error: SoulseekLoginException) {
        throw clearInvalidSoulseekCredentials(error)
    }

    private fun clearInvalidSoulseekCredentials(error: SoulseekLoginException): IllegalStateException {
        credentialStore.clear()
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
        val ILLEGAL_NAME_CHARS = Regex("[\\\\/:*?\"<>|]")
    }
}
