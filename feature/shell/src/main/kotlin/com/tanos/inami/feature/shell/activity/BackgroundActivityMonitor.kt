package com.tanos.inami.feature.shell.activity

import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import android.content.Context
import androidx.compose.runtime.Immutable
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.countOf
import com.tanos.inami.data.DownloadRecord
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.IndexState
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.LastFmWarmup
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmImportStage
import com.tanos.inami.data.LastFmImportStatus
import com.tanos.inami.data.LastFmLibraryImporter
import com.tanos.inami.data.ServerLibraryRepository
import com.tanos.inami.model.ServerLibraryStatus
import com.tanos.inami.data.LastFmWarmupState
import com.tanos.inami.data.LibraryUpgradeController
import com.tanos.inami.data.LibraryUpgradePhase
import com.tanos.inami.data.LibraryUpgradeState
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.MetadataFileApplyPhase
import com.tanos.inami.data.UnfinishedFiles
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.PlaylistResolveController
import com.tanos.inami.data.ResolveStatus
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.SoulseekTransfer
import com.tanos.inami.data.SoulseekTransferPhase
import com.tanos.inami.data.TranslationBatchController
import com.tanos.inami.data.TranslationBatchStatus
import com.tanos.inami.model.DownloadState
import com.tanos.inami.network.StreamingRepair
import com.tanos.inami.network.StreamingRepairState
import com.tanos.inami.network.StreamingRepairStep
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi

enum class ActivityKind {
    QUALITY_UPGRADE,
    DOWNLOADS,
    SOULSEEK,
    PLAYLIST_RESOLVE,
    ENRICHMENT,
    METADATA_APPLY,
    LIBRARY_SCAN,
    TRANSLATION,
    LYRICS_INDEX,
    LAST_FM,
    SERVER_LIBRARY,
    STREAMING_REPAIR,
}

enum class ActivityPhase(val active: Boolean, val rank: Int) {
    BLOCKED(active = true, rank = 0),
    ATTENTION(active = false, rank = 1),
    RUNNING(active = true, rank = 2),
    WAITING(active = true, rank = 3),
    PAUSED(active = true, rank = 4),
    DONE(active = false, rank = 5),
}

@Immutable
data class ActivityTask(
    val kind: ActivityKind,
    val phase: ActivityPhase,
    val title: String,
    val detail: String? = null,
    val completed: Int = 0,
    val total: Int = 0,
    val fraction: Float? = null,
    val canCancel: Boolean = false,
    val canRetry: Boolean = false,
    val canPause: Boolean = false,
    val canResume: Boolean = false,
    /** It waits for Wi-Fi and may use mobile data instead. */
    val canStartNow: Boolean = false,
    val key: String = "",
    val demo: Boolean = false,
) {
    /** Null while the amount of work is unknown, so the UI shows an indeterminate indicator. */
    val progress: Float?
        get() = fraction?.coerceIn(0f, 1f) ?: if (total > 0) (completed.toFloat() / total).coerceIn(0f, 1f) else null

    val counter: String?
        get() = if (total > 0) "$completed/$total" else null
}

/** Fake jobs for checking the activity UI; kept in memory only, so a fresh app start turns them all off. */
data class ActivityDemoConfig(
    val kinds: Set<ActivityKind> = emptySet(),
    val endWithProblem: Boolean = false,
)

/**
 * One list of everything working in the background, built from the controllers that already own each
 * job. Every kind contributes at most one task. Successes clear themselves after a few seconds; problems
 * stay until dismissed. A run that finished before this process started never shows as a success.
 */
