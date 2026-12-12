package com.vibelocal.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.data.DownloadController
import com.vibelocal.app.ui.common.ChipLabel
import com.vibelocal.app.ui.common.ErrorBanner
import com.vibelocal.app.ui.theme.hairlineColor
import com.vibelocal.app.ui.theme.statusOkColor
import com.vibelocal.app.ui.theme.statusWarningColor
import com.vibelocal.app.ui.common.VibePrimaryButton

private enum class OnboardingStep { WELCOME, MODEL }

/**
 * First-run onboarding: Welcome -> Model. The step is persisted in
 * [AppPrefs.onboardingStep], so a process kill mid-onboarding resumes
 * at the model step (the reference persists its onboarding state the
 * same way); completing or skipping onboarding resets it to Welcome.
 *
 * The model step offers the reference's published mobile catalog
 * ([MOBILE_CATALOG_ANDROID]) with a hardware-fit check against this
 * device's free RAM. The MTP draft entry stays in the catalog but is
 * never offered here — it is not a standalone chat model. Downloads go
 * through the existing [DownloadController] and keep running in the
 * background after the user continues.
 */
@Composable
fun OnboardingScreen(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val container = (context.applicationContext as VibeLocalApp).container
    val vm: OnboardingViewModel = viewModel(factory = OnboardingViewModel.Factory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()

    var step by rememberSaveable {
        mutableStateOf(
            runCatching { OnboardingStep.valueOf(container.prefs.onboardingStep) }
                .getOrDefault(OnboardingStep.WELCOME),
        )
    }
    // Persist the step (so a process kill resumes here) and start the
    // hardware scan when the model step is entered.
    LaunchedEffect(step) {
        container.prefs.onboardingStep = step.name
        if (step == OnboardingStep.MODEL) vm.load()
    }
    // Completing or skipping onboarding resets the stored step, so the
    // next first-run (after a reset) starts at Welcome.
    val finish: () -> Unit = {
        container.prefs.onboardingStep = OnboardingStep.WELCOME.name
        onDone()
    }
    BackHandler(enabled = step == OnboardingStep.MODEL) { step = OnboardingStep.WELCOME }

    // Onboarding renders outside MainScreen's Scaffold, so it gets none
    // of the Scaffold's system-bars inset: with edge-to-edge enabled the
    // content started under the status bar and the "Choose a model"
    // title collided with the clock. statusBarsPadding() clears the bar;
    // the extra 12 dp is the real margin below it, matching the 12 dp
    // the Scaffold-hosted screens carry.
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 12.dp)
            .padding(horizontal = 16.dp),
    ) {
        when (step) {
            OnboardingStep.WELCOME -> WelcomeStep(
                onStart = { step = OnboardingStep.MODEL },
                onSkip = finish,
                modifier = Modifier.weight(1f),
            )
            OnboardingStep.MODEL -> {
                DownloadStrip(
                    state = state,
                    downloads = downloads,
                    onCancel = { vm.cancelDownload(it) },
                )
                ModelStep(
                    state = state,
                    downloads = downloads,
                    onDownload = { vm.download(it) },
                    onCancel = { vm.cancelDownload(it) },
                    onUse = finish,
                    ramNeedMb = { vm.ramNeedMb(it) },
                    fits = { vm.fits(it) },
                    isDownloaded = { vm.isDownloaded(it) },
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { step = OnboardingStep.WELCOME }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_keyline_arrow_left),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.onboarding_back))
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = finish) {
                        Text(stringResource(R.string.onboarding_skip))
                    }
                    Spacer(Modifier.width(8.dp))
                    VibePrimaryButton(onClick = finish) {
                        Text(stringResource(R.string.onboarding_continue))
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeStep(
    onStart: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Was 48 dp when the root carried no status-bar inset; the
            // root now contributes the inset + 12 dp, so 16 dp keeps the
            // logo sitting where it was.
            .padding(top = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.drawable.vibe_local_logo),
            contentDescription = null,
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(16.dp)),
        )
        Spacer(Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.onboarding_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.onboarding_lead),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.onboarding_lead_detail),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(32.dp))
        VibePrimaryButton(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.onboarding_start))
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.onboarding_skip))
        }
    }
}

/**
 * The strip above the model list: the active download (name, %, Cancel),
 * the just-finished download ("{{name}} is ready"), or a download error.
 * Shown on the model step only, never on Welcome.
 */
