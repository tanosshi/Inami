package com.tanos.inami.data.health

import android.content.Context
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.AccountConnections
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.FeatureDestination
import com.tanos.inami.data.FeatureHealth
import com.tanos.inami.data.FeaturePrompt
import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.data.ProcessingBypass
import com.tanos.inami.data.PromptMoment
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekStandingSource
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.model.AccountService
import com.tanos.inami.model.AppPermission
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureFacts
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureRules
import com.tanos.inami.model.FeatureStatus
import com.tanos.inami.model.FolderState
import com.tanos.inami.model.Need
import com.tanos.inami.model.SoulseekAccess
import com.tanos.inami.model.needs
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Optional
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class FeatureHealthImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    settingsRepository: SettingsRepository,
    downloadFolder: DownloadFolderAccess,
    lastFm: Lazy<LastFmRepository>,
    lastFmAccess: Lazy<LastFmAccessRepository>,
    accounts: Lazy<OnlineAccounts>,
    bypass: Lazy<ProcessingBypass>,
    soulseek: Optional<Lazy<SoulseekStandingSource>>,
    private val switches: FeatureSwitches,
    @param:ApplicationScope private val scope: CoroutineScope,
) : FeatureHealth {
    private val declined by lazy { context.getSharedPreferences("feature_prompts", Context.MODE_PRIVATE) }
    private val offerChanges = MutableStateFlow(0)
    private val permissions = MutableStateFlow<Set<AppPermission>?>(null)

    private class Services(
        val signedIn: Set<AccountService>,
        val soulseekSharing: Boolean,
        val lastFmScrobblesOnly: Boolean,
        val lastFmLovesRefused: Boolean,
    )

    private val soulseekAccess: Flow<SoulseekAccess> = flow {
        val source = soulseek.orElse(null)
        emitAll(source?.get()?.standing?.map { it.access }?.distinctUntilChanged() ?: flowOf(SoulseekAccess.SIGNED_OUT))
    }

    private val services: Flow<Services> = flow {
        emitAll(
            combine(
                lastFm.get().observeProfile().map { it.isLoggedIn }.distinctUntilChanged(),
                accounts.get().connections.map { it.hasYouTubeMusic() }.distinctUntilChanged(),
                soulseekAccess,
                lastFmAccess.get().changes.map { it.scrobblesOnly to it.lovesRefused }.distinctUntilChanged(),
            ) { lastFmSignedIn, youTubeSignedIn, soulseekAccess, (scrobblesOnly, lovesRefused) ->
                Services(
                    signedIn = buildSet {
                        if (lastFmSignedIn) add(AccountService.LAST_FM)
                        if (youTubeSignedIn) add(AccountService.YOUTUBE_MUSIC)
                        if (soulseekAccess != SoulseekAccess.SIGNED_OUT) add(AccountService.SOULSEEK)
                    },
                    soulseekSharing = soulseekAccess != SoulseekAccess.SHARING_OFF,
                    lastFmScrobblesOnly = scrobblesOnly,
                    lastFmLovesRefused = lovesRefused,
                )
            },
        )
    }

    private val facts: StateFlow<FeatureFacts?> = combine(
        settingsRepository.observeSettings(),
        downloadFolder.problem,
        services,
        permissions.onStart { if (permissions.value == null) permissions.value = readPermissions() }.filterNotNull(),
        flow { emitAll(bypass.get().active) },
    ) { settings, problem, services, granted, bitPerfect ->
        FeatureFacts(
            settings = settings,
            folder = settings.folderState(problem),
            accounts = services.signedIn,
            permissions = granted,
            bitPerfectActive = bitPerfect,
            soulseekSharing = services.soulseekSharing,
            lastFmScrobblesOnly = services.lastFmScrobblesOnly,
            lastFmLovesRefused = services.lastFmLovesRefused,
        )
    }.stateIn(scope, SharingStarted.WhileSubscribed(KEEP_WARM_MS, replayExpirationMillis = 0), null)

    private val _prompts = MutableSharedFlow<FeaturePrompt>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val prompts: Flow<FeaturePrompt> = _prompts.asSharedFlow()

    private val _destinations = MutableSharedFlow<FeatureDestination>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val destinations: Flow<FeatureDestination> = _destinations.asSharedFlow()

    override fun status(id: FeatureId): Flow<FeatureStatus> =
        facts.filterNotNull().map { FeatureRules.status(id, it) }.distinctUntilChanged()

    override fun missing(id: FeatureId): Flow<List<Need>> =
        facts.filterNotNull().map { FeatureRules.missing(id, it) }.distinctUntilChanged()

    override fun statusNow(id: FeatureId): FeatureStatus? = facts.value?.let { FeatureRules.status(id, it) }

    override fun turnOn(id: FeatureId, apply: (suspend () -> Unit)?) {
        scope.launch {
            val now = currentFacts()
            val needs = FeatureRules.missing(id, now)
            if (needs.isNotEmpty()) {
                _prompts.emit(FeaturePrompt(id, needs, PromptMoment.SWITCH, apply))
                return@launch
            }
            withContext(Dispatchers.Main) { if (apply != null) apply() else switches.switchOn(id) }
            val next = FeatureRules.followUp(id, now) ?: return@launch
            val open = FeatureRules.missing(next, now)
            if (!isDeclined(next, open)) _prompts.emit(FeaturePrompt(next, open, PromptMoment.FOLLOW_UP) {})
        }
    }

    override fun fix(id: FeatureId) {
        scope.launch {
            val needs = FeatureRules.status(id, currentFacts()).needs
            if (needs.isNotEmpty()) _prompts.emit(FeaturePrompt(id, needs, PromptMoment.SWITCH) {})
        }
    }

    override suspend fun askFor(id: FeatureId, once: Boolean, retry: suspend () -> Unit): Boolean {
        val needs = FeatureRules.missing(id, currentFacts())
        if (needs.isEmpty() || _prompts.subscriptionCount.value == 0) return false
        if (once && isDeclined(id, needs)) return false
        _prompts.emit(FeaturePrompt(id, needs, PromptMoment.USE, retry))
        return true
    }

    override fun notNow(id: FeatureId) {
        scope.launch {
            val needs = FeatureRules.missing(id, currentFacts())
            if (needs.isNotEmpty()) declined.edit { putBoolean(declinedKey(id, needs), true) }
        }
    }

    override fun mayOffer(id: FeatureId): Flow<Boolean> = offerChanges
        .map { !declined.getBoolean(offerKey(id), false) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    override fun stopOffering(id: FeatureId) {
        declined.edit { putBoolean(offerKey(id), true) }
        offerChanges.update { it + 1 }
    }

    private fun offerKey(id: FeatureId) = "${id.name}:offer"

    override fun open(destination: FeatureDestination) {
        _destinations.tryEmit(destination)
    }

    override fun refreshPermissions() {
        scope.launch { permissions.value = readPermissions() }
    }

    private suspend fun currentFacts(): FeatureFacts = facts.filterNotNull().first()

    private fun isDeclined(id: FeatureId, needs: List<Need>): Boolean = declined.getBoolean(declinedKey(id, needs), false)

    /** A folder that breaks later is a new situation, so it may be asked about once more. */
    private fun declinedKey(id: FeatureId, needs: List<Need>): String = "${id.name}:${needs.first()}"

    private fun readPermissions(): Set<AppPermission> = buildSet {
        if (Settings.canDrawOverlays(context)) add(AppPermission.OVERLAY)
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) add(AppPermission.NOTIFICATIONS)
    }

    private fun AppSettings.folderState(problem: DownloadFolderProblem?): FolderState = when {
        downloadTreeUri.isNullOrBlank() -> FolderState.NOT_CHOSEN
        else -> when (problem) {
            // The folder was just saved and its check is still running.
            null, DownloadFolderProblem.NOT_CHOSEN -> FolderState.READY
            DownloadFolderProblem.NO_ACCESS -> FolderState.NO_ACCESS
            DownloadFolderProblem.MISSING -> FolderState.MISSING
        }
    }

    private fun AccountConnections.hasYouTubeMusic(): Boolean =
        youtubeMusic != YouTubeMusicConnection.Disconnected

    private companion object {
        const val KEEP_WARM_MS = 5_000L
    }
}
