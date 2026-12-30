// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.fossedit.app.R
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.Project
import org.fossedit.app.domain.Section
import org.fossedit.app.model.EditorState

@Composable
internal fun ProjectMenu(state: EditorState, enabled: Boolean, onAction: (EditorAction) -> Unit) {
    val nav = LocalNavigation.current
    val project = state.project
    TextButton(onClick = {
        if (state.playing) onAction(EditorAction.SetPreviewPlaying(false))
        nav.find = Section.PROJECTS
    }, enabled = enabled) { Text(stringResource(R.string.projects)) }
    StorageDialogs(state, onAction)
    val current = nav.panel
    val title = stringResource(when (current) {
        Panel.NEW -> R.string.new_project
        Panel.COPY -> R.string.copy_project
        Panel.SAVE -> R.string.save_project
        else -> return
    })
    var name by remember(current) { mutableStateOf(if (current == Panel.SAVE) project?.title.orEmpty() else "") }
    var copies by remember(current) { mutableStateOf(current != Panel.NEW && project?.keepCopies == true) }
    AlertDialog(onDismissRequest = { nav.panel = null }, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it.take(80) }, singleLine = true,
                label = { Text(stringResource(R.string.project_title)) })
            val storage = stringResource(R.string.keep_copies)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(storage, Modifier.weight(1f))
                Switch(copies, { copies = it }, modifier = Modifier.semantics { contentDescription = storage })
            }
            Text(stringResource(if (copies) R.string.copy_hint else R.string.link_hint))
            if (current == Panel.SAVE) Text(stringResource(R.string.future_only))
            if (current == Panel.COPY) Text(stringResource(R.string.duplicate_hint))
            Text(stringResource(R.string.project_note))
            FindButton(Section.PROJECTS)
        }
    }, confirmButton = {
        TextButton(onClick = {
            nav.panel = null
            onAction(when (current) {
                Panel.NEW -> EditorAction.NewProject(name, copies)
                Panel.COPY -> EditorAction.CopyProject(name, copies)
                else -> EditorAction.SaveProject(name, copies)
            })
        }, enabled = name.isNotBlank() && enabled) { Text(title) }
    }, dismissButton = { TextButton(onClick = { nav.panel = null }) { Text(stringResource(R.string.close)) } })
}

@Composable
internal fun MissingSources(state: EditorState, enabled: Boolean, onImport: () -> Unit, onAction: (EditorAction) -> Unit) {
    val nav = LocalNavigation.current
    val missing = state.project?.timeline?.spans.orEmpty().map { it.media }
        .filter { it.source in state.unavailable }.distinctBy { it.source }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.missing_title), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.titleMedium)
            for (media in missing.take(3)) Text(media.displayName.ifBlank { stringResource(R.string.unnamed_video) })
            FindButton(Section.MISSING, enabled)
            Text(stringResource(R.string.missing_note))
            Button(onClick = { nav.find = Section.SOURCES }, enabled = enabled) { Text(stringResource(R.string.relink)) }
            Button(onClick = onImport, enabled = enabled, modifier = Modifier.spotlight("media.import")) { Text(stringResource(R.string.grant_again)) }
            OutlinedButton(onClick = { onAction(EditorAction.CheckSources) }, enabled = enabled,
                modifier = Modifier.spotlight("project.check_sources")) {
                Text(stringResource(R.string.check_links))
            }
            RecoveryFallback(state, enabled, onAction)
        }
    }
}

@Composable
internal fun HistoryDialog(project: Project, onAction: (EditorAction) -> Unit, dismiss: () -> Unit) {
    var limit by remember(project.id) { mutableStateOf(project.limit.toString()) }
    var confirm by remember { mutableStateOf<EditorAction.Edit?>(null) }
    val count = limit.toIntOrNull()
    val pending = confirm
    if (pending != null) {
        AlertDialog(onDismissRequest = { confirm = null }, text = { Text(stringResource(R.string.history_confirm)) },
            confirmButton = { TextButton(onClick = { dismiss(); onAction(pending) }) {
                Text(stringResource(R.string.history_keep))
            } }, dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } })
        return
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.history)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.history_summary, project.cursor, project.history.size - project.cursor, project.limit))
            FindButton(Section.HISTORY)
            Row(Modifier.spotlight("history.limit"), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(limit, { limit = it.filter(Char::isDigit).take(3) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                    label = { Text(stringResource(R.string.history_limit)) })
                TextButton(onClick = {
                    if (count != null) {
                        val change = EditorAction.LimitHistory(count)
                        if (count < project.history.size) confirm = change else { dismiss(); onAction(change) }
                    }
                }, enabled = count != null && count in 1..Project.MAX_HISTORY && count != project.limit) {
                    Text(stringResource(R.string.history_set))
                }
            }
            OutlinedButton(onClick = { confirm = EditorAction.ClearHistory }, enabled = project.history.isNotEmpty(),
                modifier = Modifier.spotlight("history.clear")) {
                Text(stringResource(R.string.history_clear))
            }
            for ((index, delta) in project.history.withIndex()) {
                val operation = stringResource(historyTitle(delta.action))
                val applied = index < project.cursor
                HorizontalDivider()
                Text(stringResource(R.string.history_label, index + 1, operation,
                    stringResource(if (applied) R.string.history_applied else R.string.history_redo)),
                    modifier = Modifier.spotlight("change.${delta.id}"),
                    color = if (applied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                val clip = (delta.before.firstOrNull() ?: delta.after.firstOrNull()) ?: continue
                Text(stringResource(R.string.clip_label, delta.from + 1,
                    clip.first.media.displayName.ifBlank { stringResource(R.string.unnamed_video) }),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } })
}
