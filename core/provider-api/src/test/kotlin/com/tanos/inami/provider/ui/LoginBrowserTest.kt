package com.tanos.inami.provider.ui

import android.app.Activity
import android.content.MutableContextWrapper
import android.view.ViewGroup
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class LoginBrowserTest {
    private var prepared = 0
    private val site = LoginSite("Test", "https://login.example.com/", listOf("example.com"), { "agent" }, { prepared++ })
    private val browser = LoginBrowser()
    private val first = Robolectric.buildActivity(Activity::class.java).create().get()
    private val second = Robolectric.buildActivity(Activity::class.java).create().get()

    @Test
    fun `turning the phone keeps the page and lets go of the old screen`() {
        val view = browser.view(first, site)
        FrameLayout(first).addView(view)
        browser.leave(first)
        assertSame(first.applicationContext, (view.context as MutableContextWrapper).baseContext)

        assertSame(view, browser.view(second, site))
        assertNull(view.parent)
        browser.leave(first)
        assertSame(second, (view.context as MutableContextWrapper).baseContext)
        assertEquals(1, prepared)
    }

    @Test
    fun `the page gets an exact height`() {
        val params = browser.view(first, site).layoutParams
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, params.height)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, params.width)
    }

    @Test
    fun `a closed browser starts over`() {
        val view = browser.view(first, site)
        browser.close()
        assertTrue(shadowOf(view).wasDestroyCalled())
        assertNotSame(view, browser.view(first, site))
        assertEquals(2, prepared)
        assertFalse(browser.hasFailed)
    }
}
