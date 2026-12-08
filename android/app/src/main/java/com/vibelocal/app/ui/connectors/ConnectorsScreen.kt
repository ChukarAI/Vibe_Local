package com.vibelocal.app.ui.connectors

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.data.ConnectorServer
import com.vibelocal.app.ui.common.EmptyHint
import com.vibelocal.app.ui.common.InfoBanner
import com.vibelocal.app.ui.common.ScreenTopBar
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.ui.theme.vibeSwitchColors

/**
 * Connectors (parity spec §2.10, route `/connectors`): MCP server
 * configuration only. Servers are always shown Off with 0 tools —
 * there is no MCP runtime on the phone, so no connection is ever
 * faked; the configuration is stored and can move to a machine with
 * a runtime. Deferred scope (§6) is recorded, not built.
 */
@Composable
fun ConnectorsScreen(
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ConnectorsViewModel = viewModel(factory = ConnectorsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<ConnectorServer?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<ConnectorServer?>(null) }

    Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
        ScreenTopBar(
            title = stringResource(R.string.connectors_title),
            onOpenDrawer = onOpenDrawer,
        )
        Text(
            text = stringResource(R.string.connectors_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        InfoBanner(
            text = stringResource(R.string.connectors_no_runtime),
            modifier = Modifier.padding(top = 8.dp),
        )
        if (state.servers.isEmpty()) {
            EmptyHint(stringResource(R.string.connectors_empty))
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).padding(top = 8.dp),
            ) {
                items(state.servers, key = { it.id }) { server ->
                    SectionCard(title = server.name) {
                        Text(
                            text = server.command,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = stringResource(R.string.connectors_tools),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.connectors_new_chats),
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = server.enabledForNewChats,
                                onCheckedChange = { viewModel.setEnabledForNewChats(server, it) },
                                colors = vibeSwitchColors(),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { editing = server }) {
                                Text(stringResource(R.string.common_edit))
                            }
                            TextButton(onClick = { deleting = server }) {
                                Text(stringResource(R.string.common_delete))
                            }
                        }
                    }
                }
            }
        }
        Button(
            onClick = { creating = true },
            modifier = Modifier.padding(top = 8.dp),
        ) { Text(stringResource(R.string.connectors_add)) }
    }

    val draft = editing ?: if (creating) {
        ConnectorServer(
            id = viewModel.newServerId(),
            name = "",
            command = "",
            arguments = "",
            envText = "",
            enabledForNewChats = true,
        )
    } else {
        null
    }
    if (draft != null) {
        ConnectorEditDialog(
            server = draft,
            onDismiss = { editing = null; creating = false },
            onSave = { saved ->
                viewModel.saveServer(saved)
                editing = null
                creating = false
            },
        )
    }
    deleting?.let { server ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.connectors_delete_title)) },
            text = { Text(stringResource(R.string.connectors_delete_body, server.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteServer(server)
                    deleting = null
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun ConnectorEditDialog(
    server: ConnectorServer,
    onDismiss: () -> Unit,
    onSave: (ConnectorServer) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(server.name) }
    var command by rememberSaveable { mutableStateOf(server.command) }
    var args by rememberSaveable { mutableStateOf(server.arguments) }
    var env by rememberSaveable { mutableStateOf(server.envText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (server.name.isBlank()) {
                    stringResource(R.string.connectors_create_title)
                } else {
                    stringResource(R.string.connectors_edit_title)
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.connectors_field_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text(stringResource(R.string.connectors_field_command)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = args,
                    onValueChange = { args = it },
                    label = { Text(stringResource(R.string.connectors_field_args)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = env,
                    onValueChange = { env = it },
                    label = { Text(stringResource(R.string.connectors_field_env)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && command.isNotBlank(),
                onClick = {
                    onSave(server.copy(name = name, command = command, arguments = args, envText = env))
                },
            ) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
