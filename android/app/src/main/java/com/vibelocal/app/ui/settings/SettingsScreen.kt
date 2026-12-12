package com.vibelocal.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.data.DataDirManager
import com.vibelocal.app.ui.common.CircleIconButton
import com.vibelocal.app.ui.theme.LocalVibeDark
import com.vibelocal.app.ui.theme.VibeSpacing
import com.vibelocal.app.ui.theme.hairlineColor

/**
 * Settings (parity spec §2.5): a landing page plus one sub-page per
 * section, in the reference's grouping — Preferences (general,
 * attachments, customization, shortcuts, hardware), Workspace (assistant,
 * connectors, skills), Engine & network (providers, voice, media,
 * privacy, extensions, local API server, MCP servers, HTTPS proxy,
 * remote LAN). Assistant / Connectors / Skills are the same surfaces
 * as their drawer destinations, so those rows navigate out instead of
 * opening a duplicate page.
 *
 * The old flat screen's cards moved to their correct sections: model
 * defaults + advanced load params + HF token → Providers; idle +
 * storage + version → General; remote host → Remote LAN; the LAN
 * worker card → Local API server (+ Remote LAN); generation preset →
 * General; show-RAM → Customization.
 */
enum class SettingsPage {
    GENERAL, PROVIDERS, ATTACHMENTS, VOICE, MEDIA, INTERFACE, PRIVACY,
    SHORTCUTS, HARDWARE, EXTENSIONS, HTTPS_PROXY, REMOTE_LAN, ARCHIVED,
}

