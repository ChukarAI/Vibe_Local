package com.vibelocal.app.ui.downloads

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.core.ModelFile
import com.vibelocal.app.data.DownloadController
import com.vibelocal.app.data.InterruptedDownload
import com.vibelocal.app.ui.common.EmptyHint
import com.vibelocal.app.ui.common.KeyValueRow
import com.vibelocal.app.ui.common.BackTopBar
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.ui.common.VibePrimaryButton

/**
 * Downloads (parity spec §2.6): installed inventory. Storage summary
 * (Total storage / Downloaded items / Free space — engine builds not
 * included), search, category filter, per-item Load / Delete / Copy
 * model ID. Live progress is shown inline for active downloads; the
 * system DownloadManager notification is the other progress surface.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun DownloadsScreen(
    onNavigateChat: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DownloadsViewModel = viewModel(factory = DownloadsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var deleteModel by remember { mutableStateOf<ModelFile?>(null) }
    var loadingPath by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    val query = state.searchQuery.trim().lowercase()
    val shownModels = state.models.filter { model ->
        (query.isEmpty() || model.name.lowercase().contains(query)) &&
            (state.filter != DownloadsFilter.ACTIVE)
    }
    val shownDownloads = state.downloads.filter { download ->
        (query.isEmpty() || download.filename.lowercase().contains(query)) &&
            (state.filter != DownloadsFilter.LOCAL)
    }
    // Interrupted records whose file already has a live (paused) row
    // are shown there instead — no duplicate Resume buttons.
    val shownInterrupted = state.interrupted.filter { record ->
        (query.isEmpty() || record.name.lowercase().contains(query)) &&
            (state.filter != DownloadsFilter.LOCAL) &&
            state.downloads.none { it.filename == record.id }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BackTopBar(
                title = stringResource(R.string.downloads_title),
                onBack = onBack,
            )
        }

        item {
            SectionCard(title = stringResource(R.string.downloads_storage_title)) {
                KeyValueRow(
                    stringResource(R.string.downloads_storage_total),
                    formatSize(state.totalBytes),
                )
                KeyValueRow(
                    stringResource(R.string.downloads_storage_items),
                    state.models.size.toString(),
                )
                KeyValueRow(
                    stringResource(R.string.downloads_storage_free),
                    formatSize(state.freeBytes),
                )
                Text(
                    text = stringResource(R.string.downloads_engines_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::setSearchQuery,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.downloads_search_hint)) },
                singleLine = true,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                DownloadsFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.filter == filter,
                        onClick = { viewModel.setFilter(filter) },
                        label = { Text(filterLabel(filter)) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = {
                    viewModel.refresh()
                }) { Text(stringResource(R.string.common_refresh)) }
            }
        }

        if (shownDownloads.isNotEmpty()) {
            items(shownDownloads, key = { it.filename }) { download ->
                DownloadInventoryRow(
                    download = download,
                    onCancel = { viewModel.cancelDownload(download.filename) },
                    onRetry = { viewModel.retryDownload(download.filename) },
                    onResume = { viewModel.resumeDownload(download.filename) },
                )
            }
            item {
                TextButton(onClick = viewModel::clearFinishedDownloads) {
                    Text(stringResource(R.string.models_downloads_clear))
                }
            }
        }

        if (shownInterrupted.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.download_interrupted_title),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            items(shownInterrupted, key = { it.id }) { record ->
                InterruptedRow(
                    record = record,
                    onResume = { viewModel.resumeDownload(record.id) },
                )
            }
        }

        if (shownModels.isNotEmpty()) {
            items(shownModels, key = { it.path }) { model ->
                val downloading = viewModel.isDownloading(model.name)
                ModelInventoryRow(
                    model = model,
                    downloading = downloading,
                    loading = loadingPath == model.path,
                    onLoad = {
                        loadingPath = model.path
                        viewModel.loadModel(model.path) { ok ->
                            loadingPath = null
                            if (ok) onNavigateChat()
                        }
                    },
                    onCopyId = {
                        clipboard.setText(AnnotatedString(model.name))
                        Toast.makeText(
                            context,
                            R.string.common_copied,
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    onDelete = { deleteModel = model },
                )
            }
        }

        if (shownModels.isEmpty() && shownDownloads.isEmpty() && shownInterrupted.isEmpty()) {
            item {
                EmptyHint(
                    if (query.isNotEmpty()) stringResource(R.string.downloads_no_match)
                    else stringResource(R.string.downloads_empty),
                )
            }
        }
    }

    deleteModel?.let { model ->
        AlertDialog(
            onDismissRequest = { deleteModel = null },
            title = { Text(stringResource(R.string.downloads_remove_title, model.name)) },
            text = { Text(stringResource(R.string.downloads_remove_body)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteModel(model)
                    deleteModel = null
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteModel = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    state.message?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::clearMessage,
            title = { Text(stringResource(R.string.common_notice)) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::clearMessage) {
                    Text(stringResource(R.string.common_ok))
                }
            },
        )
    }
}

@Composable
private fun filterLabel(filter: DownloadsFilter): String = when (filter) {
    DownloadsFilter.ALL -> stringResource(R.string.downloads_filter_all)
    DownloadsFilter.LOCAL -> stringResource(R.string.downloads_filter_local)
    DownloadsFilter.ACTIVE -> stringResource(R.string.downloads_filter_active)
}

@Composable
private fun DownloadInventoryRow(
    download: DownloadController.DownloadState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onResume: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            text = download.filename,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val statusText = when (download.status) {
            DownloadController.Status.QUEUED -> stringResource(R.string.models_dl_queued)
            DownloadController.Status.RUNNING -> download.progress?.let {
                stringResource(R.string.models_dl_progress, (it * 100).toInt())
            } ?: stringResource(R.string.models_dl_running)
            DownloadController.Status.IMPORTING -> stringResource(R.string.models_dl_importing)
            DownloadController.Status.DONE -> stringResource(R.string.models_dl_done)
            DownloadController.Status.FAILED -> download.message
                ?: stringResource(R.string.models_dl_failed)
            DownloadController.Status.PAUSED -> download.message
                ?: stringResource(R.string.download_paused)
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        download.progress?.let { progress ->
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (download.status == DownloadController.Status.RUNNING ||
                download.status == DownloadController.Status.QUEUED
            ) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.models_dl_cancel)) }
            }
            if (download.status == DownloadController.Status.FAILED) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.models_dl_retry)) }
            }
            if (download.status == DownloadController.Status.PAUSED) {
                TextButton(onClick = onResume) { Text(stringResource(R.string.download_resume)) }
            }
        }
    }
}

/**
 * An interrupted download restored from disk (no live state row yet —
 * e.g. after an app restart). Shows the kept progress and resumes
 * from the saved plan; never auto-starts.
 */
@Composable
private fun InterruptedRow(
    record: InterruptedDownload,
    onResume: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            text = record.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(
                R.string.models_dl_progress,
                (record.progress * 100).toInt(),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(
            progress = { record.progress },
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onResume) { Text(stringResource(R.string.download_resume)) }
        }
    }
}

@Composable
private fun ModelInventoryRow(
    model: ModelFile,
    downloading: Boolean,
    loading: Boolean,
    onLoad: () -> Unit,
    onCopyId: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            text = model.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = formatSize(model.sizeBytes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (downloading) {
            Text(
                text = stringResource(R.string.downloads_blocked),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.padding(8.dp))
            } else {
                VibePrimaryButton(onClick = onLoad) { Text(stringResource(R.string.models_load)) }
            }
            TextButton(onClick = onCopyId) { Text(stringResource(R.string.downloads_copy_id)) }
            TextButton(onClick = onDelete, enabled = !downloading) {
                Text(stringResource(R.string.common_delete))
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.2f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.0f MB".format(bytes / 1_048_576.0)
    bytes >= 1_024L -> "%.0f KB".format(bytes / 1_024.0)
    else -> "$bytes B"
}