@Singleton
class BackgroundActivityMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val metadataService: MetadataService,
    private val libraryRepository: LibraryRepository,
    private val downloadRepository: DownloadRepository,
    soulseekSlot: Optional<SoulseekDownloadController>,
    upgradesSlot: Optional<LibraryUpgradeController>,
    repairSlot: Optional<StreamingRepair>,
    private val resolve: PlaylistResolveController,
    private val translation: TranslationBatchController,
    private val lyricsIndex: LyricsIndexController,
    private val lastFmWarmup: LastFmWarmup,
    private val lastFmHistory: LastFmHistoryRepository,
    private val lastFmFavourites: LastFmLibraryImporter,
    private val serverLibrary: ServerLibraryRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
) {
    private val soulseek = soulseekSlot.getOrNull()
    private val upgrades = upgradesSlot.getOrNull()
    private val repair = repairSlot.getOrNull()
    private val dismissedKeys = MutableStateFlow<Set<String>>(emptySet())
    private val scheduledDismissals = HashSet<String>()
    private var activeDownloadIds: List<String> = emptyList()

    private val _demo = MutableStateFlow(ActivityDemoConfig())
    val demo: StateFlow<ActivityDemoConfig> = _demo.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val demoTasks: Flow<List<ActivityTask>> = _demo.flatMapLatest { config ->
        if (config.kinds.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(config.kinds.sortedBy { it.ordinal }.map { demoFlow(it, config.endWithProblem) }) { it.toList() }
        }
    }

    val tasks: StateFlow<List<ActivityTask>> =
        combine(
            listOf(
                (upgrades?.state ?: flowOf(LibraryUpgradeState())).map(::upgradeTask).tracked(ActivityKind.QUALITY_UPGRADE),
                downloadTasks().tracked(ActivityKind.DOWNLOADS),
                (soulseek?.transfers ?: flowOf(emptyList())).map(::soulseekTask).tracked(ActivityKind.SOULSEEK),
                resolve.status.map(::resolveTask).tracked(ActivityKind.PLAYLIST_RESOLVE),
                metadataService.state.map(::enrichmentTask)
                    .tracked(ActivityKind.ENRICHMENT, showRestoredProblems = true),
                metadataService.metadataFileApplyState.map { applyTask(it.phase) ?: unfinishedFilesTask(it.unfinished) }
                    .tracked(ActivityKind.METADATA_APPLY, showRestoredProblems = true),
                libraryRepository.observeScanState().map(::scanTask).tracked(ActivityKind.LIBRARY_SCAN),
                translation.status.map(::translationTask).tracked(ActivityKind.TRANSLATION),
                lyricsIndex.observeState().map(::lyricsTask).tracked(ActivityKind.LYRICS_INDEX),
                // One Last.fm task: a running job outranks a finished one; the full-history download, with real
                // progress, outranks adding favourites, which outranks the short warm-up.
                combine(lastFmHistory.importState, lastFmFavourites.status, lastFmWarmup.state) { history, favourites, warmup ->
                    val candidates = listOfNotNull(lastFmHistoryTask(history), lastFmFavouritesTask(favourites), lastFmTask(warmup))
                    candidates.firstOrNull { it.phase.active } ?: candidates.firstOrNull()
                }.tracked(ActivityKind.LAST_FM),
                serverLibrary.observeAll().map { serverLibraryTask(it.values) }.tracked(ActivityKind.SERVER_LIBRARY),
                (repair?.state ?: flowOf(StreamingRepairState())).map(::streamingRepairTask).tracked(ActivityKind.STREAMING_REPAIR),
            ),
        ) { tasks -> tasks.filterNotNull() }
            .combine(demoTasks) { real, demo -> real + demo }
            .combine(dismissedKeys) { tasks, dismissed -> tasks.filterNot { it.key in dismissed } }
            .map { tasks -> tasks.sortedWith(compareBy<ActivityTask>({ it.phase.rank }, { it.kind.ordinal })) }
            .distinctUntilChanged()
            .onEach(::scheduleSuccessDismissals)
            .stateIn(appScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun setDemo(kind: ActivityKind, enabled: Boolean) =
        _demo.update { it.copy(kinds = if (enabled) it.kinds + kind else it.kinds - kind) }

    fun setDemoEndsWithProblem(enabled: Boolean) = _demo.update { it.copy(endWithProblem = enabled) }

    fun stopAllDemos() = _demo.update { it.copy(kinds = emptySet()) }

    fun cancel(task: ActivityTask) {
        if (task.demo) {
            setDemo(task.kind, enabled = false)
            return
        }
        when (task.kind) {
            ActivityKind.QUALITY_UPGRADE -> upgrades?.cancel()
            ActivityKind.ENRICHMENT -> metadataService.endEnrichment()
            ActivityKind.TRANSLATION -> translation.stop(context)
            ActivityKind.LYRICS_INDEX -> appScope.launch { lyricsIndex.cancelIndexing(context) }
            ActivityKind.DOWNLOADS -> {
                val ids = activeDownloadIds
                appScope.launch { downloadRepository.cancel(ids) }
            }
            ActivityKind.SOULSEEK -> soulseek?.dropWaiting()
            ActivityKind.PLAYLIST_RESOLVE,
            ActivityKind.METADATA_APPLY,
            ActivityKind.LIBRARY_SCAN,
            ActivityKind.SERVER_LIBRARY,
            ActivityKind.STREAMING_REPAIR,
            -> Unit
            ActivityKind.LAST_FM -> appScope.launch {
                historyUsername(lastFmHistory.importState.value)?.let { runCatching { lastFmHistory.cancelImport(it) } }
            }
        }
    }

    fun pause(task: ActivityTask) {
        if (task.demo) return
        when (task.kind) {
            ActivityKind.ENRICHMENT -> metadataService.cancel()
            ActivityKind.LYRICS_INDEX -> lyricsIndex.pauseIndexing()
            ActivityKind.LAST_FM -> appScope.launch {
                historyUsername(lastFmHistory.importState.value)?.let { runCatching { lastFmHistory.pauseImport(it) } }
            }
            else -> Unit
        }
    }

    fun resume(task: ActivityTask) {
        if (task.demo) return
        when (task.kind) {
            ActivityKind.DOWNLOADS -> appScope.launch { downloadRepository.useMobileData() }
            ActivityKind.SOULSEEK -> soulseek?.useMobileData()
            ActivityKind.ENRICHMENT -> metadataService.retry()
            ActivityKind.LYRICS_INDEX -> {
                lyricsIndex.resumeIndexing()
                lyricsIndex.start(context)
            }
            ActivityKind.LAST_FM -> appScope.launch {
                historyUsername(lastFmHistory.importState.value)?.let { runCatching { lastFmHistory.resumeImport(it) } }
            }
            else -> Unit
        }
    }

    fun retry(task: ActivityTask) {
        // These two answer on the same task when they can't go on, so the task must stay.
        if (task.demo || task.kind != ActivityKind.STREAMING_REPAIR && task.kind != ActivityKind.METADATA_APPLY) dismiss(task)
        if (task.demo) return
        when (task.kind) {
            ActivityKind.QUALITY_UPGRADE -> upgrades?.retryIssues()
            ActivityKind.ENRICHMENT -> metadataService.retryMisses()
            ActivityKind.STREAMING_REPAIR -> repair?.start()
            ActivityKind.METADATA_APPLY -> metadataService.finishUnfinishedFiles()
            ActivityKind.SERVER_LIBRARY -> appScope.launch {
                serverLibrary.observeAll().first().filterValues { it.failure != null }.keys.forEach(serverLibrary::syncNow)
            }
            else -> Unit
        }
    }

    fun dismiss(task: ActivityTask) {
        if (task.phase.active && task.phase != ActivityPhase.BLOCKED) return
        dismissedKeys.update { it + task.key }
        if (task.demo) return
        when (task.kind) {
            ActivityKind.QUALITY_UPGRADE -> upgrades?.dismissLastRun()
            ActivityKind.SOULSEEK -> soulseek?.dismissFinishedTransfers()
            ActivityKind.ENRICHMENT -> metadataService.dismissEnrichmentRun()
            // Only unfinished files can be tried again here.
            ActivityKind.METADATA_APPLY ->
                if (task.canRetry) metadataService.dismissUnfinishedFiles() else metadataService.dismissCompletedFileApply()
            else -> Unit
        }
    }

    fun dismissFinished() {
        tasks.value.filter { !it.phase.active }.forEach(::dismiss)
    }

    private fun scheduleSuccessDismissals(tasks: List<ActivityTask>) {
        tasks.filter { it.phase == ActivityPhase.DONE && scheduledDismissals.add(it.key) }.forEach { task ->
            appScope.launch {
                delay(SUCCESS_VISIBLE_MS)
                dismiss(task)
            }
        }
    }

    private fun downloadTasks(): Flow<ActivityTask?> =
        downloadRepository.observeAllDownloads()
            .scan(DownloadSession()) { session, records -> session.next(records) }
            .map { session ->
                activeDownloadIds = session.activeIds
                session.task
            }

    /**
     * Ties each task to the run that produced it: entering an active phase starts a new generation and the
     * key changes, so dismissing one run never hides the next. Finished states are dropped when no run was
     * seen in this process, unless [showRestoredProblems] lets persisted failures through.
     */
    private fun Flow<ActivityTask?>.tracked(
        kind: ActivityKind,
        showRestoredProblems: Boolean = false,
    ): Flow<ActivityTask?> =
        scan(Tracker()) { tracker, task -> tracker.next(task) }
            .map { tracker ->
                val task = tracker.task ?: return@map null
                val visible = task.phase.active || tracker.sawRun ||
                    (showRestoredProblems && task.phase == ActivityPhase.ATTENTION)
                if (visible) task.copy(key = "${kind.name}:${tracker.generation}") else null
            }
            .distinctUntilChanged()

    private data class Tracker(
        val task: ActivityTask? = null,
        val generation: Int = 0,
        val sawRun: Boolean = false,
    ) {
        fun next(task: ActivityTask?): Tracker {
            val starting = task?.isRun == true && this.task?.isRun != true
            return Tracker(
                task = task,
                generation = if (starting) generation + 1 else generation,
                sawRun = sawRun || task?.phase?.active == true,
            )
        }
    }

    private fun demoFlow(kind: ActivityKind, endWithProblem: Boolean): Flow<ActivityTask> = flow {
        val sample = demoSample(kind)
        var loop = 0
        while (true) {
            loop++
            val key = "DEMO:${kind.name}:$loop"
            for (step in 0..DEMO_STEPS) {
                emit(
                    ActivityTask(
                        kind = kind,
                        phase = ActivityPhase.RUNNING,
                        title = sample.title,
                        detail = "Demo · ${DEMO_SONGS[(step / DEMO_STEPS_PER_SONG) % DEMO_SONGS.size]}",
                        completed = if (sample.determinate) step else 0,
                        total = if (sample.determinate) DEMO_STEPS else 0,
                        canCancel = true,
                        key = key,
                        demo = true,
                    ),
                )
                delay(DEMO_STEP_MS)
            }
            emit(
                ActivityTask(
                    kind = kind,
                    phase = if (endWithProblem) ActivityPhase.ATTENTION else ActivityPhase.DONE,
                    title = if (endWithProblem) sample.problem else sample.done,
                    detail = "Demo",
                    canRetry = endWithProblem,
                    key = key,
                    demo = true,
                ),
            )
            delay(DEMO_REST_MS)
        }
    }

    private companion object {
        const val DEMO_STEPS = 40
        const val DEMO_STEPS_PER_SONG = 8
        const val DEMO_STEP_MS = 450L
        const val DEMO_REST_MS = 6_000L
        val DEMO_SONGS = listOf("Midnight City", "Dreams", "Retrograde", "Holocene", "Nightcall")
        const val SUCCESS_VISIBLE_MS = 4_000L
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

private data class DownloadSession(
    val seenIds: Set<String> = emptySet(),
    val activeIds: List<String> = emptyList(),
    val task: ActivityTask? = null,
) {
    fun next(records: List<DownloadRecord>): DownloadSession {
        val active = records.filter { it.state.isActive }
        if (active.isNotEmpty()) {
            val seen = (if (task?.phase?.active == true) seenIds else emptySet()) + active.map { it.id }
            val inSession = records.filter { it.id in seen }
            val waiting = active.firstOrNull { it.state is DownloadState.WaitingForPermission }
            val running = active.filter { it.state is DownloadState.Running }
            val blocked = waiting != null && running.isEmpty()
            val waitsForWifi = !blocked && active.all { it.waitsForWifi }
            val fraction = if (running.isEmpty()) {
                null
            } else {
                val done = inSession.count { !it.state.isActive }
                (done + running.sumOf { (it.state as DownloadState.Running).progress.toDouble() }.toFloat()) / inSession.size
            }
            return DownloadSession(
                seenIds = seen,
                activeIds = active.map { it.id },
                task = ActivityTask(
                    kind = ActivityKind.DOWNLOADS,
                    phase = when {
                        blocked -> ActivityPhase.BLOCKED
                        waitsForWifi -> ActivityPhase.WAITING
                        else -> ActivityPhase.RUNNING
                    },
                    title = when {
                        blocked -> "Download needs a folder"
                        waitsForWifi && active.size == 1 -> "Download waits for Wi-Fi"
                        waitsForWifi -> "${active.size} downloads wait for Wi-Fi"
                        active.size == 1 -> "Downloading"
                        else -> "Downloading ${active.size} songs"
                    },
                    detail = if (blocked) {
                        (waiting.state as? DownloadState.WaitingForPermission)?.reason
                    } else {
                        (running.firstOrNull() ?: active.first()).title
                    },
                    completed = inSession.count { !it.state.isActive },
                    total = inSession.size.takeIf { it > 1 } ?: 0,
                    fraction = fraction,
                    canCancel = !blocked,
                    canStartNow = waitsForWifi,
                ),
            )
        }
        if (seenIds.isEmpty()) return DownloadSession()
        val finished = records.filter { it.id in seenIds }
        val failed = finished.count { it.state is DownloadState.Failed }
        val saved = finished.count { it.state is DownloadState.Completed }
        return DownloadSession(
            seenIds = seenIds,
            task = when {
                failed > 0 -> ActivityTask(
                    kind = ActivityKind.DOWNLOADS,
                    phase = ActivityPhase.ATTENTION,
                    title = if (failed == 1) "A download failed" else "$failed downloads failed",
                    detail = finished.firstNotNullOfOrNull { (it.state as? DownloadState.Failed)?.reason },
                )
                saved > 0 -> ActivityTask(
                    kind = ActivityKind.DOWNLOADS,
                    phase = ActivityPhase.DONE,
                    title = if (saved == 1) "Download finished" else "$saved downloads finished",
                    detail = finished.lastOrNull { it.state is DownloadState.Completed }?.title,
                )
                else -> null
            },
        )
    }
}

private val ActivityTask.isRun: Boolean
    get() = phase.active && phase != ActivityPhase.BLOCKED

private val DownloadState.isActive: Boolean
    get() = this is DownloadState.Queued || this is DownloadState.Running || this is DownloadState.WaitingForPermission

private fun upgradeTask(state: LibraryUpgradeState): ActivityTask? {
    val current = state.currentId?.let { id -> state.items.firstOrNull { it.song.id == id } }?.song?.title
    return when (state.phase) {
        LibraryUpgradePhase.UPGRADING, LibraryUpgradePhase.CANCELLING -> ActivityTask(
            kind = ActivityKind.QUALITY_UPGRADE,
            phase = ActivityPhase.RUNNING,
            title = "Upgrading to lossless",
            detail = if (state.phase == LibraryUpgradePhase.CANCELLING) "Stopping…" else current,
            completed = state.runDone,
            total = state.runTotal,
            canCancel = state.phase == LibraryUpgradePhase.UPGRADING,
        )
        else -> state.lastRun?.let { run ->
            val issues = run.notFound + run.failed
            ActivityTask(
                kind = ActivityKind.QUALITY_UPGRADE,
                phase = if (issues > 0) ActivityPhase.ATTENTION else ActivityPhase.DONE,
                title = when {
                    run.cancelled -> "Upgrade stopped"
                    issues > 0 -> "${countOf(issues, "song")} couldn't be upgraded"
                    else -> "Upgraded ${countOf(run.upgraded, "song")}"
                },
                detail = if (issues > 0) "${run.upgraded} upgraded" else null,
                canRetry = issues > 0,
            )
        }
    }
}

private fun soulseekTask(transfers: List<SoulseekTransfer>): ActivityTask? {
    val active = transfers.filter {
        it.phase == SoulseekTransferPhase.SEARCHING || it.phase == SoulseekTransferPhase.DOWNLOADING
    }
    if (active.isNotEmpty()) {
        val lead = active.firstOrNull { it.phase == SoulseekTransferPhase.DOWNLOADING } ?: active.first()
        return ActivityTask(
            kind = ActivityKind.SOULSEEK,
            phase = ActivityPhase.RUNNING,
            title = when {
                active.size > 1 -> "${active.size} Soulseek transfers"
                lead.phase == SoulseekTransferPhase.SEARCHING -> "Searching Soulseek"
                else -> "Downloading from Soulseek"
            },
            detail = lead.title,
        )
    }
    val waiting = transfers.filter { it.phase == SoulseekTransferPhase.WAITING_FOR_WIFI }
    if (waiting.isNotEmpty()) {
        return ActivityTask(
            kind = ActivityKind.SOULSEEK,
            phase = ActivityPhase.WAITING,
            title = if (waiting.size == 1) "Soulseek download waits for Wi-Fi" else "${waiting.size} Soulseek downloads wait for Wi-Fi",
            detail = waiting.first().title,
            canCancel = true,
            canStartNow = true,
        )
    }
    val failed = transfers.filter { it.phase == SoulseekTransferPhase.FAILED }
    val saved = transfers.count { it.phase == SoulseekTransferPhase.SAVED }
    return when {
        failed.isNotEmpty() -> ActivityTask(
            kind = ActivityKind.SOULSEEK,
            phase = ActivityPhase.ATTENTION,
            title = if (failed.size == 1) "Soulseek download failed" else "${failed.size} Soulseek downloads failed",
            detail = failed.last().let { "${it.title}: ${it.message ?: "error"}" },
        )
        saved > 0 -> ActivityTask(
            kind = ActivityKind.SOULSEEK,
            phase = ActivityPhase.DONE,
            title = if (saved == 1) "Saved from Soulseek" else "Saved $saved songs from Soulseek",
            detail = transfers.lastOrNull { it.phase == SoulseekTransferPhase.SAVED }?.title,
        )
        else -> null
    }
}

private fun resolveTask(status: ResolveStatus): ActivityTask? = when (status) {
    ResolveStatus.Idle -> null
    is ResolveStatus.Running -> ActivityTask(
        kind = ActivityKind.PLAYLIST_RESOLVE,
        phase = ActivityPhase.RUNNING,
        title = "Matching playlist songs",
        detail = status.currentTitle,
        completed = status.done,
        total = status.total,
    )
    is ResolveStatus.Completed -> ActivityTask(
        kind = ActivityKind.PLAYLIST_RESOLVE,
        phase = if (status.failed > 0) ActivityPhase.ATTENTION else ActivityPhase.DONE,
        title = if (status.failed > 0) "${status.failed} playlist songs not found" else "Playlist songs matched",
        detail = "${status.resolved} matched",
    )
}

private fun enrichmentTask(status: EnrichmentStatus): ActivityTask? = when (status) {
    EnrichmentStatus.Idle -> null
    is EnrichmentStatus.Processing -> ActivityTask(
        kind = ActivityKind.ENRICHMENT,
        phase = ActivityPhase.RUNNING,
        title = "Enriching your songs",
        detail = buildString {
            append(status.song.title)
            if (status.step.isNotBlank()) append(" · ").append(status.step)
            if (status.failedCategories > 0) append(" · ").append(status.failedCategories).append(" failed")
        },
        completed = status.completed,
        total = status.total,
        canCancel = true,
        canPause = true,
    )
    is EnrichmentStatus.Waiting -> ActivityTask(
        kind = ActivityKind.ENRICHMENT,
        phase = ActivityPhase.WAITING,
        title = "Enriching is waiting",
        detail = status.reason,
        canCancel = true,
        canPause = true,
    )
    is EnrichmentStatus.Paused -> ActivityTask(
        kind = ActivityKind.ENRICHMENT,
        phase = ActivityPhase.PAUSED,
        title = "Enriching is paused",
        detail = status.reason,
        canCancel = true,
        canResume = true,
    )
    is EnrichmentStatus.Failed -> ActivityTask(
        kind = ActivityKind.ENRICHMENT,
        phase = ActivityPhase.ATTENTION,
        title = "Enriching stopped",
        detail = status.message,
        canRetry = status.failedCount > 0,
    )
    is EnrichmentStatus.Completed -> ActivityTask(
        kind = ActivityKind.ENRICHMENT,
        phase = if (status.failed > 0) ActivityPhase.ATTENTION else ActivityPhase.DONE,
        title = if (status.failed > 0) "${countOf(status.failed, "song")} couldn't be enriched" else "Enriched ${countOf(status.enriched, "song")}",
        detail = if (status.failed > 0) "${status.enriched} enriched" else null,
        canRetry = status.failed > 0,
    )
}

private fun applyTask(phase: MetadataFileApplyPhase): ActivityTask? = when (phase) {
    MetadataFileApplyPhase.Idle -> null
    is MetadataFileApplyPhase.Applying -> ActivityTask(
        kind = ActivityKind.METADATA_APPLY,
        phase = ActivityPhase.RUNNING,
        title = if (phase.restoring) "Putting the old info back" else "Writing info into files",
        detail = phase.currentTitle,
        completed = phase.completed,
        total = phase.total,
    )
    is MetadataFileApplyPhase.PermissionDenied -> ActivityTask(
        kind = ActivityKind.METADATA_APPLY,
        phase = ActivityPhase.BLOCKED,
        title = "Android needs your OK to change files",
        detail = phase.currentTitle,
        completed = phase.completed,
        total = phase.total,
    )
    is MetadataFileApplyPhase.Completed -> ActivityTask(
        kind = ActivityKind.METADATA_APPLY,
        phase = if (phase.failed > 0) ActivityPhase.ATTENTION else ActivityPhase.DONE,
        title = when {
            phase.failed > 0 -> "${countOf(phase.failed, "file")} couldn't be changed"
            phase.restoring -> "The old info is back in ${countOf(phase.applied, "file")}"
            else -> "Info written into ${countOf(phase.applied, "file")}"
        },
        detail = phase.problem,
    )
}

private fun unfinishedFilesTask(unfinished: UnfinishedFiles): ActivityTask? = if (unfinished.songs == 0) null else ActivityTask(
    kind = ActivityKind.METADATA_APPLY,
    phase = ActivityPhase.ATTENTION,
    title = "${countOf(unfinished.songs, "song file")} may be incomplete",
    detail = if (unfinished.triedAgain) {
        "Still out of reach. Put the SD card back, or edit the song to give access"
    } else {
        "Inami kept a whole copy. Put the SD card back, then try again"
    },
    canRetry = true,
)

private fun scanTask(state: ScanState): ActivityTask? = when (state) {
    ScanState.Idle -> null
    is ScanState.Scanning -> ActivityTask(
        kind = ActivityKind.LIBRARY_SCAN,
        phase = ActivityPhase.RUNNING,
        title = "Scanning library",
        detail = if (state.total > 0) null else "Looking for music files",
        completed = state.scanned,
        total = state.total,
    )
    is ScanState.Done -> ActivityTask(
        kind = ActivityKind.LIBRARY_SCAN,
        phase = ActivityPhase.DONE,
        title = "Library up to date",
        detail = "${state.added} added · ${state.updated} updated · ${state.removed} removed",
    )
    is ScanState.Error -> ActivityTask(
        kind = ActivityKind.LIBRARY_SCAN,
        phase = ActivityPhase.ATTENTION,
        title = "Library scan failed",
        detail = state.message,
    )
}

private fun translationTask(status: TranslationBatchStatus): ActivityTask? = when (status) {
    TranslationBatchStatus.Idle, TranslationBatchStatus.Stopped -> null
    is TranslationBatchStatus.Running -> ActivityTask(
        kind = ActivityKind.TRANSLATION,
        phase = ActivityPhase.RUNNING,
        title = "Translating lyrics",
        detail = status.currentTitle,
        completed = status.done,
        total = status.total,
        canCancel = true,
    )
    is TranslationBatchStatus.Completed -> ActivityTask(
        kind = ActivityKind.TRANSLATION,
        phase = if (status.failed > 0) ActivityPhase.ATTENTION else ActivityPhase.DONE,
        title = if (status.failed > 0) "${countOf(status.failed, "translation")} failed" else "Translated ${countOf(status.translated, "song")}",
    )
}

private fun lyricsTask(state: IndexState): ActivityTask? = when (state) {
    IndexState.Idle -> null
    is IndexState.Indexing -> ActivityTask(
        kind = ActivityKind.LYRICS_INDEX,
        phase = ActivityPhase.RUNNING,
        title = "Indexing lyrics",
        detail = state.currentSong,
        completed = state.indexedCount,
        total = state.totalCount,
        fraction = state.progress,
        canCancel = true,
        canPause = true,
    )
    is IndexState.Paused -> ActivityTask(
        kind = ActivityKind.LYRICS_INDEX,
        phase = ActivityPhase.PAUSED,
        title = "Lyrics indexing paused",
        completed = state.indexedCount,
        total = state.totalCount,
        fraction = state.progress,
        canCancel = true,
        canResume = true,
    )
    is IndexState.Completed -> ActivityTask(
        kind = ActivityKind.LYRICS_INDEX,
        phase = ActivityPhase.DONE,
        title = "Indexed lyrics for ${countOf(state.indexedCount, "song")}",
    )
    is IndexState.Error -> ActivityTask(
        kind = ActivityKind.LYRICS_INDEX,
        phase = ActivityPhase.ATTENTION,
        title = "Lyrics indexing failed",
        detail = state.error,
    )
}

private fun historyUsername(state: LastFmHistoryImportState): String? = when (state) {
    is LastFmHistoryImportState.Preparing -> state.username
    is LastFmHistoryImportState.WaitingForNetwork -> state.username
    is LastFmHistoryImportState.Building -> state.username
    is LastFmHistoryImportState.Downloading -> state.username
    is LastFmHistoryImportState.Retrying -> state.username
    is LastFmHistoryImportState.Paused -> state.username
    else -> null
}

private fun lastFmHistoryTask(state: LastFmHistoryImportState): ActivityTask? = when (state) {
    LastFmHistoryImportState.NotDownloaded -> null
    is LastFmHistoryImportState.Preparing -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.RUNNING,
        title = "Preparing your Last.fm history",
    )
    is LastFmHistoryImportState.WaitingForNetwork -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.WAITING,
        title = "Last.fm history download waiting",
        detail = if (state.requiresUnmetered) "Waiting for Wi-Fi" else "Waiting for a connection",
    )
    is LastFmHistoryImportState.Downloading -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.RUNNING,
        title = "Downloading your Last.fm history",
        detail = state.expectedTotal?.let { "%,d of %,d scrobbles".format(state.downloaded, it) }
            ?: "%,d scrobbles".format(state.downloaded),
        completed = state.downloaded.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        total = state.expectedTotal?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: 0,
        canCancel = true,
        canPause = true,
    )
    is LastFmHistoryImportState.Building -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.RUNNING,
        title = "Building your Last.fm history",
        detail = "%,d scrobbles".format(state.downloaded),
    )
    is LastFmHistoryImportState.Paused -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.PAUSED,
        title = "Last.fm history download paused",
        detail = "%,d scrobbles so far".format(state.downloaded),
        canCancel = true,
        canResume = true,
    )
    is LastFmHistoryImportState.Retrying -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.WAITING,
        title = "Last.fm history download retrying",
    )
    is LastFmHistoryImportState.Partial -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.ATTENTION,
        title = "Last.fm history partly downloaded",
        detail = "${state.missingRanges} gaps left",
    )
    is LastFmHistoryImportState.Completed -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.DONE,
        title = "Last.fm history downloaded",
        detail = "%,d scrobbles".format(state.downloaded),
    )
    is LastFmHistoryImportState.Failed -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.ATTENTION,
        title = "Last.fm history download failed",
        detail = state.failure.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase),
    )
}