@Composable
fun SettingsScreen(
    onNavigateAssistants: () -> Unit = {},
    onNavigateConnectors: () -> Unit = {},
    onNavigateSkills: () -> Unit = {},
    onNavigateApi: () -> Unit = {},
    onNavigateMonitor: () -> Unit = {},
    onNavigateHub: () -> Unit = {},
    onNavigateDownloads: () -> Unit = {},
    onNavigateScan: () -> Unit = {},
    onNavigateLaunch: () -> Unit = {},
    onNavigateGrid: () -> Unit = {},
    onNavigateVibeBench: () -> Unit = {},
    onNavigateLogs: () -> Unit = {},
    onNavigateProjects: () -> Unit = {},
    onNavigateInfo: () -> Unit = {},
    onBack: () -> Unit = {},
    // Deep link: open directly on a sub-page (e.g. PROVIDERS from the
    // model picker's Context length row). Null = the landing page.
    // Consumed once via [onInitialPageConsumed] so a later plain
    // visit to Settings lands on the landing page again.
    initialPage: SettingsPage? = null,
    onInitialPageConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(initialPage) }
    LaunchedEffect(initialPage) {
        if (initialPage != null) onInitialPageConsumed()
    }
    // Provider detail is one level deeper than the Providers page
    // (route 27, `/settings/providers/$providerName`); back from it
    // returns to Providers, not to the landing page.
    var providerDetail by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = providerDetail || page != null) {
        if (providerDetail) providerDetail = false else page = null
    }

    // Folder picker for the "Models folder" row: the picked folder IS
    // the models folder (same picker as the Models screen's card).
    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.useModelsFolder(uri)
    }
    // Current location under the row title, with its state when it is
    // not simply in use.
    val folderSubtitle = state.modelsFolder?.let { info ->
        when (info.state) {
            DataDirManager.ModelsFolderState.IN_USE -> info.displayPath
            DataDirManager.ModelsFolderState.PERMISSION_NEEDED ->
                "${info.displayPath} · ${stringResource(R.string.models_folder_permission_needed)}"
            DataDirManager.ModelsFolderState.UNAVAILABLE ->
                "${info.displayPath} · ${stringResource(R.string.models_folder_unavailable)}"
        }
    }

    val current = page
    if (current == null) {
        // Landing (redesign): back arrow + centered "Settings" title,
        // then grouped cards with section headers — the reference's
        // pattern, with our content only. No subscription section, no
        // Log Out, no "About Kimi", no "Check for updates": none of
        // those exist in this app. The ten destinations that used to
        // live in the drawer are rows here, in the fitting sections;
        // every PARITY route stays reachable.
        val sections = listOf(
            LandingSection(
                titleRes = R.string.settings_group_prefs,
                rows = listOf(
                    LandingRow(R.drawable.ic_keyline_sliders_horizontal, R.string.settings_page_general, onClick = { page = SettingsPage.GENERAL }),
                    LandingRow(R.drawable.ic_keyline_paperclip, R.string.settings_page_attachments, onClick = { page = SettingsPage.ATTACHMENTS }),
                    LandingRow(R.drawable.ic_keyline_palette, R.string.settings_page_interface, onClick = { page = SettingsPage.INTERFACE }),
                    LandingRow(R.drawable.ic_keyline_keyboard, R.string.settings_page_shortcuts, onClick = { page = SettingsPage.SHORTCUTS }),
                    LandingRow(R.drawable.ic_keyline_cpu, R.string.settings_page_hardware, onClick = { page = SettingsPage.HARDWARE }),
                ),
            ),
            LandingSection(
                titleRes = R.string.settings_section_models,
                rows = listOf(
                    LandingRow(R.drawable.ic_keyline_compass, R.string.drawer_models, onNavigateHub),
                    LandingRow(R.drawable.ic_keyline_download, R.string.tab_downloads, onNavigateDownloads),
                    LandingRow(R.drawable.ic_keyline_scan, R.string.tab_scan, onNavigateScan),
                    LandingRow(R.drawable.ic_keyline_rocket, R.string.tab_launch, onNavigateLaunch),
                    LandingRow(
                        R.drawable.ic_keyline_folder,
                        R.string.models_folder_title,
                        { pickFolder.launch(null) },
                        subtitle = folderSubtitle,
                    ),
                ),
            ),
            LandingSection(
                titleRes = R.string.settings_group_workspace,
                rows = listOf(
                    LandingRow(R.drawable.ic_keyline_bot, R.string.settings_page_assistant, onNavigateAssistants),
                    LandingRow(R.drawable.ic_keyline_plug, R.string.settings_page_connectors, onNavigateConnectors),
                    LandingRow(R.drawable.ic_keyline_sparkles, R.string.settings_page_skills, onNavigateSkills),
                    LandingRow(R.drawable.ic_keyline_folder, R.string.tab_projects, onNavigateProjects),
                    LandingRow(R.drawable.ic_keyline_history, R.string.settings_archived_title, onClick = { page = SettingsPage.ARCHIVED }),
                ),
            ),
            LandingSection(
                titleRes = R.string.settings_group_engine,
                rows = listOf(
                    LandingRow(R.drawable.ic_keyline_plug_zap, R.string.settings_page_providers, onClick = { page = SettingsPage.PROVIDERS }),
                    LandingRow(R.drawable.ic_keyline_image, R.string.settings_page_media, onClick = { page = SettingsPage.MEDIA }),
                    LandingRow(R.drawable.ic_keyline_shield, R.string.settings_page_privacy, onClick = { page = SettingsPage.PRIVACY }),
                    LandingRow(R.drawable.ic_keyline_puzzle, R.string.settings_page_extensions, onClick = { page = SettingsPage.EXTENSIONS }),
                    LandingRow(R.drawable.ic_keyline_globe, R.string.settings_page_proxy, onClick = { page = SettingsPage.HTTPS_PROXY }),
                    LandingRow(R.drawable.ic_keyline_wifi, R.string.settings_page_remote_lan, onClick = { page = SettingsPage.REMOTE_LAN }),
                ),
            ),
            LandingSection(
                titleRes = R.string.settings_section_services,
                rows = listOf(
                    LandingRow(R.drawable.ic_keyline_server, R.string.tab_local_api, onNavigateApi),
                    LandingRow(R.drawable.ic_keyline_grid_2x2, R.string.tab_grid, onNavigateGrid),
                ),
            ),
            LandingSection(
                titleRes = R.string.settings_section_diagnostics,
                rows = listOf(
                    LandingRow(R.drawable.ic_keyline_file_text, R.string.tab_logs, onNavigateLogs),
                    LandingRow(R.drawable.ic_keyline_gauge, R.string.tab_system_monitor, onNavigateMonitor),
                ),
            ),
            LandingSection(
                titleRes = R.string.settings_section_benchmark,
                rows = listOf(
                    LandingRow(R.drawable.ic_keyline_zap, R.string.tab_vibebench, onNavigateVibeBench),
                ),
            ),
            LandingSection(
                titleRes = R.string.settings_section_about,
                rows = listOf(
                    LandingRow(R.drawable.ic_keyline_info, R.string.tab_info, onNavigateInfo),
                ),
            ),
        )
        // Floating search pill (below): filters the rows by title;
        // a matching group name keeps the whole group visible.
        var query by rememberSaveable { mutableStateOf("") }
        val filteredSections = if (query.isBlank()) {
            sections
        } else {
            sections.mapNotNull { section ->
                val rows = section.rows.filter { row ->
                    stringResource(row.titleRes).contains(query, ignoreCase = true) ||
                        (row.subtitle?.contains(query, ignoreCase = true) == true)
                }
                val groupMatches = stringResource(section.titleRes)
                    .contains(query, ignoreCase = true)
                when {
                    rows.isNotEmpty() -> section.copy(rows = rows)
                    groupMatches -> section
                    else -> null
                }
            }
        }
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(settingsPageBackground()),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    // 24 dp below the status-bar inset the Scaffold
                    // supplies — the chat top bar's camera-hole
                    // clearance (was 12 dp; the back disc crowded
                    // the punch-hole camera).
                    .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 84.dp),
            ) {
                item {
                    SettingsTopBar(onBack = onBack)
                }
                if (filteredSections.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.settings_search_no_results),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                }
                filteredSections.forEach { section ->
                    item { SettingsGroupLabel(stringResource(section.titleRes)) }
                    item {
                        SettingsGroupCard {
                            section.rows.forEachIndexed { index, row ->
                                SettingsRow(
                                    row.iconRes,
                                    stringResource(row.titleRes),
                                    row.subtitle,
                                    onClick = row.onClick,
                                )
                                if (index < section.rows.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(start = 36.dp),
                                        // Decorative divider — hairline,
                                        // never the input `outline`.
                                        color = hairlineColor(),
                                    )
                                }
                            }
                        }
                    }
                    // A folder pick that could not be used, under the
                    // Models & downloads group it belongs to.
                    if (section.titleRes == R.string.settings_section_models &&
                        state.folderError != null
                    ) {
                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 4.dp),
                            ) {
                                Text(
                                    text = state.folderError!!,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = viewModel::clearFolderError) {
                                    Text(stringResource(R.string.common_dismiss))
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
            // Floating "Search settings" pill, ChatGPT-style: a pill
            // with a soft shadow at the bottom of the list. Tapping
            // it focuses the field; clearing the query restores the
            // full list. It rises above the keyboard when it opens.
            SettingsSearchPill(
                query = query,
                onQueryChange = { query = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .imePadding(),
            )
        }
    } else {
        SettingsSubPage(
            page = current,
            state = state,
            viewModel = viewModel,
            onBack = { if (providerDetail) providerDetail = false else page = null },
            onNavigateMonitor = onNavigateMonitor,
            onNavigatePage = { page = it },
            providerDetail = providerDetail,
            onOpenProviderDetail = { providerDetail = true },
            modifier = modifier,
        )
    }
}

