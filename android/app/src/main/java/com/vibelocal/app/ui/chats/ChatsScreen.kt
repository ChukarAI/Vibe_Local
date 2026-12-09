package com.vibelocal.app.ui.chats

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R
import com.vibelocal.app.data.ChatSessionMeta
import com.vibelocal.app.ui.common.ScreenTopBar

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
                        ChatHistoryThreadRow(
                            session = session,
                            selectionMode = selectionMode,
                            selected = session.id in selectedSessionIds,
                            onOpenSession = onOpenSession,
                            onToggleSelectSession = onToggleSelectSession,
                            onPinSession = onPinSession,
                            onRequestRename = { target ->
                                renameTargetId = target.id
                                renameText = target.title
                            },
                            onDuplicateSession = onDuplicateSession,
                            onExportSession = onExportSession,
                            onToggleSelectionMode = onToggleSelectionMode,
                            onDeleteSession = onDeleteSession,
                        )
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
