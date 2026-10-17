package com.tanos.inami.common.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.Application
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrashReportsTest {

    private val context: Application = RuntimeEnvironment.getApplication()
    private val originalHandler = Thread.getDefaultUncaughtExceptionHandler()
    private var handedOver: Throwable? = null

    @Before
    fun setUp() {
        CrashReports.clear(context)
        Thread.setDefaultUncaughtExceptionHandler { _, error -> handedOver = error }
        CrashReports.install(context)
    }

    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(originalHandler)
        CrashReports.clear(context)
    }

    @Test
    fun `an uncaught exception is saved and still reaches the previous handler`() {
        val error = IllegalStateException("outer", IOException("disk full"))

        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), error)

        val report = CrashReports.list(context).single()
        assertEquals(CrashKind.CRASH, report.kind)
        assertEquals("IOException: disk full", report.summary)
        assertTrue(report.text.contains("Thread: ${Thread.currentThread().name}"))
        assertTrue(report.text.contains("IllegalStateException: outer"))
        assertEquals(error, handedOver)
    }

    @Test
    fun `the next launch finishes a crash report without leaving its marker behind`() {
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), RuntimeException("boom"))

        CrashReports.collectSinceLastLaunch(context)

        val report = CrashReports.list(context).single()
        assertFalse(report.text.contains("pending-logs="))
        assertEquals("RuntimeException: boom", report.summary)
    }

    @Test
    fun `freezes and kills in use are reported once, background kills never`() {
        val activityManager = shadowOf(context.getSystemService(ActivityManager::class.java))
        activityManager.addApplicationExitInfo(
            exit(ApplicationExitInfo.REASON_ANR, 1_000L, ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND),
        )
        activityManager.addApplicationExitInfo(
            exit(ApplicationExitInfo.REASON_LOW_MEMORY, 2_000L, ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE),
        )
        activityManager.addApplicationExitInfo(
            exit(ApplicationExitInfo.REASON_LOW_MEMORY, 3_000L, ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED),
        )

        CrashReports.collectSinceLastLaunch(context)
        CrashReports.collectSinceLastLaunch(context)

        val kinds = CrashReports.list(context).map { it.kind }
        assertEquals(listOf(CrashKind.STOPPED_BY_SYSTEM, CrashKind.FREEZE), kinds)
    }

    private fun exit(reason: Int, timestamp: Long, importance: Int): ApplicationExitInfo =
        ApplicationExitInfoBuilder.newBuilder()
            .setProcessName(context.packageName)
            .setReason(reason)
            .setTimestamp(timestamp)
            .setImportance(importance)
            .build()
}
