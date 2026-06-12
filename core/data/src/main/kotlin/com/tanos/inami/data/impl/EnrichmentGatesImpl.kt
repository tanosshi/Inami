package com.tanos.inami.data.impl

import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.EnrichmentSettings
import com.tanos.inami.data.metadata.EnrichmentSongSource
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.PendingEnrichment
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.SongDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton


@Singleton
class EnrichmentSettingsImpl @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : EnrichmentSettings {
    override fun observeAutoEnrichEnabled(): Flow<Boolean> =
        settingsRepository.observeSettings().map { it.autoEnrichEnabled }
}

@Singleton
class EnrichmentSongSourceImpl @Inject constructor(
    private val metadataCacheDao: MetadataCacheDao,
    private val songDao: SongDao,
) : EnrichmentSongSource {
    override suspend fun songsNeedingEnrichment(limit: Int): List<PendingEnrichment> =
        metadataCacheDao.songIdsNeedingEnrichment(limit).mapNotNull { songId ->
            val song = songDao.getById(songId) ?: return@mapNotNull null
            PendingEnrichment(
                songId = song.id,
                input = MetadataInput(
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                ),
            )
        }
}
