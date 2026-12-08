package com.vibelocal.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R

/**
 * Settings (parity spec §2.5): a landing page plus one sub-page per
 * section, in the reference's grouping — Preferences (general,
 * attachments, interface, shortcuts, hardware), Workspace (assistant,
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
 * General; show-RAM → Interface.
 */
enum class SettingsPage {
    GENERAL, PROVIDERS, ATTACHMENTS, VOICE, MEDIA, INTERFACE, PRIVACY,
    SHORTCUTS, HARDWARE, EXTENSIONS, LOCAL_API, HTTPS_PROXY, REMOTE_LAN,
}

@Composable
fun SettingsScreen(
    onNavigateAssistants: () -> Unit = {},
    onNavigateConnectors: () -> Unit = {},
    onNavigateSkills: () -> Unit = {},
    onNavigateApi: () -> Unit = {},
    onNavigateMonitor: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    // Provider detail is one level deeper than the Providers page
    // (route 27, `/settings/providers/$providerName`); back from it
    // returns to Providers, not to the landing page.
    var providerDetail by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = providerDetail || page != null) {
        if (providerDetail) providerDetail = false else page = null
    }

    val current = page
    if (current == null) {
        LazyColumn(
            modifier = modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                ScreenTopBar(
                    title = stringResource(R.string.settings_title),
                    onOpenDrawer = onOpenDrawer,
                )
            }
            item { SettingsGroupLabel(stringResource(R.string.settings_group_prefs)) }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_sliders_horizontal,
                    stringResource(R.string.settings_page_general),
                    onClick = { page = SettingsPage.GENERAL },
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_paperclip,
                    stringResource(R.string.settings_page_attachments),
                    onClick = { page = SettingsPage.ATTACHMENTS },
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_sun_moon,
                    stringResource(R.string.settings_page_interface),
                    onClick = { page = SettingsPage.INTERFACE },
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_keyboard,
                    stringResource(R.string.settings_page_shortcuts),
                    onClick = { page = SettingsPage.SHORTCUTS },
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_cpu,
                    stringResource(R.string.settings_page_hardware),
                    onClick = { page = SettingsPage.HARDWARE },
                )
            }
            item { SettingsGroupLabel(stringResource(R.string.settings_group_workspace)) }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_bot,
                    stringResource(R.string.settings_page_assistant),
                    onClick = onNavigateAssistants,
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_plug,
                    stringResource(R.string.settings_page_connectors),
                    onClick = onNavigateConnectors,
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_sparkles,
                    stringResource(R.string.settings_page_skills),
                    onClick = onNavigateSkills,
                )
            }
            item { SettingsGroupLabel(stringResource(R.string.settings_group_engine)) }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_plug_zap,
                    stringResource(R.string.settings_page_providers),
                    onClick = { page = SettingsPage.PROVIDERS },
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_mic,
                    stringResource(R.string.settings_page_voice),
                    onClick = { page = SettingsPage.VOICE },
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_image,
                    stringResource(R.string.settings_page_media),
                    onClick = { page = SettingsPage.MEDIA },
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_shield,
                    stringResource(R.string.settings_page_privacy),
                    onClick = { page = SettingsPage.PRIVACY },
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_puzzle,
                    stringResource(R.string.settings_page_extensions),
                    onClick = { page = SettingsPage.EXTENSIONS },
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_server,
                    stringResource(R.string.settings_page_local_api),
                    onClick = { page = SettingsPage.LOCAL_API },
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_plug,
                    stringResource(R.string.settings_page_mcp),
                    onClick = onNavigateConnectors,
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_globe,
                    stringResource(R.string.settings_page_proxy),
                    onClick = { page = SettingsPage.HTTPS_PROXY },
                )
            }
            item {
                SettingsRow(
                    R.drawable.ic_keyline_wifi,
                    stringResource(R.string.settings_page_remote_lan),
                    onClick = { page = SettingsPage.REMOTE_LAN },
                )
            }
        }
    } else {
        SettingsSubPage(
            page = current,
            state = state,
            viewModel = viewModel,
            onBack = { if (providerDetail) providerDetail = false else page = null },
            onNavigateApi = onNavigateApi,
            onNavigateMonitor = onNavigateMonitor,
            providerDetail = providerDetail,
            onOpenProviderDetail = { providerDetail = true },
            modifier = modifier,
        )
    }
}

/** Sub-page scaffold: back button + title, then the page content. */
@Composable
private fun SettingsSubPage(
    page: SettingsPage,
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onNavigateApi: () -> Unit,
    onNavigateMonitor: () -> Unit,
    providerDetail: Boolean = false,
    onOpenProviderDetail: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_arrow_left),
                    contentDescription = stringResource(R.string.common_back),
                )
            }
            Text(
                text = stringResource(
                    if (providerDetail) R.string.settings_provider_title
                    else pageTitleRes(page),
                ),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            when (page) {
                SettingsPage.GENERAL -> GeneralPage(state, viewModel)
                SettingsPage.PROVIDERS ->
                    if (providerDetail) ProviderDetailPage(state)
                    else ProvidersPage(state, viewModel, onOpenDetail = onOpenProviderDetail)
                SettingsPage.ATTACHMENTS -> AttachmentsPage(state, viewModel)
                SettingsPage.VOICE -> VoicePage()
                SettingsPage.MEDIA -> MediaPage()
                SettingsPage.INTERFACE -> InterfacePage(state, viewModel)
                SettingsPage.PRIVACY -> PrivacyPage()
                SettingsPage.SHORTCUTS -> ShortcutsPage()
                SettingsPage.HARDWARE -> HardwarePage(onNavigateMonitor)
                SettingsPage.EXTENSIONS -> ExtensionsPage(state)
                SettingsPage.LOCAL_API -> LocalApiPage(state, viewModel, onNavigateApi)
                SettingsPage.HTTPS_PROXY -> HttpsProxyPage(state, viewModel)
                SettingsPage.REMOTE_LAN -> RemoteLanPage(state, viewModel)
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
    SettingsPage.LOCAL_API -> R.string.settings_page_local_api
    SettingsPage.HTTPS_PROXY -> R.string.settings_page_proxy
    SettingsPage.REMOTE_LAN -> R.string.settings_page_remote_lan
}
