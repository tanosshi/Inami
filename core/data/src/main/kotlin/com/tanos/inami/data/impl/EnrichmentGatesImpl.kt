package com.tanos.inami.data.impl

import com.tanos.inami.common.LibraryStreams
import androidx.core.net.toUri
import com.tanos.inami.data.EnrichmentRequest
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.data.metadata.EnrichmentSettings
import com.tanos.inami.data.metadata.EnrichmentSongSource
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.PendingEnrichment
import com.tanos.inami.data.metadata.PlannedEnrichment
import com.tanos.inami.data.scan.IgnoredFolderMatcher
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongInfoDao
import com.tanos.inami.model.CustomProviderCategory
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
        settingsRepository.observeSettings().map { it.enrichesNewSongs }

    override fun observeAutoEnrichOnlineOnly(): Flow<Boolean> =
        settingsRepository.observeSettings().map { it.autoEnrichOnlineOnly }

    override fun observeOptions(): Flow<Set<MetadataEnricherOption>> =
        settingsRepository.observeSettings().map { it.metadataEnricherOptions }

    override fun observeCustomProviders(): Flow<List<CustomMetadataProvider>> =
        settingsRepository.observeSettings().map { it.customMetadataProviders }
}

@Singleton
internal class EnrichmentSongSourceImpl @Inject constructor(
    private val songInfoDao: SongInfoDao,
    private val songDao: SongDao,
    private val settingsStore: SettingsDataStore,
) : EnrichmentSongSource {
    override suspend fun plan(
        request: EnrichmentRequest,
        kinds: Set<CustomProviderCategory>,
        onlineOnly: Boolean,
    ): List<PlannedEnrichment> {
        if (kinds.isEmpty()) return emptyList()
        val ignored = IgnoredFolderMatcher.fromTreeUris(settingsStore.ignoredSafTrees.first())
        val downloads = settingsStore.settings.first().downloadTreeUri
            ?.takeIf(String::isNotBlank)
            ?.let { IgnoredFolderMatcher.fromTreeUris(setOf(it)) }
        // Large libraries share a handful of combinations.
        val shared = HashMap<Set<CustomProviderCategory>, Set<CustomProviderCategory>>()
        val plan = ArrayList<PlannedEnrichment>()
        var cursor = Long.MIN_VALUE
        while (true) {
            val rows = songInfoDao.page(cursor, PAGE_SIZE)
            if (rows.isEmpty()) break
            cursor = rows.last().songId
            for (row in rows) {
                val wanted = row.wantedKinds(request, kinds)
                if (wanted.isEmpty()) continue
                if (!LibraryStreams.isStream(row.mediaUri)) {
                    val uri = row.mediaUri.toUri()
                    if (ignored.containsDocument(uri)) continue
                    if (onlineOnly && downloads?.containsDocument(uri) != true) continue
                }
                plan += PlannedEnrichment(row.songId, shared.getOrPut(wanted) { wanted })
            }
        }
        return plan
    }

    override suspend fun load(planned: PlannedEnrichment): PendingEnrichment? {
        val song = songDao.getById(planned.songId)?.takeUnless { it.isDeleted || it.isUnavailable } ?: return null
        return PendingEnrichment(
            songId = song.id,
            input = MetadataInput(
                title = song.title,
                artist = song.artist,
                album = song.album,
                durationMs = song.durationMs,
                sourceUrl = LibraryStreams.parse(song.mediaUri)?.sourceUrl?.takeUnless { LibraryStreams.isOwn(song.mediaUri) },
            ),
            kinds = planned.kinds,
        )
    }

    override suspend fun forgetRemovedSongs() = songInfoDao.pruneOrphans()

    private companion object {
        const val PAGE_SIZE = 500
    }
}
