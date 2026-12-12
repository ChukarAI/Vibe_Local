package com.vibelocal.app.ui.hub

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.core.ModelFile
import com.vibelocal.app.data.DataDirManager
import com.vibelocal.app.data.DownloadController
import com.vibelocal.app.data.HfFile
import com.vibelocal.app.data.HfModel
import com.vibelocal.app.data.HfSort
import com.vibelocal.app.core.makerFromModelName
import com.vibelocal.app.ui.common.ChipLabel
import com.vibelocal.app.ui.common.MakerIcon
import com.vibelocal.app.ui.common.VibeDropdownMenu
import com.vibelocal.app.ui.common.EmptyHint
import com.vibelocal.app.ui.common.ExternalLinkRow
import com.vibelocal.app.ui.common.BackTopBar
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.ui.onboarding.MOBILE_CATALOG_ANDROID
import com.vibelocal.app.ui.onboarding.MobileCatalogEntry
import com.vibelocal.app.ui.theme.statusWarningColor
import com.vibelocal.app.ui.theme.vibeSwitchColors

/**
 * Hub (parity spec §2.3, routes `/hub/` + `/hub/$modelId`): the curated
 * mobile catalog FIRST (the 17 Android entries from the reference's
 * published `models/mobile.json`), with Hugging Face search as a
 * secondary "Search more on Hugging Face" section — never the other way
 * round. Below the catalog: models already on this device, downloads in
 * progress, the HF browser, and local import / remote server (Vibe Local
 * extras, kept inside Hub as clearly-marked local sections).
 *
 * Vision files (mmproj) are listed separately in the model detail:
 * "Download with vision" fetches the GGUF and its mmproj together,
 * "Download text only" fetches just the GGUF.
 *
 * Model detail is an INLINE EXPANSION in the Hub list, not a sheet and
 * not a full screen — that is the reference's actual flow, read from the
 * clone at HEAD `2c4f6d2` (Wave E): `/hub/$modelId` is only a legacy
 * redirect (`web-app/src/routes/hub/$modelId.tsx`, whole file) to
 * `/hub/?model=…`, and the selected row expands in place
 * (`web-app/src/containers/hub/LocalModelTable.tsx:418-452`: the
 * selected row renders `<tr className="local-model-expanded">` holding
 * `<ModelDetailPanel … onCollapse={() => onSelect(null)} />`;
 * `web-app/src/containers/hub/ModelDetailPanel.tsx:231`,
 * `data-testid="model-detail-panel"`). The `$modelId.tsx` comment
 * calling it a "right-hand panel" is stale — the code expands the row.
 * Wave C's AlertDialog sheets were therefore a deviation, not an
 * equivalent: a modal dialog hides the list, cramps the quant list and
 * has no inline progress. Spec §1 route 7 says "NEW screen", but the
 * reference has no separate detail screen at all, and on a 390px phone
 * the in-list expansion is the direct translation of the reference's
 * phone behaviour (the same web bundle renders the same expanded row
 * on mobile — no mobile-specific sheet/full-screen branch exists in
 * `LocalModelTable.tsx`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubScreen(
    onNavigateChat: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ModelsViewModel = viewModel(factory = ModelsViewModel.Factory),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showRemoteSheet by remember { mutableStateOf(false) }
    var inspectModel by remember { mutableStateOf<ModelFile?>(null) }
    var deleteModel by remember { mutableStateOf<ModelFile?>(null) }
    var loadingPath by remember { mutableStateOf<String?>(null) }
    // The catalog entry whose detail is expanded inline below its row
    // (null = none). See the file KDoc: the reference expands the row in
    // place; there is no detail sheet and no detail screen.
    var expandedCatalogId by remember { mutableStateOf<String?>(null) }

    val pickLocal = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) viewModel.importLocal(uri) { }
    }

    // Folder picker: the picked folder IS the models folder (SD card,
    // USB flash drive, or any folder the user chooses).
    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.useModelsFolder(uri)
    }

    // "Load a model from a file…": direct load from a plain path when
    // one exists, copy-then-load otherwise (see ModelsViewModel).
    val loadFromFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.loadFromFile(uri) { ok ->
                if (ok) onNavigateChat()
            }
        }
    }

    // Re-resolve the folder (and the list) when returning to the app —
    // the user may just have granted all-files access in system
    // Settings, or plugged a drive back in, and the card must say so
    // without waiting for a manual Refresh.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshModels()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Curated catalog, locally filtered: the query matches name or
    // description, and the fit switch hides entries that need more RAM
    // than the phone has free. Recommended (onboarding-default) entries
    // sort first.
    val catalogQuery = state.catalogQuery.trim().lowercase()
    val catalog = MOBILE_CATALOG_ANDROID.filter { entry ->
        (catalogQuery.isEmpty() ||
            entry.name.lowercase().contains(catalogQuery) ||
            entry.description.lowercase().contains(catalogQuery)) &&
            (!state.catalogFitOnly || viewModel.entryFits(entry))
    }.sortedByDescending { it.isOnboarding }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BackTopBar(
                title = stringResource(R.string.hub_title),
                onBack = onBack,
            )
            Text(
                text = stringResource(R.string.hub_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        item {
            ModelsFolderCard(
                folderInfo = state.folderInfo,
                onChange = { pickFolder.launch(null) },
                onAllowAccess = { openAllFilesSettings(context) },
                onUseDefault = viewModel::clearModelsFolder,
            )
        }

        item {
            SectionCard(title = stringResource(R.string.hub_catalog_title)) {
                OutlinedTextField(
                    value = state.catalogQuery,
                    onValueChange = viewModel::setCatalogQuery,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.hub_search_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.hub_fit_only),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.catalogFitOnly,
                        onCheckedChange = viewModel::setCatalogFitOnly,
                        colors = vibeSwitchColors(),
                    )
                }
                Text(
                    text = stringResource(
                        R.string.hub_fit_ram,
                        state.freeRamMb,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (catalog.isEmpty()) {
                    // The reference's own wording when the fit filter
                    // hides everything (spec §2.3); the generic line
                    // stays for an actual search with no matches.
                    EmptyHint(
                        stringResource(
                            if (state.catalogFitOnly && catalogQuery.isEmpty()) {
                                R.string.hub_no_fit_all
                            } else {
                                R.string.hub_no_match
                            },
                        ),
                    )
                }
            }
        }

        items(catalog, key = { it.id }) { entry ->
            val downloaded = state.models.any { it.name == entry.filename }
            Column {
                CatalogRow(
                    entry = entry,
                    downloaded = downloaded,
                    fits = viewModel.entryFits(entry),
                    expanded = expandedCatalogId == entry.id,
                    onToggleDetail = {
                        expandedCatalogId = if (expandedCatalogId == entry.id) null else entry.id
                    },
                    onLoad = {
                        val path = state.models.firstOrNull { it.name == entry.filename }?.path
                        if (path != null) {
                            loadingPath = path
                            viewModel.loadModel(path) { ok ->
                                loadingPath = null
                                if (ok) onNavigateChat()
                            }
                        }
                    },
                )
                // Inline detail, directly below its row — the reference's
                // expanded-row flow (see the file KDoc).
                if (expandedCatalogId == entry.id) {
                    CatalogDetailCard(
                        entry = entry,
                        downloaded = downloaded,
                        fits = viewModel.entryFits(entry),
                        freeRamMb = state.freeRamMb,
                        onDownload = { withVision -> viewModel.downloadCatalogEntry(entry, withVision) },
                        onCollapse = { expandedCatalogId = null },
                    )
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.models_ready_title)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = {
                        viewModel.refreshModels()
                        viewModel.refreshFreeRam()
                    }) {
                        Text(stringResource(R.string.common_refresh))
                    }
                }
                if (state.folderInfo?.state == DataDirManager.ModelsFolderState.UNAVAILABLE) {
                    // Never show another folder's models — or an empty
                    // list with no reason — when the saved folder is
                    // gone. The folder card above carries the fix.
                    Text(
                        text = stringResource(R.string.models_folder_unavailable_body),
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (state.models.isEmpty()) {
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
                            onResume = { viewModel.resumeDownload(download.filename) },
                        )
                    }
                    TextButton(onClick = viewModel::clearFinishedDownloads) {
                        Text(stringResource(R.string.models_downloads_clear))
                    }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.hub_hf_title)) {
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
                        VibeDropdownMenu(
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
                    SearchRow(
                        model = model,
                        expanded = state.detailRepoId == model.id,
                        onToggleDetail = {
                            if (state.detailRepoId == model.id) viewModel.closeDetail()
                            else viewModel.openDetail(model.id)
                        },
                    )
                    // Inline detail, directly below its row — the
                    // reference's expanded-row flow (see the file KDoc).
                    if (state.detailRepoId == model.id) {
                        ModelDetailCard(
                            repoId = model.id,
                            files = state.detailFiles,
                            loading = state.detailLoading,
                            error = state.detailError,
                            needsToken = state.detailNeedsToken,
                            onDownload = { file -> viewModel.downloadFile(model.id, file) },
                            onDownloadWithVision = { file, mmproj ->
                                viewModel.downloadFile(model.id, file)
                                if (mmproj != null) viewModel.downloadFile(model.id, mmproj)
                            },
                            onCollapse = viewModel::closeDetail,
                        )
                    }
                }
            }
        }

        item {
            SectionCard(title = stringResource(R.string.models_add_title)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { pickLocal.launch("*/*") }) {
                        Text(stringResource(R.string.models_add_local))
                    }
                    FilledTonalButton(onClick = { showRemoteSheet = true }) {
                        Text(stringResource(R.string.models_add_remote))
                    }
                    FilledTonalButton(onClick = { loadFromFile.launch(arrayOf("*/*")) }) {
                        Text(stringResource(R.string.models_load_from_file))
                    }
                }
                // Direct USB/SD load or copy-then-load, in progress:
                // the message always says which it is, and a copy
                // shows real progress instead of a silent wait.
                state.fileLoadMessage?.let { message ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        if (state.fileLoadProgress == null) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        }
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    state.fileLoadProgress?.let { progress ->
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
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

/**
 * The models folder card, at the top of the Models screen: where the
 * models live, whether that folder is usable, and how to change it.
 *
 * States, always stated honestly:
 *  - IN_USE: the path, nothing more to explain.
 *  - PERMISSION_NEEDED: the default shared folder wants all-files
 *    access; until it is granted the app-private folder is in use
 *    (shown, not hidden).
 *  - UNAVAILABLE: the saved folder is gone (drive unplugged) — the
 *    saved folder is kept, so replugging restores it.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ModelsFolderCard(
    folderInfo: DataDirManager.ModelsFolderInfo?,
    onChange: () -> Unit,
    onAllowAccess: () -> Unit,
    onUseDefault: () -> Unit,
) {
    val info = folderInfo ?: return
    SectionCard(
        title = stringResource(R.string.models_folder_title),
        iconRes = R.drawable.ic_keyline_folder,
    ) {
        Text(
            text = info.displayPath,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val statusRes = when (info.state) {
            DataDirManager.ModelsFolderState.IN_USE -> R.string.models_folder_in_use
            DataDirManager.ModelsFolderState.PERMISSION_NEEDED -> R.string.models_folder_permission_needed
            DataDirManager.ModelsFolderState.UNAVAILABLE -> R.string.models_folder_unavailable
        }
        val statusColor = when (info.state) {
            DataDirManager.ModelsFolderState.IN_USE -> MaterialTheme.colorScheme.primary
            DataDirManager.ModelsFolderState.PERMISSION_NEEDED -> statusWarningColor()
            DataDirManager.ModelsFolderState.UNAVAILABLE -> MaterialTheme.colorScheme.error
        }
        Text(
            text = stringResource(statusRes),
            style = MaterialTheme.typography.bodySmall,
            color = statusColor,
        )
        when (info.state) {
            DataDirManager.ModelsFolderState.PERMISSION_NEEDED -> {
                Text(
                    text = stringResource(R.string.models_folder_permission_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.models_folder_private_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DataDirManager.ModelsFolderState.UNAVAILABLE -> {
                Text(
                    text = stringResource(R.string.models_folder_unavailable_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            DataDirManager.ModelsFolderState.IN_USE -> Unit
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onChange) {
                Text(stringResource(R.string.models_folder_change))
            }
            if (info.state == DataDirManager.ModelsFolderState.PERMISSION_NEEDED) {
                Button(onClick = onAllowAccess) {
                    Text(stringResource(R.string.models_folder_allow))
                }
            }
            if (info.kind == DataDirManager.ModelsFolderKind.CUSTOM) {
                TextButton(onClick = onUseDefault) {
                    Text(stringResource(R.string.models_folder_use_default))
                }
            }
        }
        Text(
            text = stringResource(R.string.models_folder_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.models_folder_categories),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Opens system Settings at this app's all-files-access page. */
private fun openAllFilesSettings(context: Context) {
    val specific = Intent(
        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    )
    val opened = runCatching { context.startActivity(specific) }.isSuccess
    if (!opened) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }
}

