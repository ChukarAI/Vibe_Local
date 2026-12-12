package com.vibelocal.app.ui.projects

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.data.Project
import com.vibelocal.app.data.ProjectFile
import com.vibelocal.app.ui.common.EmptyHint
import com.vibelocal.app.ui.common.BackTopBar
import com.vibelocal.app.ui.common.SectionCard

/**
 * Projects (parity spec §2.4, routes `/project` + `/project/$projectId`):
 * named workspaces grouping chat threads, with file associations.
 * Deleting a project never deletes its chats — it only holds their ids.
 * Files are content URIs the user picked (OpenDocument, persistable
 * read permission); tapping one opens it with the system viewer.
 *
 * `openProjectId` / `openProjectToken` are the drawer entry point:
 * tapping a project in the drawer Projects section navigates here
 * with that project's id, and the detail opens on arrival. Arriving
 * from Settings (or anywhere else) passes no id and shows the plain
 * list. The token re-triggers the selection when the same project is
 * tapped twice in a row; MainScreen spends the id when leaving this
 * destination so a later Settings visit never re-selects it.
 */
@Composable
fun ProjectsScreen(
    onOpenThread: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProjectsViewModel = viewModel(factory = ProjectsViewModel.Factory),
    openProjectId: String? = null,
    openProjectToken: Int = 0,
    // Bumped by the chat home's "New workspace" chip: arriving with a
    // token above 0 opens the create-project dialog on arrival, the
    // same token pattern as openProjectToken.
    openCreateToken: Int = 0,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }

    LaunchedEffect(openProjectToken) {
        if (openProjectId != null) selectedId = openProjectId
    }
    LaunchedEffect(openCreateToken) {
        if (openCreateToken > 0) showCreate = true
    }

    BackHandler(enabled = selectedId != null) { selectedId = null }

    val selected = state.projects.firstOrNull { it.id == selectedId }
    if (selected == null) {
        LazyColumn(
            modifier = modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                BackTopBar(
                    title = stringResource(R.string.projects_title),
                    onBack = onBack,
                )
                Text(
                    text = stringResource(R.string.projects_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            item {
                Button(onClick = { showCreate = true }) {
                    Text(stringResource(R.string.projects_create))
                }
            }
            if (state.projects.isEmpty()) {
                item { EmptyHint(stringResource(R.string.projects_empty)) }
            } else {
                items(state.projects, key = { it.id }) { project ->
                    ProjectRow(
                        project = project,
                        onOpen = { selectedId = project.id },
                    )
                }
            }
        }
    } else {
        ProjectDetail(
            project = selected,
            sessions = state.sessions,
            onBack = { selectedId = null },
            onOpenThread = onOpenThread,
            onRename = { name, description -> viewModel.renameProject(selected, name, description) },
            onDelete = {
                viewModel.deleteProject(selected)
                selectedId = null
            },
            onAddThread = { viewModel.addThread(selected, it) },
            onRemoveThread = { viewModel.removeThread(selected, it) },
            onAddFile = { viewModel.addFile(selected, it) },
            onRemoveFile = { viewModel.removeFile(selected, it) },
            modifier = modifier,
        )
    }

    if (showCreate) {
        ProjectEditorDialog(
            initialName = "",
            initialDescription = "",
            titleRes = R.string.projects_create_title,
            onSave = { name, description ->
                viewModel.createProject(name, description)
                showCreate = false
            },
            onDismiss = { showCreate = false },
        )
    }
}

@Composable
internal fun ProjectRow(
    project: Project,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_keyline_folder),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(end = 10.dp).size(19.dp),
            )
            Text(
                text = project.name,
                // Light 16 sp, matching the drawer's lightened row
                // labels (this row renders in the drawer too).
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Light,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            // No "Open" button: the whole row opens the project
            // (Kimi plain-row language; the button was bulk).
        }
        if (project.description.isNotBlank()) {
            Text(
                text = project.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(
                R.string.projects_counts,
                project.threadIds.size,
                project.files.size,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProjectDetail(
    project: Project,
    sessions: List<com.vibelocal.app.data.ChatSessionMeta>,
    onBack: () -> Unit,
    onOpenThread: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: () -> Unit,
    onAddThread: (String) -> Unit,
    onRemoveThread: (String) -> Unit,
    onAddFile: (ProjectFile) -> Unit,
    onRemoveFile: (ProjectFile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showAddThreads by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
                    } else {
                        null
                    }
                }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast("/") ?: uri.toString()
        onAddFile(ProjectFile(name, uri.toString()))
    }

    val projectSessions = sessions.filter { it.id in project.threadIds }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyline_arrow_left),
                        contentDescription = stringResource(R.string.common_back),
                    )
                }
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { showRename = true }) {
                    Text(stringResource(R.string.projects_edit))
                }
                TextButton(onClick = { showDelete = true }) {
                    Text(stringResource(R.string.common_delete))
                }
            }
            if (project.description.isNotBlank()) {
                Text(
                    text = project.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(title = stringResource(R.string.projects_threads_title)) {
                if (projectSessions.isEmpty()) {
                    Text(stringResource(R.string.projects_threads_empty))
                } else {
                    projectSessions.forEach { session ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = session.title,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = { onOpenThread(session.id) }) {
                                Text(stringResource(R.string.projects_open))
                            }
                            TextButton(onClick = { onRemoveThread(session.id) }) {
                                Text(stringResource(R.string.projects_remove_thread))
                            }
                        }
                    }
                }
                Button(onClick = { showAddThreads = true }) {
                    Text(stringResource(R.string.projects_add_thread))
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.projects_files_title)) {
                if (project.files.isEmpty()) {
                    Text(stringResource(R.string.projects_files_empty))
                } else {
                    project.files.forEach { file ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = file.name,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    data = Uri.parse(file.uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching {
                                    context.startActivity(intent)
                                }
                            }) { Text(stringResource(R.string.projects_open)) }
                            TextButton(onClick = { onRemoveFile(file) }) {
                                Text(stringResource(R.string.projects_remove_thread))
                            }
                        }
                    }
                }
                Button(onClick = { pickFile.launch(arrayOf("*/*")) }) {
                    Text(stringResource(R.string.projects_add_file))
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showAddThreads) {
        val candidates = sessions.filter { it.id !in project.threadIds }
        var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
        AlertDialog(
            onDismissRequest = { showAddThreads = false },
            title = { Text(stringResource(R.string.projects_add_thread)) },
            text = {
                Column {
                    if (candidates.isEmpty()) {
                        Text(stringResource(R.string.projects_no_candidates))
                    } else {
                        candidates.forEach { session ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = session.id in selected,
                                    onCheckedChange = { checked ->
                                        selected = if (checked) {
                                            selected + session.id
                                        } else {
                                            selected - session.id
                                        }
                                    },
                                )
                                Text(
                                    text = session.title,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    selected.forEach { onAddThread(it) }
                    showAddThreads = false
                }) {
                    Text(stringResource(R.string.common_done))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddThreads = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showRename) {
        ProjectEditorDialog(
            initialName = project.name,
            initialDescription = project.description,
            titleRes = R.string.projects_edit_title,
            onSave = { name, description ->
                onRename(name, description)
                showRename = false
            },
            onDismiss = { showRename = false },
        )
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text(stringResource(R.string.projects_delete_title)) },
            text = { Text(stringResource(R.string.projects_delete_body, project.name)) },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false
                    onDelete()
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
internal fun ProjectEditorDialog(
    initialName: String,
    initialDescription: String,
    titleRes: Int,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var description by rememberSaveable { mutableStateOf(initialDescription) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.projects_field_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.projects_field_description)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onSave(name.trim(), description.trim()) },
            ) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}
