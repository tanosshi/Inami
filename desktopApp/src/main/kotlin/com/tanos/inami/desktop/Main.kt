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
import okhttp3.OkHttpClient
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.tanos.inami.app.AdaptiveInamiApp
import com.tanos.inami.model.AppSettings
import kotlinx.coroutines.flow.flowOf

fun main() {
    System.setProperty("skiko.resource.cache.limit", "33554432")
    System.setProperty("skiko.font.cache.persistence", "false")
    val httpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36")
                    .build()
            )
        }
        .build()

    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(httpClient))
            }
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
