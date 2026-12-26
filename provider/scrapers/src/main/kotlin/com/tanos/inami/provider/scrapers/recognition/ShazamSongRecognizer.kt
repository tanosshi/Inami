package com.tanos.inami.provider.scrapers.recognition

import com.tanos.inami.data.recognition.HeardClip
import com.tanos.inami.data.recognition.RecognitionProblem
import com.tanos.inami.data.recognition.RecognitionStep
import com.tanos.inami.data.recognition.RecognizedSong
import com.tanos.inami.data.recognition.SongRecognizer
import java.io.IOException
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

/**
 * Asks while it is still listening, so clear music has a name after about four seconds. An early answer only counts
 * when it fits well or a second one agrees; noise can make a short clip look like another song.
 */
internal class ShazamSongRecognizer(
    private val microphone: SoundSource,
    private val lookup: FingerprintLookup,
) : SongRecognizer {
    override fun listen(): Flow<RecognitionStep> = channelFlow {
        val result = CompletableDeferred<RecognitionStep>()
        val listening = launch { result.complete(hear { result.complete(RecognitionStep.Found(it)) }) }
        val last = result.await()
        listening.cancel()
        listening.join()
        send(last)
    }.flowOn(Dispatchers.Default)

    override suspend fun identify(clip: HeardClip): RecognitionStep = answer(clip, MatchTally())

    private suspend fun ProducerScope<RecognitionStep>.hear(onSure: (RecognizedSong) -> Unit): RecognitionStep = coroutineScope {
        val fingerprint = AudioFingerprint()
        val tally = MatchTally()
        var loudest = 0f
        var checksDone = 0
        var check: Job? = null
        try {
            microphone.sound().takeWhile { fingerprint.durationMs < LISTEN_MS }.collect { chunk ->
                val volume = volumeOf(chunk)
                loudest = maxOf(loudest, volume)
                fingerprint.add(chunk)
                send(RecognitionStep.Listening(levelOf(volume), (fingerprint.durationMs / LISTEN_MS.toFloat()).coerceAtMost(1f)))
                val due = EARLY_CHECKS_MS.getOrNull(checksDone)
                if (due != null && fingerprint.durationMs >= due && loudest >= QUIET && check?.isActive != true) {
                    checksDone++
                    val clip = fingerprint.toClip()
                    check = launch {
                        // Only the last question reports a failure; until then there is still time to hear more.
                        val match = try {
                            lookup.lookUp(clip)
                        } catch (_: IOException) {
                            null
                        }
                        match?.let(tally::add)?.let(onSure)
                    }
                }
            }
        } catch (error: SoundUnavailableException) {
            check?.cancel()
            return@coroutineScope RecognitionStep.Failed(error.problem)
        }
        if (loudest == 0f) return@coroutineScope RecognitionStep.Failed(RecognitionProblem.MICROPHONE_MUTED)
        if (loudest < QUIET) return@coroutineScope RecognitionStep.Failed(RecognitionProblem.TOO_QUIET)
        send(RecognitionStep.Checking)
        check?.join()
        answer(fingerprint.toClip(), tally)
    }

    private suspend fun answer(clip: HeardClip, tally: MatchTally): RecognitionStep {
        val problem = try {
            lookup.lookUp(clip)?.let(tally::add)
            RecognitionProblem.NO_MATCH
        } catch (error: ShazamException) {
            if (error.status == 429) RecognitionProblem.TOO_MANY_REQUESTS else RecognitionProblem.SERVICE_FAILED
        } catch (_: IOException) {
            RecognitionProblem.OFFLINE
        }
        tally.best()?.let { return RecognitionStep.Found(it) }
        return RecognitionStep.Failed(problem, clip.takeIf { problem != RecognitionProblem.NO_MATCH })
    }

    private fun AudioFingerprint.toClip() = HeardClip(encode(), durationMs)

    private fun volumeOf(chunk: ShortArray): Float {
        var sum = 0.0
        for (sample in chunk) sum += sample.toDouble() * sample
        return (sqrt(sum / chunk.size.coerceAtLeast(1)) / Short.MAX_VALUE).toFloat()
    }

    /** Ears hear loudness closer to a root than to the raw value, and room music fills only part of the range. */
    private fun levelOf(volume: Float): Float = (sqrt(volume) * 1.6f).coerceIn(0f, 1f)

    private companion object {
        const val LISTEN_MS = 12_000L
        val EARLY_CHECKS_MS = longArrayOf(4_000L, 8_000L).toList()

        /** About -56 dBFS: a silent room on the voice recognition input. */
        const val QUIET = 0.0016f
    }
}

/** The answers of one listening session. */
internal class MatchTally {
    private val matches = ArrayList<ShazamMatch>()

    /** Returns the song once it is certain. */
    @Synchronized
    fun add(match: ShazamMatch): RecognizedSong? {
        val confirmed = matches.any { it.isSameSongAs(match) }
        matches += match
        return match.song.takeIf { match.fits || confirmed }
    }

    /** The likeliest: certain ones first, then the song with the most matching recordings, then the longest listen. */
    @Synchronized
    fun best(): RecognizedSong? = matches.withIndex().maxWithOrNull(
        compareBy(
            { (_, match) -> matches.count { it.isSameSongAs(match) } },
            { (_, match) -> match.fits },
            { (_, match) -> match.recordings },
            { (index, _) -> index },
        ),
    )?.value?.song

    private fun ShazamMatch.isSameSongAs(other: ShazamMatch): Boolean = key == other.key ||
        song.title.equals(other.song.title, ignoreCase = true) && song.artist.equals(other.song.artist, ignoreCase = true)
}
