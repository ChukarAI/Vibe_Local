package com.vibelocal.app.ui.api

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.widget.Toast
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.ui.common.EmptyHint
import com.vibelocal.app.ui.common.InfoBanner
import com.vibelocal.app.ui.common.KeyValueRow
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.ui.logs.AppLogList
import com.vibelocal.app.ui.logs.LogFilter
import com.vibelocal.app.ui.logs.LogsViewModel
import com.vibelocal.app.ui.theme.statusWarningColor
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local API server (parity spec §2.9): Overview / Activity /
 * Connections / Current model / Logs tabs on Vibe Local's port 20129.
 * Activity is a real request log: the Vibe-Link server records every
 * request (method, path, status, handler time — never bodies) in an
 * in-memory ring buffer served by `GET /api/activity` (see
 * `crates/vibe-local-cli/src/server.rs`, `ActivityLog`).
 */
@Composable
fun ApiServerScreen(
    modifier: Modifier = Modifier,
    viewModel: ApiServerViewModel = viewModel(factory = ApiServerViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(ApiTab.OVERVIEW) }

    // Poll the activity feed while its tab is open (3 s, like Logs).
    // The poll reads /api/activity, which the server never logs, so the
    // feed cannot drown in its own reads.
    LaunchedEffect(tab) {
        if (tab == ApiTab.ACTIVITY) {
            while (true) {
                viewModel.refreshActivity()
                delay(3000)
            }
        }
    }

    Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
        Text(
            text = stringResource(R.string.api_title),
            style = MaterialTheme.typography.titleMedium,
        )
        ScrollableTabRow(
            selectedTabIndex = tab.ordinal,
            edgePadding = 0.dp,
            modifier = Modifier.padding(top = 8.dp),
        ) {
            ApiTab.entries.forEach { t ->
                Tab(
                    selected = tab == t,
                    onClick = { tab = t },
                    text = { Text(tabLabel(t)) },
                )
            }
        }
        when (tab) {
            ApiTab.OVERVIEW -> ApiOverview(state, viewModel, Modifier.weight(1f))
            ApiTab.ACTIVITY -> ApiActivity(state, viewModel, Modifier.weight(1f))
            ApiTab.CONNECTIONS -> ApiConnections(state, viewModel, Modifier.weight(1f))
            ApiTab.MODEL -> ApiCurrentModel(state, Modifier.weight(1f))
            ApiTab.LOGS -> ApiLogs(Modifier.weight(1f))
        }
    }
}

@Composable
private fun tabLabel(tab: ApiTab): String = when (tab) {
    ApiTab.OVERVIEW -> stringResource(R.string.api_tab_overview)
    ApiTab.ACTIVITY -> stringResource(R.string.api_tab_activity)
    ApiTab.CONNECTIONS -> stringResource(R.string.api_tab_connections)
    ApiTab.MODEL -> stringResource(R.string.api_tab_model)
    ApiTab.LOGS -> stringResource(R.string.api_tab_logs)
}

