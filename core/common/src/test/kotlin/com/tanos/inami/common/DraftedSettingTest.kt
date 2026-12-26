package com.tanos.inami.common

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DraftedSettingTest {
    @Test
    fun `the old value never comes back while the new one is on its way`() = runTest {
        val stored = MutableStateFlow(1)
        // The screen hears about a saved value later than the code that saved it.
        val setting = DraftedSetting(backgroundScope, stored.onEach { delay(50) }) { stored.value = it }
        val shown = mutableListOf<Int>()
        backgroundScope.launch { setting.value.toList(shown) }
        advanceTimeBy(100)

        setting.set(2)
        advanceTimeBy(10)
        setting.set(3)
        advanceUntilIdle()
        advanceTimeBy(1_000)

        assertEquals(listOf(1, 2, 3), shown)
        assertEquals(3, stored.value)
    }

    @Test
    fun `a change from elsewhere shows once the draft is saved`() = runTest {
        val stored = MutableStateFlow(1)
        val setting = DraftedSetting(backgroundScope, stored) { stored.value = it }
        val shown = mutableListOf<Int>()
        backgroundScope.launch { setting.value.toList(shown) }
        advanceTimeBy(1)
        setting.set(2)
        advanceTimeBy(1_000)

        stored.value = 7
        advanceTimeBy(1)

        assertEquals(listOf(1, 2, 7), shown)
    }
}
