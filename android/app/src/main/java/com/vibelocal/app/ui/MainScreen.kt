package com.vibelocal.app.ui

import android.content.Intent
import android.os.PowerManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.AppContainer
import com.vibelocal.app.R
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.ThermalGovernor
import com.vibelocal.app.ui.api.ApiServerScreen
import com.vibelocal.app.ui.api.ApiServerViewModel
import com.vibelocal.app.ui.chats.ChatsScreen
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
import com.vibelocal.app.ui.monitor.MonitorUiState
import com.vibelocal.app.ui.monitor.SystemMonitorScreen
import com.vibelocal.app.ui.monitor.SystemMonitorViewModel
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

/**
 * Drawer-first navigation (parity spec §1). There is deliberately NO bottom
 * bar — the reference has none, and the old 5-tab bar (whose "Leaderboard"
 * label wrapped at 390 px) is deleted. The drawer is the primary nav.
 *
 * The drawer itself holds only five items (redesign): Models, Skills,
 * Connectors, Projects, Chats — plus New Chat and the live status strip
 * at the top, and the chat search bar + Settings pinned at the bottom.
 * Every other destination moved into Settings as a grouped-card row, so
 * all 35 PARITY routes stay reachable; the thread history moved to the
 * Chats screen.
 *
 * Icons are stroke drawables ONLY, each with an EXPLICIT tint (selected /
 * unselected from the sidebar tokens). The drawables' own
 * `?android:attr/colorControlNormal` resolves from the framework theme,
 * not the Compose theme, so an untinted site would be wrong.
 */
enum class VibeDestination(val labelRes: Int, val iconRes: Int) {
    CHAT(R.string.tab_chat, R.drawable.ic_keyline_message_square),
    /** The chat-threads list. The drawer shows this as "Chats"; the
     * chat home itself stays CHAT. */
    CHATS(R.string.drawer_history_title, R.drawable.ic_keyline_message_square),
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
    // here (not by the screen) so the drawer live strip reads the SAME
    // state — one /proc/stat reader, not two. The screen below gets
    // this same instance.
    val monitorVm: SystemMonitorViewModel = viewModel(factory = SystemMonitorViewModel.Factory)
    val monitorState by monitorVm.state.collectAsStateWithLifecycle()
    val connectorsVm: ConnectorsViewModel = viewModel(factory = ConnectorsViewModel.Factory)
    val skillsVm: SkillsViewModel = viewModel(factory = SkillsViewModel.Factory)

