package com.tanos.inami.data.discord

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.DiscordPresenceRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.model.DiscordAccount
import com.tanos.inami.model.DiscordActivityPreview
import com.tanos.inami.model.DiscordCoverState
import com.tanos.inami.model.DiscordFailure
import com.tanos.inami.model.DiscordLoginState
import com.tanos.inami.model.DiscordPresenceState
import com.tanos.inami.model.DiscordPresenceStatus
import com.tanos.inami.network.http.HttpClientProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
internal class DiscordPresenceRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playerController: PlayerController,
    private val settingsRepository: SettingsRepository,
    private val metadataFetcher: MetadataFetcher,
    private val streaming: dagger.Lazy<StreamingRepository>,
    private val dataStore: DataStore<Preferences>,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : DiscordPresenceRepository {

    private val client: OkHttpClient by lazy {
        HttpClientProvider.instrument(
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS),
        ).build()
    }
    private val api by lazy { DiscordApi(client) }
    private val store by lazy { DiscordCredentialStore(context) }
    private val covers by lazy { DiscordCovers(metadataFetcher, api, streaming) }
    private val nsfwFilter by lazy { NsfwCoverFilter(client, CoverVerdicts(File(context.cacheDir, "discord-cover-verdicts"))) }

    private val attached = AtomicBoolean(false)
    private val signInLock = Mutex()
    private val tokenLock = Mutex()
    private val random = SecureRandom()

    private val status = MutableStateFlow<DiscordPresenceStatus>(DiscordPresenceStatus.SignedOut)
    private val login = MutableStateFlow<DiscordLoginState>(DiscordLoginState.Idle)
    private val preview = MutableStateFlow<DiscordActivityPreview?>(null)
    private val retries = MutableStateFlow(0)

    private val enabled: Flow<Boolean> = dataStore.data.map { it[KEY_ENABLED] ?: false }.distinctUntilChanged()
    private val filtersNsfw: Flow<Boolean> = dataStore.data.map { it[KEY_FILTER_NSFW] ?: false }.distinctUntilChanged()
    private val account: Flow<DiscordAccount?> = flow { emitAll(store.account) }.flowOn(ioDispatcher)
    private val online: Flow<Boolean> = settingsRepository.observeSettings()
        .map { !it.networking.isOffline }
        .distinctUntilChanged()
    private val sources: Flow<CoverSources> = settingsRepository.observeSettings()
        .map { CoverSources.of(it, metadataFetcher.availableOptions) }
        .distinctUntilChanged()

    override val state: StateFlow<DiscordPresenceState> = combine(
        combine(enabled, account, filtersNsfw, ::Triple),
        status,
        login,
        preview,
        sources.map { it.any }.distinctUntilChanged(),
    ) { access: Triple<Boolean, DiscordAccount?, Boolean>, currentStatus: DiscordPresenceStatus, currentLogin: DiscordLoginState,
        card: DiscordActivityPreview?, hasSources: Boolean ->
        val (isEnabled, user, filters) = access
        DiscordPresenceState(
            enabled = isEnabled && user != null,
            account = user,
            status = currentStatus,
            login = currentLogin,
            preview = card,
            hasCoverSources = hasSources,
            filtersNsfwCovers = filters,
        )
    }.flowOn(ioDispatcher).stateIn(appScope, SharingStarted.Eagerly, DiscordPresenceState())

    private val track: Flow<DiscordTrack?> = flow {
        var wasPlaying = false
        emitAll(
            combine(playerController.structuralState, playerController.positionState) { playback, position ->
                val song = playback.currentSong
                if (song == null) {
                    wasPlaying = false
                    return@combine null
                }
                // A mid-song stall or the load of the next song is not a pause.
                val playing = playback.isPlaying || (playback.isBuffering && wasPlaying)
                wasPlaying = playing
                val sampledAgo = if (playback.isPlaying && position.sampledAtElapsedRealtimeMs > 0L) {
                    (SystemClock.elapsedRealtime() - position.sampledAtElapsedRealtimeMs).coerceAtLeast(0L)
                } else {
                    0L
                }
                DiscordTrack.of(song, playback.durationMs, playing, position.positionIn(song.id) + sampledAgo, System.currentTimeMillis())
            },
        )
    }.distinctUntilChanged(::sameTrack)

    /** One cover lookup per song, shared by the settings preview and the session. */
    private val cover: Flow<CoverLookup> = combine(
        track.map { it?.copy(playing = false, startedAtMs = null) }.distinctUntilChanged(),
        sources,
        filtersNsfw,
        ::Triple,
    )
        .transformLatest { (query, available, filters) ->
            if (query == null) {
                emit(CoverLookup.NONE)
                return@transformLatest
            }
            if (!available.searchable && query.webCover == null && query.uploadStill == null) {
                emit(CoverLookup(query.coverKey, null, DiscordCoverState.NO_SOURCES))
                return@transformLatest
            }
            val url = covers.cached(query) ?: run {
                emit(CoverLookup(query.coverKey, null, DiscordCoverState.SEARCHING))
                covers.find(query, available, System.currentTimeMillis())
            }
            if (url == null) {
                emit(CoverLookup(query.coverKey, null, DiscordCoverState.NOT_FOUND))
                return@transformLatest
            }
            if (!filters) {
                emit(CoverLookup(query.coverKey, url, DiscordCoverState.FOUND))
                return@transformLatest
            }
            emit(CoverLookup(query.coverKey, null, DiscordCoverState.CHECKING))
            emit(
                when (nsfwFilter.isNsfw(url)) {
                    true -> CoverLookup(query.coverKey, NsfwCoverFilter.WHITE_COVER, DiscordCoverState.FILTERED)
                    false -> CoverLookup(query.coverKey, url, DiscordCoverState.FOUND)
                    null -> CoverLookup(query.coverKey, url, DiscordCoverState.UNCHECKED)
                },
            )
        }
        .flowOn(ioDispatcher)
        .shareIn(appScope, SharingStarted.WhileSubscribed(COVER_SHARE_LINGER_MS), replay = 1)

    override fun attach(scope: CoroutineScope) {
        if (!attached.compareAndSet(false, true)) return
        scope.launch(ioDispatcher) { runConnection() }
        scope.launch(ioDispatcher) { runPreview() }
    }

    private suspend fun runConnection() {
        combine(enabled, account.map { it != null }.distinctUntilChanged(), online, listening(), retries) { isOn, signedIn, isOnline, active, attempt ->
            when {
                !signedIn -> Want.SignedOut
                !isOn -> Want.Off
                !isOnline -> Want.Offline
                !active -> Want.Idle
                else -> Want.Run(attempt)
            }
        }
            .distinctUntilChanged()
            .collectLatest { want ->
                when (want) {
                    Want.SignedOut -> status.value = DiscordPresenceStatus.SignedOut
                    Want.Off -> status.value = DiscordPresenceStatus.Off
                    Want.Offline -> status.value = DiscordPresenceStatus.Offline
                    Want.Idle -> status.value = DiscordPresenceStatus.Waiting
                    is Want.Run -> runSessions()
                }
            }
    }

    /** True while a song plays, and for a while after it stops so a short pause keeps the session warm. */
    private fun listening(): Flow<Boolean> = track
        .map { it?.playing == true }
        .distinctUntilChanged()
        .transformLatest { playing ->
            if (playing) {
                emit(true)
            } else {
                delay(IDLE_DISCONNECT_MS)
                emit(false)
            }
        }
        .onStart { emit(false) }
        .distinctUntilChanged()

    private suspend fun runSessions() {
        var failures = 0
        var refreshedAfterRefusal = false
        while (true) {
            if (failures == 0) status.value = DiscordPresenceStatus.Connecting
            val token = try {
                accessToken(forceRefresh = refreshedAfterRefusal && failures == 0)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (expired: SessionExpired) {
                endSession(expired.detail)
                return
            } catch (error: Exception) {
                Log.d(TAG, "Token check failed", error)
                failures = backOff(failures)
                continue
            }
            if (token == null) {
                endSession(null)
                return
            }

            val session = DiscordGatewaySession(client, token)
            val code = try {
                if (session.open()) {
                    failures = 0
                    refreshAccount(session)
                    status.value = DiscordPresenceStatus.Live(showing = false)
                    coroutineScope {
                        val publisher = launch { publish(session, token) }
                        session.closeCode.await().also { publisher.cancel() }
                    }
                } else {
                    session.closeCode.await()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Session failed", error)
                DiscordGatewaySession.CLOSE_NETWORK
            } finally {
                session.publish(null)
                session.close()
            }

            Log.d(TAG, "Gateway closed with $code")
            when {
                code == DiscordGatewaySession.CLOSE_AUTHENTICATION_FAILED && !refreshedAfterRefusal -> {
                    refreshedAfterRefusal = true
                    failures = 0
                }
                code == DiscordGatewaySession.CLOSE_AUTHENTICATION_FAILED || DiscordGatewaySession.refuses(code) -> {
                    status.value = DiscordPresenceStatus.Failed(DiscordFailure.REFUSED, "Discord closed the connection ($code)")
                    return
                }
                else -> {
                    refreshedAfterRefusal = false
                    failures = backOff(failures)
                }
            }
        }
    }

    /** READY carries the full user; it fills in a name and avatar the sign-in could not read, and follows renames. */
    private suspend fun refreshAccount(session: DiscordGatewaySession) {
        val fresh = session.readyUser?.let(DiscordApi::accountOf) ?: return
        withContext(ioDispatcher) {
            val known = store.account.value
            if (known != null && fresh != known && (known.id.isEmpty() || known.id == fresh.id)) store.saveAccount(fresh)
        }
    }

    private suspend fun backOff(failures: Int): Int {
        val wait = BACKOFF_MS[failures.coerceAtMost(BACKOFF_MS.lastIndex)]
        status.value = DiscordPresenceStatus.Reconnecting(System.currentTimeMillis() + wait)
        delay(wait)
        return failures + 1
    }

    /** Notices first: clearing the account cancels this very session. */
    private suspend fun endSession(detail: String?) {
        login.value = DiscordLoginState.Failed(detail ?: "Discord ended the sign-in. Connect again to keep sharing.")
        status.value = DiscordPresenceStatus.Failed(DiscordFailure.SESSION_EXPIRED, detail)
        withContext(ioDispatcher) { store.clear() }
    }

    /** Sends the newest card, never faster than Discord takes them; a newer song or pause replaces one still waiting. */
    private suspend fun publish(session: DiscordGatewaySession, token: String) {
        val window = DiscordSendWindow()
        var shown: DiscordCard? = null
        var cleared = true
        cards(token).collectLatest { card ->
            if (card == null && cleared) return@collectLatest
            if (card != null && card.looksLike(shown)) return@collectLatest
            while (true) {
                val wait = window.reserve(System.currentTimeMillis())
                if (wait == 0L) break
                delay(wait + SEND_SLACK_MS)
            }
            if (session.publish(card?.toJson())) {
                shown = card
                cleared = card == null
                status.value = DiscordPresenceStatus.Live(showing = card != null)
            }
        }
    }

    private fun cards(token: String): Flow<DiscordCard?> = combine(track, cover) { song, lookup -> song to lookup }
        .transformLatest { (song, lookup) ->
            when {
                song == null -> emit(null)
                !song.playing -> {
                    delay(PAUSE_HIDE_MS)
                    emit(null)
                }
                lookup.key != song.coverKey || lookup.state == DiscordCoverState.SEARCHING || lookup.state == DiscordCoverState.CHECKING -> {
                    // Wait a moment for the cover so the profile changes once, not twice.
                    delay(COVER_WAIT_MS)
                    emit(DiscordCard.of(song, null))
                }
                lookup.url != null -> {
                    // A session can outlive its token; the asset call wants a current one.
                    val current = runCatching { accessToken(forceRefresh = false) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrNull() ?: token
                    emit(DiscordCard.of(song, covers.asset(lookup.url, current)))
                }
                else -> emit(DiscordCard.of(song, null))
            }
        }

    private suspend fun runPreview() {
        combine(enabled, account.map { it != null }, online) { isOn, signedIn, isOnline -> isOn && signedIn && isOnline }
            .distinctUntilChanged()
            .collectLatest { show ->
                if (!show) {
                    preview.value = null
                    return@collectLatest
                }
                combine(track, cover) { song, lookup -> song?.let { previewOf(it, lookup) } }
                    .collect { preview.value = it }
            }
    }

    private fun previewOf(song: DiscordTrack, lookup: CoverLookup): DiscordActivityPreview {
        val matches = lookup.key == song.coverKey
        val start = song.startedAtMs
        return DiscordActivityPreview(
            artist = DiscordCard.artistLine(song.artist) ?: song.artist,
            title = song.title,
            album = song.album.takeIf(String::isNotBlank),
            coverUrl = lookup.url.takeIf { matches },
            cover = if (matches) lookup.state else DiscordCoverState.SEARCHING,
            playing = song.playing,
            startedAtMs = start,
            endsAtMs = if (start != null && song.durationMs > 0L) start + song.durationMs else null,
        )
    }

    private suspend fun accessToken(forceRefresh: Boolean): String? = tokenLock.withLock {
        withContext(ioDispatcher) {
            val tokens = store.tokens() ?: return@withContext null
            val now = System.currentTimeMillis()
            if (!forceRefresh && tokens.expiresAtMs - now > REFRESH_EARLY_MS) return@withContext tokens.access
            val refresh = tokens.refresh ?: throw SessionExpired(null)
            try {
                api.refresh(refresh, now).also { store.saveTokens(it) }.access
            } catch (rejected: DiscordHttpException) {
                if (rejected.rejectsCredentials) throw SessionExpired(null)
                throw rejected
            }
        }
    }

    override suspend fun beginSignIn(): String = withContext(ioDispatcher) {
        check(store.available) { "This phone can't keep a Discord sign-in safe, so sharing is unavailable." }
        val verifier = randomCode(VERIFIER_BYTES)
        val stateCode = randomCode(STATE_BYTES)
        store.savePending(PendingSignIn(stateCode, verifier, System.currentTimeMillis()))
        login.value = DiscordLoginState.InBrowser
        Uri.parse(DiscordConfig.AUTHORIZE_URL).buildUpon()
            .appendQueryParameter("client_id", DiscordConfig.APPLICATION_ID)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", DiscordConfig.REDIRECT_URI)
            .appendQueryParameter("scope", DiscordConfig.SCOPES)
            .appendQueryParameter("state", stateCode)
            .appendQueryParameter("code_challenge", challengeOf(verifier))
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
            .toString()
    }

    override fun completeSignIn(redirectUri: String) {
        appScope.launch(ioDispatcher) {
            signInLock.withLock { finishSignIn(Uri.parse(redirectUri)) }
        }
    }

    private suspend fun finishSignIn(redirect: Uri) {
        val pending = store.takePending()
        if (pending == null) {
            if (login.value == DiscordLoginState.InBrowser) login.value = DiscordLoginState.Failed("That sign-in had already ended. Try again.")
            return
        }
        val given = redirect.getQueryParameter("state").orEmpty()
        val expired = System.currentTimeMillis() - pending.createdAtMs > SIGN_IN_TTL_MS
        if (expired || !MessageDigest.isEqual(given.toByteArray(), pending.state.toByteArray())) {
            login.value = DiscordLoginState.Failed("That sign-in link had expired. Try again.")
            return
        }
        val code = redirect.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            val error = redirect.getQueryParameter("error")
            val description = redirect.getQueryParameter("error_description")
            Log.w(TAG, "Sign-in returned without a code: $error ($description), scopes ${DiscordConfig.SCOPES}")
            login.value = DiscordLoginState.Failed(
                when (error) {
                    "access_denied" -> "You cancelled on Discord, so nothing is shared."
                    "invalid_scope" -> "Discord hasn't enabled status sharing for Inami's app yet. Try again once the Social SDK is active."
                    else -> description ?: "Discord didn't finish the sign-in. Try again."
                },
            )
            return
        }
        login.value = DiscordLoginState.Finishing
        try {
            val tokens = api.exchangeCode(code, pending.verifier, System.currentTimeMillis())
            check(store.saveTokens(tokens)) { "Couldn't save the Discord sign-in." }
            store.saveAccount(api.account(tokens))
            dataStore.edit { it[KEY_ENABLED] = true }
            retries.update { it + 1 }
            login.value = DiscordLoginState.Idle
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: DiscordHttpException) {
            Log.w(TAG, "Sign-in refused: ${error.code} ${error.error}")
            store.clear()
            login.value = DiscordLoginState.Failed(error.description ?: "Discord refused the sign-in. Try again.")
        } catch (error: Exception) {
            Log.w(TAG, "Sign-in failed", error)
            store.clear()
            login.value = DiscordLoginState.Failed(
                if (error is IOException) "Couldn't reach Discord. Check the connection and try again." else error.message ?: "Sign-in failed.",
            )
        }
    }

    override fun cancelSignIn() {
        appScope.launch(ioDispatcher) {
            signInLock.withLock {
                store.clearPending()
                login.value = DiscordLoginState.Idle
            }
        }
    }

    override fun signOut() {
        appScope.launch(ioDispatcher) {
            signInLock.withLock {
                val tokens = store.tokens()
                dataStore.edit { it[KEY_ENABLED] = false }
                store.clear()
                login.value = DiscordLoginState.Idle
                tokens?.let { revoke(it) }
            }
        }
    }

    private suspend fun revoke(tokens: DiscordTokens) {
        runCatching { tokens.refresh?.let { api.revoke(it, "refresh_token") } }
        runCatching { api.revoke(tokens.access, "access_token") }
    }

    override fun setEnabled(enabled: Boolean) {
        appScope.launch(ioDispatcher) { dataStore.edit { it[KEY_ENABLED] = enabled } }
    }

    override fun setFilterNsfwCovers(enabled: Boolean) {
        appScope.launch(ioDispatcher) { dataStore.edit { it[KEY_FILTER_NSFW] = enabled } }
    }

    override fun retry() {
        if (login.value is DiscordLoginState.Failed) login.value = DiscordLoginState.Idle
        retries.update { it + 1 }
    }

    private fun randomCode(bytes: Int): String =
        Base64.encodeToString(ByteArray(bytes).also(random::nextBytes), BASE64_URL)

    private fun challengeOf(verifier: String): String =
        Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)), BASE64_URL)

    private fun sameTrack(a: DiscordTrack?, b: DiscordTrack?): Boolean {
        if (a == null || b == null) return a == b
        val start = a.startedAtMs
        val other = b.startedAtMs
        val nearStart = start == other || (start != null && other != null && kotlin.math.abs(start - other) < DiscordCard.TIME_SLACK_MS)
        return nearStart && a.copy(startedAtMs = null) == b.copy(startedAtMs = null)
    }

    private sealed interface Want {
        data object SignedOut : Want
        data object Off : Want
        data object Offline : Want
        data object Idle : Want
        data class Run(val attempt: Int) : Want
    }

    private data class CoverLookup(val key: String?, val url: String?, val state: DiscordCoverState) {
        companion object {
            val NONE = CoverLookup(null, null, DiscordCoverState.NOT_FOUND)
        }
    }

    private class SessionExpired(val detail: String?) : Exception()

    private companion object {
        const val TAG = "DiscordPresence"
        val KEY_ENABLED = booleanPreferencesKey("discord_presence_enabled")
        val KEY_FILTER_NSFW = booleanPreferencesKey("discord_filter_nsfw_covers")
        const val BASE64_URL = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        const val VERIFIER_BYTES = 48
        const val STATE_BYTES = 18
        const val SIGN_IN_TTL_MS = 15 * 60_000L
        const val REFRESH_EARLY_MS = 30 * 60_000L
        const val PAUSE_HIDE_MS = 1_500L
        const val COVER_WAIT_MS = 2_500L
        const val SEND_SLACK_MS = 40L
        const val IDLE_DISCONNECT_MS = 10 * 60_000L
        const val COVER_SHARE_LINGER_MS = 5_000L
        val BACKOFF_MS = longArrayOf(2_000L, 5_000L, 15_000L, 30_000L, 60_000L, 120_000L)
    }
}
