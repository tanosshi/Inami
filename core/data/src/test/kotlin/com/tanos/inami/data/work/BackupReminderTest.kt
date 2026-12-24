package com.tanos.inami.data.work

import android.app.Application
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import com.tanos.inami.data.PhoneMemory
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.days

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BackupReminderTest {
    private val work = mockk<WorkManager>(relaxed = true)

    @Test
    fun `nothing is planned until someone asks for it`() = runTest {
        val phone = PhoneMemory(RuntimeEnvironment.getApplication(), UnconfinedTestDispatcher(testScheduler))
        val reminder = BackupReminder(phone) { work }

        reminder.backupWritten(5L)
        assertEquals(5L, phone.lastBackupAtMs.first())
        verify(exactly = 0) { work.enqueueUniqueWork(any<String>(), any<ExistingWorkPolicy>(), any<OneTimeWorkRequest>()) }

        val request = slot<OneTimeWorkRequest>()
        every { work.enqueueUniqueWork(any<String>(), any<ExistingWorkPolicy>(), capture(request)) } returns mockk()
        reminder.turn(true)
        reminder.backupWritten()
        assertEquals(30.0, request.captured.workSpec.initialDelay / 1.days.inWholeMilliseconds.toDouble(), 0.01)

        reminder.turn(false)
        assertEquals(false, reminder.on.first())
        verify { work.cancelUniqueWork(BackupReminder.WORK) }
    }

    @Test
    fun `the first reminder waits a day at least and a month at most`() {
        val now = 100.days.inWholeMilliseconds
        assertEquals(1.days.inWholeMilliseconds, reminderDelayMs(null, now))
        assertEquals(1.days.inWholeMilliseconds, reminderDelayMs(now - 90.days.inWholeMilliseconds, now))
        assertEquals(20.days.inWholeMilliseconds, reminderDelayMs(now - 10.days.inWholeMilliseconds, now))
        assertEquals(30.days.inWholeMilliseconds, reminderDelayMs(now + 5.days.inWholeMilliseconds, now))
    }
}
