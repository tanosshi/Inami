package com.tanos.inami.data

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SongOriginTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun `a media library song shows its file, not its address`() {
        Robolectric.setupContentProvider(OneFile::class.java, "media")
        assertEquals(
            SongOrigin("Path", OneFile.PATH, copyable = true),
            song("content://media/external/audio/media/7").origin(context),
        )
    }

    @Test
    fun `a song in a picked folder shows its file`() {
        assertEquals(
            "/storage/emulated/0/Music/Air/01 100%.mp3",
            documentPath("primary:Music/Air/01 100%.mp3", "/storage/emulated/0"),
        )
        assertNull(documentPath("7", "/storage/emulated/0"))
        val card = "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AMusic/document/1A2B-3C4D%3AMusic%2Fa.flac"
        assertEquals("/storage/1A2B-3C4D/Music/a.flac", song(card).origin(context).value)
    }

    @Test
    fun `an address that leads to no file is not shown as a path`() {
        assertEquals(SongOrigin("Path", "Not available"), song("content://some.other.app/7").origin(context))
        assertEquals("Another device", song("inami-remote://a/7").copy(source = SongSource.REMOTE).origin(context).value)
        assertEquals("Link", song("https://example.org/a").origin(context).label)
    }

    private fun song(uri: String) =
        Song(id = 7L, title = "Title", artist = "Artist", album = "Album", durationMs = 1L, sourceUri = uri)

    class OneFile : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor =
            MatrixCursor(columns).apply { addRow(arrayOf(PATH)) }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0

        companion object {
            const val PATH = "/storage/emulated/0/Music/Air/01.mp3"
        }
    }
}
