package com.vibelocal.app.ui.hub

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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
import com.vibelocal.app.ui.common.EaseOutQuint
import com.vibelocal.app.ui.common.liquidMetalRing
import com.vibelocal.app.ui.common.HoldToConfirmButton
import com.vibelocal.app.ui.common.MakerDisc
import com.vibelocal.app.ui.common.SwapText
import com.vibelocal.app.ui.common.rememberReducedMotion
import com.vibelocal.app.ui.common.VibeDropdownMenu
import com.vibelocal.app.ui.common.EmptyHint
import com.vibelocal.app.ui.common.ExternalLinkRow
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.ui.onboarding.MOBILE_CATALOG_ANDROID
import com.vibelocal.app.ui.onboarding.MobileCatalogEntry
import com.vibelocal.app.ui.theme.VibeSpacing
import com.vibelocal.app.ui.theme.hairlineColor
import com.vibelocal.app.ui.theme.kimiMutedTextColor
import com.vibelocal.app.ui.theme.kimiSoftShadow
import com.vibelocal.app.ui.theme.kimiSoftSurfaceColor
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
            entry.description.lowercase().contains(catalogQuery) ||
            entry.filename.lowercase().contains(catalogQuery) ||
            "gguf".contains(catalogQuery)) &&
            (!state.catalogFitOnly || viewModel.entryFits(entry))
    }.sortedByDescending { it.isOnboarding }

    // Models page (user, 2026-12-12: "make our Models page like
    // this" — reference 1000057959_11_1w8f.png): back arrow, big
    // Models title, + top-right; Catalog / Installed / Remote
    // segmented control; search; tag chips; model cards.
    // Honest tab mapping to what exists: Catalog = the curated
    // mobile catalog; Installed = the on-device models folder +
    // downloads; Remote = Hugging Face search + the remote-server
    // config (there is no remote model list surface to show).
    var tab by remember { mutableStateOf(ModelsTab.CATALOG) }
    var addMenu by remember { mutableStateOf(false) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var installedQuery by remember { mutableStateOf("") }

    // Tag chips only for badges the catalog actually carries
    // (vision, thinking, fast, everyday, agentic, multilingual,
    // efficient, MTP, Q4_K_M) — no invented "Uncensored" tag.
    val catalogTags = remember {
        MOBILE_CATALOG_ANDROID.flatMap { it.badges }
            .groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }
    }
    val visibleCatalog = catalog.filter { entry ->
        tagFilter == null || tagFilter in entry.badges
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(VibeSpacing.sectionGap),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_arrow_left),
                    contentDescription = stringResource(R.string.common_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .size(26.dp)
                        .clickable(onClick = onBack),
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = stringResource(R.string.drawer_models),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Normal,
                        fontSize = 24.sp,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Box {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_plus),
                        contentDescription = stringResource(R.string.models_add_model),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(26.dp)
                            .clickable { addMenu = true },
                    )
                    VibeDropdownMenu(
                        expanded = addMenu,
                        onDismissRequest = { addMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.models_add_local)) },
                            onClick = {
                                addMenu = false
                                pickLocal.launch("*/*")
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.models_load_from_file)) },
                            onClick = {
                                addMenu = false
                                loadFromFile.launch(arrayOf("*/*"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.models_add_remote)) },
                            onClick = {
                                addMenu = false
                                showRemoteSheet = true
                            },
                        )
                    }
                }
            }
        }

        item {
            ModelsSegmented(tab = tab, onTab = { tab = it })
        }

        if (tab != ModelsTab.REMOTE) {
            item {
                ModelsSearchField(
                    value = if (tab == ModelsTab.CATALOG) state.catalogQuery else installedQuery,
                    onValueChange = {
                        if (tab == ModelsTab.CATALOG) viewModel.setCatalogQuery(it)
                        else installedQuery = it
                    },
                )
            }
        }

        when (tab) {
            ModelsTab.CATALOG -> {
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        catalogTags.forEach { (tag, count) ->
                            TagChip(
                                label = "$tag · $count",
                                selected = tagFilter == tag,
                                onClick = {
                                    tagFilter = if (tagFilter == tag) null else tag
                                },
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.hub_fit_only),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.hub_fit_ram, state.freeRamMb),
                            style = MaterialTheme.typography.bodySmall,
                            color = kimiMutedTextColor(),
                        )
                        Switch(
                            checked = state.catalogFitOnly,
                            onCheckedChange = viewModel::setCatalogFitOnly,
                            colors = vibeSwitchColors(),
                        )
                    }
                }
                item {
                    Text(
                        text = stringResource(R.string.models_popular),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                        color = kimiMutedTextColor(),
                    )
                }
                if (visibleCatalog.isEmpty()) {
                    item {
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
                items(visibleCatalog, key = { it.id }) { entry ->
                    val downloaded = state.models.any { it.name == entry.filename }
                    val download = state.downloads.firstOrNull {
                        it.filename == entry.filename
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CatalogCard(
                            entry = entry,
                            downloaded = downloaded,
                            download = download,
                            freeRamMb = state.freeRamMb,
                            expanded = expandedCatalogId == entry.id,
                            onToggleDetail = {
                                expandedCatalogId =
                                    if (expandedCatalogId == entry.id) null else entry.id
                            },
                            onDownload = {
                                viewModel.downloadCatalogEntry(
                                    entry,
                                    withVision = entry.mmprojId != null,
                                )
                            },
                            onLoad = {
                                val path = state.models
                                    .firstOrNull { it.name == entry.filename }?.path
                                if (path != null) {
                                    loadingPath = path
                                    viewModel.loadModel(path) { ok ->
                                        loadingPath = null
                                        if (ok) onNavigateChat()
                                    }
                                }
                            },
                            onCancelDownload = {
                                viewModel.cancelDownload(entry.filename)
                            },
                            onPauseDownload = {
                                viewModel.pauseDownload(entry.filename)
                            },
                            onResumeDownload = {
                                viewModel.resumeDownload(entry.filename)
                            },
                        )
                        if (expandedCatalogId == entry.id) {
                            CatalogDetailCard(
                                entry = entry,
                                downloaded = downloaded,
                                fits = viewModel.entryFits(entry),
                                freeRamMb = state.freeRamMb,
                                onDownload = { withVision ->
                                    viewModel.downloadCatalogEntry(entry, withVision)
                                },
                                onCollapse = { expandedCatalogId = null },
                            )
                        }
                    }
                }
            }

            ModelsTab.INSTALLED -> {
                item {
                    ModelsFolderCard(
                        folderInfo = state.folderInfo,
                        onChange = { pickFolder.launch(null) },
                        onAllowAccess = { openAllFilesSettings(context) },
                        onUseDefault = viewModel::clearModelsFolder,
                    )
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
                        val installed = state.models.filter {
                            installedQuery.isBlank() ||
                                it.name.contains(installedQuery, ignoreCase = true)
                        }
                        if (state.folderInfo?.state ==
                            DataDirManager.ModelsFolderState.UNAVAILABLE
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.models_folder_unavailable_body,
                                ),
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else if (installed.isEmpty()) {
                            Text(stringResource(R.string.models_ready_empty))
                        } else {
                            installed.forEach { model ->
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
                item {
                    AddModelCard(
                        state = state,
                        onPickLocal = { pickLocal.launch("*/*") },
                        onLoadFromFile = { loadFromFile.launch(arrayOf("*/*")) },
                        onAddRemote = { showRemoteSheet = true },
                    )
                }
            }

            ModelsTab.REMOTE -> {
                item {
                    SectionCard(title = stringResource(R.string.models_add_remote)) {
                        if (state.remoteHost.isNotBlank()) {
                            Text(
                                text = state.remoteHost,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        FilledTonalButton(onClick = { showRemoteSheet = true }) {
                            Text(stringResource(R.string.models_add_remote))
                        }
                    }
                }
                item {
                    SectionCard(title = stringResource(R.string.hub_hf_title)) {
                        var sortExpanded by remember { mutableStateOf(false) }
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = viewModel::setSearchQuery,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = {
                                Text(stringResource(R.string.models_search_hint))
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { viewModel.search() },
                            ),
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
                            Button(onClick = { viewModel.search() }) {
                                Text(stringResource(R.string.models_search_go))
                            }
                        }
                        if (state.searching) {
                            CircularProgressIndicator(
                                modifier = Modifier.padding(top = 8.dp),
                            )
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
                                    if (state.detailRepoId == model.id) {
                                        viewModel.closeDetail()
                                    } else {
                                        viewModel.openDetail(model.id)
                                    }
                                },
                            )
                            if (state.detailRepoId == model.id) {
                                ModelDetailCard(
                                    repoId = model.id,
                                    files = state.detailFiles,
                                    loading = state.detailLoading,
                                    error = state.detailError,
                                    needsToken = state.detailNeedsToken,
                                    onDownload = { file ->
                                        viewModel.downloadFile(model.id, file)
                                    },
                                    onDownloadWithVision = { file, mmproj ->
                                        viewModel.downloadFile(model.id, file)
                                        if (mmproj != null) {
                                            viewModel.downloadFile(model.id, mmproj)
                                        }
                                    },
                                    onCollapse = viewModel::closeDetail,
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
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
                // Hold-to-confirm (1200 ms; early release cancels).
                // TalkBack/switch users activate the same pill via
                // its semantics click — hold is never the only path.
                HoldToConfirmButton(
                    label = stringResource(R.string.hold_to_delete),
                    onConfirm = {
                        viewModel.deleteModel(model)
                        deleteModel = null
                    },
                    modifier = Modifier.width(168.dp),
                )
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

private enum class ModelsTab { CATALOG, INSTALLED, REMOTE }

/**
 * Catalog / Installed / Remote segmented control, reference-style:
 * a soft pill track, the selected segment a raised pill that
 * slides between tabs (250 ms ease-out-quint). Light: #F2F2F2
 * track, white selected; dark: soft surface track, lighter
 * selected — derived from our surfaces, not inverted.
 */
@Composable
private fun ModelsSegmented(tab: ModelsTab, onTab: (ModelsTab) -> Unit) {
    val labels = listOf(
        ModelsTab.CATALOG to R.string.models_tab_catalog,
        ModelsTab.INSTALLED to R.string.models_tab_installed,
        ModelsTab.REMOTE to R.string.models_tab_remote,
    )
    // Tab indicator slide (micro-interactions round): one raised
    // pill glides to the chosen tab over 250 ms ease-out-quint;
    // the labels themselves never move. Reduced motion snaps.
    val reduced = rememberReducedMotion()
    val indicator by animateFloatAsState(
        targetValue = labels.indexOfFirst { it.first == tab }.toFloat(),
        animationSpec = if (reduced) snap() else tween(250, easing = EaseOutQuint),
        label = "modelsTabIndicator",
    )
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(kimiSoftSurfaceColor()),
    ) {
        val segmentWidth = (maxWidth - 8.dp) / labels.size
        Box(
            modifier = Modifier
                .offset(x = 4.dp + segmentWidth * indicator, y = 4.dp)
                .width(segmentWidth)
                .height(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface),
        )
        Row(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            labels.forEach { (value, labelRes) ->
                val selected = tab == value
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onTab(value) },
                        ),
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.Normal
                            else FontWeight.Light,
                        ),
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else kimiMutedTextColor(),
                    )
                }
            }
        }
    }
}

/** Reference search field: soft rounded field, magnifier, hint. */
@Composable
private fun ModelsSearchField(value: String, onValueChange: (String) -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = kimiSoftSurfaceColor(),
        border = BorderStroke(0.5.dp, hairlineColor()),
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            decorationBox = { inner ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_search),
                        contentDescription = null,
                        tint = kimiMutedTextColor(),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) {
                            Text(
                                text = stringResource(
                                    R.string.models_search_catalog_hint,
                                ),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 13.5.sp,
                                ),
                                color = kimiMutedTextColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                }
            },
        )
    }
}

