package com.vibelocal.app.ui

import android.content.Intent
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.AppContainer
import com.vibelocal.app.R
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.ThermalGovernor
import com.vibelocal.app.data.ChatSessionMeta
import com.vibelocal.app.data.TemperatureUnit
import com.vibelocal.app.data.convert
import com.vibelocal.app.data.format
import com.vibelocal.app.ui.api.ApiServerScreen
import com.vibelocal.app.ui.api.ApiServerViewModel
import com.vibelocal.app.ui.chat.ChatScreen
import com.vibelocal.app.ui.chat.ChatUiState
import com.vibelocal.app.ui.chat.ChatViewModel
import com.vibelocal.app.ui.chats.ChatHistoryThreadRow
import com.vibelocal.app.ui.chats.sortedChatSessions
import com.vibelocal.app.ui.common.ErrorBanner
import com.vibelocal.app.ui.common.HoldToConfirmButton
import com.vibelocal.app.ui.common.MorphChevron
import com.vibelocal.app.ui.common.liquidMetalRing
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
import com.vibelocal.app.ui.projects.ProjectEditorDialog
import com.vibelocal.app.ui.projects.ProjectRow
import com.vibelocal.app.ui.projects.ProjectsScreen
import com.vibelocal.app.ui.projects.ProjectsViewModel
import com.vibelocal.app.ui.scan.ScanMatchScreen
import com.vibelocal.app.ui.scan.ScanViewModel
import com.vibelocal.app.ui.settings.SettingsPage
import com.vibelocal.app.ui.settings.SettingsScreen
import com.vibelocal.app.ui.settings.SettingsViewModel
import com.vibelocal.app.ui.skills.SkillsScreen
import com.vibelocal.app.ui.skills.SkillsViewModel
import com.vibelocal.app.ui.theme.VibeSpacing
import com.vibelocal.app.ui.theme.hairlineColor
import com.vibelocal.app.ui.theme.kimiDrawerMutedTextColor
import com.vibelocal.app.ui.theme.kimiDrawerBottomSurfaceColor
import com.vibelocal.app.ui.theme.kimiDrawerSurfaceColor
import com.vibelocal.app.ui.theme.kimiMutedTextColor
import com.vibelocal.app.ui.theme.kimiSoftShadow
import com.vibelocal.app.ui.theme.ringArcColor
import com.vibelocal.app.ui.theme.ringTrackColor
import com.vibelocal.app.ui.theme.sidebarBackground
import com.vibelocal.app.ui.theme.sidebarForeground
import com.vibelocal.app.ui.vibebench.VibeBenchScreen
import com.vibelocal.app.ui.vibebench.VibeBenchViewModel
import kotlinx.coroutines.launch

