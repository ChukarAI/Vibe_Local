package com.vibelocal.app.ui

import android.content.Intent
import android.os.PowerManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DrawerValue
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.VibeLocalApp
import com.vibelocal.app.core.ThermalGovernor
import com.vibelocal.app.data.ChatSessionMeta
import com.vibelocal.app.ui.chat.ChatScreen
import com.vibelocal.app.ui.chat.ChatViewModel
import com.vibelocal.app.ui.grid.GridScreen
import com.vibelocal.app.ui.grid.GridViewModel
import com.vibelocal.app.ui.info.AppInfoScreen
import com.vibelocal.app.ui.leaderboard.LeaderboardScreen
import com.vibelocal.app.ui.leaderboard.LeaderboardViewModel
import com.vibelocal.app.ui.models.ModelsScreen
import com.vibelocal.app.ui.models.ModelsViewModel
import com.vibelocal.app.ui.onboarding.OnboardingScreen
import com.vibelocal.app.ui.pals.PalsScreen
import com.vibelocal.app.ui.pals.PalsViewModel
import com.vibelocal.app.ui.scan.ScanMatchScreen
import com.vibelocal.app.ui.scan.ScanViewModel
import com.vibelocal.app.ui.settings.SettingsScreen
import com.vibelocal.app.ui.settings.SettingsViewModel
import com.vibelocal.app.ui.theme.AccentViolet
import com.vibelocal.app.ui.theme.AccentVioletDim
import com.vibelocal.app.ui.theme.ObsidianSurface
import com.vibelocal.app.ui.theme.TextSecondary
import com.vibelocal.app.ui.common.ErrorBanner
import com.vibelocal.app.ui.common.WarningBanner
import com.vibelocal.app.ui.vibemark.VibeMarkScreen
import com.vibelocal.app.ui.vibemark.VibeMarkViewModel
import kotlinx.coroutines.launch
import java.util.Calendar

enum class VibeTab(val labelRes: Int, val icon: ImageVector) {
    SCAN(R.string.tab_scan, Icons.Outlined.Memory),
    LEADERBOARD(R.string.tab_leaderboard, Icons.Outlined.Leaderboard),
    VIBEMARK(R.string.tab_vibemark, Icons.Outlined.Speed),
    CHAT(R.string.tab_chat, Icons.Outlined.Forum),
    GRID(R.string.tab_grid, Icons.Outlined.Hub),
}

/** Every top-level destination, including the drawer-only ones. */
enum class VibeDestination(val labelRes: Int, val icon: ImageVector) {
    CHAT(R.string.tab_chat, Icons.Outlined.Forum),
    MODELS(R.string.tab_models, Icons.Outlined.Storage),
    PALS(R.string.tab_pals, Icons.Outlined.SmartToy),
    SCAN(R.string.tab_scan, Icons.Outlined.Memory),
    LEADERBOARD(R.string.tab_leaderboard, Icons.Outlined.Leaderboard),
    VIBEMARK(R.string.tab_vibemark, Icons.Outlined.Speed),
    GRID(R.string.tab_grid, Icons.Outlined.Hub),
    SETTINGS(R.string.tab_settings, Icons.Outlined.Settings),
    INFO(R.string.tab_info, Icons.Outlined.Info),
}