    var destination by rememberSaveable { mutableStateOf(VibeDestination.CHAT) }
    // Chat search query, shared by the drawer search bar and the
    // Chats screen's search field (the drawer bar only focuses it).
    var chatSearchQuery by rememberSaveable { mutableStateOf("") }
    // Incremented when the drawer search bar is tapped; the Chats
    // screen focuses its search field on a change.
    var chatSearchFocusToken by rememberSaveable { mutableStateOf(0) }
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
                    monitorState = monitorState,
                    destination = destination,
                    onNavigate = ::navigateTo,
                    onNewChat = {
                        chatVm.newChat()
                        navigateTo(VibeDestination.CHAT)
                    },
                    onSearchChats = {
                        chatSearchFocusToken++
                        navigateTo(VibeDestination.CHATS)
                    },
                    onNavigateSettings = { navigateTo(VibeDestination.SETTINGS) },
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
                        VibeDestination.CHATS -> ChatsScreen(
                            sessions = chatState.sessions,
                            selectionMode = chatState.selectionMode,
                            selectedSessionIds = chatState.selectedSessionIds,
                            searchQuery = chatSearchQuery,
                            onSearchQueryChange = { chatSearchQuery = it },
                            searchFocusToken = chatSearchFocusToken,
                            onOpenDrawer = openDrawer,
                            onNewChat = {
                                chatVm.newChat()
                                destination = VibeDestination.CHAT
                            },
                            onNewTemporaryChat = {
                                chatVm.newTemporaryChat()
                                destination = VibeDestination.CHAT
                            },
                            onOpenSession = { id ->
                                chatVm.openSession(id)
                                destination = VibeDestination.CHAT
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
                        VibeDestination.SYSTEM_MONITOR -> SystemMonitorScreen(
                            onOpenDrawer = openDrawer,
                            viewModel = monitorVm,
                        )
                        VibeDestination.SETTINGS -> SettingsScreen(
                            onNavigateAssistants = { destination = VibeDestination.PALS },
                            onNavigateConnectors = { destination = VibeDestination.CONNECTORS },
                            onNavigateSkills = { destination = VibeDestination.SKILLS },
                            onNavigateApi = { destination = VibeDestination.LOCAL_API },
                            onNavigateMonitor = { destination = VibeDestination.SYSTEM_MONITOR },
                            onNavigateHub = { destination = VibeDestination.HUB },
                            onNavigateDownloads = { destination = VibeDestination.DOWNLOADS },
                            onNavigateScan = { destination = VibeDestination.SCAN },
                            onNavigateLaunch = { destination = VibeDestination.LAUNCH },
                            onNavigateGrid = { destination = VibeDestination.GRID },
                            onNavigateVibeBench = { destination = VibeDestination.VIBEBENCH },
                            onNavigateLogs = { destination = VibeDestination.LOGS },
                            onNavigateProjects = { destination = VibeDestination.PROJECTS },
                            onNavigateInfo = { destination = VibeDestination.INFO },
                            onBack = { navigateTo(previousDestination ?: VibeDestination.CHAT) },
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

/**
 * Drawer (redesign): five items only — Models, Skills, Connectors,
 * Projects, Chats — in that order. No brand header, no history, no
 * Upgrade Plan, no profile row. Top: New Chat + the live status
 * strip. Bottom (pinned, not scrolling): the chat search bar +
 * Settings. Everything else that used to live here now lives in
 * Settings (destinations) or the Chats screen (thread history).
 *
 * The live strip reads the shared System Monitor state (5 s poll,
 * one /proc/stat reader for the whole app), so opening the drawer
 * adds no second sampler.
 */
@Composable
private fun DrawerContent(
    monitorState: MonitorUiState,
    destination: VibeDestination,
    onNavigate: (VibeDestination) -> Unit,
    onNewChat: () -> Unit,
    onSearchChats: () -> Unit,
    onNavigateSettings: () -> Unit,
) {
    // The Hub destination is labelled "Models" here (the Hub screen
    // itself keeps its name); the rest use their tab labels.
    val drawerItems = listOf(
        VibeDestination.HUB to R.string.drawer_models,
        VibeDestination.SKILLS to R.string.tab_skills,
        VibeDestination.CONNECTORS to R.string.tab_connectors,
        VibeDestination.PROJECTS to R.string.tab_projects,
        VibeDestination.CHATS to R.string.drawer_history_title,
    )
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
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
            }
            item {
                LiveStatusStrip(
                    state = monitorState,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }
            items(drawerItems, key = { it.first.name }) { (dest, labelRes) ->
                val selected = destination == dest
                NavigationDrawerItem(
                    label = {
                        Text(
                            stringResource(labelRes),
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
        }
        // Bottom, pinned: the chat search bar + Settings. The search
        // bar opens the Chats screen and focuses its search field;
        // the query itself lives in MainScreen and is shared.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = onSearchChats,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_search),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.drawer_search_chats),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onNavigateSettings) {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_settings),
                    contentDescription = stringResource(R.string.tab_settings),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/**
 * Live status strip: five cells — CPU, RAM, battery, temperature,
 * NPU — each with a Keyline icon, a small vertical bar above it
 * acting as a level meter, and the live value. Values come from the
 * shared System Monitor state and refresh every 5 s while the app
 * runs, so the strip is live the moment the drawer opens.
 *
 * Bar scales: CPU / RAM / battery are 0–100 %; temperature maps
 * 15–45 °C to 0–1 (a battery at 25–40 °C sits mid-bar; the source
 * is the battery temperature sensor, EXTRA_TEMPERATURE — the SoC
 * die temperature has no public API). The NPU bar is always empty:
 * there is no usage percentage to show until NPU execution lands;
 * the cell shows detection state only ("Hexagon" / "Not detected").
 * The CPU cell shows usage when its delta is available, else the
 * idle share from the same sample, labelled idle — never n/a on a
 * real device — and the bar follows whichever number is shown.
 *
 * Spacing: five equal cells, each exactly a fifth of the width with
 * centred content, so the gaps between cells are identical.
 * SpaceEvenly used to size cells to their content (the NPU cell's
 * "Not detected" is far wider than "59%"), which made the gaps
 * uneven — the widest cell stole space from the rest.
 */
@Composable
private fun LiveStatusStrip(state: MonitorUiState, modifier: Modifier = Modifier) {
    val notAvailable = stringResource(R.string.common_not_available)
    Row(
        modifier = modifier.fillMaxWidth(),
    ) {
        StatusCell(
            iconRes = R.drawable.ic_keyline_cpu,
            label = stringResource(R.string.strip_cpu),
            value = state.cpuPercent?.let { "%.0f%%".format(it) }
                ?: state.cpuIdlePercent?.let { stringResource(R.string.strip_cpu_idle, it) }
                ?: notAvailable,
            fraction = ((state.cpuPercent ?: state.cpuIdlePercent) ?: 0.0) / 100.0,
            modifier = Modifier.weight(1f),
        )
        StatusCell(
            iconRes = R.drawable.ic_keyline_circuit_board,
            label = stringResource(R.string.strip_ram),
            value = "%.0f%%".format(state.ramPercent),
            fraction = state.ramPercent / 100.0,
            modifier = Modifier.weight(1f),
        )
        StatusCell(
            iconRes = R.drawable.ic_keyline_battery_medium,
            label = stringResource(R.string.strip_battery),
            value = state.batteryPercent?.let { "$it%" } ?: notAvailable,
            fraction = (state.batteryPercent ?: 0) / 100.0,
            modifier = Modifier.weight(1f),
        )
        StatusCell(
            iconRes = R.drawable.ic_keyline_thermometer,
            label = stringResource(R.string.strip_temp),
            value = state.batteryTempCelsius?.let { "%.0f°C".format(it) } ?: notAvailable,
            fraction = ((state.batteryTempCelsius ?: 15.0) - 15.0) / 30.0,
            modifier = Modifier.weight(1f),
        )
        StatusCell(
            iconRes = R.drawable.ic_keyline_brain,
            label = stringResource(R.string.strip_npu),
            value = state.npuLabel ?: stringResource(R.string.strip_npu_not_detected),
            fraction = 0.0,
            modifier = Modifier.weight(1f),
        )
    }
}

/** One strip cell: vertical level bar, icon, label, value. */
@Composable
private fun StatusCell(
    iconRes: Int,
    label: String,
    value: String,
    fraction: Double,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Vertical level bar: track + fill from the bottom.
        Box(
            modifier = Modifier
                .size(width = 6.dp, height = 28.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(fraction.toFloat().coerceIn(0f, 1f))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        Spacer(Modifier.height(6.dp))
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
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
