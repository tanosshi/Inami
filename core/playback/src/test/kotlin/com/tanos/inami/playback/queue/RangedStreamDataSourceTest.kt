package com.tanos.inami.playback.queue

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.test.utils.FakeDataSet
import androidx.media3.test.utils.FakeDataSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
class RangedStreamDataSourceTest {

    private val streamUrl = "https://rr1---sn-abc.googlevideo.com/videoplayback?itag=251&clen=2500&c=ANDROID"
    private val data = ByteArray(2500) { (it % 251).toByte() }
    private val upstream = FakeDataSource(FakeDataSet().setData(streamUrl, data))

    @Test
    fun `an open-ended read arrives as bounded ranges`() {
        val source = RangedStreamDataSource(upstream) { 1000L }

        assertEquals(2500L, source.open(DataSpec(Uri.parse(streamUrl))))
        assertArrayEquals(data, source.readAll())

        assertEquals(listOf(0L to 1000L, 1000L to 1000L, 2000L to 500L), upstream.openedRanges())
    }

    @Test
    fun `a bounded read stays inside the bytes asked for`() {
        val source = RangedStreamDataSource(upstream) { 1000L }
        val spec = DataSpec.Builder().setUri(streamUrl).setPosition(300).setLength(1500).build()

        assertEquals(1500L, source.open(spec))
        assertArrayEquals(data.copyOfRange(300, 1800), source.readAll())

        assertEquals(listOf(300L to 1000L, 1300L to 500L), upstream.openedRanges())
    }

    @Test
    fun `a read starting at the end is empty`() {
        val source = RangedStreamDataSource(upstream) { 1000L }

        assertEquals(0L, source.open(DataSpec.Builder().setUri(streamUrl).setPosition(2500).build()))
        assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(16), 0, 16))
        assertEquals(emptyList<Pair<Long, Long>>(), upstream.openedRanges())
    }

    @Test
    fun `a url without its length is forwarded as it is`() {
        val plainUrl = "https://example.com/song.opus"
        val plain = FakeDataSource(FakeDataSet().setData(plainUrl, data))
        val source = RangedStreamDataSource(plain) { 1000L }

        source.open(DataSpec(Uri.parse(plainUrl)))
        assertArrayEquals(data, source.readAll())

        assertEquals(listOf(0L to C.LENGTH_UNSET.toLong()), plain.openedRanges())
    }

    @Test
    fun `vr and tv embedded clients get narrow ranges`() {
        fun rangeFor(client: String) =
            RangedStreamDataSource.rangeBytesFor(Uri.parse("https://x.googlevideo.com/videoplayback?c=$client"))

        assertEquals(RangedStreamDataSource.NARROW_RANGE_BYTES, rangeFor("ANDROID_VR"))
        assertEquals(RangedStreamDataSource.NARROW_RANGE_BYTES, rangeFor("TVHTML5_SIMPLY_EMBEDDED_PLAYER"))
        assertEquals(RangedStreamDataSource.RANGE_BYTES, rangeFor("IOS"))
    }

    private fun DataSource.readAll(): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(333)
        while (true) {
            val read = read(buffer, 0, buffer.size)
            if (read == C.RESULT_END_OF_INPUT) break
            out.write(buffer, 0, read)
        }
        close()
        return out.toByteArray()
    }

    private fun FakeDataSource.openedRanges(): List<Pair<Long, Long>> =
        getAndClearOpenedDataSpecs().map { it.position to it.length }
}
