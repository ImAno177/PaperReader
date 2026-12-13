package dev.paperreader.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.paperreader.app.R
import dev.paperreader.app.ui.components.PaperAppBarTitle
import dev.paperreader.app.ui.components.PaperLabel
import dev.paperreader.app.ui.components.PaperSectionHeader
import dev.paperreader.app.ui.components.PaperStatePanel
import dev.paperreader.app.ui.components.PaperSurface
import dev.paperreader.app.ui.model.PaperTitleUi
import dev.paperreader.app.ui.state.DownloadActionUiState
import dev.paperreader.app.ui.state.LoadState
import dev.paperreader.app.ui.theme.PaperIcon
import dev.paperreader.app.ui.theme.PaperIconKey
import dev.paperreader.app.ui.theme.PaperTheme
import dev.paperreader.app.ui.theme.primaryForeground
import dev.paperreader.logic.task.PaperTask
import dev.paperreader.logic.task.TaskState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadQueueScreen(
    tasks: LoadState<List<PaperTask>>,
    library: LoadState<List<PaperTitleUi>> = LoadState.Loading,
    actions: DownloadActionUiState = DownloadActionUiState(),
    onOpenPaper: (String) -> Unit = {},
    onCancel: (String) -> Unit = {},
    onRetry: (String) -> Unit = {},
    onRemove: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    val paperTitles = remember(library) {
        (library as? LoadState.Ready)
            ?.value
            ?.associate { it.id to it.title }
            .orEmpty()
    }
    val partitionedQueue = remember(tasks) {
        val ready = (tasks as? LoadState.Ready)?.value ?: return@remember null
        val queue = ready.sortedWith(downloadQueueComparator)
        QueuePartitions(
            all = queue,
            active = queue.filter { it.state == TaskState.QUEUED || it.state == TaskState.RUNNING },
            attention = queue.filter { it.state == TaskState.FAILED || it.state == TaskState.CANCELLED },
            completed = queue.filter { it.state == TaskState.SUCCEEDED },
        )
    }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                modifier = Modifier.paperScrolledHeaderRule(scrollBehavior),
                title = { PaperAppBarTitle(stringResource(R.string.download_queue_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        PaperIcon(
                            PaperIconKey.BACK,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = topBarColors(),
            )
        },
        containerColor = PaperTheme.tokens.canvas,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (tasks) {
                LoadState.Loading -> item(contentType = "state-panel") {
                    PaperStatePanel(
                        title = stringResource(R.string.download_queue_loading),
                        loading = true,
                        compact = true,
                    )
                }

                LoadState.Failed -> item(contentType = "state-panel") {
                    PaperStatePanel(
                        title = stringResource(R.string.data_error_title),
                        body = stringResource(R.string.data_error_body),
                        icon = PaperIconKey.ERROR,
                        compact = true,
                    )
                }

                is LoadState.Ready -> {
                    val partitions = partitionedQueue
                    if (partitions == null || partitions.all.isEmpty()) {
                        item(contentType = "state-panel") {
                            PaperStatePanel(
                                title = stringResource(R.string.download_queue_empty_title),
                                body = stringResource(R.string.download_queue_empty_body),
                                icon = PaperIconKey.SYNC,
                                compact = true,
                            )
                        }
                    } else {
                        item(contentType = "summary") { DownloadQueueSummary(partitions.all) }
                        if (partitions.active.isNotEmpty()) {
                            item(contentType = "section-header") {
                                PaperSectionHeader(title = stringResource(R.string.download_queue_active_section))
                            }
                            items(
                                items = partitions.active,
                                key = { "active-${it.id.value}" },
                                contentType = { "task-row" },
                            ) { task ->
                                QueueTaskRow(task, paperTitles, actions, onOpenPaper, onCancel, onRetry, onRemove)
                            }
                        }
                        if (partitions.attention.isNotEmpty()) {
                            item(contentType = "section-header") {
                                PaperSectionHeader(title = stringResource(R.string.download_queue_attention_section))
                            }
                            items(
                                items = partitions.attention,
                                key = { "attention-${it.id.value}" },
                                contentType = { "task-row" },
                            ) { task ->
                                QueueTaskRow(task, paperTitles, actions, onOpenPaper, onCancel, onRetry, onRemove)
                            }
                        }
                        if (partitions.completed.isNotEmpty()) {
                            item(contentType = "section-header") {
                                PaperSectionHeader(title = stringResource(R.string.download_queue_completed_section))
                            }
                            items(
                                items = partitions.completed,
                                key = { "completed-${it.id.value}" },
                                contentType = { "task-row" },
                            ) { task ->
                                QueueTaskRow(task, paperTitles, actions, onOpenPaper, onCancel, onRetry, onRemove)
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class QueuePartitions(
    val all: List<PaperTask>,
    val active: List<PaperTask>,
    val attention: List<PaperTask>,
    val completed: List<PaperTask>,
)

@Composable
private fun DownloadQueueSummary(tasks: List<PaperTask>) {
    val active = tasks.count { it.state == TaskState.QUEUED || it.state == TaskState.RUNNING }
    val running = tasks.count { it.state == TaskState.RUNNING }
    val failed = tasks.count { it.state == TaskState.FAILED }
    val completed = tasks.count { it.state == TaskState.SUCCEEDED }
    val activeTasks = tasks.filter { it.state == TaskState.QUEUED || it.state == TaskState.RUNNING }
    val progress = activeTasks.takeIf { it.isNotEmpty() }?.map(PaperTask::progress)?.average()?.toFloat()
    PaperSurface {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.download_queue_live_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                PaperLabel(
                    pluralStringResource(
                        R.plurals.download_queue_total,
                        tasks.size,
                        tasks.size,
                    ),
                )
            }
            Text(
                text = stringResource(
                    R.string.download_queue_live_summary,
                    active,
                    running,
                    failed,
                    completed,
                ),
                color = PaperTheme.tokens.inkMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (progress != null) {
                val progressPercent = (progress * 100).toInt()
                val progressDescription = stringResource(
                    R.string.download_queue_progress_description,
                    progressPercent,
                )
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(PaperTheme.tokens.cornerRadius / 2))
                        .semantics {
                            contentDescription = progressDescription
                        },
                    color = PaperTheme.tokens.primaryForeground,
                    trackColor = PaperTheme.tokens.surfaceMuted,
                )
                Text(
                    text = stringResource(
                        R.string.download_queue_progress_value,
                        progressPercent,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = PaperTheme.tokens.inkMuted,
                )
            }
        }
    }
}

@Composable
private fun QueueTaskRow(
    task: PaperTask,
    paperTitles: Map<String, String>,
    actions: DownloadActionUiState,
    onOpenPaper: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val workId = task.workId?.value
    DownloadTaskRow(
        task = task,
        paperTitle = workId?.let(paperTitles::get),
        acting = task.id.value in actions.actingTaskIds,
        actionFailed = task.id.value in actions.failedTaskIds,
        onClick = workId?.let { id -> { onOpenPaper(id) } },
        onCancel = { onCancel(task.id.value) },
        onRetry = { onRetry(task.id.value) },
        onRemove = { onRemove(task.id.value) },
    )
}

private val downloadQueueComparator = compareBy<PaperTask>(
    { task ->
        when (task.state) {
            TaskState.RUNNING -> 0
            TaskState.QUEUED -> 1
            TaskState.FAILED -> 2
            TaskState.CANCELLED -> 3
            TaskState.SUCCEEDED -> 4
        }
    },
    { it.createdAt },
)
