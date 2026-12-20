package com.tanos.inami.data.internal

import com.tanos.inami.model.SoulseekSearchItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoulseekMatchingTest {

    @Test
    fun `buildQuery strips noise and duplicated artist`() {
        val query = SoulseekMatching.buildQuery(
            artist = "Artist",
            title = "Artist - Song (Official Music Video) [HD Remaster]",
        )
        assertEquals("artist song", query)
    }

    @Test
    fun `speed tags survive normalization while upload noise goes`() {
        assertEquals(
            "Artist" to "Song (sped up)",
            SoulseekMatching.normalizeArtistTitle("Artist", "Song (sped up) (Official Music Video)"),
        )
        assertEquals("Artist" to "Song - Slowed", SoulseekMatching.normalizeArtistTitle("Artist", "Song - Slowed"))
        assertEquals("Artist" to "Song (but slower)", SoulseekMatching.normalizeArtistTitle("", "Artist - Song (but slower)"))
    }

    @Test
    fun `japanese uploads keep the quoted song and drop the channel suffix`() {
        assertEquals(
            "YURiKA" to "MIND CONDUCTOR",
            SoulseekMatching.normalizeArtistTitle("YURiKA Official YouTube", "YURiKA 「MIND CONDUCTOR」ミュージックビデオ"),
        )
        assertEquals(
            "YURiKA" to "鏡面の波",
            SoulseekMatching.normalizeArtistTitle("YURiKA Official YouTube", "TVアニメ『宝石の国』OP主題歌 YURiKA「鏡面の波」"),
        )
    }

    @Test
    fun `mv tags and slash credits leave only the song title`() {
        assertEquals("ふるーり" to "actor", SoulseekMatching.normalizeArtistTitle("ふるーり", "【MV】actor / ふるーり"))
        assertEquals(
            "ふるーり" to "ZOMBIEEEEE!!!",
            SoulseekMatching.normalizeArtistTitle("ふるーり", "ZOMBIEEEEE!!! / 初音ミク&重音テトSV"),
        )
    }

    @Test
    fun `quoted leads and parody tails keep the song as title and the uploader as artist`() {
        assertEquals(
            "CaptainSparklez" to "Fallen Kingdom",
            SoulseekMatching.normalizeArtistTitle(
                "CaptainSparklez",
                "♪ \"Fallen Kingdom\" - A Minecraft Parody of Coldplay's Viva la Vida (Music Video)",
            ),
        )
        assertEquals(
            "Aether" to "Fallen Kingdom",
            SoulseekMatching.normalizeArtistTitle("Aether", "Fallen Kingdom - A Minecraft Parody"),
        )
        assertEquals("Queen" to "Bohemian Rhapsody", SoulseekMatching.normalizeArtistTitle("x", "Queen - Bohemian Rhapsody"))
    }

    @Test
    fun `label channel uploads credit the group and keep the quoted song`() {
        assertEquals(
            "LE SSERAFIM" to "CRAZY",
            SoulseekMatching.normalizeArtistTitle("HYBE LABELS", "LE SSERAFIM (르세라핌) 'CRAZY' OFFICIAL MV"),
        )
        assertEquals(
            "LE SSERAFIM" to "Made My Night",
            SoulseekMatching.normalizeArtistTitle("HYBE LABELS", "LE SSERAFIM (르세라핌) 'Made My Night' OFFICIAL MV with OVERWATCH"),
        )
        assertEquals(
            "LE SSERAFIM" to "SPAGHETTI (feat. j-hope of BTS)",
            SoulseekMatching.normalizeArtistTitle("HYBE LABELS", "LE SSERAFIM (르세라핌) 'SPAGHETTI (feat. j-hope of BTS)' OFFICIAL MV"),
        )
        assertEquals(
            "LE SSERAFIM, ILLIT, KATSEYE" to "ICONIC BY MISTAKE",
            SoulseekMatching.normalizeArtistTitle(
                "HYBE LABELS",
                "LE SSERAFIM (르세라핌) x ILLIT (아일릿) x KATSEYE (캣츠아이) 'ICONIC BY MISTAKE' Official MV",
            ),
        )
        assertEquals("Artist" to "Don't Stop 'Til You Get Enough", SoulseekMatching.normalizeArtistTitle("Artist", "Don't Stop 'Til You Get Enough"))
    }

    @Test
    fun `a dash inside brackets never splits artist from title`() {
        assertEquals(
            "Boby" to "Safe Room (in - Game Version)",
            SoulseekMatching.normalizeArtistTitle("Boby", "Safe Room (in - Game Version)"),
        )
        assertEquals(
            "Outcome Memories" to "Cracked Empire (In game Version) [Eggman Solo]",
            SoulseekMatching.normalizeArtistTitle("Mr Baldi", "Outcome Memories - Cracked Empire (In game Version) [Eggman Solo]"),
        )
    }

    @Test
    fun `normalizeArtistTitle drops trailing music word from artist`() {
        val (artist, _) = SoulseekMatching.normalizeArtistTitle("Bob Music", "Bob - Song")
        assertEquals("bob", SoulseekMatching.cleanForMatch(artist))
    }

    @Test
    fun `normalizeArtistTitle splits piped title into artist and title`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("Whatever", "Wisp | Your Face")
        assertEquals("wisp", SoulseekMatching.cleanForMatch(artist))
        assertEquals("your face", SoulseekMatching.cleanForMatch(title))
    }

    @Test
    fun `normalizeArtistTitle keeps a piped guest credit with the uploader`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("Powfu", "death bed | Feat. beabadoobee")
        assertEquals("Powfu feat. beabadoobee", artist)
        assertEquals("death bed", title)
    }

    @Test
    fun `normalizeArtistTitle drops producer tails and skips guests already credited`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle(
            "Powfu, beabadoobee",
            "death bed - (feat. beabadoobee) | prod. otterpop",
        )
        assertEquals("Powfu, beabadoobee", artist)
        assertEquals("death bed", title)
    }

    @Test
    fun `normalizeArtistTitle moves a guest into the title when no artist is known`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("", "death bed - ft. beabadoobee")
        assertEquals("", artist)
        assertEquals("death bed (feat. beabadoobee)", title)
    }

    @Test
    fun `normalizeArtistTitle splits dashed title into artist and title`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("Wisp", "Wisp - Your Face")
        assertEquals("wisp", SoulseekMatching.cleanForMatch(artist))
        assertEquals("your face", SoulseekMatching.cleanForMatch(title))
    }

    @Test
    fun `normalizeArtistTitle strips Topic channel suffix and video noise`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle(
            "Kavinsky - Topic",
            "Kavinsky - Nightcall (Official Video)",
        )
        assertEquals("Kavinsky", artist)
        assertEquals("Nightcall", title)
    }

    @Test
    fun `normalizeArtistTitle strips bare MV suffix and artist prefix`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("IU", "IU Blueming M/V")
        assertEquals("IU", artist)
        assertEquals("Blueming", title)
    }

    @Test
    fun `normalizeArtistTitle prefers the latin title over a foreign prefix`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("RADWIMPS", "すずめ - Suzume (feat. Toaka)")
        assertEquals("RADWIMPS", artist)
        assertEquals("Suzume (feat. Toaka)", title)
    }

    @Test
    fun `normalizeArtistTitle does not split a hyphen without surrounding spaces`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("Wisp", "hi-fi lover")
        assertEquals("Wisp", artist)
        assertEquals("hi-fi lover", title)
    }

    @Test
    fun `primaryArtist returns first credit of multi-artist strings`() {
        assertEquals("Daft Punk", SoulseekMatching.primaryArtist("Daft Punk & Julian Casablancas"))
        assertEquals("Tiesto", SoulseekMatching.primaryArtist("Tiesto, Ava Max"))
        assertEquals("Skrillex", SoulseekMatching.primaryArtist("Skrillex feat. Sirah"))
        assertEquals(null, SoulseekMatching.primaryArtist("Radiohead"))
        assertEquals(null, SoulseekMatching.primaryArtist("COOL & CREATE"))
        assertEquals("COOL & CREATE", SoulseekMatching.primaryArtist("COOL & CREATE feat. Guest"))
    }

    @Test
    fun `cleanForMatch keeps version tags`() {
        assertTrue(SoulseekMatching.cleanForMatch("Song (Acoustic)").contains("acoustic"))
        assertTrue(SoulseekMatching.cleanForMatch("Song (Instrumental)").contains("instrumental"))
    }

    @Test
    fun `cleanForMatch strips production noise and live`() {
        assertFalse(SoulseekMatching.cleanForMatch("Song (Official Video)").contains("official"))
        assertFalse(SoulseekMatching.cleanForMatch("Song (Official Video)").contains("video"))
        assertFalse(SoulseekMatching.cleanForMatch("Song (Live) [4K]").contains("live"))
    }

    @Test
    fun `streamAlternates keeps the same recording from other peers, best streamers first`() {
        val target = item("chosen", "Music\\PinkPantheress - Illegal.flac", duration = 149)
        val slow = item("slow", "PinkPantheress\\Fancy That\\01 - Illegal.flac", duration = 150, speed = 50_000, free = true)
        val fast = item("fast", "pinkpantheress illegal.mp3", duration = 148, speed = 900_000, free = true)
        val queued = item("queued", "PinkPantheress\\Illegal.flac", duration = 149, speed = 2_000_000, free = false, queue = 12)
        val remix = item("remix", "Illegal (Club Remix).flac", duration = 241, free = true)
        val other = item("other", "PinkPantheress - Break It Off.flac", duration = 149, free = true)
        val samePeer = item("chosen", "Backup\\Illegal.flac", duration = 149, free = true)

        val alternates = SoulseekMatching.streamAlternates(
            target,
            listOf(target, slow, fast, queued, remix, other, samePeer),
            limit = 3,
        )

        assertEquals(listOf("fast", "slow", "queued"), alternates.map { it.username })
    }

    @Test
    fun `parseTrackInfo reads artist title and album from file and folders`() {
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Illegal", "Fancy That"),
            SoulseekMatching.parseTrackInfo("music\\PinkPantheress\\Fancy That (2025)\\01 - Illegal.flac"),
        )
        assertEquals(
            SoulseekTrackInfo("Daft Punk", "One More Time (Radio Edit)", "Miers"),
            SoulseekMatching.parseTrackInfo("@@jtmik\\top 40\\Miers\\Daft Punk - One More Time (Radio Edit).mp3"),
        )
        assertEquals(
            SoulseekTrackInfo("Daft Punk", "One More Time _ Aerodynamic", "Alive 2007"),
            SoulseekMatching.parseTrackInfo("@@vhstn\\MUSIKK\\Daft Punk - Alive 2007\\08 - One More Time _ Aerodynamic.flac"),
        )
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Illegal", "Fancy Some More!"),
            SoulseekMatching.parseTrackInfo(
                "@@uqljv\\Music\\PinkPantheress\\Fancy Some More! (2025)\\Digital Media 01\\" +
                    "PinkPantheress - Fancy Some More! - 01 - Illegal.flac",
            ),
        )
        assertEquals(
            SoulseekTrackInfo(null, "Break It Off", null),
            SoulseekMatching.parseTrackInfo("@@abc\\Music\\02 - Break It Off.mp3"),
        )
    }

    @Test
    fun `parseTrackInfo drops track and disc numbers around the artist`() {
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Stars", "Fancy That"),
            SoulseekMatching.parseTrackInfo("@@vhstn\\MUSIKK\\PinkPantheress - Fancy That\\04 PinkPantheress - CD-01 - Stars.flac"),
        )
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Illegal", "Fancy That"),
            SoulseekMatching.parseTrackInfo("Music\\PinkPantheress\\Fancy That\\CD1\\PinkPantheress - 01 Illegal.flac"),
        )
        assertEquals(
            SoulseekTrackInfo("Nena", "99 Luftballons", null),
            SoulseekMatching.parseTrackInfo("@@x\\Music\\Nena - 99 Luftballons.mp3"),
        )
        assertEquals(
            SoulseekTrackInfo("Nena", "99 Luftballons", null),
            SoulseekMatching.parseTrackInfo("@@x\\Music\\07 Nena - 99 Luftballons.mp3"),
        )
    }

    @Test
    fun `parseTrackInfo strips the clutter real shares put around titles`() {
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Stateside", "The Official UK Top 100 Singles Chart Mp3"),
            SoulseekMatching.parseTrackInfo(
                "@@rwvnt\\Normal Music\\The Official UK Top 100 Singles Chart (13.03.2026) Mp3 (320kbps) [Hunter]\\" +
                    "006. PinkPantheress - Stateside.mp3",
            ),
        )
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Romeo + KILIMANJARO", "Fancy Some More"),
            SoulseekMatching.parseTrackInfo("Music\\PinkPantheress\\Fancy Some More  (2025)\\10 ☆ Romeo + KILIMANJARO.flac"),
        )
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Illegal", "Fancy That"),
            SoulseekMatching.parseTrackInfo("Music\\PinkPantheress\\Fancy That (2025)\\01 ☆ Illegal.flac"),
        )
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Blue", "Heaven Knows"),
            SoulseekMatching.parseTrackInfo("slsk-dls\\P\\PinkPantheress\\2023 - Heaven Knows\\10 Blue.flac"),
        )
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Boy's a Liar", "Take Me Home"),
            SoulseekMatching.parseTrackInfo("Music\\MP3\\Albums\\2022 - PinkPantheress - Take Me Home\\01 - Boy's a Liar.mp3"),
        )
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Illegal + Anitta", "Fancy Some More"),
            SoulseekMatching.parseTrackInfo("@@wtqpr\\Music\\PinkPantheress\\Fancy Some More_\\1-01 Illegal + Anitta.mp3"),
        )
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Boy's a liar Pt. 2 “the boy's a liar”", null),
            SoulseekMatching.parseTrackInfo(
                "@@x\\Music\\PinkPantheress - Boy's a liar Pt. 2 (Visualizer - Lyrics) _the boy's a liar_ (1).mp3",
            ),
        )
        assertEquals(
            SoulseekTrackInfo("kaytranada", "lite spots", "HOUSE BANGERS"),
            SoulseekMatching.parseTrackInfo("@@hnttf\\complete\\HOUSE BANGERS\\13-kaytranada-lite_spots-5299971a.mp3"),
        )
        assertEquals(
            SoulseekTrackInfo("Danny L Harle", "Starlight", null),
            SoulseekMatching.parseTrackInfo("@@x\\Music\\Danny L Harle - Starlight (2025).flac"),
        )
    }

    @Test
    fun `a catalog match for the original never stands in for another version`() {
        assertTrue(SoulseekMatching.isSameRecording("Boy's a liar Pt. 2", "Boy's a liar, Pt. 2", "PinkPantheress"))
        assertTrue(SoulseekMatching.isSameRecording("Get Lucky (feat. Pharrell Williams)", "Get Lucky", "Daft Punk"))
        assertFalse(SoulseekMatching.isSameRecording("Illegal + Anitta", "Illegal", "PinkPantheress"))
        assertFalse(SoulseekMatching.isSameRecording("Mosquito (Vierre Cloud Flip)", "Mosquito", "PinkPantheress"))
        assertFalse(SoulseekMatching.isSameRecording("Stateside (Clean)", "Stateside", "PinkPantheress"))
        assertFalse(SoulseekMatching.isSameRecording("Karma Police", "Karma Police (Live)", "Radiohead"))
    }

    @Test
    fun `parseTrackInfo finds the artist behind years, generic folders and underscores`() {
        assertEquals(
            SoulseekTrackInfo("Radiohead", "Karma Police", "OK Computer"),
            SoulseekMatching.parseTrackInfo("Albums\\Radiohead\\1997 - OK Computer\\06 - Karma Police.mp3"),
        )
        assertEquals(
            SoulseekTrackInfo("Nirvana", "Smells Like Teen Spirit", null),
            SoulseekMatching.parseTrackInfo("Music\\Nirvana\\01 - Smells Like Teen Spirit.flac"),
        )
        assertEquals(
            SoulseekTrackInfo("Radiohead", "Karma Police", null),
            SoulseekMatching.parseTrackInfo("music\\Singles\\Radiohead\\Karma Police.flac"),
        )
        assertEquals(
            SoulseekTrackInfo("Radiohead", "Karma Police", "OK Computer"),
            SoulseekMatching.parseTrackInfo("music\\Radiohead\\Radiohead_OK Computer_06_Karma Police.flac"),
        )
    }

    @Test
    fun `stream candidates keep one file per uploader that matches song, version and length`() {
        val items = listOf(
            item("slow", "Music\\Artist\\Album\\01 - Song.flac", duration = 200, speed = 100_000),
            item("fast", "Music\\Artist\\Album\\01 - Song.mp3", duration = 201, speed = 2_000_000, free = true),
            item("fast", "Music\\Artist\\Album\\01 - Song.flac", duration = 201, speed = 2_000_000, free = true),
            item("remixer", "Music\\Artist\\Song (Remix).flac", duration = 200, speed = 5_000_000, free = true),
            item("cut", "Music\\Artist\\Album\\01 - Song.flac", duration = 140, speed = 5_000_000, free = true),
            item("other", "Music\\Artist\\Album\\02 - Different Track.flac", duration = 200, speed = 5_000_000, free = true),
        )

        val picked = SoulseekMatching.streamCandidates(items, artist = "Artist", title = "Song", durationMs = 200_000L, limit = 6)

        assertEquals(listOf("fast", "slow"), picked.map { it.username })
        assertTrue(picked.all { it.fileName.contains("Song") && !it.fileName.contains("Remix") })
        assertTrue(SoulseekMatching.streamCandidates(items, "Artist", "Song", 200_000L, limit = 0).isEmpty())
    }

    private fun item(
        user: String,
        file: String,
        duration: Int,
        speed: Long = 0,
        free: Boolean = false,
        queue: Int = 0,
    ) = SoulseekSearchItem(
        username = user,
        fileName = file,
        sizeBytes = 30_000_000,
        durationSeconds = duration,
        freeUploadSlot = free,
        uploadSpeedBytesPerSecond = speed,
        queueLength = queue,
    )

    @Test
    fun `file extensions and glued dashes still split artist and title`() {
        assertEquals("AZALI" to "show me the sky. show me how to live", SoulseekMatching.normalizeArtistTitle("someone", "AZALI - show me the sky. show me how to live.mp3"))
        assertEquals("Nowt" to "when your friends walk away from you", SoulseekMatching.normalizeArtistTitle("Ted", "Nowt- when your friends walk away from you"))
        assertEquals("Jay-Z" to "99 Problems", SoulseekMatching.normalizeArtistTitle("Jay-Z", "99 Problems"))
        assertEquals(
            "Heaven Pierce Her" to "The Fire Is Gone (for Piano, Saxophone, and Trumpet)",
            SoulseekMatching.normalizeArtistTitle("Pcah", "The Fire Is Gone (for Piano, Saxophone, and Trumpet) - ULTRAKILL Soundtrack | Heaven Pierce Her"),
        )
        assertEquals(
            "it fit when i was a kid" to "void angel (instrumental)",
            SoulseekMatching.normalizeArtistTitle("Blair", "♪ || it fit when i was a kid - void angel (instrumental) ||♡"),
        )
        assertEquals(
            "TWICE" to "WHAT IS LOVE (TWICE <THIS IS FOR> WORLD TOUR IN SEOUL)",
            SoulseekMatching.normalizeArtistTitle("KPOPTOWN", "TWICE \"WHAT IS LOVE\" - TWICE <THIS IS FOR> WORLD TOUR IN SEOUL"),
        )
    }

    @Test
    fun `slash, by-credit, square tags and quoted versions`() {
        assertEquals("SEAPOOL" to "Brainwashed wow wow", SoulseekMatching.normalizeArtistTitle("SEAPOOL", "SEAPOOL ／ Brainwashed wow wow"))
        assertEquals("Fifty-Fifty" to "Cupid - Slowed", SoulseekMatching.normalizeArtistTitle("x", "Cupid - Slowed (by Fifty-Fifty)"))
        assertEquals("FIFTY FIFTY" to "Gravity", SoulseekMatching.normalizeArtistTitle("FIFTY FIFTY Official", "[Special Clip] FIFTY FIFTY (피프티피프티) 'Gravity'"))
        assertEquals("FIFTY FIFTY" to "Genie Magic", SoulseekMatching.normalizeArtistTitle("FIFTY FIFTY", "Genie Magic [Open Concert : EP.1595] | KBS KOREA 261023"))
        assertEquals("FIFTY FIFTY" to "Cupid (Twin Ver.)", SoulseekMatching.normalizeArtistTitle("FIFTY FIFTY Official", "FIFTY FIFTY (피프티피프티) 'Cupid' (Twin Ver.)"))
    }

    @Test
    fun `a pipe after a versioned song name leads into the album`() {
        assertEquals(
            "Milan Records USA" to "KOMM, SUSSER TOD M-10 Director's Edit Version",
            SoulseekMatching.normalizeArtistTitle("Milan Records USA", "KOMM, SUSSER TOD M-10 Director's Edit Version | Evangelion Finally"),
        )
    }

    @Test
    fun `a romanized alias in brackets names the song the way catalogs do`() {
        assertEquals(
            "Amala" to "Guilty (feat. Kasane Teto)",
            SoulseekMatching.normalizeArtistTitle("雨良 Amala", "うしろめたい / 雨良 feat.重音テト (Guilty / Amala ft.Kasane Teto)"),
        )
    }

    @Test
    fun `a file extension never stays on the act`() {
        assertEquals("AZALI" to "game over", SoulseekMatching.normalizeArtistTitle("AZALI.mp3", "game over"))
        assertEquals("AZALI" to "game over", SoulseekMatching.normalizeArtistTitle("someone", "AZALI.mp3 - game over"))
    }

    @Test
    fun `k-pop uploads read as the act and the song`() {
        fun parse(uploader: String, title: String) = SoulseekMatching.normalizeArtistTitle(uploader, title)
        assertEquals("ILLIT" to "체포하겠어 (You’re Under Arrest)", parse("HYBE LABELS and ILLIT", "ILLIT (아일릿) '체포하겠어 (You’re Under Arrest)’ Official MV"))
        assertEquals("YENA" to "Catch Catch (캐치 캐치) (MusicCore)", parse("MBC", "YENA (최예나) - Catch Catch (캐치 캐치) | Show! MusicCore | MBC260321방송"))
        assertEquals("NewJeans" to "ETA (inkigayo)", parse("SBSKPOP X INKIGAYO", "NewJeans(뉴진스) - ETA @인기가요 inkigayo 20230723"))
        assertEquals("Red Velvet" to "Russian Roulette (Comeback Stage M COUNTDOWN)", parse("Mnet K-POP", "[Red Velvet - Russian Roulette] Comeback Stage | M COUNTDOWN 160908 EP.492"))
        assertEquals("LOONA" to "Hi High", parse("loonatheworld", "[MV] 이달의 소녀 (LOONA) \"Hi High\""))
        assertEquals("YENA" to "Catch Catch (Performance ver.)", parse("YENA(최예나)", "YENA (Choi Yena) - 'Catch Catch' M/V (Performance ver.)"))
        assertEquals("YENA" to "FIESTA + SMILEY + Catch Catch", parse("멜론", "[#MMA2026] YENA - FIESTA + SMILEY + Catch Catch (4K)"))
        assertEquals("YENA" to "캐치 캐치 (Catch Catch) (PUNK Ver.)", parse("KBS Kpop", "캐치 캐치 (Catch Catch) (PUNK Ver.) - YENA(최예나) [2026 KBS 가요대축제 글로벌 페스티벌] | KBS 261218 방송"))
        assertEquals("ILLIT" to "체포하겠어 + It’s Me", parse("멜론", "[#MMA2026] ILLIT - 체포하겠어 + It’s Me (4K) | #ILLIT #아일릿 #20261115"))
        assertEquals("T-ARA" to "SEXY LOVE", parse("Tạ Trang", "티아라  (T-ARA) - SEXY LOVE"))
        assertEquals("TWICE" to "RIGHT HAND GIRL (Live Stage @ WORLD TOUR)", parse("TWICE", "TWICE \"RIGHT HAND GIRL\" Live Stage @ WORLD TOUR"))
    }
}
