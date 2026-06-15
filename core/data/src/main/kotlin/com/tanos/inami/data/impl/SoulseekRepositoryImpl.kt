package com.tanos.inami.data.impl

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.internal.SoulseekCredentialStore
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult
import com.tanos.inami.network.SoulseekClient
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SoulseekRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: SoulseekClient,
    private val credentialStore: SoulseekCredentialStore,
    private val libraryRepository: LibraryRepository,
) : SoulseekRepository {
    override fun savedUsername(): String? = credentialStore.get()?.username

    override suspend fun login(username: String, password: String): SoulseekLoginResult {
        val result = client.login(username.trim(), password)
        credentialStore.save(result.username, password)
        return result
    }

    override suspend fun demoSearch(query: String, limit: Int): SoulseekSearchResult {
        val credentials = credentialStore.get()
            ?: error("Log in to Soulseek before running a demo search")
        return client.demoSearch(credentials.username, credentials.password, query.trim(), limit)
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
            val result = client.download(credentials.username, credentials.password, item, destFile)
            if (result.ok && result.filePath != null) {
                MediaScannerConnection.scanFile(context, arrayOf(result.filePath), null, null)
            }
            return result
        }

        val cacheDir = File(context.cacheDir, "soulseek").apply { mkdirs() }
        val cacheFile = File(cacheDir, sanitized)
        val result = client.download(credentials.username, credentials.password, item, cacheFile)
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
        return result.copy(filePath = libraryUri)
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
            .getOrElse { return SoulseekRanked(query, emptyList(), null) }
        val tokens = SoulseekMatching.tokenize("$artist $title")
        val ranked = results.items.sortedByDescending { SoulseekMatching.score(it, tokens, preferLossless) }
        val best = ranked.firstOrNull { item ->
            SoulseekMatching.isAcceptableFormat(item, preferLossless) &&
                SoulseekMatching.matchRatio(item, tokens) >= SoulseekMatching.CONFIDENT_RATIO
        }
        return SoulseekRanked(query = query, items = ranked, best = best)
    }

    private companion object {
        const val TAG = "Soulseek"
        val ILLEGAL_NAME_CHARS = Regex("[\\\\/:*?\"<>|]")
    }
}