/** One landing row: icon + label + chevron, navigating on tap. */
private data class LandingRow(
    val iconRes: Int,
    val titleRes: Int,
    val onClick: () -> Unit,
    val subtitle: String? = null,
)

/** One landing section: a header above a grouped card of rows. */
private data class LandingSection(val titleRes: Int, val rows: List<LandingRow>)

/**
 * Landing top bar (redesign): CIRCULAR back button + CENTERED
 * "Settings" title, like the reference. The 44 dp spacer balances
 * the circular back button so the title is truly centered. Back
 * returns to the previous destination (Chat when there is none).
 */
@Composable
private fun SettingsTopBar(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(
            iconRes = R.drawable.ic_keyline_arrow_left,
            contentDescription = stringResource(R.string.common_back),
            onClick = onBack,
        )
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(44.dp))
    }
}

/**
 * Floating "Search settings" pill at the bottom of the Settings
 * landing (ChatGPT-style): a rounded pill with a soft shadow holding
 * the search field. The X clears the query and restores the full
 * list. The field never takes focus on its own — the keyboard opens
 * only when the user taps it.
 */
@Composable
private fun SettingsSearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
    ) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.settings_search_hint)) },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_search),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_keyline_x),
                            contentDescription = stringResource(R.string.common_clear),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                null
            },
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
        )
    }
}

