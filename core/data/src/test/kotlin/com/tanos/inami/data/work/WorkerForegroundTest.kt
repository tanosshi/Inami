package com.tanos.inami.data.work

import android.app.Application
import android.app.Notification
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.ForegroundUpdater
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.google.common.util.concurrent.Futures
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class WorkerForegroundTest {
    @Test
    fun `work goes on when Android refuses the foreground service`() = runBlocking {
        val worker = TestListenableWorkerBuilder<Work>(RuntimeEnvironment.getApplication())
            .setForegroundUpdater(ForegroundUpdater { _, _, _ -> Futures.immediateFailedFuture(IllegalStateException("from background")) })
            .build()

        assertEquals(ListenableWorker.Result.success(), worker.doWork())
    }

    class Work(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            tryForeground(ForegroundInfo(1, Notification()))
            return Result.success()
        }
    }
}
