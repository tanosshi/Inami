package com.tanos.inami.data.impl

import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.LoginImportResult
import com.tanos.inami.data.LoginTransferRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.data.internal.SoulseekCredentialStore
import com.tanos.inami.model.LastFmProfile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Singleton
internal class LoginTransferRepositoryImpl @Inject constructor(
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val soulseekRepository: SoulseekRepository,
    private val lastFmRepository: LastFmRepository,
    private val lastFmSessionStore: LastFmSessionStore,
    private val soulseekCredentialStore: SoulseekCredentialStore,
) : LoginTransferRepository {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    override suspend fun exportAll(): Result<String> = runCatching {
        val soulseek = soulseekCredentialStore.get()
        val lastFm = lastFmSessionStore.profile.value
        json.encodeToString(
            LoginBundle.serializer(),
            LoginBundle(
                youtubeMusicCookies = youtubeMusicRepository.exportSession(),
                soulseek = soulseek?.let { SoulseekSession(it.username, it.password) },
                lastFm = lastFm?.let { LastFmSession(it.username, it.sessionKey, it.avatarUrl) },
            ),
        )
    }.onFailure { error ->
        if (error is CancellationException) throw error
    }

    override suspend fun importAll(json: String): Result<LoginImportResult> = runCatching {
        val bundle = this.json.decodeFromString(LoginBundle.serializer(), json)
        val imported = mutableListOf<String>()
        val rejected = mutableListOf<String>()

        bundle.youtubeMusicCookies?.takeIf(String::isNotBlank)?.let { cookies ->
            val previous = youtubeMusicRepository.exportSession()
            youtubeMusicRepository.connect(cookies)
                .onSuccess { imported += "YouTube Music" }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    rejected += "YouTube Music (${error.toUserMessage("invalid session")})"
                    if (previous.isNullOrBlank()) youtubeMusicRepository.disconnect()
                    else youtubeMusicRepository.connect(previous)
                }
        }

        bundle.soulseek?.let { session ->
            runCatching { soulseekRepository.login(session.username, session.password) }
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
                is InamiResult.Error -> {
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
