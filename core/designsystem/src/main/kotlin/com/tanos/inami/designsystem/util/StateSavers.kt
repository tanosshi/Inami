package com.tanos.inami.designsystem.util

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.tanos.inami.model.RemoteTrack
import kotlinx.serialization.json.Json

private val SavedStateJson = Json { ignoreUnknownKeys = true }

/** Keeps an online song through a rotation, and while the system's file picker is open and Android ends the app. */
val RemoteTrackSaver: Saver<RemoteTrack?, String> = Saver(
    save = { track -> track?.let { SavedStateJson.encodeToString(RemoteTrack.serializer(), it) } },
    restore = { saved -> runCatching { SavedStateJson.decodeFromString(RemoteTrack.serializer(), saved) }.getOrNull() },
)

/** For a set of values a bundle can hold, such as ids. */
fun <T : Any> setSaver(): Saver<Set<T>, Any> = listSaver(save = { it.toList() }, restore = { it.toSet() })
