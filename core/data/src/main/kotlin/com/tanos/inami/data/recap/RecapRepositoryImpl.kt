package com.tanos.inami.data.recap

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.RecapRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.database.RecapInsightsDao
import com.tanos.inami.model.RecapStory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class RecapRepositoryImpl @Inject constructor(
    playStats: PlayStatsRepository,
    insights: RecapInsightsDao,
    telemetry: TelemetryRepository,
    settings: SettingsRepository,
    scrobbleTime: RecapScrobbleTime,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : RecapRepository {

    private val builder = RecapStoryBuilder(
        playStats = playStats,
        insights = insights,
        telemetry = telemetry,
        telemetryEnabled = { settings.observeSettings().first().telemetryEnabled },
        elsewhere = scrobbleTime::elsewhere,
    )

    override suspend fun years(): List<Int> = withContext(ioDispatcher) { builder.years() }

    override suspend fun story(year: Int): RecapStory = withContext(ioDispatcher) { builder.build(year) }
}
