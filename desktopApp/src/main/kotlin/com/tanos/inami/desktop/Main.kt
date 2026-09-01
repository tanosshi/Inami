package com.tanos.inami.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import com.tanos.inami.app.AdaptiveInamiApp
import com.tanos.inami.model.AppSettings
import kotlinx.coroutines.flow.flowOf

fun main() {
    System.setProperty("skiko.resource.cache.limit", "33554432")
    System.setProperty("skiko.font.cache.persistence", "false")
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizeBytes(DESKTOP_ARTWORK_MEMORY_CACHE_BYTES)
                    .build()
            }
            .build()
    }
    application {
    val runtime = remember { DesktopRuntime.create() }
    DisposableEffect(runtime) {
        onDispose(runtime::close)
    }
    val settingsFlow = remember(runtime) {
        runtime.dependencies.appearanceSettingsStore?.observeSettings() ?: flowOf(AppSettings())
    }
    val settings by settingsFlow.collectAsState(AppSettings())
    Window(
        onCloseRequest = ::exitApplication,
        title = "Inami",
        state = rememberWindowState(width = 1280.dp, height = 800.dp),
    ) {
        DesktopViewModelStoreProvider {
            AdaptiveInamiApp(
                dependencies = runtime.dependencies,
                platform = DesktopPlatform,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    DesktopFloatingLyricsWindow(
        dependencies = runtime.dependencies,
        settings = settings,
    )
    }
}

private const val DESKTOP_ARTWORK_MEMORY_CACHE_BYTES = 20L * 1024L * 1024L
