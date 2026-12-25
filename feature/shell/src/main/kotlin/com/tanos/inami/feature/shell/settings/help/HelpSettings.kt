package com.tanos.inami.feature.shell.settings.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.diagnostics.ProfiledDiagnostics
import com.tanos.inami.common.diagnostics.TestersBuild
import com.tanos.inami.common.timeAgo
import com.tanos.inami.feature.shell.BuildConfig
import com.tanos.inami.feature.shell.settings.ActivityDemoSettings
import com.tanos.inami.feature.shell.settings.SettingsAdvancedSection
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsNavigationRow
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.TelemetryOffDialog
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.feature.shell.settings.settingsCategoryIcon
import com.tanos.inami.feature.shell.settings.songinfo.PrimaryButton
import com.tanos.inami.feature.shell.settings.songinfo.StateHeader
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

/** The tools a developer or tester opens from here. */
internal class DeveloperTools(
    val openMetadataInspector: () -> Unit,
    val openRecommendationAnalysis: () -> Unit,
    val openPerformanceLab: () -> Unit,
    val openDebug: () -> Unit,
)

@Composable
internal fun HelpSettings(
    statsOn: Boolean,
    onStatsChange: (Boolean) -> Unit,
    onOpenStats: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenAdaptive: () -> Unit,
    tools: DeveloperTools,
    report: ReportProblemViewModel = hiltViewModel(),
) {
    val crash by report.latestCrash.collectAsStateWithLifecycle()
    LifecycleResumeEffect(report) {
        report.refreshCrashes()
        onPauseOrDispose {}
    }
    ReportProblemSheet(report)

    SettingsPlainItem {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth().then(searchTargetModifier(REPORT_TITLE, MaterialTheme.shapes.extraLarge, onCard = true)),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                StateHeader(
                    icon = Icons.Rounded.BugReport,
                    title = "Something not working?",
                    detail = crash?.let { "Inami last crashed ${timeAgo(it.timeMillis)}. The report has what is needed to find out why." }
                        ?: "Inami puts a report together. You read it first, then decide where it goes.",
                )
                PrimaryButton(REPORT_TITLE, report::open)
            }
        }
    }
    SettingsNavigationRow(
        icon = Icons.AutoMirrored.Filled.Article,
        title = "View logs",
        subtitle = "App logs and crash reports",
        onClick = onOpenLogs,
    )

    SettingsSubheader("Stats")
    StatsRow(statsOn, onStatsChange)
    SettingsNavigationRow(
        icon = Icons.Filled.QueryStats,
        title = "Look at the stats",
        subtitle = "Everything Inami counted so far",
        onClick = onOpenStats,
    )
    SettingsNavigationRow(
        icon = settingsCategoryIcon(SettingsCategory.ADAPTIVE),
        title = SettingsCategory.ADAPTIVE.title,
        subtitle = SettingsCategory.ADAPTIVE.description,
        onClick = onOpenAdaptive,
    )
    ForDevelopers(tools)
}

@Composable
private fun StatsRow(on: Boolean, onChange: (Boolean) -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    SwitchRow(
        title = STATS_TITLE,
        subtitle = "Counts what you use, so Inami can adapt to you. Nothing is sent anywhere.",
        checked = on,
        onCheckedChange = { wantOn -> if (wantOn) onChange(true) else confirming = true },
        optimistic = false,
    )
    if (confirming) {
        TelemetryOffDialog(
            onConfirm = {
                confirming = false
                onChange(false)
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
private fun ForDevelopers(tools: DeveloperTools) {
    val analysis = LocalProviders.current.supports(ProviderCapability.RECOMMENDATIONS)
    val testing = TestersBuild.enabled
    val debugging = BuildConfig.DEBUG || testing
    SettingsAdvancedSection(
        stateKey = "developers",
        titles = buildSet {
            add("Look inside a song's info")
            if (analysis) add("Recommendation analysis")
            if (ProfiledDiagnostics.available) add("Profiled diagnostics")
            if (testing) add("Performance lab")
            if (debugging) add("Debug")
        },
        title = "For developers",
        subtitle = "How Inami decides things on the inside",
        icon = Icons.Rounded.Code,
    ) {
        SettingsNavigationRow(
            icon = Icons.AutoMirrored.Filled.ManageSearch,
            title = "Look inside a song's info",
            subtitle = "Every field and where it came from",
            onClick = tools.openMetadataInspector,
        )
        if (analysis) {
            SettingsNavigationRow(
                icon = Icons.Filled.Insights,
                title = "Recommendation analysis",
                subtitle = "How related songs are scored and picked",
                onClick = tools.openRecommendationAnalysis,
            )
        }
        if (ProfiledDiagnostics.available) {
            SettingsNavigationRow(
                icon = Icons.Filled.MonitorHeart,
                title = "Profiled diagnostics",
                subtitle = "Recording session, sampling and ZIP export",
                onClick = { ProfiledDiagnostics.openScreen() },
            )
        }
        if (testing) {
            SettingsNavigationRow(
                icon = Icons.Filled.Science,
                title = "Performance lab",
                subtitle = "Fake 10,000+ song libraries, query benchmarks, frame HUD and stress tools",
                onClick = tools.openPerformanceLab,
            )
        }
        if (debugging) {
            SettingsNavigationRow(
                icon = Icons.Filled.BugReport,
                title = "Debug",
                subtitle = "Internal state and developer tools",
                onClick = tools.openDebug,
            )
            ActivityDemoSettings()
        }
    }
}

internal const val REPORT_TITLE = "Report a problem"
internal const val STATS_TITLE = "Listening stats on this phone"
