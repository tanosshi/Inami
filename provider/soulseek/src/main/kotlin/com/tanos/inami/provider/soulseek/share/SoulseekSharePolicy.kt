package com.tanos.inami.provider.soulseek.share

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.network.http.ConnectivityMonitor
import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SoulseekSharePolicy @Inject constructor(
    private val index: SoulseekShareIndex,
    private val settings: SoulseekShareSettings,
    private val connectivity: ConnectivityMonitor,
) {
    val unmetered: StateFlow<Boolean> get() = connectivity.isUnmetered

    fun activeSnapshot(): ShareSnapshot? = index.snapshot?.takeIf { settings.config.value.sharingEnabled }

    fun counts(): Pair<Int, Int> = activeSnapshot()?.let { it.folders.size to it.entries.size } ?: (0 to 0)

    val uploadSlots: Int
        get() {
            val config = settings.config.value
            if (!config.uploadOnMobileData && !connectivity.isUnmetered.value) return 0
            return config.uploadSlots.coerceIn(1, MAX_SLOTS)
        }

    val configuredSlots: Int get() = settings.config.value.uploadSlots.coerceIn(1, MAX_SLOTS)

    val speedLimitBytes: Long get() = settings.config.value.uploadSpeedKbps.toLong() * 1024L

    fun isBlocked(username: String): Boolean = username.lowercase() in settings.config.value.blockedUsers

    fun isBot(username: String): Boolean = settings.config.value.blockBots && SoulseekBotNames.looksLikeBot(username)

    val limitsRepeats: Boolean get() = settings.config.value.limitRepeats

    fun open(entry: ShareEntry, offset: Long): InputStream = index.openStream(entry, offset)

    fun currentSize(entry: ShareEntry): Long = index.currentSize(entry)

    fun description(): String {
        val (folders, files) = counts()
        return "Inami for Android · $files files in $folders folders · ${InamiConstants.REPOSITORY_URL}"
    }

    private companion object {
        const val MAX_SLOTS = 4
    }
}
