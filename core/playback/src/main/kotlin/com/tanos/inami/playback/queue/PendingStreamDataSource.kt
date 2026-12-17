package com.tanos.inami.playback.queue

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/** Keeps a String constructor so a PlaybackException rebuilt across the session boundary keeps this cause. */
internal class PendingStreamException(message: String = MESSAGE) : IOException(message) {
    companion object {
        const val MESSAGE = "Inami stream not resolved yet"
    }
}

/**
 * A queued online song still carries its watch page until its stream resolves. The player prepared that page as
 * audio whenever it reached or preloaded the item, downloading ~100 KB of HTML that ended in
 * UnrecognizedInputFormatException. Opening it now fails at once without network; the controller resolves the item.
 */
@UnstableApi
internal class PendingStreamDataSource : DataSource {
    override fun addTransferListener(transferListener: TransferListener) = Unit

    override fun open(dataSpec: DataSpec): Long = throw PendingStreamException()

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = throw IllegalStateException("Not opened")

    override fun getUri(): Uri? = null

    override fun close() = Unit

    object Factory : DataSource.Factory {
        override fun createDataSource(): DataSource = PendingStreamDataSource()
    }

    companion object {
        fun isPendingFailure(error: Throwable): Boolean =
            generateSequence(error) { it.cause }
                .any { it is PendingStreamException || it.message == PendingStreamException.MESSAGE }
    }
}
