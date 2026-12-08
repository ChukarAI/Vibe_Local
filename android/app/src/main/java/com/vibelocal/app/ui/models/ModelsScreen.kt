package com.vibelocal.app.ui.models

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.ui.theme.statusWarningColor
import com.vibelocal.app.core.ModelFile
import com.vibelocal.app.data.DownloadController
import com.vibelocal.app.data.HfFile
import com.vibelocal.app.data.HfModel
import com.vibelocal.app.data.HfSort
import com.vibelocal.app.ui.models.ImportChoice
import androidx.compose.material3.MaterialTheme
import com.vibelocal.app.ui.common.SectionCard


/**
 * Models: what is already on the device ("Ready to Use"), downloads in
 * progress, a Hugging Face browser (search + per-model GGUF file list with
 * quant picker), "Add local model" via the file picker, and the remote
 * model server (single host — see Settings for the same field).
 *
 * Vision files (mmproj) are listed separately in the model detail sheet:
 * "Download with vision" fetches the GGUF and its mmproj together,
 * "Download text only" fetches just the GGUF.
 */
@Composable
fun ModelsScreen(
    onNavigateChat: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ModelsViewModel = viewModel(factory = ModelsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showRemoteSheet by remember { mutableStateOf(false) }
    var inspectModel by remember { mutableStateOf<ModelFile?>(null) }
    var deleteModel by remember { mutableStateOf<ModelFile?>(null) }
    var loadingPath by remember { mutableStateOf<String?>(null) }

    val pickLocal = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) viewModel.importLocal(uri) { }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.models_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        item {
            SectionCard(title = stringResource(R.string.models_ready_title)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = viewModel::refreshModels) {
                        Text(stringResource(R.string.common_refresh))
                    }
                }
                if (state.models.isEmpty()) {
                    Text(stringResource(R.string.models_ready_empty))
                } else {
                    state.models.forEach { model ->
                        ReadyRow(
                            model = model,
                            loading = loadingPath == model.path,
                            onLoad = {
                                loadingPath = model.path
                                viewModel.loadModel(model.path) { ok ->
                                    loadingPath = null
                                    if (ok) onNavigateChat()
                                }
                            },
                            onInspect = {
                                inspectModel = model
                                viewModel.inspect(model.path)
                            },
                            onDelete = { deleteModel = model },
                        )
                    }
                }
            }
        }

        if (state.downloads.isNotEmpty()) {
            item {
                SectionCard(title = stringResource(R.string.models_downloads_title)) {
                    state.downloads.forEach { download ->
                        DownloadRow(
                            download = download,
                            onCancel = { viewModel.cancelDownload(download.filename) },
                            onRetry = { viewModel.retryDownload(download.filename) },
                        )
                    }
                    TextButton(onClick = viewModel::clearFinishedDownloads) {
                        Text(stringResource(R.string.models_downloads_clear))
                    }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.models_search_title)) {
                var sortExpanded by remember { mutableStateOf(false) }
                // The query lives in the ViewModel, not in a local remember:
                // this card is a LazyColumn item, so local state would be
                // lost when it scrolls off-screen and typed text would
                // vanish before Search is pressed.
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.models_search_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.search() }),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Box {
                        TextButton(onClick = { sortExpanded = true }) {
                            Text(
                                stringResource(
                                    R.string.models_sort_label,
                                    sortLabel(state.searchSort),
                                ),
                            )
                        }
                        DropdownMenu(
                            expanded = sortExpanded,
                            onDismissRequest = { sortExpanded = false },
                        ) {
                            HfSort.entries.forEach { sort ->
                                DropdownMenuItem(
                                    text = { Text(sortLabel(sort)) },
                                    onClick = {
                                        sortExpanded = false
                                        viewModel.setSearchSort(sort)
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { viewModel.search() }) { Text(stringResource(R.string.models_search_go)) }
                }
                if (state.searching) {
                    CircularProgressIndicator(modifier = Modifier.padding(top = 8.dp))
                }
                if (state.searchNeedsToken) {
                    Text(
                        text = stringResource(R.string.models_search_needs_token),
                        color = statusWarningColor(),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                state.searchError?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                state.searchResults.forEach { model ->
                    SearchRow(model = model, onOpen = { viewModel.openDetail(model.id) })
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.models_add_title)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { pickLocal.launch("*/*") }) {
                        Text(stringResource(R.string.models_add_local))
                    }
                    FilledTonalButton(onClick = { showRemoteSheet = true }) {
                        Text(stringResource(R.string.models_add_remote))
                    }
                }
                Text(
                    text = stringResource(R.string.models_add_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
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

    // A picked file that collides with an existing model: ask instead of
    // silently overwriting it.
    state.importConflict?.let { conflict ->
        AlertDialog(
            onDismissRequest = { viewModel.resolveImportConflict(ImportChoice.CANCEL) {} },
            title = { Text(stringResource(R.string.models_import_exists_title)) },
            text = { Text(stringResource(R.string.models_import_exists_body, conflict.filename)) },
            confirmButton = {
                TextButton(onClick = { viewModel.resolveImportConflict(ImportChoice.REPLACE) {} }) {
                    Text(stringResource(R.string.models_import_replace))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { viewModel.resolveImportConflict(ImportChoice.KEEP_BOTH) {} }) {
                        Text(stringResource(R.string.models_import_keep_both))
                    }
                    TextButton(onClick = { viewModel.resolveImportConflict(ImportChoice.CANCEL) {} }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
            },
        )
    }

    if (state.detailRepoId != null) {
        ModelDetailSheet(
            repoId = state.detailRepoId!!,
            files = state.detailFiles,
            loading = state.detailLoading,
            error = state.detailError,
            needsToken = state.detailNeedsToken,
            onDownload = { file -> viewModel.downloadFile(state.detailRepoId!!, file) },
            onDownloadWithVision = { file ->
                viewModel.downloadFile(state.detailRepoId!!, file)
                state.detailFiles.firstOrNull { it.isMmproj }?.let { mmproj ->
                    viewModel.downloadFile(state.detailRepoId!!, mmproj)
                }
            },
            onDismiss = viewModel::closeDetail,
        )
    }

    if (showRemoteSheet) {
        RemoteServerDialog(
            initialUrl = state.remoteHost,
            initialToken = state.remoteToken,
            onSave = { url, apiKey ->
                if (viewModel.setRemoteHost(url, apiKey)) showRemoteSheet = false
            },
            onDismiss = { showRemoteSheet = false },
        )
    }

    inspectModel?.let { model ->
        AlertDialog(
            onDismissRequest = {
                inspectModel = null
                viewModel.clearInspect()
            },
            title = { Text(model.name) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    when {
                        state.inspectJson != null -> Text(state.inspectJson!!)
                        state.inspectError != null -> Text(state.inspectError!!)
                        else -> CircularProgressIndicator()
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    inspectModel = null
                    viewModel.clearInspect()
                }) { Text(stringResource(R.string.common_close)) }
            },
        )
    }

    deleteModel?.let { model ->
        AlertDialog(
            onDismissRequest = { deleteModel = null },
            title = { Text(stringResource(R.string.models_delete_title)) },
            text = { Text(stringResource(R.string.models_delete_body, model.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteModel(model)
                    deleteModel = null
                }) { Text(stringResource(R.string.models_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteModel = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun sortLabel(sort: HfSort): String = when (sort) {
    HfSort.DOWNLOADS -> stringResource(R.string.models_sort_downloads)
    HfSort.LIKES -> stringResource(R.string.models_sort_likes)
    HfSort.LAST_MODIFIED -> stringResource(R.string.models_sort_recent)
}

@Composable
private fun ReadyRow(
    model: ModelFile,
    loading: Boolean,
    onLoad: () -> Unit,
    onInspect: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(model.name)
        Text(
            text = formatSize(model.sizeBytes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (loading) {
                CircularProgressIndicator(modifier = androidx.compose.ui.Modifier.padding(8.dp))
            } else {
                Button(onClick = onLoad) { Text(stringResource(R.string.models_load)) }
            }
            TextButton(onClick = onInspect) { Text(stringResource(R.string.models_inspect)) }
            TextButton(onClick = onDelete) { Text(stringResource(R.string.models_delete)) }
        }
    }
}

@Composable
private fun DownloadRow(
    download: DownloadController.DownloadState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(download.filename)
        val statusText = when (download.status) {
            DownloadController.Status.QUEUED -> stringResource(R.string.models_dl_queued)
            DownloadController.Status.RUNNING -> download.progress?.let {
                stringResource(R.string.models_dl_progress, (it * 100).toInt())
            } ?: stringResource(R.string.models_dl_running)
            DownloadController.Status.IMPORTING -> stringResource(R.string.models_dl_importing)
            DownloadController.Status.DONE -> stringResource(R.string.models_dl_done)
            DownloadController.Status.FAILED -> download.message
                ?: stringResource(R.string.models_dl_failed)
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
        }
    }
}

@Composable
private fun SearchRow(model: HfModel, onOpen: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        TextButton(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
            Text(model.id, modifier = Modifier.fillMaxWidth())
        }
        Text(
            text = stringResource(
                R.string.models_search_meta,
                model.downloads,
                model.likes,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ModelDetailSheet(
    repoId: String,
    files: List<HfFile>,
    loading: Boolean,
    error: String?,
    needsToken: Boolean,
    onDownload: (HfFile) -> Unit,
    onDownloadWithVision: (HfFile) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(repoId) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (loading) {
                    CircularProgressIndicator()
                }
                if (needsToken) {
                    Text(
                        text = stringResource(R.string.models_detail_needs_token),
                        color = statusWarningColor(),
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                val gguf = files.filter { it.isGguf && !it.isMmproj }
                val mmproj = files.filter { it.isMmproj }
                if (gguf.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.models_detail_gguf),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    gguf.forEach { file ->
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(file.filename)
                            Text(
                                text = file.sizeBytes?.let { formatSize(it) } ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { onDownload(file) }) {
                                    Text(stringResource(R.string.models_dl_text_only))
                                }
                                if (mmproj.isNotEmpty()) {
                                    FilledTonalButton(onClick = { onDownloadWithVision(file) }) {
                                        Text(stringResource(R.string.models_dl_with_vision))
                                    }
                                }
                            }
                        }
                    }
                }
                if (mmproj.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.models_detail_mmproj),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    mmproj.forEach { file ->
                        Text(file.filename, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!loading && gguf.isEmpty() && error == null) {
                    Text(stringResource(R.string.models_detail_no_gguf))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
        },
    )
}

@Composable
private fun RemoteServerDialog(
    initialUrl: String,
    initialToken: String,
    onSave: (String, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var url by remember { mutableStateOf(initialUrl) }
    // Prefilled from the stored token: the field used to start empty, so
    // saving after editing only the URL silently wiped the stored token.
    var apiKey by remember { mutableStateOf(initialToken) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.models_remote_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.models_remote_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.models_remote_url)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(stringResource(R.string.models_remote_key)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(url, apiKey.ifBlank { null }) }) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.2f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.0f MB".format(bytes / 1_048_576.0)
    bytes >= 1_024L -> "%.0f KB".format(bytes / 1_024.0)
    else -> "$bytes B"
}
