package com.tanos.inami.provider.youtube.network

import com.tanos.inami.model.SponsorCategory
import com.tanos.inami.model.SponsorSegment
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * SponsorBlock's community segments for a YouTube video. Lookups go by the first characters of the video ID's hash,
 * so the server never learns which video is playing.
 */
@Singleton
class SponsorBlockClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    suspend fun segments(videoId: String, categories: Set<SponsorCategory>): List<SponsorSegment> = withContext(Dispatchers.IO) {
        if (categories.isEmpty()) return@withContext emptyList()
        val hash = sha256(videoId)
        val url = "$BASE_URL/api/skipSegments/${hash.take(HASH_PREFIX)}".toHttpUrl().newBuilder()
            .addQueryParameter("categories", categories.joinToString(",", "[", "]") { "\"${it.apiName}\"" })
            .addQueryParameter("actionTypes", "[\"skip\"]")
            .build()
        okHttpClient.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { response ->
            if (response.code == 404) return@withContext emptyList()
            check(response.isSuccessful) { "SponsorBlock returned HTTP ${response.code}" }
            val body = response.body?.string().orEmpty()
            json.decodeFromString(ListSerializer(VideoSegments.serializer()), body)
                .firstOrNull { it.videoID == videoId }
                ?.segments
                .orEmpty()
                .mapNotNull { dto ->
                    val category = SponsorCategory.fromApi(dto.category) ?: return@mapNotNull null
                    val start = dto.segment.getOrNull(0) ?: return@mapNotNull null
                    val end = dto.segment.getOrNull(1) ?: return@mapNotNull null
                    if (end - start < MIN_SEGMENT_SECONDS) return@mapNotNull null
                    SponsorSegment((start * 1_000).toLong(), (end * 1_000).toLong(), category)
                }
                .sortedBy { it.startMs }
                .mergeOverlaps()
        }
    }

    private fun List<SponsorSegment>.mergeOverlaps(): List<SponsorSegment> {
        val merged = ArrayList<SponsorSegment>(size)
        forEach { segment ->
            val last = merged.lastOrNull()
            if (last != null && segment.startMs <= last.endMs) {
                merged[merged.lastIndex] = last.copy(endMs = maxOf(last.endMs, segment.endMs))
            } else {
                merged += segment
            }
        }
        return merged
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    @Serializable
    private data class VideoSegments(val videoID: String, val segments: List<SegmentDto> = emptyList())

    @Serializable
    private data class SegmentDto(val segment: List<Double> = emptyList(), val category: String = "")

    private companion object {
        const val BASE_URL = "https://sponsor.ajay.app"
        const val HASH_PREFIX = 4
        const val MIN_SEGMENT_SECONDS = 1.0
        val json = Json { ignoreUnknownKeys = true }
    }
}
