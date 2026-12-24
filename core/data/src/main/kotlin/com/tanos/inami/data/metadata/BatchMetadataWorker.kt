package com.tanos.inami.data.metadata

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.EnrichmentCategoryProgress
import com.tanos.inami.data.EnrichmentCategoryState
import com.tanos.inami.data.EnrichmentMode
import com.tanos.inami.data.EnrichmentRequest
import com.tanos.inami.data.EnrichmentRunCodec
import com.tanos.inami.data.EnrichmentRunState
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.SkipEnrichmentException
import com.tanos.inami.data.SongInfoState
import com.tanos.inami.data.work.NetworkWorkPolicies
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.providerCategory
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@HiltWorker
class BatchMetadataWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: MetadataRepository,
    private val settings: EnrichmentSettings,
    private val songSource: EnrichmentSongSource,
) : CoroutineWorker(appContext, params) {

    private val notifications = EnrichmentNotifications(appContext)

    /** Songs that were looked up and still lack something. */
    private val incomplete = AtomicInteger()

    private class Run(
        val id: String,
        val request: EnrichmentRequest,
        val options: Set<MetadataEnricherOption>,
        val total: Int,
    )

    override suspend fun doWork(): Result {
        val runId = inputData.getString(KEY_RUN_ID) ?: id.toString()
        // Work queued by an older version carries no request.
        val request = EnrichmentRunCodec.decodeRequest(inputData.getString(KEY_REQUEST))
            ?: EnrichmentRequest(EnrichmentMode.MISSING, askedAtMillis = System.currentTimeMillis())
        return try {
            enrich(runId, request)
        } catch (error: CancellationException) {
            // Does nothing when the person stopped it, because the repository already knows.
            repository.holdEnrichmentRun(runId, "Continues by itself")
            throw error
        } catch (error: Exception) {
            Log.e(TAG, "Run $runId failed", error)
            stop(runId, request, "Something went wrong while enriching")
        } finally {
            // Without a foreground service nobody else takes the ongoing entry down.
            notifications.hideProgress()
        }
    }

    private suspend fun enrich(runId: String, request: EnrichmentRequest): Result {
        val automatic = request.mode == EnrichmentMode.AUTOMATIC
        if (automatic && !settings.observeAutoEnrichEnabled().first()) return Result.success()

        val asked = request.kinds
        val options = settings.observeOptions().first()
            .filterTo(HashSet()) { asked == null || it.providerCategory in asked }
        val kinds = options.mapTo(LinkedHashSet()) { it.providerCategory }
        settings.observeCustomProviders().first()
            .filter { it.enabled && (asked == null || it.category in asked) }
            .mapTo(kinds) { it.category }
        if (kinds.isEmpty()) {
            return if (automatic) Result.success() else stop(runId, request, "Switch on at least one source first")
        }

        val plan = songSource.plan(
            request = request,
            kinds = kinds,
            onlineOnly = automatic && settings.observeAutoEnrichOnlineOnly().first(),
        )
        val resumed = repository.observeEnrichmentRun().first()?.runId == runId
        if (automatic && plan.isEmpty() && !resumed) return Result.success()

        val finishedBefore = repository.startEnrichmentRun(
            runId = runId,
            request = request,
            requestedCategories = kinds.mapTo(LinkedHashSet()) { it.name.lowercase() },
            remainingSongs = plan.size,
        )
        val run = Run(runId, request, options, finishedBefore + plan.size)
        if (plan.isNotEmpty()) goForeground(finishedBefore, run.total)

        val result = EnrichmentRunner(
            onBusy = { source, resumesInMs ->
                repository.updateEnrichmentStatus(
                    EnrichmentStatus.Waiting(
                        reason = "$source is busy",
                        resumesAtMillis = System.currentTimeMillis() + resumesInMs,
                        runId = runId,
                        cause = EnrichmentStatus.Waiting.Cause.BUSY_SOURCE,
                        source = source,
                    ),
                )
            },
            awaitSkip = { repository.awaitBusySkip(runId) },
            onCount = { completed, failed ->
                repository.updateEnrichmentCount(runId, completed, failed)
                notifications.showProgress(completed + failed, run.total)
            },
        ).run(plan, finishedBefore) { song, done, lastTry -> lookUp(run, song, done, lastTry) }

        return when (result.end) {
            RunEnd.FINISHED -> finish(run, result)
            RunEnd.OFFLINE -> {
                repository.holdEnrichmentRun(runId, "No connection", offline = true)
                Result.retry()
            }
            RunEnd.FAILING -> stop(runId, request, "Three songs in a row failed", result)
            RunEnd.UNANSWERED -> stop(runId, request, "None of your sources answered", result)
        }
    }

    private suspend fun lookUp(run: Run, planned: PlannedEnrichment, done: Int, lastTry: Boolean): SongOutcome {
        val item = songSource.load(planned) ?: return SongOutcome.Skipped
        report(run, item, EnrichmentCategoryState.RUNNING)
        return try {
            val states = repository.enrichForRun(
                item = item,
                options = run.options,
                refetch = run.request.mode == EnrichmentMode.EVERYTHING,
                lastTry = lastTry,
                completed = done,
                total = run.total,
            )
            if (states.values.any { it != SongInfoState.FOUND }) incomplete.incrementAndGet()
            repository.updateEnrichmentCategories(run.id, states.map { (kind, state) -> item.progress(kind, state) })
            SongOutcome.Looked(states)
        } catch (_: SkipEnrichmentException) {
            report(run, item, EnrichmentCategoryState.SKIPPED)
            SongOutcome.Skipped
        } catch (error: CancellationException) {
            throw error
        } catch (_: MetadataNetworkException) {
            report(run, item, EnrichmentCategoryState.RETRYING, "No connection")
            SongOutcome.Offline
        } catch (error: MetadataOverloadedException) {
            report(run, item, EnrichmentCategoryState.RETRYING, "${error.source} is busy")
            SongOutcome.Busy(error.source)
        } catch (error: Exception) {
            Log.e(TAG, "Song ${item.songId} failed", error)
            report(run, item, EnrichmentCategoryState.FAILED, "Something went wrong")
            SongOutcome.Failed
        }
    }

    private suspend fun finish(run: Run, result: RunResult): Result {
        songSource.forgetRemovedSongs()
        val lacking = incomplete.get()
        repository.finishEnrichmentRun(
            runId = run.id,
            state = if (result.failed > 0 || lacking > 0) {
                EnrichmentRunState.COMPLETED_WITH_WARNINGS
            } else {
                EnrichmentRunState.COMPLETED
            },
            completedSongs = result.completed,
            failedSongs = result.failed,
        )
        repository.updateEnrichmentStatus(EnrichmentStatus.Completed(result.completed, result.failed, run.id))
        if (run.request.mode != EnrichmentMode.AUTOMATIC && run.total > 0) notifications.showFinished(run.total, lacking)
        return Result.success()
    }

    private fun stop(runId: String, request: EnrichmentRequest, reason: String, result: RunResult? = null): Result {
        val failed = result?.failed ?: 0
        repository.finishEnrichmentRun(runId, EnrichmentRunState.FAILED, result?.completed ?: 0, failed)
        repository.updateEnrichmentStatus(EnrichmentStatus.Failed(reason, runId, failed))
        if (request.mode != EnrichmentMode.AUTOMATIC) notifications.showStopped(reason)
        return Result.failure()
    }

    private fun report(run: Run, item: PendingEnrichment, state: EnrichmentCategoryState, reason: String? = null) {
        repository.updateEnrichmentCategories(run.id, item.kinds.map { item.progress(it, state, reason) })
    }

    private fun PendingEnrichment.progress(kind: CustomProviderCategory, state: SongInfoState) = when (state) {
        SongInfoState.FOUND -> progress(kind, EnrichmentCategoryState.SUCCESSFUL)
        SongInfoState.FAILED -> progress(kind, EnrichmentCategoryState.FAILED, "No answer")
        SongInfoState.NOT_FOUND, SongInfoState.UNKNOWN -> progress(kind, EnrichmentCategoryState.NO_MATCH, "Nothing found")
    }

    private fun PendingEnrichment.progress(
        kind: CustomProviderCategory,
        state: EnrichmentCategoryState,
        reason: String? = null,
    ) = EnrichmentCategoryProgress(
        songId = songId,
        songTitle = input.title,
        category = kind.name.lowercase(),
        state = state,
        reason = reason,
        retrySafe = state == EnrichmentCategoryState.RETRYING,
        attempt = runAttemptCount + 1,
        updatedAtMillis = System.currentTimeMillis(),
    )

    /** From the background Android may refuse this; the run then goes on in shorter stretches. */
    private suspend fun goForeground(done: Int, total: Int) {
        notifications.createChannels()
        try {
            setForeground(notifications.foregroundInfo(done, total))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Running without a foreground service", error)
        }
    }

    companion object {
        const val ACTION_OPEN_ENRICHMENT = "com.tanos.inami.action.OPEN_ENRICHMENT"
        private const val TAG = "SongInfo"
        private const val KEY_REQUEST = "request"
        private const val KEY_RUN_ID = "run_id"

        /** Replaces a run in progress. */
        internal fun enqueue(context: Context, request: EnrichmentRequest, runId: String) =
            enqueue(context, request, runId, automatic = false)

        /** Does nothing while another run is queued or working. */
        internal fun enqueueAutomatic(context: Context, request: EnrichmentRequest) =
            enqueue(context, request, UUID.randomUUID().toString(), automatic = true)

        private fun enqueue(context: Context, request: EnrichmentRequest, runId: String, automatic: Boolean) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                InamiConstants.WORK_ENRICHMENT,
                NetworkWorkPolicies.enrichmentExistingWorkPolicy(automatic),
                OneTimeWorkRequestBuilder<BatchMetadataWorker>()
                    .setInputData(
                        workDataOf(KEY_REQUEST to EnrichmentRunCodec.encodeRequest(request), KEY_RUN_ID to runId),
                    )
                    .setConstraints(NetworkWorkPolicies.enrichmentConstraints())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build(),
            )
        }
    }
}
