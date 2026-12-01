package com.tanos.inami.database

import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tanos.inami.model.RuleCombine
import com.tanos.inami.model.RuleField
import com.tanos.inami.model.RuleOp
import com.tanos.inami.model.SmartPlaylistRule
import com.tanos.inami.model.SmartPlaylistRuleSet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseDaoContractTest {
    private lateinit var db: InamiDatabase

    @Before
    fun createDatabase() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            InamiDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun closeDatabase() = db.close()

    @Test
    fun catalogSongAndSearchContract() = runTest {
        val artistId = db.artistDao().getOrCreate("Muse")
        assertEquals(artistId, db.artistDao().getOrCreate("Muse"))
        val albumId = db.albumDao().getOrCreate("Origin", artistId, 2001, null)
        assertEquals(albumId, db.albumDao().getOrCreate("Origin", artistId, 2001, null))
        val songId = db.songDao().insert(song("content://music/folder/a.mp3", "Alpha", artistId, albumId))
        val secondId = db.songDao().insert(song("content://music/folder/b.mp3", "Beta", artistId, albumId))
        val genreId = db.genreDao().tag(songId, "Rock")
        assertEquals(genreId, db.genreDao().tag(secondId, "rock"))
        db.genreDao().tagAll(songId, listOf(" Rock ", "rock", "Alternative"))

        assertEquals(listOf("Alpha", "Beta"), db.songDao().observeAll().first().map { it.title })
        assertEquals(2, db.artistDao().observeAll().first().single().trackCount)
        assertEquals(2, db.albumDao().observeAll().first().single().trackCount)
        val genres = db.genreDao().observeAll().first()
        assertEquals(listOf("Alternative", "Rock"), genres.map { it.name })
        assertEquals(2, genres.single { it.name == "Rock" }.trackCount)
        assertEquals(listOf(songId, secondId), db.songDao().observeByGenre(genreId).first().map { it.id })
        assertEquals(2, db.songDao().observeFolders().first().single().trackCount)
        val search = roomRawQuery(
            "SELECT s.* FROM songs s WHERE s.isDeleted = 0 AND s.isUnavailable = 0 " +
                "AND s.id IN (SELECT docid FROM songs_fts WHERE songs_fts MATCH ?) ORDER BY s.sortTitle",
            listOf("\"alph*\""),
        )
        assertEquals(listOf("Alpha"), db.songDao().observeSearch(search).first().map { it.title })

        val sameId = db.songDao().upsertReturningId(song("content://music/folder/a.mp3", "Renamed", artistId, albumId))
        assertEquals(songId, sameId)
        assertEquals("Renamed", db.songDao().getById(songId)?.title)
        db.songDao().softDelete(listOf(songId))
        assertEquals(1, db.songDao().activeCount())
        db.songDao().undelete("content://music/folder/a.mp3")
        assertEquals(2, db.songDao().activeCount())
    }

    @Test
    fun visibleSongWindowReturnsOnlyRequestedRows() = runTest {
        db.songDao().upsert(
            (1..250).map { index ->
                song(
                    uri = "content://window/$index",
                    title = "Song ${index.toString().padStart(3, '0')}",
                )
            },
        )

        val loadResult = db.songDao().pagingSource(
            roomRawQuery(
                """
                SELECT songs.id, songs.title, songs.artist, songs.album, songs.durationMs,
                       songs.artworkUri, songs.year, songs.trackNumber, songs.sizeBytes,
                       songs.dateAddedSec, 0 AS playCount, NULL AS lastPlayedSec
                FROM songs
                WHERE songs.isDeleted = 0 AND songs.isUnavailable = 0
                ORDER BY songs.sortTitle ASC, songs.id ASC
                """.trimIndent(),
            ),
        ).load(
            PagingSource.LoadParams.Refresh(
                key = null,
                loadSize = 100,
                placeholdersEnabled = false,
            ),
        )
        val rows = (loadResult as PagingSource.LoadResult.Page<Int, SongListRow>).data

        assertEquals(100, rows.size)
        assertEquals("Song 001", rows.first().title)
        assertEquals("Song 100", rows.last().title)

        val queryPlan = db.openHelper.readableDatabase.query(
            "EXPLAIN QUERY PLAN SELECT id FROM songs " +
                "WHERE isDeleted = 0 AND isUnavailable = 0 " +
                "ORDER BY sortTitle ASC, id ASC LIMIT 100",
        ).use { cursor ->
            buildList {
                val detailColumn = cursor.getColumnIndexOrThrow("detail")
                while (cursor.moveToNext()) add(cursor.getString(detailColumn))
            }
        }
        assertTrue(queryPlan.any { it.contains("index_songs_isDeleted_isUnavailable_sortTitle") })
        assertTrue(queryPlan.none { it.contains("USE TEMP B-TREE") })
    }

    @Test
    fun playlistSmartPlaylistAndStatsContract() = runTest {
        val artistId = db.artistDao().getOrCreate("Artist")
        val firstId = db.songDao().insert(song("content://a", "A", artistId))
        val secondId = db.songDao().insert(song("content://b", "B", artistId))
        val playlistId = db.playlistDao().insertPlaylist(PlaylistEntity(name = "Mix", createdAtSec = 1))
        db.playlistDao().reorder(playlistId, listOf(secondId, firstId))
        assertEquals(listOf(secondId, firstId), db.playlistDao().observePlaylistTracks(playlistId).first().map { it.id })
        assertEquals(1, db.playlistDao().maxPosition(playlistId))

        db.playStatsDao().record(PlayEventEntity(songId = firstId, playedAtSec = 10, msPlayed = 100, completed = false))
        db.playStatsDao().record(PlayEventEntity(songId = firstId, playedAtSec = 20, msPlayed = 100, completed = true))
        db.playStatsDao().record(PlayEventEntity(songId = firstId, playedAtSec = 30, msPlayed = 100, completed = true))
        db.playStatsDao().record(PlayEventEntity(songId = secondId, playedAtSec = 40, msPlayed = 100, completed = false))
        assertEquals(400L, db.playStatsDao().totalListeningMs().first())
        assertEquals(2L, db.playStatsDao().totalPlayCount().first())
        assertEquals(1, db.playStatsDao().playedArtistCount().first())
        assertEquals(2, db.playStatsDao().playCount(firstId))
        assertEquals(30, db.playStatsDao().lastPlayedSec(firstId))
        assertEquals(listOf(secondId, firstId), db.playStatsDao().playedSongIds().first())
        assertEquals(firstId, db.playStatsDao().topSongs(1).first().single().songId)
        assertEquals(artistId, db.playStatsDao().topArtists(1).first().single().artistId)

        val smartId = db.smartPlaylistDao().insert(SmartPlaylistEntity(name = "A only", ruleSetJson = "{}"))
        assertEquals("A only", db.smartPlaylistDao().get(smartId)?.name)
        val matching = db.smartPlaylistDao().runRuleSet(
            SmartPlaylistRuleSet(
                combine = RuleCombine.ALL,
                rules = listOf(SmartPlaylistRule(RuleField.ARTIST, RuleOp.EQ, listOf("Artist"))),
            ),
        ).first()
        assertEquals(2, matching.size)
    }

    @Test
    fun pendingCrossSyncDownloadReplacesTransactionallyAndCascades() = runTest {
        val playlistDao = db.playlistDao()
        val playlistId = playlistDao.insertPlaylist(PlaylistEntity(name = "Sync", createdAtSec = 1))
        val songId = db.songDao().insert(song("content://downloaded", "Downloaded"))
        playlistDao.upsertCrossSyncLink(
            CrossSyncPlaylistLinkEntity(
                localPlaylistId = playlistId,
                provider = "YOUTUBE_MUSIC",
                remotePlaylistId = "remote",
                createdAtSec = 1,
                primarySource = "YOUTUBE_MUSIC",
                missingTrackPolicy = "DOWNLOAD_AND_ADD",
            ),
        )
        playlistDao.markYouTubeMusicLinkSynced(playlistId, 42)
        playlistDao.updateYouTubeMusicLinkPrimary(playlistId, "LOCAL")
        val updatedLink = playlistDao.youtubeMusicLinks().single()
        assertEquals("LOCAL", updatedLink.primarySource)
        assertEquals(42, updatedLink.lastSyncedAtSec)

        playlistDao.insertRemoteItems(
            listOf(
                CrossSyncRemoteItemEntity(
                    provider = "YOUTUBE_MUSIC",
                    remotePlaylistId = "remote",
                    remoteTrackId = "track",
                    position = 0,
                    addedAtSec = 1,
                    sourceUrl = "https://music.youtube.com/watch?v=track",
                    title = "Remote",
                    artist = "Artist",
                    durationMs = 1_000,
                    thumbnailUrl = null,
                ),
            ),
        )
        playlistDao.upsertPendingCrossSyncDownload(
            CrossSyncPendingDownloadEntity(
                playlistId = playlistId,
                remoteTrackId = "track",
                downloadId = "download",
                position = 0,
                createdAtSec = 1,
            ),
        )

        assertEquals("download", playlistDao.observePendingCrossSyncDownloads(playlistId).first().single().downloadId)
        assertTrue(
            playlistDao.replaceOnlineTrackWithLocal(
                playlistId = playlistId,
                resolvedKey = "local:$playlistId",
                remoteTrackId = "track",
                localSongId = songId,
                pendingDownloadId = "download",
            ),
        )
        assertTrue(playlistDao.observePendingCrossSyncDownloads(playlistId).first().isEmpty())
        assertEquals(listOf(songId), playlistDao.observePlaylistTracks(playlistId).first().map { it.id })

        playlistDao.insertRemoteItems(
            listOf(
                CrossSyncRemoteItemEntity(
                    provider = "YOUTUBE_MUSIC",
                    remotePlaylistId = "remote",
                    remoteTrackId = "orphan",
                    position = 1,
                    addedAtSec = 1,
                    sourceUrl = "https://music.youtube.com/watch?v=orphan",
                    title = "Orphan",
                    artist = null,
                    durationMs = 1_000,
                    thumbnailUrl = null,
                ),
            ),
        )
        playlistDao.upsertPendingCrossSyncDownload(
            CrossSyncPendingDownloadEntity(
                playlistId = playlistId,
                remoteTrackId = "orphan",
                downloadId = "orphan-download",
                position = 1,
                createdAtSec = 1,
            ),
        )
        playlistDao.deletePlaylist(playlistDao.observePlaylist(playlistId).first()!!)
        assertTrue(playlistDao.pendingCrossSyncDownloads().isEmpty())
    }

    @Test
    fun metadataCommentsAndProviderCacheContract() = runTest {
        val songId = db.songDao().insert(song("content://cached", "Cached"))
        val commentId = db.commentDao().insert(
            CommentEntity(trackId = songId, positionMs = 200, body = "Hi", author = "A", createdAtSec = 1),
        )
        assertEquals(listOf(commentId), db.commentDao().unsynced().map { it.id })
        db.commentDao().markSynced(commentId, "remote")
        assertTrue(db.commentDao().commentsForTrack(songId).first().single().synced)
        db.commentDao().delete(commentId)
        assertTrue(db.commentDao().commentsForTrack(songId).first().isEmpty())

        assertEquals(listOf(songId), db.metadataCacheDao().songIdsNeedingEnrichment(10))
        db.metadataCacheDao().upsert(
            MetadataCacheEntity(songId = songId, lyrics = "words", commentsJson = null, enriched = true),
        )
        assertTrue(db.metadataCacheDao().isEnriched(songId))
        assertTrue(db.metadataCacheDao().songIdsNeedingEnrichment(10).isEmpty())
        assertEquals("words", db.metadataCacheDao().cachedLyricsForExport().single().lyrics)
        db.metadataCacheDao().markNeedsEnrichment(listOf(songId))
        assertFalse(db.metadataCacheDao().isEnriched(songId))

        val first = ProviderCommentsEntity(songId, "one", "[1]", 1)
        val second = ProviderCommentsEntity(songId, "two", "[2]", 2)
        db.providerCommentsDao().upsertAll(listOf(first, second))
        assertEquals(2, db.providerCommentsDao().getForSong(songId).size)
        db.providerCommentsDao().replaceForSong(songId, listOf(first.copy(commentsJson = "[3]")))
        assertEquals(listOf("one"), db.providerCommentsDao().getForSong(songId).map { it.provider })
        db.providerCommentsDao().deleteForSong(songId)
        assertTrue(db.providerCommentsDao().getForSong(songId).isEmpty())
        assertNull(db.metadataCacheDao().get(Long.MAX_VALUE))
    }

    @Test
    fun recapFoldsPlaysPerYearAndOutlivesTheSong() = runTest {
        val artistId = db.artistDao().getOrCreate("Muse")
        val songId = db.songDao().insert(song("content://recap/a", "Recap A", artistId))
        db.playStatsDao().recordPlay(PlayEventEntity(songId = songId, playedAtSec = 200_000_000, msPlayed = 200_000, completed = true))
        db.playStatsDao().recordPlay(PlayEventEntity(songId = songId, playedAtSec = 200_000_100, msPlayed = 5_000, completed = false))
        db.playStatsDao().recordPlay(PlayEventEntity(songId = songId, playedAtSec = 200_000_200, msPlayed = 200_000, completed = true))

        val year = 1976
        assertEquals(listOf(year), db.recapDao().years())
        val totals = db.recapDao().totals(year)
        assertEquals(2L, totals.plays)
        assertEquals(3L, totals.starts)
        assertEquals(1L, totals.skips)
        assertEquals(1L, totals.earlySkips)
        assertEquals(405_000L, totals.msPlayed)
        assertEquals("Recap A", db.recapDao().topSongs(year, 5).single().title)
        assertEquals(1, db.recapDao().mostSkipped(year, 5).single().earlySkips)

        db.songDao().softDelete(listOf(songId))
        assertEquals(2, db.recapDao().topSongs(year, 5).single().plays)

        db.recapDao().rebuildFromPlayEvents()
        assertEquals(3L, db.recapDao().totals(year).starts)
    }

    private fun song(
        uri: String,
        title: String,
        artistId: Long? = null,
        albumId: Long? = null,
    ) = SongEntity(
        mediaUri = uri,
        displayName = uri.substringAfterLast('/'),
        title = title,
        artist = if (artistId == null) "Unknown" else "Artist",
        album = if (albumId == null) "Unknown" else "Album",
        artistId = artistId,
        albumId = albumId,
        durationMs = 1_000,
    )
}