/**
 * Settings page background (reference style): a muted grey page
 * behind the white cards in light mode, the app background in dark
 * (cards stay the dark card colour). Shared by the landing and the
 * sub-pages so Settings reads as one surface.
 */
@Composable
private fun settingsPageBackground(): androidx.compose.ui.graphics.Color =
    if (LocalVibeDark.current) {
        MaterialTheme.colorScheme.background
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

/** Sub-page scaffold: back button + title, then the page content. */
@Composable
private fun SettingsSubPage(
    page: SettingsPage,
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onNavigateMonitor: () -> Unit,
    onNavigatePage: (SettingsPage) -> Unit = {},
    providerDetail: Boolean = false,
    onOpenProviderDetail: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(settingsPageBackground())
            // 24 dp below the status-bar inset the Scaffold
            // supplies — the chat top bar's camera-hole clearance,
            // shared by every sub-page header (Customization
            // included; was 8 dp, crowding the punch-hole camera).
            .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(
                iconRes = R.drawable.ic_keyline_arrow_left,
                contentDescription = stringResource(R.string.common_back),
                onClick = onBack,
            )
            Text(
                text = stringResource(
                    if (providerDetail) R.string.settings_provider_title
                    else pageTitleRes(page),
                ),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.size(44.dp))
        }
        Spacer(Modifier.height(VibeSpacing.headerGap))
        Box(modifier = Modifier.weight(1f)) {
            when (page) {
                SettingsPage.GENERAL -> GeneralPage(state, viewModel)
                SettingsPage.PROVIDERS ->
                    if (providerDetail) ProviderDetailPage(state)
                    else ProvidersPage(state, viewModel, onOpenDetail = onOpenProviderDetail)
                SettingsPage.ATTACHMENTS -> AttachmentsPage(state, viewModel)
                SettingsPage.VOICE -> VoicePage(state, viewModel)
                SettingsPage.MEDIA -> MediaPage()
                SettingsPage.INTERFACE -> InterfacePage(state, viewModel, onOpenVoice = { onNavigatePage(SettingsPage.VOICE) })
                SettingsPage.PRIVACY -> PrivacyPage()
                SettingsPage.SHORTCUTS -> ShortcutsPage()
                SettingsPage.HARDWARE -> HardwarePage(onNavigateMonitor)
                SettingsPage.EXTENSIONS -> ExtensionsPage(state)
                SettingsPage.HTTPS_PROXY -> HttpsProxyPage(state, viewModel)
                SettingsPage.REMOTE_LAN -> RemoteLanPage(state, viewModel)
                SettingsPage.ARCHIVED -> ArchivedChatsPage()
            }
        }
    }
}

private fun pageTitleRes(page: SettingsPage): Int = when (page) {
    SettingsPage.GENERAL -> R.string.settings_page_general
    SettingsPage.PROVIDERS -> R.string.settings_page_providers
    SettingsPage.ATTACHMENTS -> R.string.settings_page_attachments
    SettingsPage.VOICE -> R.string.settings_page_voice
    SettingsPage.MEDIA -> R.string.settings_page_media
    SettingsPage.INTERFACE -> R.string.settings_page_interface
    SettingsPage.PRIVACY -> R.string.settings_page_privacy
    SettingsPage.SHORTCUTS -> R.string.settings_page_shortcuts
    SettingsPage.HARDWARE -> R.string.settings_page_hardware
    SettingsPage.EXTENSIONS -> R.string.settings_page_extensions
    SettingsPage.HTTPS_PROXY -> R.string.settings_page_proxy
    SettingsPage.REMOTE_LAN -> R.string.settings_page_remote_lan
    SettingsPage.ARCHIVED -> R.string.settings_archived_title
}
