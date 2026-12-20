package dev.paperreader.app.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.format.TextStyle
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperProgress
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.model.PaperStatsSnapshot
import dev.paperreader.app.ui.model.ReadingWeekDay
import dev.paperreader.app.ui.model.ReadingWeekSnapshot
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.primaryForeground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    stats: LoadState<PaperStatsSnapshot>,
    onBack: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                modifier = Modifier.paperScrolledHeaderRule(scrollBehavior),
                title = { PaperAppBarTitle(stringResource(R.string.stats_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        PaperIcon(PaperIconKey.BACK, contentDescription = stringResource(R.string.back))
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = topBarColors(),
            )
        },
        containerColor = PaperTheme.tokens.canvas,
    ) { padding ->
        when (stats) {
            LoadState.Loading -> PaperStatePanel(
                title = stringResource(R.string.stats_loading),
                loading = true,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            LoadState.Failed -> PaperStatePanel(
                title = stringResource(R.string.stats_unavailable),
                body = stringResource(R.string.data_error_body),
                icon = PaperIconKey.ERROR,
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            is LoadState.Ready -> StatsContent(stats.value, padding)
        }
    }
}

@Composable
private fun StatsContent(snapshot: PaperStatsSnapshot, padding: PaddingValues) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            StatsLead(snapshot)
        }
        item {
            StatsReadingWeekSection(snapshot.readingWeek)
        }
        item {
            StatsMetricSection(
                title = stringResource(R.string.stats_overview_section),
                icon = PaperIconKey.LIBRARY,
                metrics = listOf(
                    StatsMetric(stringResource(R.string.stats_saved_papers), snapshot.libraryCount.toString()),
                    StatsMetric(stringResource(R.string.stats_reading), snapshot.readingCount.toString()),
                    StatsMetric(stringResource(R.string.stats_finished), snapshot.finishedCount.toString()),
                ),
            )
        }
        item {
            StatsMetricSection(
                title = stringResource(R.string.stats_reading_section),
                icon = PaperIconKey.HISTORY,
                metrics = listOf(
                    StatsMetric(stringResource(R.string.stats_history_entries), snapshot.historyEntryCount.toString()),
                    StatsMetric(stringResource(R.string.stats_highlights), snapshot.annotationCount.toString()),
                ),
            )
        }
        item {
            StatsMetricSection(
                title = stringResource(R.string.stats_local_section),
                icon = PaperIconKey.PDF,
                metrics = listOf(
                    StatsMetric(stringResource(R.string.stats_local_documents), snapshot.localDocumentCount.toString()),
                    StatsMetric(stringResource(R.string.stats_collections), snapshot.collectionCount.toString()),
                    StatsMetric(stringResource(R.string.stats_pending_tasks), snapshot.pendingTaskCount.toString()),
                ),
            )
        }
        item {
            StatsMetricSection(
                title = stringResource(R.string.stats_discovery_section),
                icon = PaperIconKey.SEARCH,
                metrics = listOf(
                    StatsMetric(stringResource(R.string.stats_saved_searches), snapshot.savedSearchCount.toString()),
                    StatsMetric(stringResource(R.string.stats_unread), snapshot.unreadCount.toString()),
                ),
            )
        }
    }
}

@Composable
private fun StatsLead(snapshot: PaperStatsSnapshot) {
    PaperSurface(contentPadding = PaddingValues(16.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.stats_read_duration),
                    style = MaterialTheme.typography.labelLarge,
                    color = PaperTheme.tokens.inkMuted,
                )
                Text(
                    text = stringResource(R.string.stats_minutes_value, snapshot.totalReadDuration.toMinutes()),
                    style = MaterialTheme.typography.displaySmall,
                    color = PaperTheme.tokens.ink,
                    maxLines = 1,
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.saved_papers_count,
                        snapshot.libraryCount,
                        snapshot.libraryCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = PaperTheme.tokens.inkMuted,
                )
            }
            PaperIcon(
                key = PaperIconKey.HISTORY,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = PaperTheme.tokens.primaryForeground,
            )
        }
        if (snapshot.libraryCount > 0 && snapshot.finishedCount > 0) {
            Spacer(Modifier.height(12.dp))
            PaperProgress(
                progress = snapshot.finishedCount.toFloat() / snapshot.libraryCount.toFloat(),
                showPercentage = true,
            )
        }
    }
}

private data class StatsMetric(val label: String, val value: String)

@Composable
private fun StatsMetricSection(
    title: String,
    icon: PaperIconKey,
    metrics: List<StatsMetric>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PaperIcon(
                key = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = PaperTheme.tokens.primaryForeground,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = PaperTheme.tokens.ink,
            )
        }
        PaperSurface(contentPadding = PaddingValues(0.dp)) {
            metrics.forEachIndexed { index, metric ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = metric.label,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = PaperTheme.tokens.inkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metric.value,
                        style = MaterialTheme.typography.titleMedium,
                        color = PaperTheme.tokens.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (index < metrics.lastIndex) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = PaperTheme.tokens.border.copy(alpha = 0.24f),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsReadingWeekSection(week: ReadingWeekSnapshot) {
    val tokens = PaperTheme.tokens
    val fractions = week.barFractions()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PaperIcon(
                key = PaperIconKey.HISTORY,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = tokens.primaryForeground,
            )
            Text(
                text = stringResource(R.string.stats_week_section),
                style = MaterialTheme.typography.titleMedium,
                color = tokens.ink,
            )
        }
        PaperSurface(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().height(96.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                week.days.forEachIndexed { index, day ->
                    ReadingWeekBar(
                        day = day,
                        fraction = fractions[index],
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.stats_week_total),
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.inkMuted,
                )
                Text(
                    text = stringResource(R.string.stats_minutes_value, week.totalDuration.toMinutes()),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.ink,
                    maxLines = 1,
                )
            }
            if (week.streakDays > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.stats_streak, week.streakDays),
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.ink,
                )
            }
        }
    }
}

@Composable
private fun ReadingWeekBar(
    day: ReadingWeekDay,
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val tokens = PaperTheme.tokens
    val minutes = day.duration.toMinutes().toInt()
    val locale = LocalConfiguration.current.locales[0]
    val description = stringResource(
        R.string.stats_bar_description,
        day.date.dayOfWeek.getDisplayName(TextStyle.FULL, locale),
        pluralStringResource(R.plurals.stats_minute_count, minutes, minutes),
    )
    val barShape = RoundedCornerShape(tokens.cornerRadius / 2)
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxHeight().weight(1f),
            contentAlignment = Alignment.BottomCenter,
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .fillMaxHeight(fraction)
                        .clip(barShape)
                        .background(tokens.primary),
                )
            }
        }
        Text(
            text = day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
            style = MaterialTheme.typography.labelSmall,
            color = tokens.inkMuted,
        )
    }
}