/** One catalog tag filter chip ("vision · 7"), reference-style. */
@Composable
private fun TagChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else Color.Transparent,
        border = BorderStroke(0.5.dp, hairlineColor()),
        shadowElevation = 0.dp,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
        )
    }
}

/**
 * Run verdict from the real estimate: the candidate's estimated
 * RAM need (file size + 512 MB, see MobileCatalogEntry) against
 * the phone's currently free RAM. Likely to run at <=70% of free
 * RAM (headroom for KV cache + the app), May run at <=100%,
 * May not run above that. Unknown free RAM (0) shows no chip.
 */
private enum class RunVerdict { LIKELY, MAY, MAY_NOT }

private fun runVerdict(entry: MobileCatalogEntry, freeRamMb: Long): RunVerdict? {
    if (freeRamMb <= 0L) return null
    val need = entry.toCandidate().estRamMb
    return when {
        need <= freeRamMb * 0.7 -> RunVerdict.LIKELY
        need <= freeRamMb -> RunVerdict.MAY
        else -> RunVerdict.MAY_NOT
    }
}

@Composable
private fun VerdictChip(verdict: RunVerdict) {
    val (labelRes, fg, bg) = when (verdict) {
        RunVerdict.LIKELY -> Triple(
            R.string.models_likely_run, Color(0xFF1E7B4F), Color(0xFFDFF2E6),
        )
        RunVerdict.MAY -> Triple(
            R.string.models_may_run, Color(0xFF8A6D1A), Color(0xFFF7ECD2),
        )
        RunVerdict.MAY_NOT -> Triple(
            R.string.models_may_not_run, Color(0xFF9C3B32), Color(0xFFF9E3E0),
        )
    }
    // Pill, not the reference's 8 dp chip (differentiation round).
    Surface(shape = CircleShape, color = bg, shadowElevation = 0.dp) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Light,
            ),
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

