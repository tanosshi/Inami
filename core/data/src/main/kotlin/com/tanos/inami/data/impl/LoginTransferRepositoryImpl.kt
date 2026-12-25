package com.tanos.inami.data.impl

import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.LoginImportResult
import com.tanos.inami.data.LoginTransferRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.data.internal.LoginBundleCipher
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import com.tanos.inami.model.LastFmProfile
import com.tanos.inami.network.lastfm.LASTFM_PRO_REQUIRED
import com.tanos.inami.network.lastfm.LastFmApiException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Singleton
internal class LoginTransferRepositoryImpl @Inject constructor(
    private val accounts: OnlineAccounts,
    private val soulseekRepository: Optional<SoulseekRepository>,
    private val lastFmRepository: LastFmRepository,
    private val lastFmSessionStore: LastFmSessionStore,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) : LoginTransferRepository {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    override suspend fun exportAll(passphrase: CharArray): Result<String> = runCatching {
        val soulseek = soulseekRepository.getOrNull()?.savedLogin()
        val lastFm = lastFmSessionStore.profile.value
        val plain = json.encodeToString(
            LoginBundle.serializer(),
            LoginBundle(
                youtubeMusicCookies = accounts.of(OnlineService.YOUTUBE_MUSIC).exportSession(),
                spotifySession = accounts.of(OnlineService.SPOTIFY).exportSession(),
                soulseek = soulseek?.let { (username, password) -> SoulseekSession(username, password) },
                lastFm = lastFm?.let { LastFmSession(it.username, it.sessionKey, it.avatarUrl) },
            ),
        )
        withContext(defaultDispatcher) { LoginBundleCipher.encrypt(plain, passphrase) }
    }.onFailure { error ->
        if (error is CancellationException) throw error
    }

    override fun requiresPassphrase(text: String): Boolean = LoginBundleCipher.isEncrypted(text)

    override suspend fun importAll(text: String, passphrase: CharArray?): Result<LoginImportResult> = runCatching {
        val plain = if (LoginBundleCipher.isEncrypted(text)) {
            requireNotNull(passphrase) { "Passphrase required" }
            withContext(defaultDispatcher) { LoginBundleCipher.decrypt(text, passphrase) }
        } else {
            text
        }
        val bundle = json.decodeFromString(LoginBundle.serializer(), plain)
        val imported = mutableListOf<String>()
        val rejected = mutableListOf<String>()

        listOf(
            OnlineService.YOUTUBE_MUSIC to bundle.youtubeMusicCookies,
            OnlineService.SPOTIFY to bundle.spotifySession,
        ).forEach { (service, session) ->
            if (session.isNullOrBlank()) return@forEach
            val account = accounts.of(service)
            val previous = account.exportSession()
            account.connect(session)
                .onSuccess { imported += service.label }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    rejected += "${service.label} (${error.toUserMessage("invalid session")})"
                    if (previous.isNullOrBlank()) account.disconnect() else account.connect(previous)
                }
        }

        val soulseek = soulseekRepository.getOrNull()
        if (soulseek != null) bundle.soulseek?.let { session ->
            runCatching { soulseek.login(session.username, session.password) }
                .onSuccess { imported += "Soulseek" }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    rejected += "Soulseek (${error.toUserMessage("invalid credentials")})"
                }
        }

        bundle.lastFm?.let { session ->
            val previous = lastFmSessionStore.profile.value
            lastFmSessionStore.save(LastFmProfile(session.username, session.sessionKey, session.avatarUrl))
            when (val refreshed = lastFmRepository.refreshProfile()) {
                is InamiResult.Error -> if ((refreshed.throwable as? LastFmApiException)?.code == LASTFM_PRO_REQUIRED) {
                    // The key may not read the profile, which says nothing about the session.
                    imported += "Last.fm"
                } else {
                    rejected += "Last.fm (${refreshed.throwable.toUserMessage("invalid session")})"
                    if (previous == null) lastFmSessionStore.clear() else lastFmSessionStore.save(previous)
                }
                InamiResult.Loading, is InamiResult.Success -> imported += "Last.fm"
            }
        }

        LoginImportResult(imported, rejected)
    }.onFailure { error ->
        if (error is CancellationException) throw error
    }
}

@Serializable
private data class LoginBundle(
    val version: Int = 1,
    val youtubeMusicCookies: String? = null,
    val spotifySession: String? = null,
    val soulseek: SoulseekSession? = null,
    val lastFm: LastFmSession? = null,
)

@Serializable
private data class SoulseekSession(val username: String, val password: String)

@Serializable
private data class LastFmSession(
    val username: String,
    val sessionKey: String,
    val avatarUrl: String? = null,
)
