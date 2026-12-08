package com.vibelocal.app.ui.chats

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R
import com.vibelocal.app.data.ChatSessionMeta
import com.vibelocal.app.ui.common.ScreenTopBar
import java.util.Calendar

/**
 * Chats (the chat-threads destination): the thread list that used to
 * live in the drawer, moved here when the drawer was cut to five
 * items. Same rows and actions as the old drawer history — open,
 * rename, duplicate, delete, pin, export, multi-select — plus the
 * search field the drawer search bar focuses. The search filters
 * thread titles only (case-insensitive); message bodies are not
 * searched.
 *
 * `searchFocusToken` is incremented by MainScreen when the drawer
 * search bar is tapped; the effect below focuses this field then.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatsScreen(
    sessions: List<ChatSessionMeta>,
    selectionMode: Boolean,
    selectedSessionIds: Set<String>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchFocusToken: Int,
    onOpenDrawer: () -> Unit,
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
    modifier: Modifier = Modifier,
) {
    var renameTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameText by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(searchFocusToken) {
        if (searchFocusToken > 0) focusRequester.requestFocus()
    }

    val filtered = remember(sessions, searchQuery) {
        if (searchQuery.isBlank()) {
            sessions
        } else {
            sessions.filter { it.title.contains(searchQuery, ignoreCase = true) }
        }
    }
    val groups = remember(filtered) { groupSessions(filtered) }

    Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
        ScreenTopBar(
            title = stringResource(R.string.drawer_history_title),
            onOpenDrawer = onOpenDrawer,
        )
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            placeholder = { Text(stringResource(R.string.drawer_search_chats)) },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_keyline_search),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { onSearchQueryChange("") }) {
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
            shape = RoundedCornerShape(24.dp),
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onNewChat,
            modifier = Modifier.fillMaxWidth(),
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

        if (sessions.isEmpty()) {
            Text(
                text = stringResource(R.string.chats_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 32.dp),
            )
        } else if (filtered.isEmpty()) {
            Text(
                text = stringResource(R.string.chats_no_match, searchQuery),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 32.dp),
            )
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                groups.forEach { (groupLabelRes, groupSessions) ->
                    item {
                        Text(
                            text = stringResource(groupLabelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                    }
                    items(groupSessions, key = { it.id }) { session ->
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
        }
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
