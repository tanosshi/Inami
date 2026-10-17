package com.tanos.inami.playback.queue

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.tanos.inami.network.isGoogleVideoUrl
import com.tanos.inami.network.streamContentLengthOf
import com.tanos.inami.network.streamUrlParam

/**
 * Reads a googlevideo stream as a run of bounded ranges. YouTube paces one open-ended response to about playback
 * speed, so a single read can never build a buffer ahead of the playhead; bounded ranges are served at line rate.
 * The file length comes from the URL's `clen`, so the last range is known without a probe. Anything else, or a
 * googlevideo URL without `clen`, is forwarded untouched.
 */
@UnstableApi
class RangedStreamDataSource(
    private val upstream: DataSource,
    private val rangeBytes: (Uri) -> Long = ::rangeBytesFor,
) : DataSource {

    private var spec: DataSpec? = null
    private var passthrough = false
    private var upstreamOpen = false
    private var position = 0L
    private var bytesRemaining = 0L
    private var rangeRemaining = 0L
    private var rangeSize = 0L

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        val total = dataSpec.uri.toString()
            .takeIf(::isGoogleVideoUrl)
            ?.let(::streamContentLengthOf)
        if (total == null) {
            passthrough = true
            upstreamOpen = true
            return upstream.open(dataSpec)
        }
        passthrough = false
        if (dataSpec.position > total) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        val end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) total else minOf(total, dataSpec.position + dataSpec.length)
        position = dataSpec.position
        bytesRemaining = end - position
        rangeSize = rangeBytes(dataSpec.uri).coerceAtLeast(1L)
        if (bytesRemaining > 0) openRange()
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (passthrough) return upstream.read(buffer, offset, length)
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        var emptyRanges = 0
        while (true) {
            if (rangeRemaining == 0L) {
                closeUpstream()
                openRange()
            }
            val read = upstream.read(buffer, offset, minOf(length.toLong(), rangeRemaining).toInt())
            if (read != C.RESULT_END_OF_INPUT) {
                position += read
                rangeRemaining -= read
                bytesRemaining -= read
                return read
            }
            rangeRemaining = 0L
            if (++emptyRanges > MAX_SHORT_RANGES) {
                throw DataSourceException(
                    "Stream stopped at byte $position with $bytesRemaining left",
                    null,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                )
            }
        }
    }

    private fun openRange() {
        val length = minOf(rangeSize, bytesRemaining)
        upstream.open(requireNotNull(spec).buildUpon().setPosition(position).setLength(length).build())
        upstreamOpen = true
        rangeRemaining = length
    }

    private fun closeUpstream() {
        if (!upstreamOpen) return
        upstreamOpen = false
        upstream.close()
    }

    override fun getUri(): Uri? = if (spec == null) null else upstream.uri ?: spec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        spec = null
        bytesRemaining = 0L
        rangeRemaining = 0L
        closeUpstream()
    }

    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = RangedStreamDataSource(upstream.createDataSource())
    }

    companion object {
        const val RANGE_BYTES = 1024L * 1024L
        const val NARROW_RANGE_BYTES = 512L * 1024L
        private const val MAX_SHORT_RANGES = 3

        /** URLs minted for VR and TV-embedded clients only reliably serve ranges up to half a megabyte. */
        fun rangeBytesFor(uri: Uri): Long {
            val client = streamUrlParam(uri.toString(), "c")?.uppercase()
            return if (client == "ANDROID_VR" || client?.startsWith("TVHTML5_SIMPLY") == true) NARROW_RANGE_BYTES else RANGE_BYTES
        }
    }
}
