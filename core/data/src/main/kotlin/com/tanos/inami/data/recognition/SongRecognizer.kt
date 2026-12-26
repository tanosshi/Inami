package com.tanos.inami.data.recognition

import kotlinx.coroutines.flow.Flow

/** Names the song playing around the phone. Only the full build has one. */
interface SongRecognizer {
    /**
     * Listens through the microphone, which has to be allowed already, until a song is found or time is up. The last
     * step is always [RecognitionStep.Found] or [RecognitionStep.Failed]; cancelling turns the microphone off.
     */
    fun listen(): Flow<RecognitionStep>

    /** Asks again about something already heard, for when it couldn't be sent. */
    suspend fun identify(clip: HeardClip): RecognitionStep
}

sealed interface RecognitionStep {
    /** [level] is how loud it is right now, [progress] how much of the longest listening time has passed; both 0 to 1. */
    data class Listening(val level: Float, val progress: Float) : RecognitionStep

    /** Done listening, waiting for the last answer. */
    data object Checking : RecognitionStep

    data class Found(val song: RecognizedSong) : RecognitionStep

    /** [clip] is there when asking again about the same sound can still work. */
    data class Failed(val problem: RecognitionProblem, val clip: HeardClip? = null) : RecognitionStep
}

data class RecognizedSong(
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val pageUrl: String? = null,
)

/** The fingerprint of what was heard; the sound itself is never kept. */
class HeardClip(val fingerprint: String, val durationMs: Long)

enum class RecognitionProblem {
    NO_MATCH,
    TOO_QUIET,

    /** Android hands out pure silence: microphone access is switched off for the whole phone, or a call has it. */
    MICROPHONE_MUTED,
    MICROPHONE_UNAVAILABLE,
    OFFLINE,
    TOO_MANY_REQUESTS,
    SERVICE_FAILED,
}
