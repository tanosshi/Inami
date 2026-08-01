package com.tanos.inami

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.LastFmImportNetworkPolicy
import com.tanos.inami.data.MusicMercyRepository
import com.tanos.inami.data.history.LastFmHistoryImportEngine
import com.tanos.inami.data.history.LastFmImportRunResult
import com.tanos.inami.database.LastFmHistoryDao
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MusicMercyLiveIntegrationTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var engine: LastFmHistoryImportEngine
    @Inject lateinit var historyRepository: LastFmHistoryRepository
    @Inject lateinit var mercyRepository: MusicMercyRepository
    @Inject lateinit var historyDao: LastFmHistoryDao

    @Before
    fun inject() = hiltRule.inject()

    @Test
    fun fullImportPauseResumeIncrementalAndSixResults() = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue(
            "Run explicitly with -e musicMercyLive 1; this performs a complete real Last.fm import.",
            arguments.getString("musicMercyLive") == "1",
        )
        val username = arguments.getString("musicMercyUsername")
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?: DEFAULT_USERNAME

        historyRepository.deleteHistory(username)
        var pauseRequested = false
        val paused = engine.runFullImport(username, LastFmImportNetworkPolicy.ANY) { checkpoint ->
            if (!pauseRequested && checkpoint.downloadedCount >= LastFmHistoryImportEngine.PAGE_SIZE) {
                pauseRequested = true
                historyDao.upsertImport(checkpoint.copy(state = LastFmHistoryImportEngine.STATE_PAUSED))
            }
        }
        assertTrue("Expected resumable paused checkpoint, got $paused", paused is LastFmImportRunResult.Paused)

        val resumed = engine.runFullImport(username, LastFmImportNetworkPolicy.ANY)
        assertTrue("Expected completed full import, got $resumed", resumed is LastFmImportRunResult.Completed)
        val fullCheckpoint = (resumed as LastFmImportRunResult.Completed).checkpoint
        assertTrue(fullCheckpoint.downloadedCount > 0)
        assertTrue(fullCheckpoint.completedChunkCount > 0)

        val incremental = engine.runIncrementalImport(username, LastFmImportNetworkPolicy.ANY)
        assertTrue("Expected completed incremental import, got $incremental", incremental is LastFmImportRunResult.Completed)
        val incrementalCheckpoint = (incremental as LastFmImportRunResult.Completed).checkpoint
        assertTrue(incrementalCheckpoint.downloadedCount >= fullCheckpoint.downloadedCount)

        val dailyBefore = mercyRepository.dailySelection(username)
        assertEquals("Expected six eligible results for $username", 6, dailyBefore.results.size)
        assertTrue(dailyBefore.results.map { it.artist.lowercase() }.distinct().size >= 4)

        val gamble = mercyRepository.gamble(username)
        val dailyAfter = mercyRepository.dailySelection(username)
        assertEquals(dailyBefore.results.map { it.trackKey }, dailyAfter.results.map { it.trackKey })

        println(
            "MusicMercyLiveEvidence(" +
                "username=$username, downloaded=${incrementalCheckpoint.downloadedCount}, " +
                "chunks=${incrementalCheckpoint.completedChunkCount}, candidates=${dailyBefore.candidateCount}, " +
                "daily=${dailyBefore.results.size}, gamble=${gamble.results.size}, " +
                "seed=${dailyBefore.seed}, calculationMs=${dailyBefore.calculationTimeMs})",
        )
    }

    private companion object {
        const val DEFAULT_USERNAME = "tanosshi"
    }
}
