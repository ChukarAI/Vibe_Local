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
import java.util.Calendar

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
                .padding(vertical = 6.dp),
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

/** Groups sessions into Pinned / Today / Yesterday / This week / Last week / Older. */
internal fun groupSessions(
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
