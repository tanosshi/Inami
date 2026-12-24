package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypedCatalogTest {

    private val kero = song("ケロ⑨destiny", "Silver Forest", 182)

    @Test
    fun `garbled uploads take the catalog's name and merge`() {
        val ranked = rank(
            "silver forest kero 9 destiny",
            listOf(kero),
            upload("Silver Forest Kero ⑨ Destiny [English Subtitles]", "connieyisello1974", 183),
            upload("ケロ⑨destiny - kero9destiny", "Silver Forest", 183, type = "song"),
            upload("Silver Forest: Kero ⑨ Destiny REVERSED!", "PineappleProducer", 183),
            upload("Silver Forest Kero 9 Destiny", "Remilia Scarlet", 182, StreamSource.SOUNDCLOUD),
        )
        assertEquals("ケロ⑨destiny | Silver Forest", ranked.first())
        assertEquals(1, ranked.count { it == ranked.first() })
        assertTrue(ranked.any { "REVERSED" in it })
    }

    @Test
    fun `the typed reading finds the native title without a catalog`() {
        val ranked = rank(
            "silver forest kero 9 destiny",
            emptyList(),
            upload("Silver Forest Kero 9 Destiny", "Remilia Scarlet", 182, StreamSource.SOUNDCLOUD),
            upload("ケロ⑨destiny - kero9destiny", "Silver Forest", 183, type = "song"),
        )
        assertEquals("ケロ⑨destiny | Silver Forest", ranked.first())
    }

    @Test
    fun `a flipped upload is turned around`() {
        val songs = listOf(song("Catch Catch", "YENA", 180))
        assertEquals("Catch Catch | YENA", named(upload("YENA (Choi Yena) ｜Hup!", "Catch Catch", 185), songs))
        assertEquals("Catch Catch (Live) | YENA", named(upload("YENA (Live)", "Catch Catch", 185), songs))
    }

    @Test
    fun `an act and its self-titled song are not a flip`() {
        val songs = listOf(song("New Jeans", "NewJeans", 109))
        assertEquals("2026 Summer of NewJeans | NewJeans", named(upload("2026 Summer of NewJeans", "NewJeans", 60), songs))
    }

    @Test
    fun `other versions and covers keep their own names`() {
        val magic = listOf(song("Let Me Be With You", "ROUND TABLE featuring Nino", 278))
        val edit = "Let Me Be With You feat. Nino (Plexi. Edit)"
        assertEquals("$edit | ROUND TABLE featuring Nino", named(upload(edit, "ROUND TABLE featuring Nino", 278), magic))
        assertEquals("ケロ⑨destiny | marasy8", named(upload("ケロ⑨destiny", "marasy8", 182), listOf(kero)))
        val cover = SearchPipeline.normalizedDisplay(upload("Kero 9 Destiny (English Cover MV)", "DeltaSilver64", 200))
        assertEquals("Kero 9 Destiny (English Cover)", cover.title)
    }

    @Test
    fun `an official romanized title keeps its spelling`() {
        val ranked = rank(
            "Mariko Goto Mamaku",
            listOf(song("ままく", "Mariko Goto", 200)),
            upload("ままく - Mamaku", "Mariko Goto", 200, type = "song"),
            upload("Mariko Goto Mamaku", "someone", 201, StreamSource.SOUNDCLOUD),
        )
        assertEquals(listOf("Mamaku | Mariko Goto"), ranked)
    }

    @Test
    fun `reordered title words are another song`() {
        val info = SearchNaming.lookupInfo(upload("Dark Woods Circus", "Vocaloid", 239))!!
        assertFalse(TrackNamer.accepts(info, 239, song("Dark Circus Woods", "Echoes of Vocaloid", 238)))
    }

    @Test
    fun `score clips stay out unless asked for`() {
        val clip = upload("Silver Forest - Kero ⑨ Destiny [Klester's Lunatic] FC 99.76% +HD", "ptter", 200)
        assertTrue(MusicResultFilter.apply(listOf(clip), enabled = true, query = "kero 9 destiny").isEmpty())
        assertEquals(1, MusicResultFilter.apply(listOf(clip), enabled = true, query = "kero 9 destiny osu").size)
    }

    @Test
    fun `the typed song in the artist slot moves to the title`() {
        val songs = listOf(song("The Cruel Angel's Thesis", "Yoko Takahashi", 246).copy(album = "Evangelion Finally"))
        val ranked = rank("The Cruel Angels Thesis", songs, upload("The Cruel Angel's Thesis | Evangelion Finally", "Milan Records USA", 253))
        assertEquals(listOf("The Cruel Angel's Thesis | Yoko Takahashi"), ranked)
        val self = listOf(song("Bad Company", "Bad Company", 288))
        assertEquals("Feel Like Making Love | Bad Company", TypedCatalog.apply(upload("Feel Like Making Love", "Bad Company", 312), self, "bad company").let { "${it.title} | ${it.artist}" })
    }

    @Test
    fun `a nameless upload takes the typed act only when title and length are exact`() {
        val pursuit = song("追求 ～追いつめられて", "Masakazu Sugimori", 96)
        val query = "Masakazu Sugimori 追求 ～追いつめられて"
        fun first(seconds: Int, asked: String = query) =
            rank(asked, listOf(pursuit), upload("1.08. 追求 ～追いつめられて", "user778312842", seconds, StreamSource.SOUNDCLOUD)).first()
        assertEquals("追求 ～追いつめられて | Masakazu Sugimori", first(97))
        assertEquals("追求 ～追いつめられて | user778312842", first(120))
        assertEquals("追求 ～追いつめられて | user778312842", first(99, "追求 ～追いつめられて"))
    }

    @Test
    fun `one recording under a native and a latin title is one row`() {
        val gust = rank(
            "kyoufuu all back",
            listOf(song("Kyoufuu All Back", "ゆこぴ", 137)),
            upload("Yukopi - 強風オールバック (feat.歌愛ユキ)", "Yukopi", 137),
            upload("強風オールバック - Kyoufuu All Back", "Yukopi", 138, type = "song"),
        )
        assertEquals(listOf("Kyoufuu All Back | ゆこぴ"), gust)
        val love = song("愛して 愛して 愛して", "Kikuo", 252)
        assertEquals("愛して 愛して 愛して | Kikuo", named(upload("Aishite Aishite Aishite ft. Hatsune Miku", "Kikuo", 250), listOf(love)))
        assertEquals("Just a Sunny Day For You | Yorushika", named(upload("Just a Sunny Day For You", "Yorushika", 199), listOf(song("斜陽", "Yorushika", 200))))
    }

    @Test
    fun `a circle in front of the title is not part of it`() {
        val songs = listOf(song("Bad Apple!! (2014 Refix)", "Alstroemeria Records, nomico", 319), song("Bad Apple!!", "nomico", 318))
        assertEquals("Bad Apple!! | Alstroemeria Records, nomico", named(upload("Alstroemeria Records Bad Apple!! feat.nomico", "buronka", 321), songs))
    }

    @Test
    fun `an official two-script title keeps its version and its other name`() {
        fun shown(raw: String, artist: String, query: String) = SearchPipeline.normalizedDisplay(upload(raw, artist, 177, type = "song"), query)
        assertEquals("Usatei (2011)", shown("ウサテイ (2011) - Usatei", "COOL&CREATE", "usatei").title)
        assertEquals("ケロ⑨destiny (inst)", shown("ケロ⑨destiny (inst) - kero9destiny", "Silver Forest", "ケロ⑨destiny").title)
        assertEquals("Cirno's Perfect Math Class", shown("チルノのパーフェクトさんすう教室 - Cirno's Perfect Math Class", "IOSYS", "cirno").youtubeInfo?.otherTitle)
        assertEquals("New Jeans", SearchPipeline.normalizedDisplay(upload("NewJeans (뉴진스) - New Jeans", "♡", 118, StreamSource.SOUNDCLOUD), "NewJeans").title)
    }

    @Test
    fun `the catalog's first answer leads its namesakes`() {
        val songs = listOf(song("My Destiny (Original Mix)", "Delinquent, KCAT", 224), song("My Destiny", "Lionel Richie", 288))
        val ranked = rank(
            "My Destiny",
            songs,
            upload("Lionel Richie - My Destiny", "lionelrichie", 217).copy(viewCount = 8_557_884),
            upload("My Destiny", "YomoMusicOfficial", 456).copy(viewCount = 9_858_078),
            upload("Delinquent, KCAT - My Destiny (Original Mix)", "DelinquentVEVO", 226).copy(viewCount = 497_350),
        )
        assertEquals("My Destiny (Original Mix) | Delinquent, KCAT", ranked.first())
    }

    @Test
    fun `the act may stand in brackets, quotes or behind by`() {
        fun shown(raw: String, uploader: String) = SearchPipeline.normalizedDisplay(upload(raw, uploader, 200)).let { "${it.title} | ${it.artist}" }
        assertEquals("Bad Apple!! feat.nomico (Nhato Remix) | Alstroemeria Records", shown("【東方Vocal】 Bad Apple!! feat.nomico (Nhato Remix) 「Alstroemeria Records」 【Subbed】", "Kappashiro"))
        assertEquals("The Real Slim Shady | Eminem", shown("The Real Slim Shady by Eminem | Eminem", "EminemMusic"))
        assertEquals("Show | Ado", named(SearchPipeline.normalizedDisplay(upload("【Ado】 Show（唱）", "Ado", 190)), listOf(song("Show", "Ado", 189))))
        val other = SearchNaming.lookupInfo(upload("Bad Apple!! (豚乙女 Ver.)", "nomico", 320))!!
        assertFalse(TrackNamer.accepts(other, 320, song("Bad Apple!!", "nomico", 318)))
    }

    @Test
    fun `version words survive the clean-up`() {
        fun title(raw: String, query: String? = null) = SearchPipeline.normalizedDisplay(upload(raw, "someone", 200), query).title
        assertEquals("Evening piano (netnonaka cover live)", title("Evening piano / yuugata no piano - shinsei kamattechan (netnonaka cover live)"))
        assertEquals("Bad Apple!! (超ハイテンション REMIX)", title("Bad Apple!! / Alstroemeria Records feat. nomico 【超ハイテンション REMIX】 東方"))
        assertEquals("Just Dance (EZEKIEL 'My Destiny' Edit)", title("Just Dance (EZEKIEL 'My Destiny' Edit)"))
        assertEquals("SPEEDRUNNING A 0 ON RYM", title("QIREXX / slippymudman - SPEEDRUNNING A 0 ON RYM", "SPEEDRUNNING A 0 ON RYM"))
        assertEquals("My Destiny (2026 Edit)", title("Delinquent, KCAT - My Destiny (2026 Edit - Official Audio)"))
        assertEquals("My Destiny", title("Delinquent, KCAT - My Destiny (Official Version)"))
        assertEquals("Leni", title("Crystal Castles- Leni Lyrics", "crystal castles leni"))
        val anniversary = SearchNaming.lookupInfo(upload("チルノのパーフェクトさんすう教室 (⑨周年バージョン)", "IOSYS", 277))!!
        assertFalse(TrackNamer.accepts(anniversary, 277, song("チルノのパーフェクトさんすう教室", "IOSYS", 278)))
        assertTrue(TrackNamer.accepts(anniversary, 277, song("チルノのパーフェクトさんすう教室 (⑨周年バージョン)", "IOSYS", 276)))
        val instrumental = SearchNaming.lookupInfo(upload("Thé À La Menthe (Instrumentale)", "La Caution", 230))!!
        assertFalse(TrackNamer.accepts(instrumental, 230, song("Thé à la menthe", "La Caution", 224)))
    }

    private fun named(track: RemoteTrack, songs: List<CoverMatch>) = TypedCatalog.apply(track, songs).let { "${it.title} | ${it.artist}" }

    private fun rank(query: String, songs: List<CoverMatch>, vararg rows: RemoteTrack): List<String> {
        val cleaned = rows.groupBy { it.backend }.mapValues { (_, tracks) ->
            SearchPipeline.cleanProviderRows(query, tracks, strict = true, musicOnly = true)
        }
        return SearchPipeline.rank(query, cleaned, emptyMap(), songs).map { "${it.title} | ${it.artist}" }
    }

    private fun song(title: String, artist: String, seconds: Int) =
        CoverMatch(artist = artist, title = title, album = null, artworkUrl = "cover", durationMs = seconds * 1000L)

    private fun upload(
        title: String,
        artist: String,
        seconds: Int,
        backend: StreamSource = StreamSource.NEWPIPE,
        type: String? = null,
    ) = RemoteTrack(
        sourceId = "$backend:$title",
        sourceUrl = "https://example.com/$title",
        title = title,
        artist = artist,
        durationMs = seconds * 1000L,
        backend = backend,
        youtubeInfo = YouTubeMusicResultInfo(resultType = type, videoId = title).takeIf { backend == StreamSource.NEWPIPE },
    )
}