/** Adding Last.fm favourites to the library; the same words as its notification. */
private fun lastFmFavouritesTask(status: LastFmImportStatus): ActivityTask? = when {
    status.running -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.RUNNING,
        title = "Adding your Last.fm favourites",
        detail = when {
            status.total <= 0 -> "Reading your Last.fm chart"
            status.stage == LastFmImportStage.DETAILS -> "Getting covers and lyrics"
            else -> "Finding songs"
        },
        completed = status.checked,
        total = status.total,
    )
    status.waiting -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.WAITING,
        title = "Adding your Last.fm favourites",
        detail = "Waiting for a connection",
    )
    status.failure != null -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.ATTENTION,
        title = "Couldn't add your Last.fm favourites",
        detail = status.failure,
    )
    status.lastRunAtMs != null -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.DONE,
        title = "Last.fm favourites added",
        detail = if (status.songCount == 1) "1 song in your library" else "${status.songCount} songs in your library",
    )
    else -> null
}

private fun serverLibraryTask(sources: Collection<ServerLibraryStatus>): ActivityTask? {
    val active = sources.firstOrNull { it.running } ?: sources.firstOrNull { it.waiting }
    val failed = sources.firstOrNull { it.failure != null }
    val updated = sources.filter { it.enabled && it.lastRunAtMs != null }
    return when {
        active != null -> ActivityTask(
            kind = ActivityKind.SERVER_LIBRARY,
            phase = if (active.running) ActivityPhase.RUNNING else ActivityPhase.WAITING,
            title = "Adding music from your servers",
            detail = when {
                !active.running -> "Starting"
                active.checked <= 0 -> "Reading the list of songs"
                active.total > 0 -> null
                else -> "${active.checked} songs so far"
            },
            completed = if (active.total > 0) active.checked else 0,
            total = active.total,
        )
        failed != null -> ActivityTask(
            kind = ActivityKind.SERVER_LIBRARY,
            phase = ActivityPhase.ATTENTION,
            title = "Couldn't update music from your servers",
            detail = failed.failure,
            canRetry = true,
        )
        updated.isNotEmpty() -> ActivityTask(
            kind = ActivityKind.SERVER_LIBRARY,
            phase = ActivityPhase.DONE,
            title = "Music from your servers added",
            detail = updated.sumOf { it.songCount }.let { if (it == 1) "1 song in your library" else "$it songs in your library" },
        )
        else -> null
    }
}

