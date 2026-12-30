package com.tanos.inami.remote.backend

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.LyricsSourceReports
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsSourceReport
import com.tanos.inami.model.TranslatedLyrics
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteLyricsDto
import com.tanos.inami.remote.transport.RemoteResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Lyrics are fetched from the host once per lyrics revision and kept in the cache for offline use
 * (FOCUS §48). Cached lyrics with a negative revision were invalidated by sync and are refetched
 * when possible. Cached lyrics are hidden as soon as the host stops sharing lyrics or revokes this
 * device; a merely offline host keeps them readable. Translation is a local provider feature.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteLyricsRepository(
    private val context: RemoteBackendContext,
    private val targetLanguage: Flow<String> = flowOf(""),
) : LyricsRepository {
    private val deviceId get() = context.deviceId
    private val dao get() = context.dao
    private val reports = LyricsSourceReports()

    override fun observeSourceReport(songId: Long): Flow<LyricsSourceReport?> = reports.observe(songId)

    override fun observeLyrics(songId: Long): Flow<Lyrics> =
        combine(context.capabilities, context.transport.connectionState) { _, _ -> allowed() }
            .distinctUntilChanged()
            .flatMapLatest { allowed -> if (allowed) cachedLyrics(songId) else flowOf(Lyrics.None) }

    /**
     * Access is checked again after every suspension (cache read, host response) and after persisting,
     * so a sharing change or revocation during a load never returns or restores withdrawn lyrics.
     */
    override suspend fun load(songId: Long, title: String, artist: String, album: String): InamiResult<Lyrics> {
        reports.started(songId)
        return try {
            ask(songId)
        } finally {
            reports.finished(songId)
        }
    }

    private suspend fun ask(songId: Long): InamiResult<Lyrics> {
        if (!allowed()) return denied(context.deniedCode())
        val remoteId = context.remoteId(RemoteEntityType.SONG, songId)
            ?: return InamiResult.Error(RemoteBackendException(RemoteErrorCode.NOT_FOUND))
        val cached = dao.lyrics(deviceId, remoteId).first()
        if (!allowed()) return denied(context.deniedCode())
        val cachedLyrics = cached?.let { RemoteDomainMapper.lyricsDto(it.payload) }
        if (cached != null && cached.revision >= 0 && cachedLyrics != null) {
            reports.publish(songId, LyricsSourceReport(attempts = emptyList(), chosen = cachedLyrics.source))
            return success(cachedLyrics)
        }
        if (!context.isConnected) {
            // Offline: stale cached lyrics are still better than none.
            return cachedLyrics?.let(::success) ?: InamiResult.Error(RemoteBackendException(RemoteErrorCode.HOST_OFFLINE))
        }
        val result = context.transport.lyrics(remoteId)
        if (!allowed()) return denied(context.deniedCode())
        return when (result) {
            is RemoteResult.Success -> {
                context.cache.putLyrics(deviceId, result.value)
                if (!allowed()) {
                    dao.deleteLyrics(deviceId, remoteId)
                    return denied(context.deniedCode())
                }
                reports.publish(songId, LyricsSourceReport(attempts = emptyList(), chosen = result.value.source))
                success(result.value)
            }
            is RemoteResult.Failure -> when {
                result.code in RemoteBackendContext.ACCESS_DENIED -> denied(result.code)
                result.code == RemoteErrorCode.NOT_FOUND -> InamiResult.Success(Lyrics.None)
                cachedLyrics != null -> success(cachedLyrics)
                else -> InamiResult.Error(RemoteBackendException(result.code))
            }
        }
    }

    override fun observeTranslation(songId: Long): Flow<TranslatedLyrics?> = flowOf(null)

    override fun observeTargetLanguage(): Flow<String> = targetLanguage

    override suspend fun translate(songId: Long, title: String, artist: String): InamiResult<TranslatedLyrics> =
        InamiResult.Error(RemoteUnsupportedException("Lyrics translation"))

    private fun cachedLyrics(songId: Long): Flow<Lyrics> =
        context.remoteIdFlow(RemoteEntityType.SONG, songId).flatMapLatest { remoteId ->
            if (remoteId == null) {
                flowOf(Lyrics.None)
            } else {
                dao.lyrics(deviceId, remoteId).map { row ->
                    // Rows arriving while access is being withdrawn are never passed on.
                    if (!allowed()) return@map Lyrics.None
                    row?.let { RemoteDomainMapper.lyricsDto(it.payload) }?.let { RemoteDomainMapper.lyrics(it) } ?: Lyrics.None
                }
            }
        }

    private fun allowed(): Boolean = context.canShowShared { it.lyrics }

    private fun success(dto: RemoteLyricsDto): InamiResult<Lyrics> = InamiResult.Success(RemoteDomainMapper.lyrics(dto))

    private fun denied(code: RemoteErrorCode): InamiResult<Lyrics> = InamiResult.Error(RemoteBackendException(code))
}
