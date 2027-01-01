package com.tanos.inami.data.impl

import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.EnrichmentMode
import com.tanos.inami.data.EnrichmentRequest
import com.tanos.inami.data.EnrichmentRunState
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SkipEnrichmentException
import com.tanos.inami.data.SongInfoState
import com.tanos.inami.data.metadata.FetchedImageStore
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataOverloadedException
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.PendingEnrichment
import com.tanos.inami.data.metadata.toResult
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.SongInfoCode
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomProviderCategory.LYRICS
import com.tanos.inami.model.CustomProviderCategory.TAGS
import com.tanos.inami.model.EditedField
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.network.http.ConnectivityMonitor
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class MetadataRepositoryRunTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, InamiDatabase::class.java).allowMainThreadQueries().build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fetcher = mockk<MetadataFetcher>(relaxed = true)
    private val connected = MutableStateFlow(true)
    private val settings = mockk<SettingsRepository>(relaxed = true) {
        every { observeSettings() } returns MutableStateFlow(
            AppSettings(metadataEnricherOptions = setOf(MetadataEnricherOption.LYRICS_LRCLIB), autoTranslateComments = false),
        )
    }
    private lateinit var repository: MetadataRepositoryImpl

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setMinimumLoggingLevel(Log.ERROR).setExecutor(SynchronousExecutor()).build(),
        )
        coEvery { fetcher.abortOnCancel(any<suspend () -> Any?>()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
        repository = MetadataRepositoryImpl(
            context = context,
            fetcher = fetcher,
            rateLimiter = mockk(relaxed = true),
            dao = db.metadataCacheDao(),
            songInfoDao = db.songInfoDao(),
            genreDao = db.genreDao(),
            genreCurator = mockk(relaxed = true),
            providerCommentsDao = db.providerCommentsDao(),
            songDao = db.songDao(),
            artistDao = db.artistDao(),
            albumDao = db.albumDao(),
            imageLoader = mockk(relaxed = true),
            fetchedImages = mockk<FetchedImageStore> { coEvery { keep(any()) } returns null },
            localLyricsWriter = mockk(relaxed = true),
            settingsRepository = settings,
            lyricsRepository = mockk(relaxed = true),
            lyricsIndexController = mockk(relaxed = true),
            connectivity = mockk<ConnectivityMonitor> { every { isConnected } returns connected },
            ioDispatcher = Dispatchers.IO,
            appScope = scope,
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private suspend fun song(title: String): PendingEnrichment {
        val id = db.songDao().insert(
            SongEntity(
                mediaUri = "content://media/$title",
                displayName = title,
                title = title,
                artist = "Artist",
                album = "Album",
                durationMs = 200_000,
            ),
        )
        return PendingEnrichment(id, MetadataInput(title, "Artist", "Album"), setOf(LYRICS))
    }

    private fun result(title: String, lyrics: String? = null): MetadataResult =
        MetadataCacheEntity(songId = 0, title = title, artist = "Artist", album = "Album", lyrics = lyrics).toResult()

    private suspend fun lookUp(item: PendingEnrichment, lastTry: Boolean = false) = repository.enrichForRun(
        item = item,
        options = setOf(MetadataEnricherOption.LYRICS_LRCLIB),
        refetch = false,
        lastTry = lastTry,
        completed = 0,
        total = 2,
    )

    @Test
    fun `skipping one song leaves the others alone`() = runBlocking<Unit> {
        val slow = song("Slow")
        val other = song("Other")
        val started = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Unit>()
        coEvery { fetcher.fetch(match { it.title == "Slow" }, any(), any(), any(), any()) } coAnswers {
            started.complete(Unit)
            awaitCancellation()
        }
        coEvery { fetcher.fetch(match { it.title == "Other" }, any(), any(), any(), any()) } coAnswers {
            answer.await()
            result("Other", lyrics = "la la")
        }

        supervisorScope {
            val skipped = async { runCatching { lookUp(slow) } }
            val kept = async { lookUp(other) }
            withTimeout(5_000) { started.await() }
            repository.skipSong(slow.songId)

            val outcome = withTimeout(5_000) { skipped.await() }
            assertTrue("$outcome", outcome.exceptionOrNull() is SkipEnrichmentException)
            answer.complete(Unit)
            assertEquals(mapOf(LYRICS to SongInfoState.FOUND), withTimeout(5_000) { kept.await() })
        }
        assertEquals(SongInfoCode.UNKNOWN, db.songInfoDao().codes(slow.songId)?.lyrics)
    }

    @Test
    fun `a busy source leaves the song untouched until the last try`() = runBlocking<Unit> {
        val item = song("One")
        coEvery { fetcher.fetch(any(), any(), any(), any(), any()) } returns
            result("One").copy(unanswered = setOf(LYRICS), busySources = setOf("Deezer"))

        val first = runCatching { lookUp(item) }
        assertTrue("$first", first.exceptionOrNull() is MetadataOverloadedException)
        assertEquals(SongInfoCode.UNKNOWN, db.songInfoDao().codes(item.songId)?.lyrics)

        assertEquals(mapOf(LYRICS to SongInfoState.FAILED), lookUp(item, lastTry = true))
        // Nobody answered, so automatic enrichment still sees a new song.
        assertTrue(db.songInfoDao().hasNewSongs())
    }

    @Test
    fun `a typed title is kept in the library`() = runBlocking<Unit> {
        val item = song("Mine")
        db.metadataCacheDao().upsert(
            MetadataCacheEntity(songId = item.songId, title = "Mine", editedFields = EditedField.TITLE.name, enriched = false),
        )
        coEvery { fetcher.fetch(any(), any(), any(), any(), any()) } returns result("Theirs", lyrics = "la la")

        lookUp(item)

        assertEquals("Mine", db.songDao().getById(item.songId)?.title)
        assertEquals("Mine", db.metadataCacheDao().get(item.songId)?.title)
        assertEquals("la la", db.metadataCacheDao().get(item.songId)?.lyrics)
    }

    @Test
    fun `a single lookup stores nothing until it is kept, and then only what was kept`() = runBlocking<Unit> {
        val item = song("Mine")
        val before = db.songDao().getById(item.songId)
        coEvery { fetcher.fetch(any(), any(), any(), any(), any()) } returns
            result("Theirs", lyrics = "la la").copy(artworkUrl = "https://example.org/cover.jpg", releaseDate = "2001-02-03")

        val lookup = repository.lookUp(item.songId, item.input)
        assertEquals("Theirs", lookup.result.title)
        assertEquals(null, db.metadataCacheDao().get(item.songId))
        assertEquals(before, db.songDao().getById(item.songId))
        assertEquals(SongInfoCode.UNKNOWN, db.songInfoDao().codes(item.songId)?.lyrics)

        repository.keep(lookup, lookup.result.copy(title = "Mine", lyrics = null, artworkUrl = null))
        val stored = requireNotNull(db.metadataCacheDao().get(item.songId))
        assertEquals("Mine", stored.title)
        assertEquals("2001-02-03", stored.releaseDate)
        assertEquals(null, stored.lyrics)
        assertEquals(null, stored.artworkUrl)
        // Names reach the library by saving the tags, and lyrics nobody wanted were found all the same.
        assertEquals("Mine", db.songDao().getById(item.songId)?.title)
        assertEquals(SongInfoCode.FOUND, db.songInfoDao().codes(item.songId)?.lyrics)
    }

    @Test
    fun `the song's own lyrics are not offered again`() = runBlocking<Unit> {
        val item = song("Mine")
        db.metadataCacheDao().upsert(
            MetadataCacheEntity(songId = item.songId, lyrics = "[00:01.00]mine", lyricsOrigin = "LOCAL", enriched = false),
        )
        coEvery { fetcher.fetch(any(), any(), any(), any(), any()) } returns result("Mine", lyrics = "[00:01.00]theirs")

        val lookup = repository.lookUp(item.songId, item.input)
        assertEquals(null, lookup.result.lyrics)
        repository.keep(lookup, lookup.result)
        assertEquals("[00:01.00]mine", db.metadataCacheDao().get(item.songId)?.lyrics)
        assertEquals("LOCAL", db.metadataCacheDao().get(item.songId)?.lyricsOrigin)
    }

    @Test
    fun `an edit saved while a lookup runs is not overwritten`() = runBlocking<Unit> {
        val item = song("Old")
        coEvery { fetcher.fetch(any(), any(), any(), any(), any()) } coAnswers {
            db.metadataCacheDao().upsert(
                MetadataCacheEntity(songId = item.songId, title = "Typed", editedFields = EditedField.TITLE.name, enriched = false),
            )
            result("Theirs", lyrics = "la la")
        }

        lookUp(item)

        assertEquals("Typed", db.metadataCacheDao().get(item.songId)?.title)
        assertEquals(EditedField.TITLE.name, db.metadataCacheDao().get(item.songId)?.editedFields)
        assertEquals("Old", db.songDao().getById(item.songId)?.title)
    }

    @Test
    fun `going on after a pause asks for the same as before`() = runBlocking<Unit> {
        repository.enrichMissing(setOf(LYRICS, TAGS))
        val started = requireNotNull(repository.observeEnrichmentRun().first())
        assertEquals(EnrichmentRunState.WAITING, started.state)
        assertEquals(setOf(LYRICS, TAGS), started.request?.kinds)

        repository.stopEnrichment()
        assertEquals(EnrichmentRunState.PAUSED, repository.observeEnrichmentRun().first()?.state)
        // The worker reports the stop while it unwinds, after the person already paused it.
        repository.holdEnrichmentRun(started.runId, "Continues by itself")
        assertTrue(repository.observeEnrichmentStatus().first() is EnrichmentStatus.Paused)

        repository.resumeEnrichment()
        val resumed = requireNotNull(repository.observeEnrichmentRun().first())
        assertEquals(started.runId, resumed.runId)
        assertEquals(started.request, resumed.request)
        assertEquals(EnrichmentMode.MISSING, resumed.request?.mode)
        assertEquals(EnrichmentRunState.WAITING, resumed.state)
    }

    @Test
    fun `a background scan leaves an automatic run stopped until songs arrive`() = runBlocking<Unit> {
        every { settings.observeSettings() } returns MutableStateFlow(
            AppSettings(metadataEnricherOptions = setOf(MetadataEnricherOption.LYRICS_LRCLIB), autoEnrichEnabled = true),
        )
        song("New")
        val request = EnrichmentRequest(EnrichmentMode.AUTOMATIC, askedAtMillis = 1L)
        repository.startEnrichmentRun("run", request, setOf("lyrics"), remainingSongs = 2)
        repository.endEnrichment()

        repository.enrichNewSongs(catchUp = true)
        assertEquals(0, queuedRuns())
        repository.enrichNewSongs()
        assertEquals(1, queuedRuns())
    }

    @Test
    fun `a background scan still catches up on songs nobody stopped`() = runBlocking<Unit> {
        every { settings.observeSettings() } returns MutableStateFlow(
            AppSettings(metadataEnricherOptions = setOf(MetadataEnricherOption.LYRICS_LRCLIB), autoEnrichEnabled = true),
        )
        song("New")
        repository.enrichNewSongs(catchUp = true)
        assertEquals(1, queuedRuns())
    }

    private fun queuedRuns() = WorkManager.getInstance(context)
        .getWorkInfosForUniqueWork(InamiConstants.WORK_ENRICHMENT).get().count { !it.state.isFinished }
}