@Composable
fun MainScreen() {
    val context = LocalContext.current
    val container = (context.applicationContext as VibeLocalApp).container
    val scope = rememberCoroutineScope()

    val scanVm: ScanViewModel = viewModel(factory = ScanViewModel.Factory)
    val leaderboardVm: LeaderboardViewModel = viewModel(factory = LeaderboardViewModel.Factory)
    val vibeMarkVm: VibeMarkViewModel = viewModel(factory = VibeMarkViewModel.Factory)
    val chatVm: ChatViewModel = viewModel(factory = ChatViewModel.Factory)
    val gridVm: GridViewModel = viewModel(factory = GridViewModel.Factory)
    val modelsVm: ModelsViewModel = viewModel(factory = ModelsViewModel.Factory)
    val palsVm: PalsViewModel = viewModel(factory = PalsViewModel.Factory)
    val settingsVm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)

    var destination by rememberSaveable { mutableStateOf(VibeDestination.CHAT) }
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
            VibeDestination.MODELS -> modelsVm.refreshModels()
            VibeDestination.PALS -> palsVm.refresh()
            VibeDestination.VIBEMARK -> {
                vibeMarkVm.refreshModels()
                vibeMarkVm.refreshHistory()
            }
            VibeDestination.SETTINGS -> settingsVm.refresh()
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
        destination = dest
        scope.launch { drawerState.close() }
    }

    fun finishOnboarding(dest: VibeDestination) {
        container.prefs.onboardingDone = true
        showOnboarding = false
        navigateTo(dest)
    }

    if (showOnboarding) {
        OnboardingScreen(
            onBrowseModels = { finishOnboarding(VibeDestination.MODELS) },
            onStartChatting = { finishOnboarding(VibeDestination.CHAT) },
        )
        return
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(320.dp)) {
                DrawerContent(
                    chatState = chatState,
                    destination = destination,
                    onNavigate = ::navigateTo,
                    onNewChat = {
                        chatVm.newChat()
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
            bottomBar = {
                NavigationBar(containerColor = ObsidianSurface, tonalElevation = 0.dp) {
                    VibeTab.entries.forEach { tab ->
                        val tabDestination = when (tab) {
                            VibeTab.SCAN -> VibeDestination.SCAN
                            VibeTab.LEADERBOARD -> VibeDestination.LEADERBOARD
                            VibeTab.VIBEMARK -> VibeDestination.VIBEMARK
                            VibeTab.CHAT -> VibeDestination.CHAT
                            VibeTab.GRID -> VibeDestination.GRID
                        }
                        NavigationBarItem(
                            selected = destination == tabDestination,
                            onClick = { destination = tabDestination },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.labelRes)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = AccentViolet,
                                selectedTextColor = AccentViolet,
                                indicatorColor = AccentVioletDim,
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary,
                            ),
                        )
                    }
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                // Global safety banners (native fallback, thermal, memory).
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

                Box(modifier = Modifier.weight(1f)) {
                    when (destination) {
                        VibeDestination.SCAN -> ScanMatchScreen(scanVm)
                        VibeDestination.LEADERBOARD -> LeaderboardScreen(leaderboardVm)
                        VibeDestination.VIBEMARK -> VibeMarkScreen(vibeMarkVm, onShareText = ::shareText)
                        VibeDestination.CHAT -> ChatScreen(
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onNavigateModels = { destination = VibeDestination.MODELS },
                            onNavigatePals = { destination = VibeDestination.PALS },
                            onNavigateSettings = { destination = VibeDestination.SETTINGS },
                            onShareText = ::shareText,
                            viewModel = chatVm,
                        )
                        VibeDestination.GRID -> GridScreen(gridVm)
                        VibeDestination.MODELS -> ModelsScreen(
                            onNavigateChat = {
                                modelsVm.refreshModels()
                                chatVm.refreshModels()
                                destination = VibeDestination.CHAT
                            },
                            viewModel = modelsVm,
                        )
                        VibeDestination.PALS -> PalsScreen(
                            onStartChat = { pal ->
                                chatVm.newChat()
                                chatVm.setPal(pal)
                                destination = VibeDestination.CHAT
                            },
                            viewModel = palsVm,
                        )
                        VibeDestination.SETTINGS -> SettingsScreen(viewModel = settingsVm)
                        VibeDestination.INFO -> AppInfoScreen()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerContent(
    chatState: com.vibelocal.app.ui.chat.ChatUiState,
    destination: VibeDestination,
    onNavigate: (VibeDestination) -> Unit,
    onNewChat: () -> Unit,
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
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
        items(VibeDestination.entries) { dest ->
            NavigationDrawerItem(
                label = { Text(stringResource(dest.labelRes)) },
                selected = destination == dest,
                onClick = { onNavigate(dest) },
                icon = { Icon(dest.icon, contentDescription = null) },
                colors = NavigationDrawerItemDefaults.colors(
                    selectedContainerColor = AccentVioletDim,
                    selectedIconColor = AccentViolet,
                    selectedTextColor = AccentViolet,
                    unselectedIconColor = TextSecondary,
                    unselectedTextColor = TextSecondary,
                ),
            )
        }
        item {
            TextButton(onClick = onNewChat, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.drawer_new_chat))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.drawer_history_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(top = 12.dp),
                )
                TextButton(onClick = onToggleSelectionMode) {
                    Text(
                        if (chatState.selectionMode) stringResource(R.string.drawer_done)
                        else stringResource(R.string.drawer_select),
                    )
                }
            }
            if (chatState.selectionMode) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onSelectAllSessions) {
                        Text(stringResource(R.string.drawer_select_all))
                    }
                    TextButton(
                        onClick = onDeleteSelected,
                        enabled = chatState.selectedSessionIds.isNotEmpty(),
                    ) { Text(stringResource(R.string.drawer_delete_selected)) }
                    TextButton(
                        onClick = onExportSelected,
                        enabled = chatState.selectedSessionIds.isNotEmpty(),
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

        val groups = groupSessions(chatState.sessions)
        groups.forEach { (groupLabelRes, sessions) ->
            item {
                Text(
                    text = stringResource(groupLabelRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
            }
            items(sessions) { session ->
                var menuExpanded by remember { mutableStateOf(false) }
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    if (chatState.selectionMode) {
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
                        if (chatState.selectionMode) {
                            Checkbox(
                                checked = session.id in chatState.selectedSessionIds,
                                onCheckedChange = { onToggleSelectSession(session.id) },
                            )
                        }
                        Text(
                            text = session.title,
                            style = MaterialTheme.typography.bodyMedium,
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
                                if (!chatState.selectionMode) onToggleSelectionMode()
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
