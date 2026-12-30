package com.tanos.inami.feature.library.home

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryDateTest {
    @Test
    fun `a day survives the way through the picker`() {
        listOf(LocalDate.of(2026, 12, 29), LocalDate.of(2024, 2, 29), LocalDate.of(1969, 12, 31)).forEach {
            assertEquals(it, it.toPickerMillis().toPickedDate())
        }
    }
}
