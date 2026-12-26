package com.tanos.inami.provider

import javax.inject.Inject
import javax.inject.Singleton

enum class ProviderCapability {
    SEARCH,
    STREAM,
    DOWNLOAD,
    ACCOUNT,
    CROSS_SYNC,
    LIBRARY_UPGRADE,
    COMMENTS,
    RECOMMENDATIONS,
    LYRICS,
    TRANSLATION,
    ARTWORK,
    RECOGNITION,
}

/** An online source compiled into the full build. The play build has none. */
interface ProviderPlugin {
    val id: String
    val displayName: String
    val capabilities: Set<ProviderCapability>
}

object ProviderIds {
    const val SOULSEEK = "soulseek"
    const val SOUNDCLOUD = "soundcloud"
    const val YOUTUBE = "youtube"
    const val SPOTIFY = "spotify"
    const val SCRAPERS = "scrapers"
}

enum class DistributionChannel {
    /** Google Play: a local player, official plugin repository only, no donation links. */
    PLAY,

    /** GitHub Releases: every provider, user-added plugin repositories. */
    FULL,
}

@Singleton
class InstalledProviders @Inject constructor(
    plugins: Set<@JvmSuppressWildcards ProviderPlugin>,
    val channel: DistributionChannel,
) {
    val plugins: List<ProviderPlugin> = plugins.sortedBy { it.displayName }

    val isEmpty: Boolean get() = plugins.isEmpty()

    fun has(id: String): Boolean = plugins.any { it.id == id }

    fun supports(capability: ProviderCapability): Boolean = plugins.any { capability in it.capabilities }


    val showsDonationLinks: Boolean get() = channel == DistributionChannel.FULL
}

/** Work a provider starts once per process, off the main thread, after the app's own startup tasks. */
interface ProviderStartup {
    val name: String

    suspend fun start(scope: kotlinx.coroutines.CoroutineScope)
}