@Composable
private fun ApiOverview(
    state: ApiServerUiState,
    viewModel: ApiServerViewModel,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val lan = state.lanState
    val status = state.serverStatus
    val statusText = when {
        lan.starting -> stringResource(R.string.api_status_starting)
        lan.enabled -> if (status?.loadedModel != null) {
            stringResource(R.string.api_status_ready)
        } else {
            stringResource(R.string.api_status_no_model)
        }
        else -> stringResource(R.string.api_status_stopped)
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(title = stringResource(R.string.api_status_title)) {
                KeyValueRow(stringResource(R.string.api_base_url), "http://127.0.0.1:20129")
                KeyValueRow(stringResource(R.string.api_status), statusText)
                KeyValueRow(
                    stringResource(R.string.api_loaded_model),
                    status?.loadedModel ?: stringResource(R.string.chat_none_loaded),
                )
                KeyValueRow(
                    stringResource(R.string.api_decision_model),
                    stringResource(R.string.common_not_available),
                )
                KeyValueRow(
                    stringResource(R.string.api_embedding_model),
                    stringResource(R.string.common_not_available),
                )
            }
        }
        item {
            SectionCard(title = stringResource(R.string.api_stats_title)) {
                val activity = state.activity
                KeyValueRow(
                    stringResource(R.string.api_stat_requests),
                    activity?.requests?.toString() ?: stringResource(R.string.common_not_available),
                )
                KeyValueRow(
                    stringResource(R.string.api_stat_completed),
                    activity?.completed?.toString() ?: stringResource(R.string.common_not_available),
                )
                KeyValueRow(
                    stringResource(R.string.api_stat_errors),
                    activity?.errors?.toString() ?: stringResource(R.string.common_not_available),
                )
                KeyValueRow(
                    stringResource(R.string.api_stat_latency),
                    activity?.avgLatencyMs?.let { "$it ms" }
                        ?: stringResource(R.string.common_not_available),
                )
                KeyValueRow(stringResource(R.string.api_stat_throughput), stringResource(R.string.common_not_available))
                Text(
                    text = stringResource(R.string.api_stats_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (lan.enabled) {
                    Button(onClick = { viewModel.setLanEnabled(false) }) {
                        Text(stringResource(R.string.api_stop))
                    }
                } else {
                    Button(onClick = { viewModel.setLanEnabled(true) }) {
                        Text(stringResource(R.string.api_start))
                    }
                }
                TextButton(onClick = viewModel::refresh) {
                    Text(stringResource(R.string.common_refresh))
                }
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString("http://127.0.0.1:20129/v1"))
                    Toast.makeText(context, R.string.common_copied, Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.api_copy_url)) }
            }
            lan.error?.let { error ->
                Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::clearLanError) {
                    Text(stringResource(R.string.common_dismiss))
                }
            }
        }
    }
}

/** The reference's Activity filters (spec §2.9): All / In flight / Completed / Errors. */
private enum class ApiActivityFilter { ALL, IN_FLIGHT, COMPLETED, ERRORS }

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ApiActivity(
    state: ApiServerUiState,
    viewModel: ApiServerViewModel,
    modifier: Modifier = Modifier,
) {
    var filter by rememberSaveable { mutableStateOf(ApiActivityFilter.ALL) }
    val activity = state.activity
    val entries = activity?.entries ?: emptyList()
    val shown = entries.filter { entry ->
        when (filter) {
            ApiActivityFilter.ALL -> true
            ApiActivityFilter.IN_FLIGHT -> entry.status == null
            ApiActivityFilter.COMPLETED -> entry.status != null && entry.status < 400
            ApiActivityFilter.ERRORS -> entry.status != null && entry.status >= 400
        }
    }
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ApiActivityFilter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(activityFilterLabel(f)) },
                )
            }
            TextButton(
                onClick = viewModel::clearActivity,
                enabled = activity != null,
            ) {
                Text(stringResource(R.string.api_activity_clear))
            }
        }
        if (activity == null || entries.isEmpty()) {
            EmptyHint(stringResource(R.string.api_activity_empty))
        } else if (shown.isEmpty()) {
            EmptyHint(stringResource(R.string.api_activity_no_match))
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(shown, key = { it.id }) { entry ->
                    ActivityRow(entry)
                }
            }
        }
        InfoBanner(stringResource(R.string.api_activity_note))
    }
}

@Composable
private fun activityFilterLabel(filter: ApiActivityFilter): String = when (filter) {
    ApiActivityFilter.ALL -> stringResource(R.string.logs_filter_all)
    ApiActivityFilter.IN_FLIGHT -> stringResource(R.string.api_activity_filter_inflight)
    ApiActivityFilter.COMPLETED -> stringResource(R.string.api_activity_filter_completed)
    ApiActivityFilter.ERRORS -> stringResource(R.string.api_activity_filter_errors)
}

