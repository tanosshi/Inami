package com.tanos.inami.data.internal

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.plugins.PluginValidation
import com.tanos.inami.network.http.ChosenHosts
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps [ChosenHosts] equal to what the user chose: the hosts of installed plugins, the hosts of custom providers they
 * typed, and Last.fm's image servers once they signed in to Last.fm.
 */
@Singleton
class ChosenHostsTracker @Inject internal constructor(
    private val plugins: PluginRepository,
    private val settingsRepository: SettingsRepository,
    private val lastFmSession: LastFmSessionStore,
    private val chosen: ChosenHosts,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            plugins.loadInstalled()
            combine(
                plugins.catalog.map { catalog -> catalog.installed.flatMapTo(HashSet()) { it.hosts } }.distinctUntilChanged(),
                settingsRepository.observeSettings()
                    .map { settings -> settings.customMetadataProviders.mapNotNullTo(HashSet()) { PluginValidation.hostOf(it.urlTemplate) } }
                    .distinctUntilChanged(),
                lastFmSession.profile.map { it != null }.distinctUntilChanged(),
            ) { pluginHosts, customHosts, lastFm -> pluginHosts + customHosts + if (lastFm) LAST_FM_IMAGE_HOSTS else emptySet() }
                .collect(chosen::update)
        }
    }

    private companion object {
        val LAST_FM_IMAGE_HOSTS = setOf(
            "lastfm.freetls.fastly.net", "lastfm-img.freetls.fastly.net", "lastfm-img2.akamaized.net", "ws.audioscrobbler.com", "www.last.fm",
        )
    }
}
