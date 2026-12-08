package com.vibelocal.app.ui

import android.content.Intent
import android.os.PowerManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.vibelocal.app.core.ThermalGovernor
import com.vibelocal.app.data.ChatSessionMeta
import com.vibelocal.app.ui.api.ApiServerScreen
import com.vibelocal.app.ui.api.ApiServerViewModel
import com.vibelocal.app.ui.chat.ChatScreen
import com.vibelocal.app.ui.chat.ChatViewModel
import com.vibelocal.app.ui.common.ErrorBanner
import com.vibelocal.app.ui.common.WarningBanner
import com.vibelocal.app.ui.connectors.ConnectorsScreen
import com.vibelocal.app.ui.connectors.ConnectorsViewModel
import com.vibelocal.app.ui.downloads.DownloadsScreen
import com.vibelocal.app.ui.downloads.DownloadsViewModel
import com.vibelocal.app.ui.grid.GridScreen
import com.vibelocal.app.ui.grid.GridViewModel
import com.vibelocal.app.ui.info.AppInfoScreen
import com.vibelocal.app.ui.hub.HubScreen
import com.vibelocal.app.ui.hub.ModelsViewModel
import com.vibelocal.app.ui.launch.LaunchScreen
import com.vibelocal.app.ui.launch.LaunchViewModel
import com.vibelocal.app.ui.leaderboard.LeaderboardScreen
import com.vibelocal.app.ui.leaderboard.LeaderboardViewModel
import com.vibelocal.app.ui.logs.LogsScreen
import com.vibelocal.app.ui.logs.LogsViewModel
import com.vibelocal.app.ui.monitor.SystemMonitorScreen
import com.vibelocal.app.ui.onboarding.OnboardingScreen
import com.vibelocal.app.ui.pals.PalsScreen
import com.vibelocal.app.ui.pals.PalsViewModel
import com.vibelocal.app.ui.projects.ProjectsScreen
import com.vibelocal.app.ui.projects.ProjectsViewModel
import com.vibelocal.app.ui.scan.ScanMatchScreen
import com.vibelocal.app.ui.scan.ScanViewModel
import com.vibelocal.app.ui.settings.SettingsScreen
import com.vibelocal.app.ui.settings.SettingsViewModel
import com.vibelocal.app.ui.skills.SkillsScreen
import com.vibelocal.app.ui.skills.SkillsViewModel
import com.vibelocal.app.ui.theme.sidebarBackground
import com.vibelocal.app.ui.theme.sidebarForeground
import com.vibelocal.app.ui.theme.sidebarPrimary
import com.vibelocal.app.ui.theme.sidebarPrimaryForeground
import com.vibelocal.app.ui.vibebench.VibeBenchScreen
import com.vibelocal.app.ui.vibebench.VibeBenchViewModel
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Drawer-first navigation (parity spec §1). There is deliberately NO bottom
 * bar — the reference has none, and the old 5-tab bar (whose "Leaderboard"
 * label wrapped at 390 px) is deleted. The drawer is the primary nav.
 *
 * Destinations are the full §1 route map (Wave C): Chat, Projects, Hub,
 * Downloads, Launch, Assistants, Scan, Leaderboard, Vibe Bench, Vibe Grid,
 * Connectors, Skills, Local API, Logs, System Monitor, Settings, App Info.
 *
 * Icons are stroke drawables ONLY, each with an EXPLICIT tint (selected /
 * unselected from the sidebar tokens). The drawables' own
 * `?android:attr/colorControlNormal` resolves from the framework theme,
 * not the Compose theme, so an untinted site would be wrong.
 */
