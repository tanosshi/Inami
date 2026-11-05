package com.tanos.inami.data.impl

import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.common.diagnostics.FakeLibrary
import androidx.core.net.toUri
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.data.metadata.EnrichmentSettings
import com.tanos.inami.data.metadata.EnrichmentSongSource
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.PendingEnrichment
import com.tanos.inami.data.scan.IgnoredFolderMatcher
import com.tanos.inami.database.MetadataCacheDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.CustomMetadataProvider
import javax.inject.Inject
import javax.inject.Singleton


@Singleton
class EnrichmentSettingsImpl @Inject constructor(
    private val settingsRepository: com.tanos.inami.data.SettingsRepository,
) : EnrichmentSettings {
    override fun observeAutoEnrichEnabled(): Flow<Boolean> =
        settingsRepository.observeSettings().map { it.autoEnrichEnabled }

    override fun observeAutoEnrichOnlineOnly(): Flow<Boolean> =
        settingsRepository.observeSettings().map { it.autoEnrichOnlineOnly }

    override fun observeOptions(): Flow<Set<MetadataEnricherOption>> =
        settingsRepository.observeSettings().map { it.metadataEnricherOptions }

    override fun observeCustomProviders(): Flow<List<CustomMetadataProvider>> =
        settingsRepository.observeSettings().map { it.customMetadataProviders }
}

@Singleton
internal class EnrichmentSongSourceImpl @Inject constructor(
    private val metadataCacheDao: MetadataCacheDao,
    private val settingsStore: SettingsDataStore,
) : EnrichmentSongSource {
    override suspend fun songsNeedingEnrichment(limit: Int, onlineOnly: Boolean): List<PendingEnrichment> {
        return songsNeedingEnrichmentAfter(0L, limit, onlineOnly)
    }

    override suspend fun songsNeedingEnrichmentAfter(
        afterSongId: Long,
        limit: Int,
        onlineOnly: Boolean,
    ): List<PendingEnrichment> {
        val settings = settingsStore.settings.first()
        val ignoredUris = settingsStore.ignoredSafTrees.first()
        val matcher = IgnoredFolderMatcher.fromTreeUris(ignoredUris)
        val onlineMatcher = settings.downloadTreeUri
            ?.takeIf(String::isNotBlank)
            ?.let { IgnoredFolderMatcher.fromTreeUris(setOf(it)) }
        val result = mutableListOf<PendingEnrichment>()
        var cursor = afterSongId
        while (result.size < limit) {
            val candidates = metadataCacheDao.enrichmentCandidatesAfter(cursor, ENRICHMENT_SCAN_PAGE_SIZE)
            if (candidates.isEmpty()) break
            cursor = candidates.last().songId
            for (song in candidates) {
                if (FakeLibrary.isFake(song.mediaUri)) continue
                val stream = LibraryStreams.parse(song.mediaUri)
                val uri = song.mediaUri.toUri()
                if (stream == null && matcher.containsDocument(uri)) continue
                if (onlineOnly && stream == null && onlineMatcher?.containsDocument(uri) != true) continue

                result += PendingEnrichment(
                    songId = song.songId,
                    input = MetadataInput(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        durationMs = song.durationMs,
                        sourceUrl = stream?.sourceUrl,
                    ),
                )
                if (result.size >= limit) break
            }
        }
        return result
    }

    private companion object {
        const val ENRICHMENT_SCAN_PAGE_SIZE = 250
    }
}
