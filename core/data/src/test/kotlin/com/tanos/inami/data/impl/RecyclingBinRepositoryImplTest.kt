package com.tanos.inami.data.impl

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import com.tanos.inami.data.PlayerController
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class RecyclingBinRepositoryImplTest {
    private val row = mockk<SongEntity> { every { mediaUri } returns "content://${MediaStore.AUTHORITY}/external/audio/media/7" }
    private val songs = mockk<SongDao>(relaxed = true) { coEvery { getById(7) } returns row }
    private val player = mockk<PlayerController>(relaxed = true)
    private val bin = RecyclingBinRepositoryImpl(
        RuntimeEnvironment.getApplication(), songs, { player }, { mockk(relaxed = true) }, { mockk(relaxed = true) }, Dispatchers.Unconfined,
    )

    @Before
    fun setUp() {
        MediaLibrary.deletable = true
        MediaLibrary.present = true
        Robolectric.buildContentProvider(MediaLibrary::class.java)
            .create(ProviderInfo().apply { authority = MediaStore.AUTHORITY })
    }

    @Test
    fun `a file that couldn't be deleted keeps its row`() = runBlocking {
        MediaLibrary.deletable = false

        assertEquals(listOf(7L), bin.onDeleteConsent(listOf(7L), granted = true))
        coVerify(exactly = 0) { songs.purgeRecycled(any()) }
    }

    @Test
    fun `a deleted file loses its row`() = runBlocking {
        assertEquals(emptyList<Long>(), bin.onDeleteConsent(listOf(7L), granted = true))
        coVerify { songs.purgeRecycled(listOf(7L)) }
    }

    @Test
    fun `thousands of songs go through in parts old databases accept`() = runBlocking {
        val sizes = mutableListOf<Int>()
        coEvery { songs.restore(any()) } answers { sizes += firstArg<List<Long>>().size }

        bin.restore((1L..2_000L).toList())

        assertEquals(2_000, sizes.sum())
        assertTrue(sizes.all { it <= 999 })
    }

    class MediaLibrary : ContentProvider() {
        override fun onCreate() = true
        override fun getType(uri: Uri) = "audio/flac"
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor =
            MatrixCursor(arrayOf(MediaStore.Audio.Media._ID)).apply { if (present) addRow(arrayOf(7L)) }
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
        override fun delete(uri: Uri, selection: String?, args: Array<String>?): Int {
            if (!deletable) throw SecurityException("not yours")
            present = false
            return 1
        }

        companion object {
            var deletable = true
            var present = true
        }
    }
}