enum class VibeDestination(val labelRes: Int, val iconRes: Int) {
    CHAT(R.string.tab_chat, R.drawable.ic_keyline_message_square),
    PROJECTS(R.string.tab_projects, R.drawable.ic_keyline_folder),
    // Hub: the curated mobile catalog first (§2.3), HF search secondary.
    HUB(R.string.tab_hub, R.drawable.ic_keyline_compass),
    DOWNLOADS(R.string.tab_downloads, R.drawable.ic_keyline_download),
    LAUNCH(R.string.tab_launch, R.drawable.ic_keyline_rocket),
    PALS(R.string.tab_pals, R.drawable.ic_keyline_bot),
    SCAN(R.string.tab_scan, R.drawable.ic_keyline_scan),
    LEADERBOARD(R.string.tab_leaderboard, R.drawable.ic_keyline_trophy),
    VIBEBENCH(R.string.tab_vibebench, R.drawable.ic_keyline_zap),
    GRID(R.string.tab_grid, R.drawable.ic_keyline_grid_2x2),
    CONNECTORS(R.string.tab_connectors, R.drawable.ic_keyline_plug),
    SKILLS(R.string.tab_skills, R.drawable.ic_keyline_sparkles),
    LOCAL_API(R.string.tab_local_api, R.drawable.ic_keyline_server),
    LOGS(R.string.tab_logs, R.drawable.ic_keyline_file_text),
    SYSTEM_MONITOR(R.string.tab_system_monitor, R.drawable.ic_keyline_gauge),
    SETTINGS(R.string.tab_settings, R.drawable.ic_keyline_settings),
    INFO(R.string.tab_info, R.drawable.ic_keyline_info),
}

