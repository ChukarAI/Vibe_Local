package com.vibelocal.app.ui.logs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.ui.common.ScreenTopBar
import com.vibelocal.app.ui.theme.statusWarningColor
import com.vibelocal.app.ui.theme.vibeSwitchColors

/**
 * Logs (parity spec §2.12, route `/logs`): unified app + core log
 * viewer. Polls every 3 s, source filter all / app / core, follows
 * the tail while new entries arrive, export shares the visible text.
 * Level colours: ERROR red, WARN amber, INFO default.
 */
@Composable
fun LogsScreen(
    onShareText: (String) -> Unit,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LogsViewModel = viewModel(factory = LogsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(
        modifier = modifier.fillMaxSize().padding(12.dp),
    ) {
        ScreenTopBar(
            title = stringResource(R.string.logs_title),
            onOpenDrawer = onOpenDrawer,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            LogFilter.entries.forEach { filter ->
                FilterChip(
                    selected = state.filter == filter,
                    onClick = { viewModel.setFilter(filter) },
                    label = { Text(filterLabel(filter)) },
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.logs_follow),
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = state.following,
                onCheckedChange = viewModel::setFollowing,
                colors = vibeSwitchColors(),
            )
            TextButton(onClick = viewModel::refreshNow) {
                Text(stringResource(R.string.common_refresh))
            }
            TextButton(onClick = {
                onShareText(viewModel.visibleLines(state).joinToString("\n"))
            }) { Text(stringResource(R.string.common_export)) }
        }
        state.error?.let { error ->
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        AppLogList(
            lines = viewModel.visibleLines(state),
            following = state.following,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun filterLabel(filter: LogFilter): String = when (filter) {
    LogFilter.ALL -> stringResource(R.string.logs_filter_all)
    LogFilter.APP -> stringResource(R.string.logs_filter_app)
    LogFilter.CORE -> stringResource(R.string.logs_filter_core)
}

/**
 * Shared log list (also embedded by the Local API server's Logs tab).
 * Follows the tail while [following] is on.
 */
@Composable
fun AppLogList(
    lines: List<String>,
    following: Boolean,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size, following) {
        if (following && lines.isNotEmpty()) {
            listState.scrollToItem(lines.size - 1)
        }
    }
    if (lines.isEmpty()) {
        Text(
            text = stringResource(R.string.logs_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 24.dp),
        )
        return
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(lines) { _, line ->
            val color = when (LogsViewModel.levelOf(line)) {
                LogLevel.ERROR -> MaterialTheme.colorScheme.error
                LogLevel.WARN -> statusWarningColor()
                LogLevel.INFO -> MaterialTheme.colorScheme.onSurface
            }
            Text(
                text = line,
                color = color,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
