package com.tanos.inami.provider.soundcloud

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.feature.shell.settings.SoundCloudLogo
import com.tanos.inami.feature.shell.setup.OuterCorners
import com.tanos.inami.feature.shell.setup.SetupChoiceCard
import com.tanos.inami.feature.shell.setup.SetupFeatureLine
import com.tanos.inami.data.metadata.di.MetadataHttpClient
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.network.comments.OnlineCommentService
import com.tanos.inami.network.comments.OnlineCommentSource
import com.tanos.inami.provider.newpipe.NewPipeCommentSource
import okhttp3.OkHttpClient
import com.tanos.inami.provider.soundcloud.network.newpipe.SoundCloudStreamExtractor
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ProviderPlugin
import com.tanos.inami.provider.ui.ProviderUi
import com.tanos.inami.provider.ui.ServiceStatus
import com.tanos.inami.provider.ui.ServiceSwitch
import com.tanos.inami.provider.ui.ServiceTone
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal object SoundCloudPlugin : ProviderPlugin {
    override val id = ProviderIds.SOUNDCLOUD
    override val displayName = "SoundCloud"
    override val capabilities = setOf(ProviderCapability.SEARCH, ProviderCapability.STREAM, ProviderCapability.COMMENTS)
}

@HiltViewModel
internal class SoundCloudSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    val enabled: StateFlow<Boolean> = settingsRepository.observeSettings()
        .map { it.soundCloudSearchEnabled }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSoundCloudSearchEnabled(enabled) }
    }
}

internal class SoundCloudUi @Inject constructor() : ProviderUi {
    override val providerId = ProviderIds.SOUNDCLOUD
    override val order = 20

    @Composable
    override fun serviceStatus(): ServiceStatus {
        val viewModel: SoundCloudSettingsViewModel = hiltViewModel()
        val enabled by viewModel.enabled.collectAsStateWithLifecycle()
        return ServiceStatus(
            title = "SoundCloud",
            icon = SoundCloudLogo,
            line = "Search and stream, no account needed",
            tone = if (enabled) ServiceTone.ON else ServiceTone.OFF,
            switch = ServiceSwitch(enabled, viewModel::setEnabled),
        )
    }

    @Composable
    override fun SetupCard(index: Int, count: Int) {
        val viewModel: SoundCloudSettingsViewModel = hiltViewModel()
        val enabled by viewModel.enabled.collectAsStateWithLifecycle()
        SetupChoiceCard(
            corners = OuterCorners.stacked(index, count),
            selected = enabled,
            icon = Icons.Rounded.Cloud,
            title = "SoundCloud",
            description = "Independent artists, remixes and DJ sets.",
            onClick = { viewModel.setEnabled(!enabled) },
            extra = {
                SetupFeatureLine(Icons.Rounded.Search, "Searching SoundCloud", "Its own search chip next to YouTube")
                SetupFeatureLine(Icons.Rounded.PlayArrow, "Streaming", "No account or API key needed")
            },
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface SoundCloudProviderModule {
    @Binds
    @Singleton
    @IntoSet
    fun bindSoundCloudExtractor(impl: SoundCloudStreamExtractor): StreamExtractor

    @Binds
    @IntoSet
    fun bindSoundCloudUi(impl: SoundCloudUi): ProviderUi

    companion object {
        @Provides
        @IntoSet
        fun provideSoundCloudPlugin(): ProviderPlugin = SoundCloudPlugin

        @Provides
        @IntoSet
        fun provideSoundCloudComments(@MetadataHttpClient client: OkHttpClient): OnlineCommentSource =
            NewPipeCommentSource(OnlineCommentService.SOUNDCLOUD, client)
    }
}
