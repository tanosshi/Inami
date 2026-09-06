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
        if (java.lang.Boolean.getBoolean("inami.benchmark.idle")) window.isAutoRequestFocus = false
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
