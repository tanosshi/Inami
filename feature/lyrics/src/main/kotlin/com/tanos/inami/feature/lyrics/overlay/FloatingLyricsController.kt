package com.tanos.inami.feature.lyrics.overlay

import android.content.Context
import android.content.Intent
import com.tanos.inami.data.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FloatingLyricsController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
) {
    sealed interface LaunchResult {
        data object Started : LaunchResult

        data class NeedsPermission(val settingsIntent: Intent) : LaunchResult
    }

    val canDrawOverlays: Boolean get() = OverlayPermission.canDrawOverlays(context)

    fun attach(scope: CoroutineScope) {
        settingsRepository.observeSettings()
            .map { it.floatingLyricsEnabled }
            .distinctUntilChanged()
            .onEach { enabled ->
                if (enabled && canDrawOverlays) {
                    FloatingLyricsService.start(context)
                } else {
                    FloatingLyricsService.stop(context)
                }
            }
            .launchIn(scope)
    }

    fun enable(): LaunchResult =
        if (FloatingLyricsService.start(context)) {
            LaunchResult.Started
        } else {
            LaunchResult.NeedsPermission(OverlayPermission.overlaySettingsIntent(context))
        }

    fun disable() = FloatingLyricsService.stop(context)
}
