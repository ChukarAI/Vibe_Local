package com.vibelocal.app.ui.launch

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.core.shortModelName
import com.vibelocal.app.ui.common.ChipLabel
import com.vibelocal.app.ui.common.EmptyHint
import com.vibelocal.app.ui.common.InfoBanner
import com.vibelocal.app.ui.common.BackTopBar
import com.vibelocal.app.ui.common.SectionCard

/**
 * Launch (parity spec §2.10, route `/launch/`): copy-config-only on
 * the phone. Each agent shows its configured state against the local
 * API (base URL + model + API key) with a Copy config action and an
 * honest "install on your computer" note where install is desktop-only.
 */
@Composable
fun LaunchScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LaunchViewModel = viewModel(factory = LaunchViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BackTopBar(
                title = stringResource(R.string.launch_title),
                onBack = onBack,
            )
            Text(
                text = stringResource(R.string.launch_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (state.loadedModel == null) {
            item {
                InfoBanner(stringResource(R.string.launch_no_model))
            }
        }
        item {
            SectionCard(title = stringResource(R.string.launch_server_title)) {
                Text(
                    text = stringResource(R.string.launch_base_url, LaunchViewModel.BASE_URL),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(
                        R.string.launch_current_model,
                        // The engine reports a full path; show the
                        // short name, never the path or full filename.
                        state.loadedModel?.let { shortModelName(it) }
                            ?: stringResource(R.string.chat_none_loaded),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(LAUNCH_AGENTS, key = { it.name }) { agent ->
            LaunchAgentRow(
                agent = agent,
                loadedModel = state.loadedModel,
                lanToken = state.lanToken,
                onCopyConfig = { config ->
                    clipboard.setText(AnnotatedString(config))
                    Toast.makeText(context, R.string.launch_copied, Toast.LENGTH_SHORT).show()
                },
            )
        }
        if (LAUNCH_AGENTS.isEmpty()) {
            item { EmptyHint(stringResource(R.string.launch_empty)) }
        }
    }
}

@Composable
private fun LaunchAgentRow(
    agent: LaunchAgent,
    loadedModel: String?,
    lanToken: String?,
    onCopyConfig: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = agent.name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            ChipLabel(kindLabel(agent.kind))
        }
        if (agent.requiresModel && loadedModel == null) {
            Text(
                text = stringResource(R.string.launch_needs_model),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(R.string.launch_min_context, agent.minContextLength),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!agent.installable) {
            Text(
                text = stringResource(R.string.launch_install_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                onCopyConfig(buildConfig(agent, loadedModel, lanToken))
            }) { Text(stringResource(R.string.launch_copy_config)) }
        }
    }
}

@Composable
private fun kindLabel(kind: LaunchKind): String = when (kind) {
    LaunchKind.CODING -> stringResource(R.string.launch_kind_coding)
    LaunchKind.ASSISTANT -> stringResource(R.string.launch_kind_assistant)
    LaunchKind.EDITOR -> stringResource(R.string.launch_kind_editor)
}

/** The config a computer needs to point this agent at the local API. */
private fun buildConfig(agent: LaunchAgent, loadedModel: String?, lanToken: String?): String {
    val base = if (agent.endpointWithPrefix) LaunchViewModel.BASE_URL else LaunchViewModel.BASE_HOST
    val model = if (agent.requiresModel) {
        loadedModel ?: "a downloaded model"
    } else {
        "any model"
    }
    return buildString {
        append("Base URL: ").append(base).append('\n')
        append("Model: ").append(model).append('\n')
        append("API key: ").append(lanToken ?: "none — start the local API server first")
    }
}
