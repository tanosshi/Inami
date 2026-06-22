package com.tanos.inami.data.impl

import androidx.core.net.toUri
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.data.metadata.EnrichmentSettings
import com.tanos.inami.data.metadata.EnrichmentSongSource
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.PendingEnrichment
import com.tanos.inami.data.scan.IgnoredFolderMatcher
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.SongDao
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

    override fun observeOptions(): Flow<Set<MetadataEnricherOption>> =
        settingsRepository.observeSettings().map { it.metadataEnricherOptions }

    override fun observeCustomProviders(): Flow<List<CustomMetadataProvider>> =
        settingsRepository.observeSettings().map { it.customMetadataProviders }
}

@Singleton
internal class EnrichmentSongSourceImpl @Inject constructor(
    private val metadataCacheDao: MetadataCacheDao,
    private val songDao: SongDao,
    private val settingsStore: SettingsDataStore,
) : EnrichmentSongSource {
    override suspend fun songsNeedingEnrichment(limit: Int): List<PendingEnrichment> {
        val ignoredUris = settingsStore.ignoredSafTrees.first()
        val matcher = IgnoredFolderMatcher.fromTreeUris(ignoredUris)
        
        val ids = metadataCacheDao.songIdsNeedingEnrichment(limit * 5)
        val result = mutableListOf<PendingEnrichment>()
        for (songId in ids) {
            val song = songDao.getById(songId) ?: continue
            
            val isIgnored = matcher.containsDocument(song.mediaUri.toUri())
            if (isIgnored) continue

            result += PendingEnrichment(
                songId = song.id,
                input = MetadataInput(
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                    durationMs = song.durationMs,
                    sourceUrl = null,
                ),
            )
            if (result.size >= limit) break
        }
        return result
    }
}
