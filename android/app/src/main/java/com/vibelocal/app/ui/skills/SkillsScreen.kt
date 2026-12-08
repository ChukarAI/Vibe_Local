package com.vibelocal.app.ui.skills

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vibelocal.app.R
import com.vibelocal.app.data.Skill
import com.vibelocal.app.ui.common.EmptyHint
import com.vibelocal.app.ui.common.InfoBanner
import com.vibelocal.app.ui.common.SectionCard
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
        Text(
            text = stringResource(R.string.skills_title),
            style = MaterialTheme.typography.titleMedium,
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
        // Task 1 surface for the agent workspace: read-only status in
        // the Skills area (the spec's Workspace group). No agent mode
        // exists yet, so there is no file browser to open — just the
        // root path and what is in it, or that it was never created.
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
