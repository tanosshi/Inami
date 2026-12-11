package com.tanos.inami.data.analysis

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.MediaExtractorCompat
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import android.content.Context
import java.io.FileDescriptor
import java.nio.ByteBuffer

/**
 * The part of a demuxer the decoder walks. Android's MediaExtractor goes first; Media3's extractors, the ones playback
 * runs on, read what it cannot (raw AC-3, IMA ADPCM WAV) and seek VBR MP3 without a Xing table by an index instead of a
 * guessed bitrate, which put every window at the wrong time.
 */
interface AudioDemuxer {
    val trackCount: Int
    val sampleTime: Long
    val sampleSize: Long
    fun trackFormat(index: Int): MediaFormat
    fun selectTrack(index: Int)
    fun seekTo(timeUs: Long)
    fun readSampleData(buffer: ByteBuffer, offset: Int): Int
    fun advance(): Boolean
    fun release()

    enum class Kind { PLATFORM, MEDIA3 }

    companion object {
        fun open(kind: Kind, context: Context, file: FileDescriptor): AudioDemuxer = when (kind) {
            Kind.PLATFORM -> {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(file)
                } catch (error: Exception) {
                    extractor.release()
                    throw error
                }
                Platform(extractor)
            }
            Kind.MEDIA3 -> media3(context, file)
        }

        @OptIn(UnstableApi::class)
        private fun media3(context: Context, file: FileDescriptor): AudioDemuxer {
            val extractors = DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
                .setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
            val extractor = MediaExtractorCompat(extractors, DefaultDataSource.Factory(context))
            try {
                extractor.setDataSource(file)
            } catch (error: Exception) {
                extractor.release()
                throw error
            }
            return Media3(extractor)
        }
    }

    private class Platform(private val extractor: MediaExtractor) : AudioDemuxer {
        override val trackCount: Int get() = extractor.trackCount
        override val sampleTime: Long get() = extractor.sampleTime
        override val sampleSize: Long get() = extractor.sampleSize
        override fun trackFormat(index: Int): MediaFormat = extractor.getTrackFormat(index)
        override fun selectTrack(index: Int) = extractor.selectTrack(index)
        override fun seekTo(timeUs: Long) = extractor.seekTo(timeUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        override fun readSampleData(buffer: ByteBuffer, offset: Int): Int = extractor.readSampleData(buffer, offset)
        override fun advance(): Boolean = extractor.advance()
        override fun release() = extractor.release()
    }

    @OptIn(UnstableApi::class)
    private class Media3(private val extractor: MediaExtractorCompat) : AudioDemuxer {
        override val trackCount: Int get() = extractor.trackCount
        override val sampleTime: Long get() = extractor.sampleTime
        override val sampleSize: Long get() = extractor.sampleSize
        override fun trackFormat(index: Int): MediaFormat = extractor.getTrackFormat(index)
        override fun selectTrack(index: Int) = extractor.selectTrack(index)
        override fun seekTo(timeUs: Long) = extractor.seekTo(timeUs, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
        override fun readSampleData(buffer: ByteBuffer, offset: Int): Int = extractor.readSampleData(buffer, offset)
        override fun advance(): Boolean = extractor.advance()
        override fun release() = extractor.release()
    }
}
