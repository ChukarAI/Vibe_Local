package com.vibelocal.app.ui.api

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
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

/**
 * Local API server (parity spec §2.9): Overview / Activity /
 * Connections / Current model / Logs tabs on Vibe Local's port 20129.
 * Activity has no request log to show yet — the screen says so
 * instead of inventing traffic (see the report's remaining gaps).
 */
@Composable
fun ApiServerScreen(
    modifier: Modifier = Modifier,
    viewModel: ApiServerViewModel = viewModel(factory = ApiServerViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(ApiTab.OVERVIEW) }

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
            ApiTab.ACTIVITY -> ApiActivity(Modifier.weight(1f))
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
                KeyValueRow(stringResource(R.string.api_stat_requests), stringResource(R.string.common_not_available))
                KeyValueRow(stringResource(R.string.api_stat_completed), stringResource(R.string.common_not_available))
                KeyValueRow(stringResource(R.string.api_stat_errors), stringResource(R.string.common_not_available))
                KeyValueRow(stringResource(R.string.api_stat_latency), stringResource(R.string.common_not_available))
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

@Composable
private fun ApiActivity(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        EmptyHint(stringResource(R.string.api_activity_empty))
        InfoBanner(stringResource(R.string.api_activity_note))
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