/**
 * Drawer-first navigation (parity spec §1). There is deliberately NO bottom
 * bar — the reference has none, and the old 5-tab bar (whose "Leaderboard"
 * label wrapped at 390 px) is deleted. The drawer is the primary nav.
 *
 * The drawer itself holds three menu items (redesign): Models, Skills,
 * Connectors — plus New Chat and the live status strip at the top, the
 * Projects and Chat history sections below them, and the chat search
 * bar + Settings pinned at the bottom. Every other destination moved
 * into Settings as a grouped-card row, so all 35 PARITY routes stay
 * reachable; the full Projects screen is still reachable from
 * Settings, and the thread history lives in the drawer itself.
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
    // here (not by the screen) so the drawer live strip reads the SAME
    // state — one sampler, not two. The screen below gets
    // this same instance.
    val monitorVm: SystemMonitorViewModel = viewModel(factory = SystemMonitorViewModel.Factory)
    val monitorState by monitorVm.state.collectAsStateWithLifecycle()
    val connectorsVm: ConnectorsViewModel = viewModel(factory = ConnectorsViewModel.Factory)
    val skillsVm: SkillsViewModel = viewModel(factory = SkillsViewModel.Factory)

    var destination by rememberSaveable { mutableStateOf(VibeDestination.CHAT) }
    // Chat search query, shared by the drawer's bottom search field
    // and the Chat history section it filters.
    var chatSearchQuery by rememberSaveable { mutableStateOf("") }
    // The project to open (detail view) when navigating to PROJECTS
    // from the drawer section; null when arriving from Settings.
    // Spent when leaving PROJECTS (see the LaunchedEffect below).
    var projectsOpenId by rememberSaveable { mutableStateOf<String?>(null) }
    // Bumped on every drawer project tap so tapping the same project
    // twice in a row still re-selects it in ProjectsScreen.
    var projectsOpenToken by rememberSaveable { mutableStateOf(0) }
    // Settings sub-page to open directly (PROVIDERS from the model
    // picker's Context length row); null = the landing page. Spent
    // by SettingsScreen on arrival, so a later plain visit lands
    // on the landing page again.
    var settingsStartPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    // Page-over-drawer mechanics (user, 2026-12-12: "don't make the
    // menu full-width; corners like the photo — as if the chat page
    // was higher and the menu under it"): the drawer lives UNDER the
    // page; opening slides the page right by [drawerProgress] of the
    // drawer width, rounding its corners and lifting its shadow as
    // it goes (Kimi). No scrim — the page stays bright.
    val drawerProgress = remember { Animatable(0f) }
    var drawerOpenTarget by rememberSaveable { mutableStateOf(false) }
    fun setDrawerOpen(open: Boolean) {
        drawerOpenTarget = open
        scope.launch {
            drawerProgress.animateTo(
                if (open) 1f else 0f,
                animationSpec = tween(durationMillis = 320),
            )
        }
    }
    val chatState by chatVm.state.collectAsStateWithLifecycle()

    // First run: one welcome screen, then never again.
    var showOnboarding by rememberSaveable { mutableStateOf(!container.prefs.onboardingDone) }

    // Idle auto-unload only counts while the app is in the background:
    // the model stays loaded while the app is open, and unloads after
    // the configured idle time once it is left alone. ON_START also
    // fires on first composition (harmless: nothing is loaded yet).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> container.idleTimer.onAppForegrounded()
                Lifecycle.Event.ON_STOP -> container.idleTimer.onAppBackgrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Back closes the drawer first instead of leaving the app.
    BackHandler(enabled = drawerOpenTarget || drawerProgress.value > 0.01f) {
        setDrawerOpen(false)
    }

    fun navigateTo(dest: VibeDestination) {
        destination = dest
        setDrawerOpen(false)
    }

    // Back on any destination other than Chat returns home instead of
    // leaving the app. Child screens register their own handlers later
    // (a Settings sub-page, an open project detail), so those win
    // while they are enabled and this one only fires at top level.
    BackHandler(enabled = destination != VibeDestination.CHAT && !drawerOpenTarget) {
        navigateTo(VibeDestination.CHAT)
    }

    // Each screen re-reads shared prefs/files when it is shown: values
    // edited on another screen (Settings, Models) must not stay stale.
    // (Chat refreshes itself in ChatScreen; it is not listed here.)
    LaunchedEffect(destination) {
        // A drawer project tap pre-selects its detail; once we leave
        // Projects the pre-selection is spent, so arriving from
        // Settings later shows the plain list.
        if (destination != VibeDestination.PROJECTS) projectsOpenId = null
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

    // Fresh project data the moment the drawer opens: the Projects
    // section lists live projects, and edits made on the Projects
    // screen must not stay stale behind it.
    LaunchedEffect(drawerOpenTarget) {
        if (drawerOpenTarget) projectsVm.refresh()
    }

    fun shareText(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, null))
    }

    val openDrawer: () -> Unit = { setDrawerOpen(true) }

    fun finishOnboarding(dest: VibeDestination) {
        container.prefs.onboardingDone = true
        showOnboarding = false
        navigateTo(dest)
    }

    if (showOnboarding) {
        OnboardingScreen(onDone = { finishOnboarding(VibeDestination.CHAT) })
        return
    }

    // Page-over-drawer (Kimi mechanics, measured from
    // 1000058171_4_hply.png, 920 px = 411 dp, 2.238 px/dp): the
    // drawer is UNDER the page. Open, the page's left edge sits at
    // x~783 px (85% — 332 dp of 390, a 58 dp peek, NOT full-width),
    // its top/bottom edges inset ~42 px = 19 dp (scaleY ~0.958),
    // left corners rounded r~65 px = 29 dp (circle fit on both
    // corners), and a soft shadow falls left onto the sheet:
    // #F5F5F5 darkening to #E9E9E9 at the edge over ~35 px = 16 dp
    // (peak ~5% black). No scrim; the page stays bright (#F9F9F9).
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(sidebarBackground()),
    ) {
        val density = LocalDensity.current
        // 332 dp on a 390 dp phone; narrower screens keep the same
        // 85% proportion so the peek never vanishes.
        val drawerWidth = minOf(332.dp, maxWidth * 0.85f)
        val drawerWidthPx = with(density) { drawerWidth.toPx() }
        val progress = drawerProgress.value

        // Horizontal drag that follows the finger, then settles by
        // position/velocity. Used on the left edge strip (closed:
        // swipe in to open — inside chat's 40 dp swipe-to-reply
        // reserve, so the two never fight), on the peek (open:
        // swipe/tap to close) and on the drawer itself (open:
        // swipe left to close; vertical drawer scrolling is
        // untouched — this detector only claims horizontal drags).
        val drawerDrag = Modifier.pointerInput(drawerWidthPx) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    setDrawerOpen(drawerProgress.value > 0.5f)
                },
                onDragCancel = {
                    setDrawerOpen(drawerProgress.value > 0.5f)
                },
            ) { change, dragAmount ->
                change.consume()
                val next = (drawerProgress.value + dragAmount / drawerWidthPx)
                    .coerceIn(0f, 1f)
                scope.launch { drawerProgress.snapTo(next) }
            }
        }

        // The drawer, under the page. It carries its own system-bar
        // insets (the old ModalDrawerSheet did this implicitly).
        Box(
            modifier = Modifier
                .width(drawerWidth)
                .fillMaxHeight()
                .then(if (progress > 0.01f) drawerDrag else Modifier)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
        DrawerContent(
            // The New chat capsule's liquid-metal ring animates
            // only while the drawer is actually visible.
            visible = progress > 0.01f,
            monitorState = monitorState,
            destination = destination,
            chatState = chatState,
            projectsVm = projectsVm,
            chatSearchQuery = chatSearchQuery,
            onChatSearchQueryChange = { chatSearchQuery = it },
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
            onArchiveSession = { id -> chatVm.archiveSession(id) },
            onDeleteSession = { id -> chatVm.deleteSession(id) },
            onPinSession = { id, pinned -> chatVm.pinSession(id, pinned) },
            onExportSession = { id ->
                scope.launch {
                    chatVm.exportSessionMarkdown(id)?.let { shareText(it) }
                }
            },
            onToggleSelectionMode = chatVm::toggleSelectionMode,
            onToggleSelectSession = chatVm::toggleSelectSession,
            onSelectAllSessions = chatVm::selectAllSessions,
            onDeleteSelected = chatVm::deleteSelected,
            onExportSelected = {
                scope.launch {
                    chatVm.exportSelectedMarkdown()?.let { shareText(it) }
                }
            },
            onOpenProject = { id ->
                projectsOpenId = id
                projectsOpenToken++
                navigateTo(VibeDestination.PROJECTS)
            },
            onNavigateSettings = { navigateTo(VibeDestination.SETTINGS) },
        )
        }

        // The page, above the drawer: translated right, corners
        // rounded and shadow lifted in proportion to progress.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = drawerWidthPx * progress
                    scaleY = 1f - 0.042f * progress
                    shape = RoundedCornerShape(29.dp * progress)
                    clip = progress > 0.001f
                    shadowElevation = with(density) { (24.dp * progress).toPx() }
                    ambientShadowColor = Color.Black.copy(alpha = 0.05f)
                    spotShadowColor = Color.Black.copy(alpha = 0.08f)
                }
                .background(MaterialTheme.colorScheme.background),
        ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            // Explicit, though it is the Material 3 default: every
            // destination below relies on this padding carrying the
            // status-bar inset (edge-to-edge is on in
            // MainActivity), so screens add only their own
            // breathing room on top of it — e.g. the chat top bar's
            // 24 dp camera-hole clearance. Removing this would put
            // every top bar under the punch-hole camera.
            contentWindowInsets = WindowInsets.systemBars,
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
                        VibeDestination.SCAN -> ScanMatchScreen(scanVm, onBack = { navigateTo(VibeDestination.CHAT) })
                        VibeDestination.LEADERBOARD -> LeaderboardScreen(leaderboardVm, onBack = { navigateTo(VibeDestination.CHAT) })
                        VibeDestination.VIBEBENCH -> VibeBenchScreen(vibeBenchVm, onBack = { navigateTo(VibeDestination.CHAT) }, onShareText = ::shareText)
                        VibeDestination.CHAT -> ChatScreen(
                            onOpenDrawer = openDrawer,
                            onNavigateModels = { destination = VibeDestination.HUB },
                            onNavigateSettings = { destination = VibeDestination.SETTINGS },
                            onNavigateModelDefaults = {
                                settingsStartPage = SettingsPage.PROVIDERS
                                destination = VibeDestination.SETTINGS
                            },
                            onShareText = ::shareText,
                            drawerOpen = drawerOpenTarget,
                            viewModel = chatVm,
                        )
                        VibeDestination.GRID -> GridScreen(gridVm, onBack = { navigateTo(VibeDestination.CHAT) })
                        VibeDestination.HUB -> HubScreen(
                            onNavigateChat = {
                                modelsVm.refreshModels()
                                chatVm.refreshModels()
                                destination = VibeDestination.CHAT
                            },
                            onBack = { navigateTo(VibeDestination.CHAT) },
                            viewModel = modelsVm,
                        )
                        VibeDestination.PROJECTS -> ProjectsScreen(
                            onOpenThread = { id ->
                                chatVm.openSession(id)
                                destination = VibeDestination.CHAT
                            },
                            onBack = { navigateTo(VibeDestination.CHAT) },
                            viewModel = projectsVm,
                            openProjectId = projectsOpenId,
                            openProjectToken = projectsOpenToken,
                        )
                        VibeDestination.DOWNLOADS -> DownloadsScreen(
                            onNavigateChat = { destination = VibeDestination.CHAT },
                            onBack = { navigateTo(VibeDestination.CHAT) },
                            viewModel = downloadsVm,
                        )
                        VibeDestination.LAUNCH -> LaunchScreen(onBack = { navigateTo(VibeDestination.CHAT) }, viewModel = launchVm)
                        VibeDestination.PALS -> PalsScreen(
                            onStartChat = { pal ->
                                chatVm.newChat()
                                chatVm.setPal(pal)
                                destination = VibeDestination.CHAT
                            },
                            onBack = { navigateTo(VibeDestination.CHAT) },
                            viewModel = palsVm,
                        )
                        VibeDestination.CONNECTORS -> ConnectorsScreen(onBack = { navigateTo(VibeDestination.CHAT) }, viewModel = connectorsVm)
                        VibeDestination.SKILLS -> SkillsScreen(onBack = { navigateTo(VibeDestination.CHAT) }, viewModel = skillsVm)
                        VibeDestination.LOCAL_API -> ApiServerScreen(onBack = { navigateTo(VibeDestination.CHAT) }, viewModel = apiVm)
                        VibeDestination.LOGS -> LogsScreen(
                            onShareText = ::shareText,
                            onBack = { navigateTo(VibeDestination.CHAT) },
                            viewModel = logsVm,
                        )
                        VibeDestination.SYSTEM_MONITOR -> SystemMonitorScreen(
                            onBack = { navigateTo(VibeDestination.CHAT) },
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
                            onBack = { navigateTo(VibeDestination.CHAT) },
                            initialPage = settingsStartPage,
                            onInitialPageConsumed = { settingsStartPage = null },
                            viewModel = settingsVm,
                        )
                        VibeDestination.INFO -> AppInfoScreen(
                            onBack = { navigateTo(VibeDestination.SETTINGS) },
                        )
                    }
                }
            }
        }
        }

        // Tap or swipe the peeking page to close. Only while the
        // drawer is (partly) open, and only over the peek strip —
        // the drawer itself stays fully interactive.
        if (progress > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(maxWidth - drawerWidth * progress)
                    .offset { IntOffset((drawerWidthPx * progress).toInt(), 0) }
                    .then(drawerDrag)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { setDrawerOpen(false) },
            )
        }

        // Left-edge swipe to open, from every screen. 36 dp wide:
        // inside chat's 40 dp swipe-to-reply edge reserve, so a
        // reply swipe (which ignores starts in that strip) and the
        // drawer swipe never compete for the same touch.
        if (!drawerOpenTarget) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(36.dp)
                    .then(drawerDrag),
            )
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
                stringResource(R.string.banner_thermal_paused, thermalDescription(thermal, container.prefs.temperatureUnit)),
            )
        } else if (thermal.throttling) {
            WarningBanner(
                stringResource(R.string.banner_thermal_throttle, thermalDescription(thermal, container.prefs.temperatureUnit)),
            )
        }
        if (memory.lowMemory) {
            WarningBanner(stringResource(R.string.banner_low_memory))
        }
    }
}

/**
 * Drawer (Kimi copy, lightened 2026-12-12 — user, third time:
 * "everything is still thick", plus "margin is very important;
 * everything is overlapping, or too close, or too far"): top is
 * ONE row — the Temporary chat disc on the LEFT, the same height
 * as the New chat capsule beside it (his correction; no account,
 * no logo, no name) — the live status stats directly below, then
 * three menu items — Models, Skills, Connectors — the Workspace
 * section (collapsible, chevron after the label) and the Chat
 * history section. Bottom (pinned, not scrolling): the white
 * Search pill + Settings disc.
 *
 * Measured from his Kimi drawer reference
 * (1000058171_4_hply.png, 920 px = 411 dp, 2.236 px/dp): sheet
 * #F5F5F5 at 85% width (edge x~783 px), no scrim; row pitch
 * 106 px = 47 dp; icon glyph x57–94 px (left 25.5 dp, glyph
 * ~16 dp — a 19 dp Keyline box, whose glyph fills 20/24); label
 * x118 px = 53 dp (24 padding + 19 icon + 10 gap); label cap
 * height 33 px with a 4 px stem — a ~20 sp em at a stem/em ratio
 * between Poppins Light and Regular, and Poppins is far wider
 * than Kimi's face (matching cap height would make labels ~40%
 * too wide), so labels were Poppins Light 16 sp; the 2026-12-12
 * size round ("too big, and thick", third time) took them to
 * Light 14.5 sp on a 44 dp pitch, headers to Light 13.5 sp. core grey ~#505050 read
 * through 2 px stems; ours #6E6E6E (4.68:1 on the sheet — the
 * old #767676 measured only 4.17:1 there). Search pill/discs
 * ~103–105 px = 46–47 dp tall, 16 dp from the edge, 8 dp apart.
 *
 * ONE spacing system (his margin note): 44 dp row pitch
 * everywhere (47 before the size round); a section break adds
 * 14 dp (58 dp centre-to-centre; breathing-space step
 * 2026-12-12, was 10/54); 24 dp side padding; 10 dp
 * icon-to-label; 46 dp top row / search pill / discs; stats
 * block 24 dp below the top row and 32 dp above the first menu
 * row (was 20/28, before that 12; user asked for more air
 * between the stats and Models, then app-wide breathing space,
 * 2026-12-12), ring/icon/label each
 * in its own space (see StatusCell). Content is ours only — no
 * Upgrade Plan, no invented Kimi rows, no bell.
 * Everything else that used to live here now lives in Settings
 * (destinations); the full Projects screen is still reachable from
 * there.
 *
 * The live strip reads the shared System Monitor state (5 s poll,
 * one sampler for the whole app), so opening the drawer
 * adds no second sampler. The project and chat reads live here too,
 * so their changes recompose only the drawer subtree.
 *
 * The bottom search bar navigates nowhere: it expands the Chat
 * history section, scrolls its search field into view and focuses it
 * (the query itself lives in MainScreen and is shared).
 */
