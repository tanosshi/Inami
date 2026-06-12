package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.AuthRequest
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.model.LastFmProfile
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.Scrobble
import com.tanos.inami.network.LastFmApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class LastFmRepositoryImpl @Inject constructor(
    private val api: LastFmApi,
    private val sessionStore: LastFmSessionStore,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : LastFmRepository {

    override fun observeProfile(): Flow<ProfileUiState> =
        sessionStore.profile.map { profile ->
            if (profile == null) {
                ProfileUiState(isLoggedIn = false)
            } else {
                runCatching { fetchProfileState(profile) }.getOrElse {
                    ProfileUiState(
                        avatarUrl = profile.avatarUrl,
                        username = profile.username,
                        isLoggedIn = true,
                    )
                }
            }
        }

    override suspend fun requestAuthToken(): InamiResult<AuthRequest> = withContext(ioDispatcher) {
        runCatching {
            val token = api.getToken().token
            AuthRequest(
                token = token,
                authorizeUrl = "${LastFmApi.AUTHORIZE_URL}?api_key=$API_KEY_PLACEHOLDER&token=$token",
            )
        }.toResult()
    }

    override suspend fun completeAuth(token: String): InamiResult<Unit> = withContext(ioDispatcher) {
        runCatching {
            val session = api.getSession(token).session
            // Persist the (encrypted) session key, then warm the avatar from user.getInfo.
            val avatar = runCatching { largestImage(api.getUserInfo(session.name)) }.getOrNull()
            sessionStore.save(
                LastFmProfile(username = session.name, sessionKey = session.key, avatarUrl = avatar),
            )
        }.map { }.toResult()
    }

    override suspend fun signOut() {
        sessionStore.clear()
    }

    override suspend fun updateNowPlaying(scrobble: Scrobble): InamiResult<Unit> =
        withContext(ioDispatcher) {
            if (sessionStore.profile.first() == null) return@withContext InamiResult.Success(Unit)
            runCatching {
                api.updateNowPlaying(scrobble.artist, scrobble.track, scrobble.album)
            }.map { }.toResult()
        }

    override suspend fun scrobble(scrobble: Scrobble): InamiResult<Unit> = withContext(ioDispatcher) {
        if (sessionStore.profile.first() == null) return@withContext InamiResult.Success(Unit)
        runCatching {
            api.scrobble(scrobble.artist, scrobble.track, scrobble.timestampSec, scrobble.album)
        }.map { }.fold(
            onSuccess = { InamiResult.Success(Unit) },
            onFailure = {
                sessionStore.queuePending(scrobble)
                InamiResult.Error(it)
            },
        )
    }

    override suspend fun flushPendingScrobbles(): InamiResult<Int> = withContext(ioDispatcher) {
        val pending = sessionStore.pending()
        if (pending.isEmpty()) return@withContext InamiResult.Success(0)
        runCatching {
            var flushed = 0
            val failed = mutableListOf<Scrobble>()
            for (s in pending) {
                val ok = runCatching { api.scrobble(s.artist, s.track, s.timestampSec, s.album) }.isSuccess
                if (ok) flushed++ else failed += s
            }
            sessionStore.clearPending()
            failed.forEach { sessionStore.queuePending(it) }
            flushed
        }.toResult()
    }

    private suspend fun fetchProfileState(profile: LastFmProfile): ProfileUiState {
        val info = api.getUserInfo(profile.username).user
        val topArtists = runCatching { api.getTopArtists(profile.username).topartists.attr?.total }.getOrNull()
        val total = info.playcount?.toLongOrNull() ?: 0L
        val avatar = largestImage(api.getUserInfo(profile.username)) ?: profile.avatarUrl
        return ProfileUiState(
            avatarUrl = avatar,
            username = profile.username,
            scrobblesToday = scrobblesToday(total),
            totalScrobbles = total,
            artistCount = info.artistCount?.toIntOrNull() ?: topArtists?.toIntOrNull() ?: 0,
            albumCount = info.albumCount?.toIntOrNull() ?: 0,
            trackCount = info.trackCount?.toIntOrNull() ?: 0,
            isLoggedIn = true,
        )
    }

    private fun largestImage(info: com.tanos.inami.network.LastFmUserInfoResponse): String? =
        info.user.image
            .lastOrNull { it.url.isNotBlank() }
            ?.url

    private fun scrobblesToday(@Suppress("UNUSED_PARAMETER") total: Long): Int {
        Instant.now().atZone(ZoneId.systemDefault())
        return 0
    }

    private fun <T> Result<T>.toResult(): InamiResult<T> = fold(
        onSuccess = { InamiResult.Success(it) },
        onFailure = { InamiResult.Error(it) },
    )

    private companion object {
        // TODO: the Last.fm api_key is a build-config secret; the StubLastFmApi fallback is
        const val API_KEY_PLACEHOLDER = "INAMI_LASTFM_API_KEY"
    }
}
