package com.tanos.inami.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.useLegacyRenderNodeLayers
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import okhttp3.OkHttpClient
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.tanos.inami.remote.backend.RemoteArtworkInterceptor
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.tanos.inami.app.AdaptiveInamiApp
import com.tanos.inami.model.AppSettings
import kotlinx.coroutines.flow.flowOf

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun main() {
    // Compose 1.11 graphics-layer caching can lose unchanged Windows content after
    // rapid updates. Legacy layers retain it without requiring continuous redraws.
    if (System.getProperty("inami.render.legacyLayers", System.getProperty("os.name").startsWith("Windows").toString()).toBoolean()) {
        androidx.compose.ui.ComposeUiFlags.useLegacyRenderNodeLayers = true
    }
    if (java.lang.Boolean.getBoolean("inami.benchmark.interactions")) {
        java.awt.Toolkit.getDefaultToolkit().systemEventQueue.push(object : java.awt.EventQueue() {
            override fun dispatchEvent(event: java.awt.AWTEvent) {
                val start = System.nanoTime()
                try { super.dispatchEvent(event) }
                finally {
                    val elapsed = (System.nanoTime() - start) / 1_000_000
                    if (elapsed >= 50) println("INAMI_UI_DISPATCH ${event.javaClass.simpleName} ${elapsed}ms")
                }
            }
        })
    }
    // Windows graphics-driver allocations dominate an otherwise idle music window.
    // Keep Skiko's environment/system-property override available for GPU-heavy setups.
    if (System.getProperty("os.name").startsWith("Windows") &&
        System.getProperty("skiko.renderApi") == null && System.getenv("SKIKO_RENDER_API").isNullOrBlank()
    ) System.setProperty("skiko.renderApi", "SOFTWARE_FAST")
    if (System.getProperty("skiko.gpu.resourceCacheLimit") == null) {
        System.setProperty("skiko.gpu.resourceCacheLimit", "32M")
    }
    if (java.lang.Boolean.getBoolean("inami.benchmark.idle")) {
        java.awt.Toolkit.getDefaultToolkit().addAWTEventListener({ event ->
            if (event.id == java.awt.event.MouseEvent.MOUSE_PRESSED || event.id == java.awt.event.KeyEvent.KEY_PRESSED) {
                println("INAMI_BENCH_INPUT: ${event.javaClass.simpleName} id=${event.id}")
            }
        }, java.awt.AWTEvent.MOUSE_EVENT_MASK or java.awt.AWTEvent.KEY_EVENT_MASK)
    }
    System.setProperty("skiko.vsync.enabled", "true")
    System.setProperty("skiko.rendering.subpixel", "true")

    // Text antialiasing and native Windows DPI scaling.
    System.setProperty("awt.useSystemAAFontSettings", "lcd_hrgb")
    System.setProperty("swing.aatext", "true")
    System.setProperty("sun.java2d.renderer", "sun.java2d.marlin.MarlinRenderingEngine")
    System.setProperty("sun.java2d.dpiaware", "true")
    System.setProperty("sun.java2d.uiScale.enabled", "true")
    val httpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36")
                    .header("Referer", "https://music.youtube.com/")
                    .build()
            )
        }
        .build()

    val artworkRuntime = java.util.concurrent.atomic.AtomicReference<DesktopRuntime?>(null)
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components {
                add(RemoteArtworkInterceptor {
                    artworkRuntime.get()?.let { runtime ->
                        runtime.remoteSettings.value?.sessionManager?.activeServices?.value ?: runtime.dependencies.backendServices
                    }
                })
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
    val remoteSettings by runtime.remoteSettings.collectAsState()
    val remoteInitializationError by runtime.remoteInitializationError.collectAsState()
    val remoteHostSettings by runtime.remoteHostSettings.collectAsState()
    val activeServices = remoteSettings?.sessionManager?.activeServices?.collectAsState()?.value
        ?: runtime.dependencies.backendServices
    artworkRuntime.set(runtime)
    val activeDependencies = remember(runtime, activeServices) {
        activeServices?.let(runtime.dependencies::forBackend) ?: runtime.dependencies
    }
    DisposableEffect(runtime) {
        onDispose {
            artworkRuntime.compareAndSet(runtime, null)
            runtime.close()
        }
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
        if (java.lang.Boolean.getBoolean("inami.benchmark.idle")) window.isAutoRequestFocus = false
        LaunchedEffect(runtime) {
            withFrameNanos { }
            runtime.startRemoteAfterFirstFrame()
        }
        DesktopViewModelStoreProvider {
            AdaptiveInamiApp(
                dependencies = runtime.dependencies,
                remoteClientSettings = remoteSettings,
                remoteInitializationError = remoteInitializationError,
                remoteHostSettings = remoteHostSettings,
                platform = DesktopPlatform,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    DesktopFloatingLyricsWindow(
        dependencies = activeDependencies,
        settings = settings,
    )
    }
}

private const val DESKTOP_ARTWORK_MEMORY_CACHE_BYTES = 20L * 1024L * 1024L
