package com.tanos.inami.tools

import com.tanos.inami.data.DesktopStreamingService
import com.tanos.inami.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.nio.file.Path
import java.util.prefs.Preferences

fun main(args: Array<String>) = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val client = OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(25)).build()
    val service = DesktopStreamingService(Path.of(args[0]), Preferences.userRoot().node("com/tanos/inami/soundcloud-probe"), client, scope, Json { ignoreUnknownKeys = true })
    val settings = AppSettings(streamingEnabled = false, soundCloudSearchEnabled = true)
    try {
        service.updateEngine()
        withTimeout(180_000) { service.engineState.first { !it.updating && it.available } }
        println("PROBE engine=${service.engineState.value.version}")
        val controls = runCatching { withTimeout(45_000) { service.artistTracks("bensound", 3, settings) } }.getOrDefault(emptyList())
        val supplied = RemoteTrack(sourceId = "say-so", sourceUrl = "https://soundcloud.com/amalaofficial/say-so",
            title = "Say So", artist = "Doja Cat", backend = StreamSource.SOUNDCLOUD)
        for (track in listOf(supplied) + controls.take(2)) {
            val result = withTimeoutOrNull(60_000) { service.resolve(track, settings) }
            val spec = result?.getOrNull()
            println("PROBE source=${track.sourceUrl} success=${spec != null} provider=${spec?.sourceBackend} host=${spec?.uri?.let { java.net.URI(it).host }} error=${result?.exceptionOrNull()?.message ?: if (result == null) "timeout" else ""}")
            if (spec != null) {
                val request = okhttp3.Request.Builder().url(spec.uri).header("Range", "bytes=0-1023")
                spec.httpHeaders.forEach { (key, value) -> request.header(key, value) }
                client.newCall(request.build()).execute().use { response ->
                    println("PROBE streamHTTP=${response.code} bytes=${response.body?.byteStream()?.readNBytes(1024)?.size}")
                }
            }
        }
    } finally {
        service.close()
        client.dispatcher.executorService.shutdownNow()
        client.connectionPool.evictAll()
    }
}