@Composable
private fun DownloadStrip(
    state: OnboardingUiState,
    downloads: Map<String, DownloadController.DownloadState>,
    onCancel: (String) -> Unit,
) {
    val error = state.downloadError
    if (error != null) {
        ErrorBanner(error)
        Spacer(Modifier.height(8.dp))
        return
    }
    val active = downloads.entries.firstOrNull {
        it.value.status == DownloadController.Status.QUEUED ||
            it.value.status == DownloadController.Status.RUNNING ||
            it.value.status == DownloadController.Status.IMPORTING
    }
    val activeEntry = active?.let { (filename, _) ->
        MOBILE_CATALOG_ANDROID.firstOrNull { it.filename == filename }
    }
    val readyName = state.lastCompletedName
    if (active != null && activeEntry != null) {
        val download = active.value
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            // Decorative card border — hairline, never the input
            // `outline`.
            border = BorderStroke(0.5.dp, hairlineColor()),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = activeEntry.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    val progress = download.progress
                    if (download.status == DownloadController.Status.IMPORTING || progress == null) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                download.progress?.let { progress ->
                    Text(
                        text = stringResource(
                            R.string.download_progress_pct,
                            (progress * 100).toInt(),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onCancel(active.key) }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    } else if (readyName != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_keyline_circle_check),
                contentDescription = null,
                tint = statusOkColor(),
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.onboarding_download_ready, readyName),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ModelStep(
    state: OnboardingUiState,
    downloads: Map<String, DownloadController.DownloadState>,
    onDownload: (MobileCatalogEntry) -> Unit,
    onCancel: (String) -> Unit,
    onUse: () -> Unit,
    ramNeedMb: (MobileCatalogEntry) -> Long,
    fits: (MobileCatalogEntry) -> Boolean?,
    isDownloaded: (MobileCatalogEntry) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val downloadable = MOBILE_CATALOG_ANDROID.filter { it.standalone }
    val onDevice = downloadable.filter { isDownloaded(it) }
    val recommended = downloadable.filter { it.isOnboarding && !isDownloaded(it) }
    val more = downloadable.filter { !it.isOnboarding && !isDownloaded(it) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text(
                    text = stringResource(R.string.onboarding_choose_model),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.onboarding_safety),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.loading) {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.onboarding_finding_fit),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.error?.let { error ->
                    Spacer(Modifier.height(12.dp))
                    ErrorBanner(error)
                }
                // Below the ~3.5 GiB floor the scan returns no tier:
                // show that there is no recommendation instead of the
                // Recommended section (the per-model fit check below
                // still applies, and the load-time guard still blocks
                // a model that does not fit).
                if (!state.loading && state.error == null && state.tier.isEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.onboarding_no_recommendation),
                        style = MaterialTheme.typography.bodyMedium,
                        color = statusWarningColor(),
                    )
                }
            }
        }
        if (onDevice.isNotEmpty()) {
            item { SectionTitle(R.string.onboarding_on_device) }
            items(onDevice, key = { it.id }) { entry ->
                ModelRow(
                    entry = entry,
                    downloaded = true,
                    download = downloads[entry.filename],
                    fits = fits(entry),
                    ramNeedMb = ramNeedMb(entry),
                    onDownload = onDownload,
                    onCancel = onCancel,
                    onUse = onUse,
                )
            }
        }
        if (recommended.isNotEmpty() && state.tier.isNotEmpty()) {
            item { SectionTitle(R.string.onboarding_recommended) }
            items(recommended, key = { it.id }) { entry ->
                ModelRow(
                    entry = entry,
                    downloaded = false,
                    download = downloads[entry.filename],
                    fits = fits(entry),
                    ramNeedMb = ramNeedMb(entry),
                    onDownload = onDownload,
                    onCancel = onCancel,
                    onUse = onUse,
                )
            }
        }
        if (more.isNotEmpty()) {
            item { SectionTitle(R.string.onboarding_more_models) }
            items(more, key = { it.id }) { entry ->
                ModelRow(
                    entry = entry,
                    downloaded = false,
                    download = downloads[entry.filename],
                    fits = fits(entry),
                    ramNeedMb = ramNeedMb(entry),
                    onDownload = onDownload,
                    onCancel = onCancel,
                    onUse = onUse,
                )
            }
        }
        item {
            TextButton(onClick = onUse, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.onboarding_continue_without))
            }
        }
    }
}

@Composable
private fun SectionTitle(res: Int) {
    Text(
        text = stringResource(res),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun ModelRow(
    entry: MobileCatalogEntry,
    downloaded: Boolean,
    download: DownloadController.DownloadState?,
    fits: Boolean?,
    ramNeedMb: Long,
    onDownload: (MobileCatalogEntry) -> Unit,
    onCancel: (String) -> Unit,
    onUse: () -> Unit,
) {
    val activeDownload = download?.takeIf {
        it.status == DownloadController.Status.QUEUED ||
            it.status == DownloadController.Status.RUNNING ||
            it.status == DownloadController.Status.IMPORTING
    }
    val iconRes = when {
        entry.mmprojId != null -> R.drawable.ic_keyline_eye
        entry.supportsThinking -> R.drawable.ic_keyline_brain
        else -> R.drawable.ic_keyline_package
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        // Decorative card border — hairline, never the input `outline`.
        border = BorderStroke(0.5.dp, hairlineColor()),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(
                        R.string.onboarding_download_size,
                        formatSize(entry.sizeBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = entry.description,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                entry.badges.forEach { badge -> ChipLabel(badge) }
                if (entry.forceCpu) ChipLabel(stringResource(R.string.onboarding_cpu_only))
                Text(
                    text = stringResource(R.string.onboarding_ram_needed, ramNeedMb / 1024.0),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (fits == false) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.onboarding_no_fit_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = statusWarningColor(),
                )
                Text(
                    text = stringResource(R.string.onboarding_no_fit_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    downloaded -> TextButton(onClick = onUse) {
                        Text(stringResource(R.string.onboarding_use_model, entry.name))
                    }
                    activeDownload != null -> {
                        val progress = activeDownload.progress
                        if (activeDownload.status == DownloadController.Status.IMPORTING || progress == null) {
                            LinearProgressIndicator(modifier = Modifier.weight(1f))
                        } else {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        progress?.let {
                            Text(
                                text = stringResource(
                                    R.string.download_progress_pct,
                                    (it * 100).toInt(),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { onCancel(entry.filename) }) {
                            Text(stringResource(R.string.common_cancel))
                        }
                    }
                    fits == false -> TextButton(onClick = { onDownload(entry) }) {
                        Text(stringResource(R.string.onboarding_download_anyway))
                    }
                    else -> TextButton(onClick = { onDownload(entry) }) {
                        Text(stringResource(R.string.common_download))
                    }
                }
            }
        }
    }
}

@Composable
private fun formatSize(bytes: Long): String {
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1.0) {
        stringResource(R.string.units_gb, gb)
    } else {
        stringResource(R.string.units_mb, (bytes / (1024 * 1024)).toInt())
    }
}