@Composable
fun MainScreen() {
    val context = LocalContext.current
    val container = (context.applicationContext as VibeLocalApp).container
    val scope = rememberCoroutineScope()

    val scanVm: ScanViewModel = viewModel(factory = ScanViewModel.Factory)
    val leaderboardVm: LeaderboardViewModel = viewModel(factory = LeaderboardViewModel.Factory)
    val vibeBenchVm: VibeBenchViewModel = viewModel(factory = VibeBenchViewModel.Factory)
    val chatVm: ChatViewModel = viewModel(factory = ChatViewModel.Factory)
    val gridVm: GridViewModel = viewModel(factory = GridViewModel.Factory)
    val modelsVm: ModelsViewModel = viewModel(factory = ModelsViewModel.Factory)
    val palsVm: PalsViewModel = viewModel(factory = PalsViewModel.Factory)
    val settingsVm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
    val projectsVm: ProjectsViewModel = viewModel(factory = ProjectsViewModel.Factory)
    val downloadsVm: DownloadsViewModel = viewModel(factory = DownloadsViewModel.Factory)
    val launchVm: LaunchViewModel = viewModel(factory = LaunchViewModel.Factory)
    val apiVm: ApiServerViewModel = viewModel(factory = ApiServerViewModel.Factory)
    val logsVm: LogsViewModel = viewModel(factory = LogsViewModel.Factory)
    // System Monitor polls itself every 5 s; its ViewModel is created
    // by the screen, not here.
    val connectorsVm: ConnectorsViewModel = viewModel(factory = ConnectorsViewModel.Factory)
    val skillsVm: SkillsViewModel = viewModel(factory = SkillsViewModel.Factory)

    var destination by rememberSaveable { mutableStateOf(VibeDestination.CHAT) }
    // The destination the user came from, so a detail screen's back
    // arrow can return there (App Info has no drawer of its own — its
    // only way back used to be the system gesture).
    var previousDestination by rememberSaveable { mutableStateOf<VibeDestination?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val chatState by chatVm.state.collectAsStateWithLifecycle()

    // First run: one welcome screen, then never again.
    var showOnboarding by rememberSaveable { mutableStateOf(!container.prefs.onboardingDone) }

    // Back closes the drawer instead of leaving the app.
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    // Each screen re-reads shared prefs/files when it is shown: values
    // edited on another screen (Settings, Models) must not stay stale.
    // (Chat refreshes itself in ChatScreen; it is not listed here.)
    LaunchedEffect(destination) {
        when (destination) {
            VibeDestination.HUB -> {
                modelsVm.refreshModels()
                modelsVm.refreshFreeRam()
            }
            VibeDestination.PALS -> palsVm.refresh()
            VibeDestination.VIBEBENCH -> {
                vibeBenchVm.refreshModels()
                vibeBenchVm.refreshHistory()
            }
            VibeDestination.SETTINGS -> settingsVm.refresh()
            VibeDestination.PROJECTS -> projectsVm.refresh()
            VibeDestination.DOWNLOADS -> downloadsVm.refresh()
            VibeDestination.LAUNCH -> launchVm.refresh()
            VibeDestination.CONNECTORS -> connectorsVm.refresh()
            VibeDestination.SKILLS -> skillsVm.refresh()
            VibeDestination.LOCAL_API -> apiVm.refresh()
            VibeDestination.LOGS -> logsVm.refreshNow()
            // System Monitor polls itself every 5 s; nothing to refresh.
            else -> Unit
        }
    }

    fun shareText(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, null))
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text.isNullOrBlank()) {
                Toast.makeText(context, R.string.drawer_import_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val count = chatVm.importSessions(text)
            Toast.makeText(
                context,
                context.getString(R.string.drawer_import_done, count),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun navigateTo(dest: VibeDestination) {
        if (dest != destination) previousDestination = destination
        destination = dest
        scope.launch { drawerState.close() }
    }

    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }

    fun finishOnboarding(dest: VibeDestination) {
        container.prefs.onboardingDone = true
        showOnboarding = false
        navigateTo(dest)
    }

    if (showOnboarding) {
        OnboardingScreen(onDone = { finishOnboarding(VibeDestination.CHAT) })
        return
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(320.dp),
                drawerContainerColor = sidebarBackground(),
            ) {
                DrawerContent(
                    sessions = chatState.sessions,
                    selectionMode = chatState.selectionMode,
                    selectedSessionIds = chatState.selectedSessionIds,
                    destination = destination,
                    onNavigate = ::navigateTo,
                    onNewChat = {
                        chatVm.newChat()
                        navigateTo(VibeDestination.CHAT)
                    },
                    onNewTemporaryChat = {
                        chatVm.newTemporaryChat()
                        navigateTo(VibeDestination.CHAT)
                    },
                    onOpenSession = { id ->
                        chatVm.openSession(id)
                        navigateTo(VibeDestination.CHAT)
                    },
                    onRenameSession = { id, title -> chatVm.renameSession(id, title) },
                    onDuplicateSession = { id -> chatVm.duplicateSession(id) },
                    onDeleteSession = { id -> chatVm.deleteSession(id) },
                    onPinSession = { id, pinned -> chatVm.pinSession(id, pinned) },
                    onExportSession = { id ->
                        scope.launch {
                            chatVm.exportSessionMarkdown(id)?.let { shareText(it) }
                        }
                    },
                    onExportAll = {
                        scope.launch { shareText(chatVm.exportAllJson()) }
                    },
                    onImport = { importLauncher.launch("*/*") },
                    onToggleSelectionMode = chatVm::toggleSelectionMode,
                    onToggleSelectSession = chatVm::toggleSelectSession,
                    onSelectAllSessions = chatVm::selectAllSessions,
                    onDeleteSelected = chatVm::deleteSelected,
                    onExportSelected = {
                        scope.launch {
                            chatVm.exportSelectedMarkdown()?.let { shareText(it) }
                        }
                    },
                )
            }
        },
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                // Global safety banners (native fallback, thermal, memory).
                // Isolated in their own composable so the 2 s memory /
                // 5 s thermal polls restart only this banner column —
                // never the drawer or the screens below.
                SafetyBanners(container)

                Box(modifier = Modifier.weight(1f)) {
                    when (destination) {
                        VibeDestination.SCAN -> ScanMatchScreen(scanVm, onOpenDrawer = openDrawer)
                        VibeDestination.LEADERBOARD -> LeaderboardScreen(leaderboardVm, onOpenDrawer = openDrawer)
                        VibeDestination.VIBEBENCH -> VibeBenchScreen(vibeBenchVm, onOpenDrawer = openDrawer, onShareText = ::shareText)
                        VibeDestination.CHAT -> ChatScreen(
                            onOpenDrawer = openDrawer,
                            onNavigateModels = { destination = VibeDestination.HUB },
                            onNavigatePals = { destination = VibeDestination.PALS },
                            onNavigateSettings = { destination = VibeDestination.SETTINGS },
                            onShareText = ::shareText,
                            viewModel = chatVm,
                        )
                        VibeDestination.GRID -> GridScreen(gridVm, onOpenDrawer = openDrawer)
                        VibeDestination.HUB -> HubScreen(
                            onNavigateChat = {
                                modelsVm.refreshModels()
                                chatVm.refreshModels()
                                destination = VibeDestination.CHAT
                            },
                            onOpenDrawer = openDrawer,
                            viewModel = modelsVm,
                        )
                        VibeDestination.PROJECTS -> ProjectsScreen(
                            onOpenThread = { id ->
                                chatVm.openSession(id)
                                destination = VibeDestination.CHAT
                            },
                            onOpenDrawer = openDrawer,
                            viewModel = projectsVm,
                        )
                        VibeDestination.DOWNLOADS -> DownloadsScreen(
                            onNavigateChat = { destination = VibeDestination.CHAT },
                            onOpenDrawer = openDrawer,
                            viewModel = downloadsVm,
                        )
                        VibeDestination.LAUNCH -> LaunchScreen(onOpenDrawer = openDrawer, viewModel = launchVm)
                        VibeDestination.PALS -> PalsScreen(
                            onStartChat = { pal ->
                                chatVm.newChat()
                                chatVm.setPal(pal)
                                destination = VibeDestination.CHAT
                            },
                            onOpenDrawer = openDrawer,
                            viewModel = palsVm,
                        )
                        VibeDestination.CONNECTORS -> ConnectorsScreen(onOpenDrawer = openDrawer, viewModel = connectorsVm)
                        VibeDestination.SKILLS -> SkillsScreen(onOpenDrawer = openDrawer, viewModel = skillsVm)
                        VibeDestination.LOCAL_API -> ApiServerScreen(onOpenDrawer = openDrawer, viewModel = apiVm)
                        VibeDestination.LOGS -> LogsScreen(
                            onShareText = ::shareText,
                            onOpenDrawer = openDrawer,
                            viewModel = logsVm,
                        )
                        VibeDestination.SYSTEM_MONITOR -> SystemMonitorScreen(onOpenDrawer = openDrawer)
                        VibeDestination.SETTINGS -> SettingsScreen(
                            onNavigateAssistants = { destination = VibeDestination.PALS },
                            onNavigateConnectors = { destination = VibeDestination.CONNECTORS },
                            onNavigateSkills = { destination = VibeDestination.SKILLS },
                            onNavigateApi = { destination = VibeDestination.LOCAL_API },
                            onNavigateMonitor = { destination = VibeDestination.SYSTEM_MONITOR },
                            onOpenDrawer = openDrawer,
                            viewModel = settingsVm,
                        )
                        VibeDestination.INFO -> AppInfoScreen(
                            onBack = { navigateTo(previousDestination ?: VibeDestination.CHAT) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Global safety banners (native fallback, thermal, memory). This is a
 * separate composable on purpose: it is the only place that reads the
 * memory guard (2 s poll) and thermal governor (5 s poll) states, so
 * those polls restart just this banner column — never the drawer or
 * the screens. Before this, the reads lived in MainScreen's content
 * lambda and every poll re-ran the whole content scope.
 */
@Composable
private fun SafetyBanners(container: AppContainer) {
    val memory by container.memoryGuard.state.collectAsStateWithLifecycle()
    val thermal by container.thermalGovernor.state.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!container.repository.nativeAvailable) {
            ErrorBanner(
                stringResource(R.string.banner_native_missing_title) + "\n" +
                    stringResource(
                        R.string.banner_native_missing_detail,
                        container.repository.nativeLoadError ?: "?",
                    ),
            )
        }
        if (thermal.inferencePaused) {
            WarningBanner(
                stringResource(R.string.banner_thermal_paused, thermalDescription(thermal)),
            )
        } else if (thermal.throttling) {
            WarningBanner(
                stringResource(R.string.banner_thermal_throttle, thermalDescription(thermal)),
            )
        }
        if (memory.lowMemory) {
            WarningBanner(stringResource(R.string.banner_low_memory))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerContent(
    sessions: List<ChatSessionMeta>,
    selectionMode: Boolean,
    selectedSessionIds: Set<String>,
    destination: VibeDestination,
    onNavigate: (VibeDestination) -> Unit,
    onNewChat: () -> Unit,
    onNewTemporaryChat: () -> Unit,
    onOpenSession: (String) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onDuplicateSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onPinSession: (String, Boolean) -> Unit,
    onExportSession: (String) -> Unit,
    onExportAll: () -> Unit,
    onImport: () -> Unit,
    onToggleSelectionMode: () -> Unit,
    onToggleSelectSession: (String) -> Unit,
    onSelectAllSessions: () -> Unit,
    onDeleteSelected: () -> Unit,
    onExportSelected: () -> Unit,
) {
    // The rename target is an id (not the whole meta) so the dialog and
    // its typed text survive rotation.
    var renameTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameText by rememberSaveable { mutableStateOf("") }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            // Brand header: the logo mark + app name. The yellow logo is a
            // brand moment, not a button colour.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 16.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.vibe_local_logo),
                    contentDescription = stringResource(R.string.info_logo_desc),
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = sidebarForeground(),
                )
            }
        }
        items(VibeDestination.entries, key = { it.name }) { dest ->
            val selected = destination == dest
            NavigationDrawerItem(
                label = {
                    Text(
                        stringResource(dest.labelRes),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                selected = selected,
                onClick = { onNavigate(dest) },
                icon = {
                    Icon(
                        painter = painterResource(dest.iconRes),
                        contentDescription = null,
                        tint = if (selected) sidebarPrimaryForeground() else sidebarForeground(),
                        modifier = Modifier.size(24.dp),
                    )
                },
                colors = NavigationDrawerItemDefaults.colors(
                    selectedContainerColor = sidebarPrimary(),
                    selectedIconColor = sidebarPrimaryForeground(),
                    selectedTextColor = sidebarPrimaryForeground(),
                    unselectedContainerColor = sidebarBackground(),
                    unselectedIconColor = sidebarForeground(),
                    unselectedTextColor = sidebarForeground(),
                ),
            )
        }
        item {
            Button(
                onClick = onNewChat,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_message_square_plus),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.drawer_new_chat))
            }
            TextButton(
                onClick = onNewTemporaryChat,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_history),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.drawer_temporary_chat))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.drawer_history_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = sidebarForeground(),
                    modifier = Modifier.weight(1f).padding(top = 12.dp),
                )
                TextButton(onClick = onToggleSelectionMode) {
                    Text(
                        if (selectionMode) stringResource(R.string.drawer_done)
                        else stringResource(R.string.drawer_select),
                    )
                }
            }
            if (selectionMode) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onSelectAllSessions) {
                        Text(stringResource(R.string.drawer_select_all))
                    }
                    TextButton(
                        onClick = onDeleteSelected,
                        enabled = selectedSessionIds.isNotEmpty(),
                    ) { Text(stringResource(R.string.drawer_delete_selected)) }
                    TextButton(
                        onClick = onExportSelected,
                        enabled = selectedSessionIds.isNotEmpty(),
                    ) { Text(stringResource(R.string.drawer_export_selected)) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onExportAll) {
                    Text(stringResource(R.string.drawer_export_all))
                }
                TextButton(onClick = onImport) {
                    Text(stringResource(R.string.drawer_import))
                }
            }
        }

        val groups = remember(sessions) { groupSessions(sessions) }
        groups.forEach { (groupLabelRes, sessions) ->
            item {
                Text(
                    text = stringResource(groupLabelRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
            }
            items(sessions, key = { it.id }) { session ->
                var menuExpanded by remember { mutableStateOf(false) }
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    if (selectionMode) {
                                        onToggleSelectSession(session.id)
                                    } else {
                                        onOpenSession(session.id)
                                    }
                                },
                                onLongClick = { menuExpanded = true },
                            )
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selectionMode) {
                            Checkbox(
                                checked = session.id in selectedSessionIds,
                                onCheckedChange = { onToggleSelectSession(session.id) },
                            )
                        }
                        Text(
                            text = session.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (session.pinned) stringResource(R.string.drawer_unpin)
                                    else stringResource(R.string.drawer_pin),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onPinSession(session.id, !session.pinned)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.drawer_rename)) },
                            onClick = {
                                menuExpanded = false
                                renameTargetId = session.id
                                renameText = session.title
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.drawer_duplicate)) },
                            onClick = { menuExpanded = false; onDuplicateSession(session.id) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.drawer_export)) },
                            onClick = { menuExpanded = false; onExportSession(session.id) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.drawer_select_item)) },
                            onClick = {
                                menuExpanded = false
                                if (!selectionMode) onToggleSelectionMode()
                                onToggleSelectSession(session.id)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.drawer_delete)) },
                            onClick = { menuExpanded = false; onDeleteSession(session.id) },
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    val renameSession = renameTargetId?.let { id ->
        sessions.firstOrNull { it.id == id }
    }
    renameSession?.let { session ->
        AlertDialog(
            onDismissRequest = { renameTargetId = null },
            title = { Text(stringResource(R.string.chat_rename_title)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameSession(session.id, renameText)
                    renameTargetId = null
                }) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetId = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

/** Groups sessions into Pinned / Today / Yesterday / This week / Last week / Older. */
private fun groupSessions(
    sessions: List<ChatSessionMeta>,
): List<Pair<Int, List<ChatSessionMeta>>> {
    fun startOfDay(daysAgo: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
        return cal.timeInMillis
    }
    val today = startOfDay(0)
    val yesterday = startOfDay(1)
    val weekAgo = startOfDay(7)
    val twoWeeksAgo = startOfDay(14)
    val pinned = sessions.filter { it.pinned }.sortedByDescending { it.updatedAtMs }
    val rest = sessions.filter { !it.pinned }
    val groups = mutableListOf<Pair<Int, List<ChatSessionMeta>>>()
    if (pinned.isNotEmpty()) groups += R.string.drawer_group_pinned to pinned
    val todayList = rest.filter { it.updatedAtMs >= today }.sortedByDescending { it.updatedAtMs }
    if (todayList.isNotEmpty()) groups += R.string.drawer_group_today to todayList
    val yesterdayList = rest.filter { it.updatedAtMs in yesterday until today }.sortedByDescending { it.updatedAtMs }
    if (yesterdayList.isNotEmpty()) groups += R.string.drawer_group_yesterday to yesterdayList
    val weekList = rest.filter { it.updatedAtMs in weekAgo until yesterday }.sortedByDescending { it.updatedAtMs }
    if (weekList.isNotEmpty()) groups += R.string.drawer_group_week to weekList
    val lastWeekList = rest.filter { it.updatedAtMs in twoWeeksAgo until weekAgo }.sortedByDescending { it.updatedAtMs }
    if (lastWeekList.isNotEmpty()) groups += R.string.drawer_group_last_week to lastWeekList
    val older = rest.filter { it.updatedAtMs < twoWeeksAgo }.sortedByDescending { it.updatedAtMs }
    if (older.isNotEmpty()) groups += R.string.drawer_group_older to older
    return groups
}

@Composable
private fun thermalDescription(state: ThermalGovernor.ThermalState): String {
    val celsius = state.effectiveCelsius
    if (celsius != null) return stringResource(R.string.units_celsius, celsius)
    state.nativeState?.let { return it }
    return stringResource(thermalStatusRes(state.powerStatus))
}

private fun thermalStatusRes(status: Int): Int = when (status) {
    PowerManager.THERMAL_STATUS_NONE -> R.string.thermal_status_none
    PowerManager.THERMAL_STATUS_LIGHT -> R.string.thermal_status_light
    PowerManager.THERMAL_STATUS_MODERATE -> R.string.thermal_status_moderate
    PowerManager.THERMAL_STATUS_SEVERE -> R.string.thermal_status_severe
    PowerManager.THERMAL_STATUS_CRITICAL -> R.string.thermal_status_critical
    PowerManager.THERMAL_STATUS_EMERGENCY -> R.string.thermal_status_emergency
    PowerManager.THERMAL_STATUS_SHUTDOWN -> R.string.thermal_status_shutdown
    else -> R.string.thermal_status_none
}
