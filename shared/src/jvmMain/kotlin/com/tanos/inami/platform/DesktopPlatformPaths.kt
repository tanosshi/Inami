package com.tanos.inami.platform

import java.nio.file.Files
import java.nio.file.Path

class DesktopPlatformPaths : PlatformPaths {
    private val root: Path = System.getProperty("inami.data.dir")?.takeIf(String::isNotBlank)?.let(Path::of)
        ?: localAppDataDirectory().resolve("Inami")
    private val cache = root.resolve("cache")

    init {
        listOf(root, cache, cache.resolve("artwork"), cache.resolve("waveforms")).forEach(Files::createDirectories)
    }

    override val appDataDirectory = PathRef(root.toString())
    override val cacheDirectory = PathRef(cache.toString())
    override val databasePath = PathRef(root.resolve("inami.db").toString())
    override val artworkCacheDirectory = PathRef(cache.resolve("artwork").toString())
    override val waveformCacheDirectory = PathRef(cache.resolve("waveforms").toString())
}

private fun localAppDataDirectory(): Path {
    val configured = System.getenv("LOCALAPPDATA")?.takeIf(String::isNotBlank)
    return if (configured != null) {
        Path.of(configured)
    } else {
        Path.of(System.getProperty("user.home"), "AppData", "Local")
    }
}
