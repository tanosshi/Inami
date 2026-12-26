package com.tanos.inami.playback.session

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.media3.common.util.UnstableApi
import java.io.FileNotFoundException
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Hands covers to the car screen, which cannot open this app's own files. Exported, so an address is a random name
 * that exists only for covers the library listed, and never says or accepts where a file lies.
 */
@UnstableApi
class CarCoverProvider : ContentProvider() {
    private val loader by lazy { SessionArtworkBitmapLoader(requireNotNull(context)) }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = MIME_TYPE

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val source = uri.lastPathSegment?.let(CarCovers::sourceOf) ?: throw FileNotFoundException("Unknown cover")
        if (mode != "r") throw FileNotFoundException("Covers are read only")
        val bitmap = runCatching { loader.loadBitmap(source).get(LOAD_TIMEOUT_S, TimeUnit.SECONDS) }
            .getOrElse { throw FileNotFoundException("Cover could not be loaded") }
        return openPipeHelper(uri, MIME_TYPE, null, bitmap) { output, _, _, _, cover ->
            // The car closes the pipe early when a row scrolls away.
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(output).use {
                    cover?.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)
                }
            }
        }
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, args: Array<String>?): Int = 0

    private companion object {
        const val MIME_TYPE = "image/jpeg"
        const val JPEG_QUALITY = 85
        const val LOAD_TIMEOUT_S = 10L
    }
}

/** The covers the car was shown, by the random name it knows them under. */
internal object CarCovers {
    private const val MAX_COVERS = 4_000
    private val names = HashMap<String, String>()
    private val sources = LinkedHashMap<String, String>()

    fun address(context: Context, source: String): Uri = Uri.Builder()
        .scheme("content")
        .authority("${context.packageName}.carcovers")
        .appendPath(nameOf(source))
        .build()

    @Synchronized
    fun nameOf(source: String): String = names.getOrPut(source) {
        if (sources.size >= MAX_COVERS) {
            val oldest = sources.entries.first()
            sources.remove(oldest.key)
            names.remove(oldest.value)
        }
        UUID.randomUUID().toString().also { sources[it] = source }
    }

    @Synchronized
    fun sourceOf(name: String): Uri? = sources[name]?.let(Uri::parse)
}
