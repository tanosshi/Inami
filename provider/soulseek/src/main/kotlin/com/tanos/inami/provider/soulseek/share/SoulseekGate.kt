package com.tanos.inami.provider.soulseek.share

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.SoulseekStandingSource
import com.tanos.inami.model.SoulseekAccess
import com.tanos.inami.model.SoulseekStanding
import com.tanos.inami.provider.soulseek.data.internal.SoulseekCredentialStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SoulseekGate @Inject constructor(
    index: SoulseekShareIndex,
    private val credentials: SoulseekCredentialStore,
    private val settings: SoulseekShareSettings,
    @ApplicationScope scope: CoroutineScope,
) : SoulseekStandingSource {
    /** Null until the saved account has been read. */
    val current: StateFlow<SoulseekStanding?> = combine(
        credentials.account.filterNotNull(),
        index.state.map { it.own to it.starter }.distinctUntilChanged(),
        settings.config.map { it.sharingEnabled }.distinctUntilChanged(),
    ) { account, (own, starter), sharing ->
        SoulseekStanding(
            access = when {
                account.username == null -> SoulseekAccess.SIGNED_OUT
                !sharing -> SoulseekAccess.SHARING_OFF
                own < SoulseekStanding.SONGS_TO_SHARE -> SoulseekAccess.STARTER
                else -> SoulseekAccess.OPEN
            },
            ownSongs = own,
            sharedDownloads = starter,
        )
    }.stateIn(scope, SharingStarted.Eagerly, null)

    override val standing: Flow<SoulseekStanding> = current.filterNotNull()

    override fun turnSharingOn() = settings.update { it.copy(sharingEnabled = true) }

    /** Why Soulseek can't be used right now; null when it can. */
    fun problem(): String? = when {
        credentials.get() == null -> SIGNED_OUT_MESSAGE
        !settings.config.value.sharingEnabled -> SHARING_OFF_MESSAGE
        else -> null
    }

    fun login(): SoulseekCredentialStore.Credentials {
        problem()?.let { throw UserFacingException(it) }
        return credentials.get() ?: throw UserFacingException(SIGNED_OUT_MESSAGE)
    }

    companion object {
        const val SIGNED_OUT_MESSAGE = "Sign in to Soulseek first, in Settings › Accounts & sources › Soulseek."
        const val SHARING_OFF_MESSAGE = "Soulseek is locked while sharing is off. Turn it on in Settings › Accounts & sources › Soulseek."
    }
}