@Composable
private fun ActivityRow(entry: ApiActivityEntry) {
    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        .format(Date(entry.startedUnixMs))
    val statusText = if (entry.status == null) {
        stringResource(R.string.api_activity_filter_inflight)
    } else {
        stringResource(
            R.string.api_activity_status,
            entry.status,
            entry.durationMs ?: 0L,
        )
    }
    val statusColor = when {
        entry.status == null -> statusWarningColor()
        entry.status >= 400 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row {
            Text(
                text = entry.method,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(end = 8.dp),
            )
            Text(
                text = entry.path,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Row {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = statusColor,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = time,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        entry.usage?.let { usage ->
            Text(
                text = stringResource(
                    R.string.api_activity_usage,
                    usage.promptTokens,
                    usage.completionTokens,
                    usage.tokPerSec,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (usage.promptTokPerSec > 0.0) {
                Text(
                    text = stringResource(
                        R.string.api_activity_prompt_speed,
                        usage.promptTokPerSec,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ApiConnections(
    state: ApiServerUiState,
    viewModel: ApiServerViewModel,
    modifier: Modifier = Modifier,
) {
    val lan = state.lanState
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(title = stringResource(R.string.api_access_title)) {
                KeyValueRow(
                    stringResource(R.string.api_access),
                    if (lan.enabled && lan.ip != null) {
                        stringResource(R.string.api_access_lan)
                    } else {
                        stringResource(R.string.api_access_local)
                    },
                )
                KeyValueRow(
                    stringResource(R.string.api_auth),
                    if (lan.token != null) {
                        stringResource(R.string.api_auth_key)
                    } else {
                        stringResource(R.string.api_auth_none)
                    },
                )
            }
        }
        item {
            SectionCard(title = stringResource(R.string.api_try_title)) {
                Text(
                    text = stringResource(R.string.api_try_example),
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(
                    onClick = viewModel::tryRequest,
                    enabled = !state.testRunning,
                ) {
                    Text(
                        if (state.testRunning) {
                            stringResource(R.string.api_try_running)
                        } else {
                            stringResource(R.string.api_try_send)
                        },
                    )
                }
                state.testResult?.let { result ->
                    Text(
                        text = stringResource(R.string.api_try_result, result),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                state.testError?.let { error ->
                    Text(
                        text = stringResource(R.string.api_try_failed, error),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun ApiCurrentModel(state: ApiServerUiState, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(title = stringResource(R.string.api_engine_title)) {
                KeyValueRow(
                    stringResource(R.string.api_engine_llamacpp),
                    stringResource(R.string.api_engine_available),
                )
                Text(
                    text = stringResource(R.string.api_engine_llamacpp_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ENGINE_UNAVAILABLE.forEach { (nameRes, bodyRes) ->
                    KeyValueRow(
                        stringResource(nameRes),
                        stringResource(R.string.api_engine_unavailable),
                    )
                    Text(
                        text = stringResource(bodyRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            val loaded = state.serverStatus?.loadedModel
            if (loaded == null) {
                EmptyHint(stringResource(R.string.api_model_empty))
                Text(
                    text = stringResource(R.string.api_model_empty_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                SectionCard(title = stringResource(R.string.api_loaded_model)) {
                    Text(loaded)
                }
            }
        }
    }
}

/** Reference engines with no Android runtime (name, description). */
private val ENGINE_UNAVAILABLE = listOf(
    R.string.api_engine_turboquant to R.string.api_engine_turboquant_body,
    R.string.api_engine_mlx to R.string.api_engine_mlx_body,
    R.string.api_engine_prism to R.string.api_engine_prism_body,
    R.string.api_engine_vllm to R.string.api_engine_vllm_body,
    R.string.api_engine_foundry to R.string.api_engine_foundry_body,
    R.string.api_engine_litert to R.string.api_engine_litert_body,
    R.string.api_engine_geniex to R.string.api_engine_geniex_body,
)

@Composable
private fun ApiLogs(modifier: Modifier = Modifier) {
    val logsVm: LogsViewModel = viewModel(factory = LogsViewModel.Factory)
    val logsState by logsVm.state.collectAsStateWithLifecycle()
    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.api_logs_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        AppLogList(
            lines = logsVm.visibleLines(logsState.copy(filter = LogFilter.CORE)),
            following = true,
            modifier = Modifier.weight(1f),
        )
    }
}