@Composable
private fun sortLabel(sort: HfSort): String = when (sort) {
    HfSort.DOWNLOADS -> stringResource(R.string.models_sort_downloads)
    HfSort.LIKES -> stringResource(R.string.models_sort_likes)
    HfSort.LAST_MODIFIED -> stringResource(R.string.models_sort_recent)
    HfSort.NEWEST -> stringResource(R.string.models_sort_newest)
}

/** One curated-catalog row: name, what it is good for, size + badges. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun CatalogRow(
    entry: MobileCatalogEntry,
    downloaded: Boolean,
    fits: Boolean,
    expanded: Boolean,
    onToggleDetail: () -> Unit,
    onLoad: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            makerFromModelName(entry.name)?.let { m ->
                MakerIcon(maker = m, size = 22.dp)
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!fits) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_triangle_alert),
                    contentDescription = stringResource(R.string.hub_no_fit),
                    tint = statusWarningColor(),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Text(
            text = entry.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            ChipLabel(formatSize(entry.totalSizeBytes))
            if (entry.isOnboarding) ChipLabel(stringResource(R.string.hub_recommended_badge))
            if (downloaded) ChipLabel(stringResource(R.string.common_downloaded))
            entry.badges.forEach { ChipLabel(it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (downloaded) {
                Button(onClick = onLoad) { Text(stringResource(R.string.models_load)) }
            }
            TextButton(onClick = onToggleDetail) {
                Text(
                    if (expanded) stringResource(R.string.common_close)
                    else stringResource(R.string.hub_detail),
                )
            }
        }
    }
}

/** Catalog model detail, expanded inline below its row (see the file KDoc). */
@Composable
private fun CatalogDetailCard(
    entry: MobileCatalogEntry,
    downloaded: Boolean,
    fits: Boolean,
    freeRamMb: Long,
    onDownload: (Boolean) -> Unit,
    onCollapse: () -> Unit,
) {
    val context = LocalContext.current
    SectionCard(title = entry.name) {
        Text(entry.description)
        Text(
            text = stringResource(R.string.onboarding_download_size, formatSize(entry.sizeBytes)),
            style = MaterialTheme.typography.bodySmall,
        )
        entry.mmprojSizeBytes?.let {
            Text(
                text = stringResource(R.string.hub_mmproj_size, formatSize(it)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(
                R.string.hub_ram_needed,
                entry.toCandidate().estRamMb,
                freeRamMb,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!fits) {
            Text(
                text = stringResource(R.string.hub_no_fit_body),
                color = statusWarningColor(),
            )
        }
        if (downloaded) {
            Text(
                text = stringResource(R.string.common_downloaded),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (!downloaded) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (fits) {
                    Button(onClick = { onDownload(false) }) {
                        Text(stringResource(R.string.models_dl_text_only))
                    }
                    if (entry.mmprojId != null) {
                        FilledTonalButton(onClick = { onDownload(true) }) {
                            Text(stringResource(R.string.models_dl_with_vision))
                        }
                    }
                } else {
                    Button(onClick = { onDownload(false) }) {
                        Text(stringResource(R.string.hub_download_anyway))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExternalLinkRow(
                label = stringResource(R.string.hub_view_hf),
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://huggingface.co/${entry.repo}"),
                    )
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCollapse) { Text(stringResource(R.string.common_close)) }
        }
    }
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
                CircularProgressIndicator(modifier = Modifier.padding(8.dp))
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
    onResume: () -> Unit,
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

@Composable
private fun SearchRow(
    model: HfModel,
    expanded: Boolean,
    onToggleDetail: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        TextButton(onClick = onToggleDetail, modifier = Modifier.fillMaxWidth()) {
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onToggleDetail) {
                Text(
                    if (expanded) stringResource(R.string.common_close)
                    else stringResource(R.string.hub_detail),
                )
            }
        }
    }
}

/** HF model detail, expanded inline below its row (see the file KDoc). */
@Composable
private fun ModelDetailCard(
    repoId: String,
    files: List<HfFile>,
    loading: Boolean,
    error: String?,
    needsToken: Boolean,
    onDownload: (HfFile) -> Unit,
    onDownloadWithVision: (HfFile, HfFile?) -> Unit,
    onCollapse: () -> Unit,
) {
    val gguf = files.filter { it.isGguf && !it.isMmproj }
    val mmproj = files.filter { it.isMmproj }
    SectionCard(title = repoId) {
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
                            FilledTonalButton(onClick = {
                                onDownloadWithVision(file, mmproj.first())
                            }) {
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onCollapse) { Text(stringResource(R.string.common_close)) }
        }
    }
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
