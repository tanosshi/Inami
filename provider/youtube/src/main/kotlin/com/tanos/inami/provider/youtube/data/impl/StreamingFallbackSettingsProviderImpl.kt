package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.StreamingFallbackSettings
import com.tanos.inami.provider.youtube.network.StreamingFallbackSettingsProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
internal class StreamingFallbackSettingsProviderImpl @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : StreamingFallbackSettingsProvider {
    override suspend fun get(): StreamingFallbackSettings =
        settingsRepository.observeSettings().first().streamingFallbacks.effective()
}
