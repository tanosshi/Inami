package com.tanos.inami.designsystem.component

import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileNotFoundException

// Only local artwork is remembered; network and remote-device failures can be transient.
internal class ArtworkDecodeFailureCache(private val maxEntries: Int) {
    private val failed = object : LinkedHashMap<Any, Unit>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, Unit>?): Boolean = size > maxEntries
    }

    fun isKnownFailure(model: Any?): Boolean {
        if (model == null || !isLocalArtwork(model)) return false
        return synchronized(failed) { failed[model] != null }
    }

    fun record(model: Any?, error: Throwable): Boolean {
        if (model == null || !isLocalArtwork(model) || !error.isPermanentDecodeFailure()) return false
        synchronized(failed) { failed[model] = Unit }
        return true
    }
}

internal val ArtworkDecodeFailures = ArtworkDecodeFailureCache(maxEntries = 512)

private fun isLocalArtwork(model: Any): Boolean = when (model) {
    is String -> if (model.startsWith('/')) !model.startsWith("//") else LOCAL_PREFIXES.any { model.startsWith(it, ignoreCase = true) }
    is Uri -> model.scheme?.lowercase() in LOCAL_SCHEMES
    is File -> true
    else -> false
}

private fun Throwable.isPermanentDecodeFailure(): Boolean = when (this) {
    is FileNotFoundException -> true
    is IllegalStateException -> message?.let { message -> PERMANENT_MESSAGES.any(message::startsWith) } == true
    else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && isMalformedImage(this)
}

private fun isMalformedImage(error: Throwable): Boolean =
    error is ImageDecoder.DecodeException && error.error != ImageDecoder.DecodeException.SOURCE_EXCEPTION

private val LOCAL_SCHEMES = setOf("content", "file", "android.resource")
private val LOCAL_PREFIXES = listOf("content:", "file:", "android.resource:")
private val PERMANENT_MESSAGES = listOf(
    "BitmapFactory returned a null bitmap",
    "Unable to open '",
    "Unable to find a music thumbnail",
    "Unable to create a decoder",
)