private fun lastFmTask(state: LastFmWarmupState): ActivityTask? = when (state) {
    LastFmWarmupState.Idle -> null
    is LastFmWarmupState.Running -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.RUNNING,
        title = "Getting your Last.fm ready",
        detail = state.step,
        completed = state.completed,
        total = state.total,
    )
    is LastFmWarmupState.Done -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.DONE,
        title = "Last.fm is up to date",
    )
    is LastFmWarmupState.Failed -> ActivityTask(
        kind = ActivityKind.LAST_FM,
        phase = ActivityPhase.ATTENTION,
        title = "Couldn't update Last.fm",
        detail = state.message,
    )
}

private fun streamingRepairTask(state: StreamingRepairState): ActivityTask? = when (state.step) {
    StreamingRepairStep.IDLE -> null
    StreamingRepairStep.FIXED -> ActivityTask(
        kind = ActivityKind.STREAMING_REPAIR,
        phase = ActivityPhase.DONE,
        title = if (state.afterFailures) "YouTube works again" else "YouTube toolkit updated",
    )
    StreamingRepairStep.FAILED -> ActivityTask(
        kind = ActivityKind.STREAMING_REPAIR,
        phase = ActivityPhase.ATTENTION,
        title = if (state.afterFailures) "YouTube still won't play" else "Couldn't update the YouTube toolkit",
        detail = state.message ?: if (state.afterFailures) "No newer fix is out yet" else "The version that worked stays",
        canRetry = state.afterFailures,
    )
    else -> ActivityTask(
        kind = ActivityKind.STREAMING_REPAIR,
        phase = ActivityPhase.RUNNING,
        title = if (state.afterFailures) "Repairing YouTube" else "Updating the YouTube toolkit",
        detail = state.step.label(),
        fraction = state.progress,
    )
}

