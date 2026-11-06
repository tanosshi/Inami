package com.tanos.inami.playback.queue

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.FileNotFoundException

/**
 * Another device's song that never got a source still carries its `inami-remote:` placeholder. Opening it
 * fails at once with a non-retryable error, so the player reports it instead of retrying the load forever.
 */
@UnstableApi
internal class UnresolvedRemoteDataSource : DataSource {
    override fun addTransferListener(transferListener: TransferListener) = Unit

    override fun open(dataSpec: DataSpec): Long =
        throw FileNotFoundException("This song is on another device and has no source yet")

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = throw IllegalStateException("Not opened")

    override fun getUri(): Uri? = null

    override fun close() = Unit

    object Factory : DataSource.Factory {
        override fun createDataSource(): DataSource = UnresolvedRemoteDataSource()
    }
}
