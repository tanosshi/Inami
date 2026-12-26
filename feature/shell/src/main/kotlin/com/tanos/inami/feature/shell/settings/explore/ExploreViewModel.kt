package com.tanos.inami.feature.shell.settings.explore

import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.AdaptiveRepository
import com.tanos.inami.data.DiscordPresenceRepository
import com.tanos.inami.data.FeatureHealth
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.MusicServerRepository
import com.tanos.inami.data.TaildriveRepository
import com.tanos.inami.feature.widget.glance.WidgetReceivers
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureStatus
import com.tanos.inami.playback.headgesture.GalaxyBudsSeen
import com.tanos.inami.remote.android.RemoteHostController
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
internal class ExploreViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    settings: SettingsRepository,
    health: FeatureHealth,
    adaptive: AdaptiveRepository,
    lastFm: LastFmRepository,
    discord: DiscordPresenceRepository,
    remoteHost: Lazy<RemoteHostController>,
    taildrive: TaildriveRepository,
    musicServers: MusicServerRepository,
    buds: GalaxyBudsSeen,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val features: Flow<Map<FeatureId, FeatureStatus>> =
        combine(FeatureId.entries.map { id -> health.status(id).map { id to it } }) { it.toMap() }.distinctUntilChanged()

    private val usbHost = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)

    /** Null until every answer is there, so no row changes its state while the page opens. */
    val facts: StateFlow<ExploreFacts?> = combine(
        combine(settings.observeSettings(), features) { settings, features ->
            ExploreFacts(settings, features, widgets = WidgetReceivers.installed(context).size, usbHost = usbHost)
        },
        combine(
            lastFm.observeProfile().map { it.isLoggedIn },
            discord.state.map { it.account != null && it.enabled },
            // Building the host opens its key store, so it never happens on the main thread.
            flow { emitAll(remoteHost.get().settingsStore.settings.map { it.enabled }) },
            taildrive.observeSettings().map { it.startFolder != null },
            adaptive.state.map { it.enabled },
            musicServers.servers.filterNotNull().map { it.isNotEmpty() },
        ) { answers -> answers }.orAllOff(),
        buds.seen,
    ) { facts, answers, budsSeen ->
        val (signedIn, discordOn, remoteOn, taildriveChosen, adapts) = answers
        facts.copy(
            lastFmSignedIn = signedIn,
            discordOn = discordOn,
            remoteOn = remoteOn,
            taildriveChosen = taildriveChosen,
            adapts = adapts,
            serverAdded = answers[5],
            galaxyBudsSeen = budsSeen,
        )
    }.flowOn(ioDispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** One broken account store must not empty the page. */
    private fun Flow<Array<Boolean>>.orAllOff(): Flow<Array<Boolean>> = catch { emit(Array(ANSWERS) { false }) }

    private companion object {
        const val ANSWERS = 6
    }
}
