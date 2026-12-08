package com.vibelocal.app.ui.skills

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.data.AgentWorkspaceEntry
import com.vibelocal.app.data.AgentWorkspaceText
import com.vibelocal.app.data.Skill
import com.vibelocal.app.ui.common.EmptyHint
import com.vibelocal.app.ui.common.InfoBanner
import com.vibelocal.app.ui.common.ScreenTopBar
import com.vibelocal.app.ui.common.SectionCard
import com.vibelocal.app.ui.theme.vibeSwitchColors
import com.vibelocal.app.util.formatBytes
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Skills (parity spec §2.10, route `/skills`): reusable workflows for
 * agent mode. Create / edit / upload (.md) / enable / delete. Agent
 * mode is not on this phone yet, so enabling a skill stores the intent
 * only — the screen says so and no chat behaviour changes.
 */
@Composable
fun SkillsScreen(
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SkillsViewModel = viewModel(factory = SkillsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Skill?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Skill?>(null) }

    val scope = rememberCoroutineScope()
    val uploadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val displayName = context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
        val extension = displayName?.substringAfterLast('.', "")?.lowercase() ?: ""
        if (extension == "zip" || extension == "skill") {
            // Archives go through the store's importer (frontmatter +
            // supporting files), not the plain-text path below.
            val temp = File.createTempFile("skill-upload-", ".$extension", context.cacheDir)
            val copied = runCatching {
                context.contentResolver.openInputStream(uri)?.buffered()?.use { input ->
                    temp.outputStream().buffered().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Could not read the selected file")
            }
            if (copied.isFailure) {
                Toast.makeText(
                    context,
                    context.getString(
                        R.string.skills_import_failed,
                        copied.exceptionOrNull()?.message ?: "?",
                    ),
                    Toast.LENGTH_LONG,
                ).show()
                temp.delete()
                return@rememberLauncherForActivityResult
            }
            scope.launch {
                viewModel.importSkillFile(temp.absolutePath).onFailure { e ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.skills_import_failed, e.message ?: "?"),
                        Toast.LENGTH_LONG,
                    ).show()
                }
                temp.delete()
            }
            return@rememberLauncherForActivityResult
        }
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: return@rememberLauncherForActivityResult
        val name = displayName?.removeSuffix(".md")?.ifBlank { null }
            ?: "uploaded-skill"
        viewModel.saveSkill(
            Skill(
                id = viewModel.newSkillId(),
                name = name,
                description = "",
                instructions = text,
                enabled = true,
                uploaded = true,
            ),
        )
    }

    Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
        ScreenTopBar(
            title = stringResource(R.string.skills_title),
            onOpenDrawer = onOpenDrawer,
        )
        Text(
            text = stringResource(R.string.skills_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        InfoBanner(
            text = stringResource(R.string.skills_agent_note),
            modifier = Modifier.padding(top = 8.dp),
        )
        if (state.skills.isEmpty()) {
            EmptyHint(stringResource(R.string.skills_empty))
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).padding(top = 8.dp),
            ) {
                items(state.skills, key = { it.id }) { skill ->
                    SectionCard(title = skill.name) {
                        Text(
                            text = skill.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SkillMetaLines(skill)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (skill.enabled) {
                                    stringResource(R.string.skills_enabled)
                                } else {
                                    stringResource(R.string.skills_disabled)
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = skill.enabled,
                                onCheckedChange = { viewModel.setEnabled(skill, it) },
                                colors = vibeSwitchColors(),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { editing = skill }) {
                                Text(stringResource(R.string.common_edit))
                            }
                            TextButton(onClick = { deleting = skill }) {
                                Text(stringResource(R.string.common_delete))
                            }
                        }
                    }
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            Button(onClick = { creating = true }) {
                Text(stringResource(R.string.skills_create))
            }
            Button(onClick = { uploadLauncher.launch("*/*") }) {
                Text(stringResource(R.string.skills_upload))
            }
        }
        // Workspace browser (Wave G): the read-only status from Wave F
        // plus a dirs-first listing of the workspace root and a
        // truncation-aware file reader, using the existing
        // AgentWorkspace commands. No new drawer entry: the reference
        // has no standalone workspace browser on the phone (its file
        // panel lives inside desktop agent mode only).
        state.workspace?.let { workspace ->
            SectionCard(
                title = stringResource(R.string.skills_workspace_title),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.skills_workspace_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = workspace.rootPath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (!workspace.exists) {
                        stringResource(R.string.skills_workspace_empty)
                    } else {
                        stringResource(
                            R.string.skills_workspace_files,
                            workspace.entryCount,
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (workspace.exists) {
                    WorkspaceBrowser(
                        browser = state.workspaceBrowser,
                        onOpenDir = viewModel::openWorkspaceDir,
                        onOpenFile = viewModel::openWorkspaceFile,
                        onUp = viewModel::workspaceUp,
                        onCloseFile = viewModel::closeWorkspaceFile,
                    )
                }
            }
        }
    }

    val draft = editing ?: if (creating) {
        Skill(
            id = viewModel.newSkillId(),
            name = "",
            description = "",
            instructions = "",
            enabled = true,
            uploaded = false,
        )
    } else {
        null
    }
    if (draft != null) {
        SkillEditDialog(
            skill = draft,
            onDismiss = { editing = null; creating = false },
            onSave = { saved ->
                viewModel.saveSkill(saved)
                editing = null
                creating = false
            },
        )
    }
    deleting?.let { skill ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.skills_delete_title)) },
            text = { Text(stringResource(R.string.skills_delete_body, skill.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSkill(skill)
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

/**
 * The stored frontmatter, surfaced on the skill card: version (when
 * the manifest sets one), the dangerous flag, required tools/scripts,
 * platform compatibility, unavailable tools, supporting files and the
 * modified date. Warnings use the error colour; everything else is
 * the muted body colour.
 */
@Composable
private fun SkillMetaLines(skill: Skill) {
    if (skill.version != "0.0.0") {
        Text(
            text = stringResource(R.string.skills_version, skill.version),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (skill.dangerous) {
        Text(
            text = stringResource(R.string.skills_dangerous),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (skill.requiresTools.isNotEmpty()) {
        Text(
            text = stringResource(
                R.string.skills_requires_tools,
                skill.requiresTools.joinToString(", "),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (skill.requiresScripts.isNotEmpty()) {
        Text(
            text = stringResource(
                R.string.skills_requires_scripts,
                skill.requiresScripts.joinToString(", "),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (!skill.compatible) {
        Text(
            text = stringResource(
                R.string.skills_incompatible,
                (skill.platforms ?: emptyList()).joinToString(", "),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    skill.unavailableReasons.forEach { reason ->
        Text(
            text = stringResource(R.string.skills_unavailable, reason),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (skill.supportingFiles > 0) {
        Text(
            text = stringResource(R.string.skills_files, skill.supportingFiles),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    skill.modifiedAtMs?.let { modified ->
        Text(
            text = stringResource(
                R.string.skills_modified,
                SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(modified)),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SkillEditDialog(
    skill: Skill,
    onDismiss: () -> Unit,
    onSave: (Skill) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(skill.name) }
    var description by rememberSaveable { mutableStateOf(skill.description) }
    var instructions by rememberSaveable { mutableStateOf(skill.instructions) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (skill.name.isBlank()) {
                    stringResource(R.string.skills_create_title)
                } else {
                    stringResource(R.string.skills_edit_title)
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.skills_field_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.skills_field_description)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text(stringResource(R.string.skills_field_instructions)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(skill.copy(name = name, description = description, instructions = instructions))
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

/**
 * The workspace file browser (Wave G): the current directory ("" is the
 * root), its dirs-first listing from [AgentWorkspace.list], and the
 * file reader dialog. Directories navigate in; files open in the
 * dialog. The list is capped in height and scrolls inside the card so
 * a large workspace cannot push the Skills actions off-screen.
 */
@Composable
private fun WorkspaceBrowser(
    browser: WorkspaceBrowserState,
    onOpenDir: (String) -> Unit,
    onOpenFile: (AgentWorkspaceEntry) -> Unit,
    onUp: () -> Unit,
    onCloseFile: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = if (browser.relativePath.isEmpty()) {
                "/"
            } else {
                browser.relativePath
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (browser.relativePath.isNotEmpty()) {
            TextButton(onClick = onUp) {
                Text(stringResource(R.string.common_back))
            }
        }
    }
    if (browser.loading) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
        )
    }
    browser.error?.let { error ->
        Text(
            text = error,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (!browser.loading && browser.error == null) {
        if (browser.entries.isEmpty()) {
            Text(
                text = stringResource(R.string.skills_workspace_dir_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                browser.entries.forEach { entry ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (entry.kind == "directory") {
                                    onOpenDir(entry.path)
                                } else {
                                    onOpenFile(entry)
                                }
                            }
                            .padding(vertical = 6.dp),
                    ) {
                        Icon(
                            painter = painterResource(
                                if (entry.kind == "directory") {
                                    R.drawable.ic_keyline_folder
                                } else {
                                    R.drawable.ic_keyline_file_text
                                },
                            ),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = entry.name,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (entry.kind == "file") {
                            entry.size?.let { size ->
                                Text(
                                    text = formatBytes(size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    browser.openFile?.let { file ->
        WorkspaceFileDialog(file = file, onDismiss = onCloseFile)
    }
}

/**
 * One workspace file, read with the truncation-aware UTF-8 read
 * ([AgentWorkspace.readText], 512 KiB). The dialog shows at most the
 * first [DISPLAY_LIMIT] characters: a 512 KiB file would otherwise
 * make the dialog unusable, and the note says so whenever either
 * limit cut the text.
 */
private const val WORKSPACE_FILE_DISPLAY_LIMIT = 8_000

@Composable
private fun WorkspaceFileDialog(
    file: AgentWorkspaceText,
    onDismiss: () -> Unit,
) {
    val shown = file.content.take(WORKSPACE_FILE_DISPLAY_LIMIT)
    val displayTruncated = file.content.length > WORKSPACE_FILE_DISPLAY_LIMIT
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(file.path) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (file.truncated || displayTruncated) {
                    Text(
                        text = stringResource(R.string.skills_workspace_file_truncated),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = shown,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close))
            }
        },
    )
}
