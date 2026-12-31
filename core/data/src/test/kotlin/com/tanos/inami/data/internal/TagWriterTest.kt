package com.tanos.inami.data.internal

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.tanos.inami.data.OldFileInfoRepository
import com.tanos.inami.data.TagWriteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TagWriterTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val writer by lazy { JAudioTaggerTagWriter(context) }
    private val oldInfo by lazy { OldFileInfoRepository(context, writer, Dispatchers.Unconfined) }
    private val song by lazy { File(context.filesDir, "42").apply { writeBytes(flac()) } }
    private val uri = "content://${MediaStore.AUTHORITY}/external/audio/media/42"

    @Before
    fun setUp() {
        MediaLibrary.writable = true
        MediaLibrary.cutOffAfter = null
        MediaLibrary.file = song
        Robolectric.buildContentProvider(MediaLibrary::class.java)
            .create(ProviderInfo().apply { authority = MediaStore.AUTHORITY })
    }

    @Test
    fun `a FLAC from the phone's media library gets its tags and cover`() {
        val cover = cover("front")

        assertEquals(TagWriteOutcome.Success, writer.writeTags(edit(title = "New", cover = cover)))

        assertEquals("New", read().getFirst(FieldKey.TITLE))
        assertArrayEquals(cover.readBytes(), read().artworkList.single().binaryData)
    }

    @Test
    fun `nothing is written when the file already holds it`() {
        writer.writeTags(edit(title = "New", year = 1999))
        MediaLibrary.opened = 0
        var changes = 0

        assertEquals(TagWriteOutcome.Success, writer.writeTags(edit(title = "New", year = 1999)) { changes++ })

        assertEquals(0, changes)
        assertEquals(0, MediaLibrary.opened)
    }

    @Test
    fun `old info comes back, also what was empty`() = runBlocking {
        writer.writeTags(edit(title = "Old", year = 1999, genre = "Rock"))

        writer.writeTags(edit(title = "Found", lyrics = "Words", cover = cover("one"))) { oldInfo.keep(uri, "Old", it) }
        writer.writeTags(edit(title = "Found again", genre = "Pop")) { oldInfo.keep(uri, "Found", it) }
        assertEquals("Found again", read().getFirst(FieldKey.TITLE))
        oldInfo.refresh()
        assertEquals(1, oldInfo.summary.value.songs)

        assertEquals(TagWriteResult.Success, oldInfo.putBack(oldInfo.keys().single()))

        assertEquals("Old", read().getFirst(FieldKey.TITLE))
        assertEquals("Rock", read().getFirst(FieldKey.GENRE))
        assertEquals("", read().getFirst(FieldKey.LYRICS))
        assertTrue(read().artworkList.isEmpty())
        oldInfo.deleteUnusedCovers()
        assertEquals(0L, oldInfo.summary.value.sizeBytes)
    }

    @Test
    fun `a file Inami may not change stays as it is and asks`() {
        MediaLibrary.writable = false
        val before = song.readBytes()

        assertTrue(writer.writeTags(edit(title = "New")) is TagWriteOutcome.NeedsSafGrant)

        assertArrayEquals(before, song.readBytes())
        assertFalse(leftovers())
    }

    @Test
    fun `a file that was cut off half way is finished later`() {
        MediaLibrary.cutOffAfter = 10
        writer.writeTags(edit(title = "New"))
        assertTrue(song.length() < flac().size)
        assertTrue(leftovers())

        MediaLibrary.cutOffAfter = null
        writer.finishInterrupted()

        assertEquals("New", read().getFirst(FieldKey.TITLE))
        assertFalse(leftovers())
    }

    @Test
    fun `a song out of reach keeps its copy for as long as it takes`() {
        MediaLibrary.cutOffAfter = 10
        writer.writeTags(edit(title = "New"))
        MediaLibrary.cutOffAfter = null
        MediaLibrary.writable = false
        File(context.noBackupFilesDir, "tag-writes").listFiles().orEmpty().forEach { it.setLastModified(1_000L) }

        assertEquals(1, writer.finishInterrupted())
        writer.stopMentioning()
        assertEquals(0, writer.finishInterrupted())
        assertTrue(leftovers())

        MediaLibrary.writable = true
        writer.finishInterrupted()
        assertEquals("New", read().getFirst(FieldKey.TITLE))
        assertFalse(leftovers())
    }

    @Test
    fun `an old copy never overwrites another file that took the song's place`() {
        MediaLibrary.cutOffAfter = 10
        writer.writeTags(edit(title = "New"))
        MediaLibrary.cutOffAfter = null
        val other = flac().also { it[it.lastIndex] = 99 }
        song.writeBytes(other)

        assertEquals(0, writer.finishInterrupted())

        assertArrayEquals(other, song.readBytes())
        assertFalse(leftovers())
    }

    private fun leftovers() = File(context.noBackupFilesDir, "tag-writes").listFiles().orEmpty().isNotEmpty()

    private fun read(): Tag {
        val copy = File.createTempFile("read", ".flac").apply { writeBytes(song.readBytes()) }
        return AudioFileIO.read(copy).tag
    }

    private fun edit(
        title: String,
        year: Int? = null,
        genre: String? = null,
        lyrics: String? = null,
        cover: File? = null,
    ) = TagEdit(uri, title, artist = null, album = null, genre = genre, year = year, lyrics = lyrics, artworkPath = cover?.path)

    private fun cover(name: String): File {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        return File(context.cacheDir, "$name.png").apply { writeBytes(bytes) }
    }

    /** A FLAC file with one second of nothing: the marker, its stream info and a few bytes instead of audio. */
    private fun flac(): ByteArray {
        val streamInfo = ByteArray(34).apply {
            this[0] = 0x10; this[2] = 0x10
            // 44.1 kHz, two channels, 16 bits, 44100 samples.
            this[10] = 0x0A; this[11] = 0xC4.toByte(); this[12] = 0x42; this[13] = 0xF0.toByte()
            this[16] = 0xAC.toByte(); this[17] = 0x44
        }
        return "fLaC".encodeToByteArray() + byteArrayOf(0x80.toByte(), 0, 0, 34) + streamInfo +
            byteArrayOf(0xFF.toByte(), 0xF8.toByte()) + ByteArray(400) { it.toByte() }
    }

    class MediaLibrary : ContentProvider() {
        override fun onCreate() = true

        override fun getType(uri: Uri) = "audio/flac"

        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor =
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf("song.flac")) }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if (mode != "r" && !writable) throw SecurityException("not yours")
            if (mode == "wt") {
                opened++
                cutOffAfter?.let { size ->
                    file.writeBytes(file.readBytes().copyOf(size))
                    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                }
            }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

        companion object {
            lateinit var file: File
            var writable = true
            var cutOffAfter: Int? = null
            var opened = 0
        }
    }
}
