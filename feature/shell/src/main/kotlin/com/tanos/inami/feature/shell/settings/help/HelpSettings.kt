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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.diagnostics.ProfiledDiagnostics
import com.tanos.inami.common.diagnostics.TestersBuild
import com.tanos.inami.common.timeAgo
import com.tanos.inami.feature.shell.BuildConfig
import com.tanos.inami.feature.shell.R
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
                    title = stringResource(R.string.settings_something_not_working),
                    detail = crash?.let { stringResource(R.string.settings_inami_last_crashed_the_report_has_what, timeAgo(it.timeMillis)) }
                        ?: stringResource(R.string.settings_inami_puts_a_report_together_you_read),
                )
                PrimaryButton(REPORT_TITLE, report::open)
            }
        }
    }
    SettingsNavigationRow(
        icon = Icons.AutoMirrored.Filled.Article,
        title = stringResource(R.string.settings_view_logs),
        subtitle = stringResource(R.string.settings_app_logs_and_crash_reports),
        onClick = onOpenLogs,
    )

    SettingsSubheader(stringResource(R.string.settings_stats))
    StatsRow(statsOn, onStatsChange)
    SettingsNavigationRow(
        icon = Icons.Filled.QueryStats,
        title = stringResource(R.string.settings_look_at_the_stats),
        subtitle = stringResource(R.string.settings_everything_inami_counted_so_far),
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
        subtitle = stringResource(R.string.settings_counts_what_you_use_so_inami_can),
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
            add(stringResource(R.string.settings_look_inside_a_songs_info))
            if (analysis) add(stringResource(R.string.settings_recommendation_analysis))
            if (ProfiledDiagnostics.available) add(stringResource(R.string.settings_profiled_diagnostics))
            if (testing) add(stringResource(R.string.settings_performance_lab))
            if (debugging) add(stringResource(R.string.settings_debug))
        },
        title = stringResource(R.string.settings_for_developers),
        subtitle = stringResource(R.string.settings_how_inami_decides_things_on_the_inside),
        icon = Icons.Rounded.Code,
    ) {
        SettingsNavigationRow(
            icon = Icons.AutoMirrored.Filled.ManageSearch,
            title = stringResource(R.string.settings_look_inside_a_songs_info),
            subtitle = stringResource(R.string.settings_every_field_and_where_it_came_from),
            onClick = tools.openMetadataInspector,
        )
        if (analysis) {
            SettingsNavigationRow(
                icon = Icons.Filled.Insights,
                title = stringResource(R.string.settings_recommendation_analysis),
                subtitle = stringResource(R.string.settings_how_related_songs_are_scored_and_picked),
                onClick = tools.openRecommendationAnalysis,
            )
        }
        if (ProfiledDiagnostics.available) {
            SettingsNavigationRow(
                icon = Icons.Filled.MonitorHeart,
                title = stringResource(R.string.settings_profiled_diagnostics),
                subtitle = stringResource(R.string.settings_recording_session_sampling_and_zip_export),
                onClick = { ProfiledDiagnostics.openScreen() },
            )
        }
        if (testing) {
            SettingsNavigationRow(
                icon = Icons.Filled.Science,
                title = stringResource(R.string.settings_performance_lab),
                subtitle = stringResource(R.string.settings_fake_10_000_song_libraries_query),
                onClick = tools.openPerformanceLab,
            )
        }
        if (debugging) {
            SettingsNavigationRow(
                icon = Icons.Filled.BugReport,
                title = stringResource(R.string.settings_debug),
                subtitle = stringResource(R.string.settings_internal_state_and_developer_tools),
                onClick = tools.openDebug,
            )
            ActivityDemoSettings()
        }
    }
}

internal const val REPORT_TITLE = "Report a problem"
internal const val STATS_TITLE = "Listening stats on this phone"
