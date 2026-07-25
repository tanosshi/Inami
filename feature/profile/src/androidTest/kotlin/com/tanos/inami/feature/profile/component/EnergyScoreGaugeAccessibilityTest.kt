package com.tanos.inami.feature.profile.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.Rule
import org.junit.Test

class EnergyScoreGaugeAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun gaugeLabelsRemainAssociatedWithTheirRanges() {
        composeRule.setContent {
            MaterialTheme {
                EnergyScoreGauge(
                    energy = 72,
                    mainstream = 38,
                )
            }
        }

        composeRule
            .onNodeWithContentDescription("Energy score")
            .assertRangeInfoEquals(ProgressBarRangeInfo(0.72f, 0f..1f))
        composeRule
            .onNodeWithContentDescription("Mainstream score")
            .assertRangeInfoEquals(ProgressBarRangeInfo(0.38f, 0f..1f))
    }
}