/** What the repair is doing right now, in the words every screen uses for it. */
internal fun StreamingRepairStep.label(): String = when (this) {
    StreamingRepairStep.IDLE -> ""
    StreamingRepairStep.CHECKING -> "Looking for a fix"
    StreamingRepairStep.DOWNLOADING -> "Downloading the newest version"
    StreamingRepairStep.INSTALLING -> "Installing"
    StreamingRepairStep.TESTING -> "Testing it with a song"
    StreamingRepairStep.FIXED -> "Playing your song again"
    StreamingRepairStep.FAILED -> "No newer fix is out yet. Inami tries again when songs keep failing."
}

private data class DemoSample(val title: String, val done: String, val problem: String, val determinate: Boolean = true)

private fun demoSample(kind: ActivityKind): DemoSample = when (kind) {
    ActivityKind.QUALITY_UPGRADE -> DemoSample("Upgrading to lossless", "Upgraded 40 songs", "3 songs couldn't be upgraded")
    ActivityKind.DOWNLOADS -> DemoSample("Downloading 5 songs", "5 downloads finished", "A download failed")
    ActivityKind.SOULSEEK -> DemoSample("Downloading from Soulseek", "Saved from Soulseek", "Soulseek download failed", determinate = false)
    ActivityKind.PLAYLIST_RESOLVE -> DemoSample("Matching playlist songs", "Playlist songs matched", "4 playlist songs not found")
    ActivityKind.ENRICHMENT -> DemoSample("Enriching your songs", "Enriched 40 songs", "2 songs couldn't be enriched")
    ActivityKind.METADATA_APPLY -> DemoSample("Saving tags to files", "Saved tags to 40 files", "Tag saving needs folder access")
    ActivityKind.LIBRARY_SCAN -> DemoSample("Scanning library", "Library up to date", "Library scan failed")
    ActivityKind.TRANSLATION -> DemoSample("Translating lyrics", "Translated 40 songs", "3 translations failed")
    ActivityKind.LYRICS_INDEX -> DemoSample("Indexing lyrics", "Indexed lyrics for 40 songs", "Lyrics indexing failed")
    ActivityKind.LAST_FM -> DemoSample("Getting your Last.fm ready", "Last.fm is up to date", "Couldn't update Last.fm")
    ActivityKind.STREAMING_REPAIR -> DemoSample("Repairing YouTube", "YouTube works again", "YouTube still won't play", determinate = false)
    ActivityKind.SERVER_LIBRARY ->
        DemoSample("Adding music from your servers", "Music from your servers added", "Couldn't update music from your servers")
}