@Composable
private fun DrawerContent(
    visible: Boolean,
    monitorState: MonitorUiState,
    destination: VibeDestination,
    chatState: ChatUiState,
    projectsVm: ProjectsViewModel,
    chatSearchQuery: String,
    onChatSearchQueryChange: (String) -> Unit,
    onNavigate: (VibeDestination) -> Unit,
    onNewChat: () -> Unit,
    onNewTemporaryChat: () -> Unit,
    onOpenSession: (String) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onArchiveSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onPinSession: (String, Boolean) -> Unit,
    onExportSession: (String) -> Unit,
    onToggleSelectionMode: () -> Unit,
    onToggleSelectSession: (String) -> Unit,
    onSelectAllSessions: () -> Unit,
    onDeleteSelected: () -> Unit,
    onExportSelected: () -> Unit,
    onOpenProject: (String) -> Unit,
    onNavigateSettings: () -> Unit,
) {
    // The Hub destination is labelled "Models" here (the Hub screen
    // itself keeps its name); the rest use their tab labels.
    val drawerItems = listOf(
        VibeDestination.HUB to R.string.drawer_models,
        VibeDestination.SKILLS to R.string.tab_skills,
        VibeDestination.CONNECTORS to R.string.tab_connectors,
    )
    // Section collapse state, COLLAPSED by default, survives rotation.
    // Both sections open only on tap — no chevron is drawn on either
    // row (removed 2026-12-11 at the user's request); the rows stay
    // tappable to expand/collapse.
    var projectsExpanded by rememberSaveable { mutableStateOf(false) }
    var chatHistoryExpanded by rememberSaveable { mutableStateOf(false) }
    var showCreateProject by remember { mutableStateOf(false) }
    var renameTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    // Delete-chat confirm (micro-interactions round): the long-press
    // menu's Delete opens this dialog instead of deleting at once;
    // confirming is hold-to-confirm, with the semantics-click path
    // for TalkBack/switch users (see HoldToConfirmButton).
    var deleteTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteSelectedPending by rememberSaveable { mutableStateOf(false) }
    var renameText by rememberSaveable { mutableStateOf("") }
    // The projects list, read here (not in MainScreen) so its changes
    // recompose only the drawer subtree.
    val projectsState by projectsVm.state.collectAsStateWithLifecycle()
    val drawerListState = rememberLazyListState()

    val filtered = remember(chatState.sessions, chatSearchQuery) {
        if (chatSearchQuery.isBlank()) {
            chatState.sessions
        } else {
            chatState.sessions.filter { it.title.contains(chatSearchQuery, ignoreCase = true) }
        }
    }
    // Pinned first, then by last message, newest on top — the flat
    // list the Chat history section renders (see sortedChatSessions).
    val sorted = remember(filtered) { sortedChatSessions(filtered) }
    val pinnedSessions = remember(sorted) { sorted.filter { it.pinned } }
    val unpinnedSessions = remember(sorted) { sorted.filter { !it.pinned } }

    // Index of the Chat history header in the drawer LazyColumn, so
    // the bottom search field can scroll the list into view when it
    // takes focus. Counted from the top: top row (1) + status
    // strip (1) + menu rows (4: Models, Skills,
    // Connectors, Workspace) + the Workspace section — New workspace
    // row (1) + project rows, or the empty line (1) — when expanded.
    val chatHeaderIndex = remember(projectsExpanded, projectsState.projects.size) {
        var index = 1 + 1 + 4
        if (projectsExpanded) {
            index += 1 + if (projectsState.projects.isEmpty()) 1 else projectsState.projects.size
        }
        index
    }

    // Focusing the bottom search field expands the Chat history
    // section and scrolls its header into view, so the filtered
    // results are visible above the keyboard while typing. The
    // scroll waits for the expansion to land — the effect runs
    // after the recomposition that adds the list.
    var searchScrollPending by remember { mutableStateOf(false) }
    LaunchedEffect(searchScrollPending, chatHistoryExpanded) {
        if (!searchScrollPending || !chatHistoryExpanded) return@LaunchedEffect
        drawerListState.scrollToItem(chatHeaderIndex)
        searchScrollPending = false
    }

    // One thread row, shared by the pinned and unpinned lists.
    val threadRow: @Composable (ChatSessionMeta) -> Unit = { session ->
        ChatHistoryThreadRow(
            session = session,
            selectionMode = chatState.selectionMode,
            selected = session.id in chatState.selectedSessionIds,
            onOpenSession = onOpenSession,
            onToggleSelectSession = onToggleSelectSession,
            onPinSession = onPinSession,
            onRequestRename = { target ->
                renameTargetId = target.id
                renameText = target.title
            },
            onArchiveSession = onArchiveSession,
            onExportSession = onExportSession,
            onToggleSelectionMode = onToggleSelectionMode,
            onDeleteSession = { id -> deleteTargetId = id },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                // 24 dp side padding, measured from the Kimi drawer
                // reference: icon glyphs start x~57 px, labels
                // x~118 px on a 920 px (411 dp) shot = 25.5/53 dp —
                // reproduced by 24 + 19 dp icon (glyph inset ~1.6)
                // + 10 dp gap.
                .padding(horizontal = 24.dp),
            state = drawerListState,
        ) {
            // Top of the drawer (user, 2026-12-12): ONE row — a
            // Temporary chat DISC on the left, the same height as
            // the New chat CAPSULE beside it filling the rest of
            // the width ("New chat is a capsule, and a circle the
            // same size next to it on the left with this symbol").
            // Not two stacked full-width pills (the slabs he called
            // thick). No logo, no name, no profile; stats directly
            // below. Capsule colour (flagged choice, unchanged):
            // theme-following primary — silver-grey #67707A with
            // white text under the default SILVER theme (5.03:1),
            // light silver with dark text in dark.
            item(key = "top_row") {
                // 24 dp below the sheet's status-bar inset, the
                // same camera-hole clearance as the chat top bar
                // (2026-12-12; was 16 dp).
                Row(
                    modifier = Modifier.padding(top = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DrawerTopDisc(
                        iconRes = R.drawable.ic_keyline_message_circle,
                        contentDescription = stringResource(R.string.drawer_temporary_chat),
                        onClick = onNewTemporaryChat,
                    )
                    Spacer(Modifier.width(10.dp))
                    DrawerTopCapsule(
                        iconRes = R.drawable.ic_keyline_message_square_plus,
                        label = stringResource(R.string.drawer_new_chat),
                        onClick = onNewChat,
                        ringActive = visible,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item(key = "status_strip") {
                // The stats directly below the top row, no divider
                // (Kimi's drawer has no rules between rows): 24 dp
                // of air above the rings and 32 dp below the labels
                // before the first menu row (breathing-space step
                // 2026-12-12; was 20/28, originally 12 below).
                LiveStatusStrip(
                    state = monitorState,
                    modifier = Modifier.padding(top = 24.dp, bottom = 32.dp),
                )
            }
            // Kimi-style plain rows: icon + label, no card, no
            // selected pill. The current destination reads via the
            // accent tint + Regular weight instead of a background.
            items(drawerItems, key = { it.first.name }) { (dest, labelRes) ->
                val selected = destination == dest
                DrawerPlainRow(
                    iconRes = dest.iconRes,
                    label = stringResource(labelRes),
                    selected = selected,
                    onClick = { onNavigate(dest) },
                )
            }
            // Workspace section header, Kimi "Project" style: plain
            // grey text with the chevron IMMEDIATELY after the label
            // — right when collapsed, down when expanded (it rotates
            // with the state) — and the New workspace row below it
            // when open. Tapping expands or collapses. Collapsed by
            // default. (The Chat history header keeps NO chevron.)
            item(key = "projects_row") {
                // Section header, Kimi "Project" style: grey 13.5 sp Light
                // Regular label (cap 24–26 px measured), chevron
                // immediately after it. Spacing system: 44 dp row
                // pitch + a 14 dp section break = 58 dp centre to
                // centre (breathing-space step, was 10/54).
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = VibeSpacing.sectionBreak)
                        .height(44.dp)
                        .clickable { projectsExpanded = !projectsExpanded },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.drawer_workspace),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.5.sp),
                        color = kimiDrawerMutedTextColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(4.dp))
                    // Chevron morph (190 ms ease-out-expo): one
                    // chevron rotates right -> down with the state,
                    // instead of swapping drawables.
                    MorphChevron(
                        expanded = projectsExpanded,
                        tint = kimiDrawerMutedTextColor(),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
            if (projectsExpanded) {
                item(key = "new_project") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clickable { showCreateProject = true },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_keyline_folder_plus),
                            contentDescription = null,
                            tint = sidebarForeground(),
                            modifier = Modifier.size(19.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.drawer_new_workspace),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.Light,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (projectsState.projects.isEmpty()) {
                    item(key = "projects_empty") {
                        Text(
                            text = stringResource(R.string.projects_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = kimiDrawerMutedTextColor(),
                            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                        )
                    }
                } else {
                    items(projectsState.projects, key = { it.id }) { project ->
                        ProjectRow(
                            project = project,
                            onOpen = { onOpenProject(project.id) },
                        )
                    }
                }
            }
            // Chat history, Kimi style: a plain grey section header
            // in normal case (not caps), tapping collapses the list.
            // Then a plain list — pinned first, then by last message,
            // newest on top, no date buckets. One search entry
            // point: the bottom field. Long-press a row for pin,
            // rename, duplicate, export, select and delete. The
            // Select / Export all / Import row is gone: multi-select
            // now starts from long-press, and export-all and import
            // have no entry point until he asks for one.
            item(key = "chat_history_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = VibeSpacing.sectionBreak)
                        .height(44.dp)
                        .clickable { chatHistoryExpanded = !chatHistoryExpanded },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.drawer_chat_history),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.5.sp),
                        color = kimiDrawerMutedTextColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (chatHistoryExpanded) {
                if (chatState.selectionMode) {
                    item(key = "chat_selection_actions") {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = onSelectAllSessions) {
                                Text(stringResource(R.string.drawer_select_all))
                            }
                            TextButton(
                                onClick = { deleteSelectedPending = true },
                                enabled = chatState.selectedSessionIds.isNotEmpty(),
                            ) { Text(stringResource(R.string.drawer_delete_selected)) }
                            TextButton(
                                onClick = onExportSelected,
                                enabled = chatState.selectedSessionIds.isNotEmpty(),
                            ) { Text(stringResource(R.string.drawer_export_selected)) }
                        }
                    }
                }
                if (chatState.sessions.isEmpty()) {
                    item(key = "chats_empty") {
                        Text(
                            text = stringResource(R.string.chats_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = kimiDrawerMutedTextColor(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 32.dp),
                        )
                    }
                } else if (filtered.isEmpty()) {
                    item(key = "chats_no_match") {
                        Text(
                            text = stringResource(R.string.chats_no_match, chatSearchQuery),
                            style = MaterialTheme.typography.bodyMedium,
                            color = kimiDrawerMutedTextColor(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 32.dp),
                        )
                    }
                } else {
                    // Plain list, no date buckets. Pinned chats keep
                    // one small faint header so the pin order reads;
                    // the rest follow with no header at all.
                    if (pinnedSessions.isNotEmpty()) {
                        item(key = "chat_group_pinned") {
                            Text(
                                text = stringResource(R.string.drawer_group_pinned).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = kimiDrawerMutedTextColor(),
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                            )
                        }
                        items(pinnedSessions, key = { it.id }) { session ->
                            threadRow(session)
                        }
                    }
                    items(unpinnedSessions, key = { it.id }) { session ->
                        threadRow(session)
                    }
                    item(key = "chat_history_bottom") { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
        // Bottom, pinned: the chat search field + Settings. This
        // field IS the search — the only one. Typing filters the
        // Chat history list; taking focus expands the section and
        // scrolls its header into view, so the filtered results are
        // visible while typing.
        // Bottom, pinned, Kimi's bottom buttons copied (user,
        // 2026-12-12: "Kimi's bottom buttons are really pretty,
        // take from those"), measured on 1000058171_4_hply.png
        // (2.238 px/dp): pill/discs ~110 px = 49 dp tall (48 dp
        // here, on the 46 dp top-row rhythm +2), fill #F2F2F2 —
        // a step DARKER than the #F5F5F5 sheet, not white — with
        // a ~#EFEFEF hairline edge and a soft shadow below
        // (#EEE at 6 dp under the pill); 16 dp from the sheet
        // edge, 8 dp between pill and disc (pill ends x~497 px,
        // disc starts x~515 px); search glyph 33 px = 15 dp
        // (18 dp Keyline box) starting 18 dp inside the pill,
        // label 9 dp after it. We have one real disc action —
        // Settings — and no bell/scan feature to invent Kimi's
        // other two discs for.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .then(kimiSoftShadow(RoundedCornerShape(24.dp), 10.dp, strength = 0.7f)),
                shape = RoundedCornerShape(24.dp),
                color = kimiDrawerBottomSurfaceColor(),
                // White pill, hairline edge, soft shadow — Kimi's
                // search field. Placeholder grey #767676 on white
                // is 4.54:1; typed text near-black.
                border = BorderStroke(0.5.dp, hairlineColor()),
                shadowElevation = 0.dp,
            ) {
                BasicTextField(
                    value = chatSearchQuery,
                    onValueChange = onChatSearchQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focus ->
                            if (focus.isFocused) {
                                chatHistoryExpanded = true
                                searchScrollPending = true
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    singleLine = true,
                    // 13.5 sp Light (15 sp Regular before the
                    // 2026-12-12 size round): Poppins reads bigger
                    // than Kimi's face sp-for-sp.
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                    decorationBox = { innerTextField ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.ic_keyline_search),
                                contentDescription = null,
                                tint = kimiMutedTextColor(),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(9.dp))
                            Box(Modifier.weight(1f)) {
                                if (chatSearchQuery.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.drawer_search_chats),
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = 13.5.sp,
                                        ),
                                        color = kimiMutedTextColor(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            }
                            if (chatSearchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onChatSearchQueryChange("") },
                                    modifier = Modifier.size(24.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_keyline_x),
                                        contentDescription = stringResource(R.string.common_clear),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    },
                )
            }
            Spacer(Modifier.width(8.dp))
            // Settings as a Kimi bottom disc: 48 dp, #F2F2F2 fill,
            // hairline edge, soft shadow — the same height as the
            // search pill beside it. One real disc action only.
            DrawerTopDisc(
                iconRes = R.drawable.ic_keyline_settings,
                contentDescription = stringResource(R.string.tab_settings),
                onClick = onNavigateSettings,
                size = 48.dp,
                color = kimiDrawerBottomSurfaceColor(),
            )
        }
    }

    if (showCreateProject) {
        ProjectEditorDialog(
            initialName = "",
            initialDescription = "",
            titleRes = R.string.projects_create_title,
            onSave = { name, description ->
                projectsVm.createProject(name, description)
                showCreateProject = false
            },
            onDismiss = { showCreateProject = false },
        )
    }

    val renameSession = renameTargetId?.let { id ->
        chatState.sessions.firstOrNull { it.id == id }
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

    if (deleteTargetId != null) {
        AlertDialog(
            onDismissRequest = { deleteTargetId = null },
            title = { Text(stringResource(R.string.chat_delete_title)) },
            text = { Text(stringResource(R.string.chat_delete_body)) },
            confirmButton = {
                HoldToConfirmButton(
                    label = stringResource(R.string.hold_to_delete),
                    onConfirm = {
                        deleteTargetId?.let(onDeleteSession)
                        deleteTargetId = null
                    },
                    modifier = Modifier.width(168.dp),
                )
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetId = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
    if (deleteSelectedPending) {
        AlertDialog(
            onDismissRequest = { deleteSelectedPending = false },
            title = { Text(stringResource(R.string.chat_delete_selected_title)) },
            text = { Text(stringResource(R.string.chat_delete_selected_body)) },
            confirmButton = {
                HoldToConfirmButton(
                    label = stringResource(R.string.hold_to_delete),
                    onConfirm = {
                        onDeleteSelected()
                        deleteSelectedPending = false
                    },
                    modifier = Modifier.width(168.dp),
                )
            },
            dismissButton = {
                TextButton(onClick = { deleteSelectedPending = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

/**
 * Live status strip: CPU, RAM, battery, temperature — plus NPU when
 * the phone has one. Each cell is a circular ring (the user's
 * reference image): a neutral track with the theme-coloured fill
 * arc starting at the top and sweeping clockwise, a big bold bare
 * number in the middle, the Keyline icon below the ring and a tiny
 * label under it. No "%" or unit signs on the numbers — the user
 * reads them as percents, and temperature as Celsius by default.
 *
 * Values come from the shared System Monitor state and refresh every
 * 5 s while the app runs, so the strip is live the moment the drawer
 * opens. RAM refreshes on the same poll: it reads fresh
 * ActivityManager numbers every sample, nothing is cached — a model
 * load barely moves it because GGUF weights are mmap'd file pages,
 * which the kernel counts as reclaimable (available) memory, not
 * used memory; anonymous allocations (KV cache during generation)
 * are what move the number.
 *
 * Cells with nothing to show are omitted, never shown as n/a, so
 * the remaining cells share the width:
 * - CPU: Vibe Local's OWN cpu (app process + llama-server child),
 *   labelled "App CPU". System-wide CPU has no honest API: /proc/stat
 *   is SELinux-denied to apps since Android 8. The cell is hidden
 *   while the reading is unavailable.
 * - NPU: shown only when the probe found one. It has no percentage:
 *   the brain icon sits in the middle of the ring and the ring stays
 *   an empty track. The probe is one file-existence check re-run on
 *   every app start — cheap enough that caching the answer would only
 *   add a way to be wrong forever. The System Monitor screen keeps
 *   its NPU row with "Not detected".
 *
 * Ring scales: CPU / RAM / battery are 0–100 %; temperature maps
 * 15–45 °C to 0–1 (a battery at 25–40 °C sits mid-ring; the source
 * is the battery temperature sensor, EXTRA_TEMPERATURE — the SoC
 * die temperature has no public API). The arc is the reference's dark
 * monochrome (#2D2D2D light / #D2D2D2 dark), NOT the theme accent —
 * the user rejected the purple accent arc; the track stays neutral
 * grey. Temperature shows in the unit from Settings →
 * Interface (Celsius by default); the ring fraction always uses
 * the Celsius value.
 *
 * Spacing: equal cells, each weight(1f) with centred content, so
 * the gaps between cells are identical. The ring diameter adapts to
 * the cell count (see [LiveStatusStrip]): ~40 dp with four cells,
 * ~32 dp with five (NPU present) — same proportions, scaled down.
 * Layout (2026-12-12, user: icon and counter overlapping): ring +
 * number, then the icon fully BELOW the ring, then the label —
 * each in its own space with clear gaps, no straddle.
 */
@Composable
private fun LiveStatusStrip(state: MonitorUiState, modifier: Modifier = Modifier) {
    // How many cells are showing: CPU only when a reading exists, NPU
    // only when one is detected — normally 4, 5 with an NPU.
    val cellCount = (if (state.cpuPercent != null) 1 else 0) + 3 +
        (if (state.npuLabel != null) 1 else 0)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // The ring diameter adapts to the cell count, so five cells fit
        // in the same strip width by getting proportionally smaller.
        // The drawer content is 284 dp wide (332 dp sheet minus the
        // LazyColumn's 24 dp horizontal padding). Lightened again
        // 2026-12-12 (user: everything still thick; the icon and
        // the counter had gone into each other): D is now ~57% of
        // the cell width — four cells D ~40 dp with ~31 dp of even
        // space between circles (was ~48 dp / ~23 dp), five cells
        // (NPU) D ~32 dp with ~24 dp gaps. The icon no longer
        // straddles the ring (see StatusCell), so nothing crowds
        // the number at this size.
        val ringDiameter = maxWidth / cellCount / 1.75f
        Row(modifier = Modifier.fillMaxWidth()) {
            if (state.cpuPercent != null) {
                StatusCell(
                    iconRes = R.drawable.ic_keyline_cpu,
                    label = stringResource(R.string.strip_cpu_app),
                    value = "%.0f".format(state.cpuPercent),
                    fraction = state.cpuPercent / 100.0,
                    ringDiameter = ringDiameter,
                    modifier = Modifier.weight(1f),
                )
            }
            StatusCell(
                iconRes = R.drawable.ic_keyline_circuit_board,
                label = stringResource(R.string.strip_ram),
                value = "%.0f".format(state.ramPercent),
                fraction = state.ramPercent / 100.0,
                ringDiameter = ringDiameter,
                modifier = Modifier.weight(1f),
            )
            StatusCell(
                iconRes = R.drawable.ic_keyline_battery_medium,
                label = stringResource(R.string.strip_battery),
                value = state.batteryPercent?.toString(),
                fraction = (state.batteryPercent ?: 0) / 100.0,
                ringDiameter = ringDiameter,
                modifier = Modifier.weight(1f),
            )
            StatusCell(
                iconRes = R.drawable.ic_keyline_thermometer,
                label = stringResource(R.string.strip_temp),
                value = state.batteryTempCelsius?.let {
                    "%.0f".format(state.temperatureUnit.convert(it))
                },
                fraction = ((state.batteryTempCelsius ?: 15.0) - 15.0) / 30.0,
                ringDiameter = ringDiameter,
                modifier = Modifier.weight(1f),
            )
            if (state.npuLabel != null) {
                StatusCell(
                    iconRes = R.drawable.ic_keyline_brain,
                    label = stringResource(R.string.strip_npu),
                    value = null,
                    fraction = 0.0,
                    ringDiameter = ringDiameter,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * The drawer-top Temporary chat disc (user, 2026-12-12): a white
 * hairline circle on the LEFT of the top row, the same 46 dp
 * height as the New chat capsule beside it, carrying only the
 * message-circle symbol. Icon 21 dp — Kimi's disc glyphs measure
 * ~40 px = 18 dp, a ~21 dp Keyline box.
 */
@Composable
private fun DrawerTopDisc(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    color: Color? = null,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = color ?: kimiDrawerSurfaceColor(),
        border = BorderStroke(0.5.dp, hairlineColor()),
        shadowElevation = 0.dp,
        modifier = modifier
            .size(size)
            .then(kimiSoftShadow(CircleShape, 8.dp, strength = 0.7f)),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = sidebarForeground(),
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

/**
 * The drawer-top New chat capsule (user, 2026-12-12): fills the
 * rest of the top row beside the Temporary chat disc, 46 dp tall
 * (Kimi's pill/disc height; was a 52 dp full-width slab stacked
 * over a second pill). Theme-following primary fill — silver-grey
 * #67707A with white text under the default SILVER theme
 * (5.03:1), light silver with dark text in dark. Label Regular
 * 14.5 sp Light, icon 19 dp, centred.
 */
@Composable
private fun DrawerTopCapsule(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    ringActive: Boolean = true,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(23.dp),
        color = MaterialTheme.colorScheme.primary,
        shadowElevation = 0.dp,
        // Liquid-metal ring (silver, thin); animation pauses
        // while the drawer is closed under the page.
        modifier = modifier.height(46.dp)
            .liquidMetalRing(RoundedCornerShape(23.dp), active = ringActive),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * One Kimi-style drawer row: a plain icon + label, no card, no
 * selected pill. Measured from the Kimi drawer reference: 44 dp pitch (47 before the size round),
 * pitch (row centres 106 px apart), icon glyph ~16 dp (a 19 dp
 * Keyline box), label at 53 dp from the sheet edge (24 dp padding
 * + 19 dp icon + 10 dp gap). Label Poppins Light 14.5 sp — Kimi's
 * stem/em ratio sits between Poppins Light and Regular, and
 * Medium's stem measured ~4.5 px against Kimi's 4 px at a larger
 * em, which is why the rows read thick. The current destination
 * reads via the accent tint + Regular weight instead of a
 * background.
 */
@Composable
private fun DrawerPlainRow(
    iconRes: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                sidebarForeground()
            },
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (selected) FontWeight.Normal else FontWeight.Light,
            ),
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                sidebarForeground()
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * One strip cell, measured from the ring reference image
 * (`1000058082_3_gp81.jpg`) the user approved — and from his own
 * construction notes: he built it in Illustrator as a 300 px outer
 * ring with its bottom cut by a 200 px ring. The JPG is a 3.2x export
 * (ring Ø 960.7 px, fitted circle residual 0.2 px), so every value
 * below is the measured JPG value ÷ 3.2 ÷ 300, as % of the diameter:
 *
 * - Ring: outer D; arc stroke 60 px = 6.25% of D; arc #2D2D2D, track
 *   #C1C1C1 (median of the grey segment; the token keeps #CCCCCC,
 *   inside JPEG noise). The bottom is CUT: a 70° gap centred on the
 *   bottom (54°..124°) where the icon sits — the track is a 290° arc,
 *   not a full circle, and the fill never draws into the gap. All four
 *   ends are round caps (measured: radial width tapers 60 → 54 → 40 →
 *   6 px at the track's 54° end, and the same taper at the arc's
 *   350° end and the 124° start) — the track had butt caps before,
 *   which made the gap round on one side and flat on the other.
 * - Fill: the dark arc starts at the gap's left edge (124°) and
 *   sweeps clockwise by the value (65% = 234°, measured 226° — he
 *   drew it by eye). At 100% it fills the whole 290° of visible ring.
 *   The old from-the-top fill put the grey track on the wrong side
 *   (left instead of lower-right) — that is fixed here.
 * - Number: cap height 354 px = 36.9% of D, width 378 px = 39.3%;
 *   each digit is 182×352 px, a condensed heavy face (aspect 0.52,
 *   stem 7.5% of D). Poppins ExtraBold at the same cap height is
 *   58% of D wide, so the text is condensed with scaleX 0.675 to
 *   match the reference width; weight Bold, whose stem (8.5% of D)
 *   is closer to the reference 7.5% than ExtraBold (9.7%). The number
 *   is centred in the ring (its cap-height centre sits ~1.6% above
 *   the ring centre in the reference; plain centring reproduces that
 *   because digits have no descenders). One size for 1–3 digits:
 *   condensed "100" is 55% of D wide and still fits inside the ring.
 * - Icon: the chip is 341×342 px = 35.5% of D, its centre on the
 *   ring's bottom edge (1.75% above it), its top pins reaching 19.5%
 *   of D up inside the ring; the number-to-icon gap is 13.7% of D,
 *   which falls out of the centring + straddle automatically. The
 *   keyline glyphs fill 20/24 of their viewport, so the Icon size is
 *   35.5 / (20/24) = 42.6% of D. The NPU cell has no number: its icon
 *   stays centred in the ring.
 * - Margins: the reference canvas leaves 8.7% of D at the sides,
 *   9.9% above, 7.4% below — the cell side padding is 8.7% of D
 *   (inter-ring gap 17.4%), the strip padding 9.9% / 7.4%, and the
 *   icon-to-label gap 6% of D. The label is labelSmall, unchanged.
 *
 * Colours, settled: the arc is the reference's dark monochrome
 * (#2D2D2D light, exact inversion #D2D2D2 dark), the track light
 * grey (#CCCCCC / #333333), number and icon onSurface (dark on
 * light, light on dark). The theme-accent arc is gone — the user
 * said the purple was not good.
 *
 * Sizes adapt: every value above is a proportion of [ringDiameter],
 * which [LiveStatusStrip] derives from the cell count (~40 dp
 * with four cells, ~32 dp with five).
 *
 * Lightening + separation round (2026-12-12, user: everything
 * still thick; "the icon and the counter have gone into each
 * other"; margins very important): the straddling icon is GONE —
 * it collided with the number at the smaller ring size. The cell
 * is now three stacked, clearly separated elements: ring with the
 * number centred inside it and clear space around the digits,
 * 6 dp gap, the icon fully below the ring (16 dp, muted), 2 dp
 * gap, the label. Ring stroke 3.5% of D (~1.4 dp at four cells,
 * was 4% of a larger ring ~1.9 dp), number Light at 36% of D
 * (~14.4 sp Light, was Regular ~16 sp), arc/track colours lightened in
 * Color.kt. The bottom gap, round caps and bare numbers of his
 * ring language stay. The NPU cell has no number: its icon stays
 * centred in the ring (nothing to collide with) and the icon row
 * below is reserved empty, so all labels share one baseline.
 */
@Composable
private fun StatusCell(
    iconRes: Int,
    label: String,
    value: String?,
    fraction: Double,
    ringDiameter: Dp,
    modifier: Modifier = Modifier,
) {
    // All sizes are proportions of the ring diameter (see the KDoc).
    val stroke = ringDiameter * 0.03f
    val iconSize = 16.dp
    val numberSize = (ringDiameter.value * 0.36f).sp
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Ring + number only — the icon lives below the ring now,
        // so the digits have clear space on every side.
        Box(
            modifier = Modifier.size(ringDiameter),
            contentAlignment = Alignment.Center,
        ) {
            // Hoisted out of the Canvas scope: colorScheme is a
            // composable read and is not available inside drawArc.
            val trackColor = ringTrackColor()
            val fillColor = ringArcColor()
            Canvas(modifier = Modifier.size(ringDiameter)) {
                val strokePx = stroke.toPx()
                // Track: the light-grey ring, cut at the bottom —
                // 290° from the gap's left edge (124°) to its right
                // edge (54°), round caps, like the reference.
                drawArc(
                    color = trackColor,
                    startAngle = 124f,
                    sweepAngle = 290f,
                    useCenter = false,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                // Fill: the arc from the gap's left edge (124°)
                // clockwise by the value, round ends; capped at
                // 290° so it never draws into the bottom gap.
                if (fraction > 0.0) {
                    drawArc(
                        color = fillColor,
                        startAngle = 124f,
                        sweepAngle = (fraction * 360.0).toFloat().coerceIn(0f, 290f),
                        useCenter = false,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
            }
            if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = numberSize,
                        fontWeight = FontWeight.Light,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    // Slightly condensed, like the reference digits;
                    // visual only — layout stays centred.
                    modifier = Modifier.graphicsLayer(scaleX = 0.85f),
                )
            } else {
                // NPU: no number, so the icon centres in the ring.
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = kimiDrawerMutedTextColor(),
                    modifier = Modifier.size(iconSize),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        // Icon row: the numbered cells' icon, fully below the ring;
        // reserved empty for NPU so labels stay on one baseline.
        Box(
            modifier = Modifier.size(iconSize),
            contentAlignment = Alignment.Center,
        ) {
            if (value != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = kimiDrawerMutedTextColor(),
                    modifier = Modifier.size(iconSize),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = kimiDrawerMutedTextColor(),
            maxLines = 1,
        )
    }
}

@Composable
private fun thermalDescription(state: ThermalGovernor.ThermalState, unit: TemperatureUnit): String {
    val celsius = state.effectiveCelsius
    if (celsius != null) return unit.format(celsius)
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