/** Capability tag chip (thinking/vision/… from real catalog badges). */
@Composable
private fun CapabilityChip(label: String) {
    val (fg, bg) = when (label) {
        "thinking" -> Color(0xFF5B4BC4) to Color(0xFFE7E3FA)
        "vision" -> Color(0xFF14708C) to Color(0xFFDFF0F5)
        else -> kimiMutedTextColor() to kimiSoftSurfaceColor()
    }
    Surface(shape = CircleShape, color = bg, shadowElevation = 0.dp) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

/**
 * One catalog model card, reference layout in our light design:
 * maker mark on its silver disc + name, size at right, one soft
 * "GGUF · quant" pill (chevron expands the existing inline
 * detail), description
 * from the catalog, capability chips + run verdict, then the
 * Download pill — or Downloading with progress + Cancel/Pause,
 * or Load when already on the device.
 */
@Composable
private fun CatalogCard(
    entry: MobileCatalogEntry,
    downloaded: Boolean,
    download: DownloadController.DownloadState?,
    freeRamMb: Long,
    expanded: Boolean,
    onToggleDetail: () -> Unit,
    onDownload: () -> Unit,
    onLoad: () -> Unit,
    onCancelDownload: () -> Unit,
    onPauseDownload: () -> Unit,
    onResumeDownload: () -> Unit,
) {
    val quant = entry.toCandidate().quant
    // 20 dp corners — the picker card's rhythm, a touch squarer
    // than the reference's 24 dp (differentiation round).
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, hairlineColor()),
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .then(kimiSoftShadow(RoundedCornerShape(20.dp), 10.dp, strength = 0.6f)),
    ) {
        Column(modifier = Modifier.padding(VibeSpacing.cardPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Maker mark on our soft silver disc (40 dp,
                // mark 24 dp) — same signature as the picker.
                makerFromModelName(entry.name)?.let { maker ->
                    MakerDisc(maker = maker, discSize = 40.dp, iconSize = 24.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "· " + formatSize(entry.totalSizeBytes),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
                    color = kimiMutedTextColor(),
                )
            }
            Spacer(Modifier.height(10.dp))
            // Format + quant as ONE soft silver pill ("GGUF ·
            // Q4_K_M" + chevron) instead of the reference's
            // outlined GGUF chip beside bare quant text — the
            // chevron still expands the inline detail.
            Surface(
                onClick = onToggleDetail,
                shape = CircleShape,
                color = kimiSoftSurfaceColor(),
                shadowElevation = 0.dp,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = "GGUF",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Light,
                        ),
                    )
                    // Separator at full text colour: muted grey
                    // on the soft fill measures 4.24:1, under the
                    // 4.5:1 text rule.
                    Text(
                        text = " · ",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
                    )
                    Text(
                        text = quant,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_chevron_right),
                        contentDescription = stringResource(R.string.hub_detail),
                        tint = kimiMutedTextColor(),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = entry.description,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Light,
                ),
                color = kimiMutedTextColor(),
            )
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(hairlineColor()),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    entry.badges.take(3).forEach { CapabilityChip(it) }
                }
                runVerdict(entry, freeRamMb)?.let { VerdictChip(it) }
            }
            Spacer(Modifier.height(12.dp))
            val active = download != null && download.status in listOf(
                DownloadController.Status.RUNNING,
                DownloadController.Status.QUEUED,
                DownloadController.Status.IMPORTING,
            )
            when {
                active && download != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.models_downloading),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        download.progress?.let { progress ->
                            Text(
                                text = "${(progress * 100).toInt()}%",
                                style = MaterialTheme.typography.bodyMedium,
                                color = kimiMutedTextColor(),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { download.progress ?: 0f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ModelsPillButton(
                            label = stringResource(R.string.models_dl_cancel),
                            color = MaterialTheme.colorScheme.error,
                            onClick = onCancelDownload,
                            modifier = Modifier.weight(1f),
                        )
                        ModelsPillButton(
                            label = stringResource(R.string.models_pause),
                            color = MaterialTheme.colorScheme.onSurface,
                            onClick = onPauseDownload,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                download?.status == DownloadController.Status.PAUSED -> {
                    ModelsPillButton(
                        label = stringResource(R.string.download_resume),
                        color = MaterialTheme.colorScheme.onSurface,
                        onClick = onResumeDownload,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                downloaded -> {
                    ModelsPillButton(
                        label = stringResource(R.string.models_load),
                        color = MaterialTheme.colorScheme.onSurface,
                        onClick = onLoad,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                else -> {
                    ModelsPillButton(
                        label = stringResource(R.string.common_download),
                        color = MaterialTheme.colorScheme.onSurface,
                        onClick = onDownload,
                        // Liquid-metal ring on the Download pill
                        // (the card's primary action) only — Load /
                        // Cancel / Pause / Resume stay plain.
                        metalRing = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Full-width soft pill button (Download / Load / Cancel / Pause). */
@Composable
private fun ModelsPillButton(
    label: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    metalRing: Boolean = false,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = kimiSoftSurfaceColor(),
        shadowElevation = 0.dp,
        modifier = modifier.height(44.dp)
            .liquidMetalRing(CircleShape, active = metalRing),
    ) {
        Box(contentAlignment = Alignment.Center) {
            // Text swap (220 ms in / 160 ms out, ease-out-quint):
            // Download / Pause / Resume / Load / Cancel share one
            // reserved width (the widest label), so the pill never
            // jumps when its state — and label — changes.
            SwapText(
                label = label,
                reserveLabels = listOf(
                    stringResource(R.string.common_download),
                    stringResource(R.string.models_pause),
                    stringResource(R.string.download_resume),
                    stringResource(R.string.models_load),
                    stringResource(R.string.models_dl_cancel),
                ),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Normal,
                ),
                color = color,
            )
        }
    }
}

/** Add-a-model card (Installed tab): local import + load-from-file. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun AddModelCard(
    state: ModelsUiState,
    onPickLocal: () -> Unit,
    onLoadFromFile: () -> Unit,
    onAddRemote: () -> Unit,
) {
    SectionCard(title = stringResource(R.string.models_add_title)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onPickLocal) {
                Text(stringResource(R.string.models_add_local))
            }
            FilledTonalButton(onClick = onAddRemote) {
                Text(stringResource(R.string.models_add_remote))
            }
            FilledTonalButton(onClick = onLoadFromFile) {
                Text(stringResource(R.string.models_load_from_file))
            }
        }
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
