package com.vibelocal.app.ui.chats

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R
import com.vibelocal.app.data.ChatSessionMeta

/**
 * One thread row of the chat history: title (one line, ellipsised —
 * tapping opens the full thread), checkbox in multi-select mode, and
 * the long-press menu (Pin/Unpin, Rename, Duplicate, Export, Select,
 * Delete). Lives here so the row is shared by the drawer history
 * section; the rename dialog itself is hoisted to the caller, which
 * owns the rename target state.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChatHistoryThreadRow(
    session: ChatSessionMeta,
    selectionMode: Boolean,
    selected: Boolean,
    onOpenSession: (String) -> Unit,
    onToggleSelectSession: (String) -> Unit,
    onPinSession: (String, Boolean) -> Unit,
    onRequestRename: (ChatSessionMeta) -> Unit,
    onDuplicateSession: (String) -> Unit,
    onExportSession: (String) -> Unit,
    onToggleSelectionMode: () -> Unit,
    onDeleteSession: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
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
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelectSession(session.id) },
                )
            }
            Text(
                text = session.title,
                style = MaterialTheme.typography.titleMedium,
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
                    onRequestRename(session)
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

/**
 * Sorts sessions for the drawer list: pinned first, then by last
 * message, newest on top. updatedAtMs IS the last-message time —
 * ChatViewModel.persistCurrent() rewrites it after every turn, and
 * rename/pin deliberately do not touch it — so a chat only moves
 * when a message lands in it. A chat with no messages yet keeps
 * its creation time (persistCurrent no-ops until the first real
 * user turn), which is the fallback the sort wants.
 */
internal fun sortedChatSessions(
    sessions: List<ChatSessionMeta>,
): List<ChatSessionMeta> {
    return sessions.sortedWith(
        compareByDescending<ChatSessionMeta> { it.pinned }
            .thenByDescending { it.updatedAtMs },
    )
}
