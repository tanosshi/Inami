package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.SponsorCategory
import com.tanos.inami.model.SponsorSegment
import com.tanos.inami.provider.youtube.network.SponsorBlockClient
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Singleton
internal class SponsorSegmentCache @Inject constructor(
    private val client: SponsorBlockClient,
    private val settingsRepository: SettingsRepository,
    @ApplicationScope private val applicationScope: CoroutineScope,
) {
    private val lookups = SharedCalls<String, List<SponsorSegment>>(applicationScope)
    private val cache = Collections.synchronizedMap(object : LinkedHashMap<String, List<SponsorSegment>>(CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SponsorSegment>>) = size > CAPACITY
    })

    suspend fun segments(videoId: String, categories: Set<SponsorCategory>): List<SponsorSegment> {
        val key = keyOf(videoId, categories)
        cache[key]?.let { return it }
        return lookups.join(key) { client.segments(videoId, categories) }.also { cache[key] = it }
    }

    fun warm(videoId: String) {
        applicationScope.launch {
            val settings = settingsRepository.observeSettings().first().sponsorBlock
            if (!settings.enabled || settings.categories.isEmpty()) return@launch
            if (cache[keyOf(videoId, settings.categories)] != null) return@launch
            try {
                segments(videoId, settings.categories)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
            }
        }
    }

    private fun keyOf(videoId: String, categories: Set<SponsorCategory>): String =
        "$videoId|${categories.sorted().joinToString(",")}"

    private companion object {
        const val CAPACITY = 128
    }
}
