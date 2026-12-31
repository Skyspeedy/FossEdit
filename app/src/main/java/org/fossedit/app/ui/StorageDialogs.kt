// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.fossedit.app.R
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.BackupOptions
import org.fossedit.app.domain.CacheSize
import org.fossedit.app.domain.Section
import org.fossedit.app.domain.protectableMedia
import org.fossedit.app.domain.recoveryFor
import org.fossedit.app.media.editingCache
import org.fossedit.app.model.EditorState

private class ChooseLocal : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>) =
        super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

private class CreateBackup : ActivityResultContracts.CreateDocument("application/octet-stream") {
    override fun createIntent(context: Context, input: String) =
        super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

private fun Uri?.document(): LocalContentUri? = this?.let { runCatching { LocalContentUri(it.toString()) }.getOrNull() }

@Composable
private fun Choice(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange, modifier = Modifier.semantics { contentDescription = label })
        Text(label)
    }
}

/** Picker results are bound to the project revision that requested them, even across rotation. */
@Composable
internal fun StorageDialogs(state: EditorState, dispatch: (EditorAction) -> Unit) {
    val nav = LocalNavigation.current
    val project = state.project
    val context = LocalContext.current
    var id by rememberSaveable { mutableStateOf("") }
    var revision by rememberSaveable { mutableStateOf(0L) }
    var oldSource by rememberSaveable { mutableStateOf("") }
    var includeVideo by rememberSaveable { mutableStateOf(false) }
    var includeUndo by rememberSaveable { mutableStateOf(false) }
    val backup = rememberLauncherForActivityResult(remember { CreateBackup() }) { uri ->
        uri.document()?.let { dispatch(EditorAction.Backup(id, revision, it, BackupOptions(includeVideo, includeUndo))) }
    }
    val restore = rememberLauncherForActivityResult(remember { ChooseLocal() }) { uri ->
        uri.document()?.let { dispatch(EditorAction.Restore(it)) }
    }
    val relink = rememberLauncherForActivityResult(remember { ChooseLocal() }) { uri ->
        if (oldSource.isNotEmpty()) uri.document()?.let { dispatch(EditorAction.Relink(id, revision, LocalContentUri(oldSource), it)) }
        oldSource = ""
    }
    val panel = nav.panel
    val label = stringResource(when (panel) {
        Panel.CLEAN -> R.string.free_space
        Panel.BACKUP -> R.string.backup
        Panel.RESTORE -> R.string.restore
        Panel.DELETE -> R.string.delete_project
        Panel.RELINK -> R.string.relink
        else -> return
    })
    val source = remember(panel, project, nav.sourceIndex) {
        if (panel == Panel.RELINK) project?.protectableMedia()?.getOrNull(nav.sourceIndex) else null
    }
    val bytes by produceState<CacheSize?>(null, panel) {
        if (panel == Panel.CLEAN) value = withContext(Dispatchers.IO) { editingCache(context).size() }
    }
    var video by remember(panel) { mutableStateOf(false) }
    var history by remember(panel) { mutableStateOf(false) }
    val allowed = when (panel) {
        Panel.CLEAN -> (bytes?.total ?: 0) > 0
        Panel.RESTORE -> true
        Panel.RELINK -> source != null
        else -> project != null
    }
    AlertDialog(onDismissRequest = { nav.panel = null }, title = { Text(label) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (project != null && panel != Panel.CLEAN && panel != Panel.RESTORE) {
                Text(project.title, style = MaterialTheme.typography.titleMedium)
            }
            when (panel) {
                Panel.CLEAN -> {
                    val size = bytes
                    if (size != null) {
                        Text(stringResource(R.string.cache_total, Formatter.formatFileSize(context, size.total)))
                        Text(stringResource(R.string.cache_details, Formatter.formatFileSize(context, size.tiles),
                            Formatter.formatFileSize(context, size.proxies), Formatter.formatFileSize(context, size.reverse)))
                    }
                    Text(stringResource(R.string.free_hint))
                }
                Panel.DELETE -> Text(stringResource(R.string.delete_project_hint), color = MaterialTheme.colorScheme.error)
                Panel.RESTORE -> Text(stringResource(R.string.restore_hint))
                Panel.BACKUP -> {
                    Text(stringResource(R.string.backup_hint))
                    Choice(stringResource(R.string.include_media), video) { video = it }
                    Choice(stringResource(R.string.include_history), history) { history = it }
                    Text(stringResource(if (video) R.string.backup_size else R.string.backup_links))
                    if (history) Text(stringResource(R.string.backup_private), color = MaterialTheme.colorScheme.error)
                }
                Panel.RELINK -> {
                    if (source != null) Text(stringResource(R.string.source_info, source.displayName, preciseTime(source.durationMs),
                        source.displayWidth, source.displayHeight))
                    Text(stringResource(R.string.relink_hint))
                    if (source != null && project?.recoveryFor(source.source) != null) Text(stringResource(R.string.relink_protected))
                }
            }
            FindButton(if (panel == Panel.RELINK) Section.SOURCES else Section.PROJECTS)
        }
    }, confirmButton = {
        TextButton(enabled = allowed && state.task == null, onClick = {
            nav.panel = null
            id = project?.id.orEmpty()
            revision = project?.revision ?: 0
            when (panel) {
                Panel.CLEAN -> bytes?.let { dispatch(EditorAction.FreeSpace(it)) }
                Panel.DELETE -> dispatch(EditorAction.DeleteProject(id, revision))
                Panel.RESTORE -> restore.launch(arrayOf("*/*"))
                Panel.BACKUP -> {
                    includeVideo = video
                    includeUndo = history
                    backup.launch("FossEdit-${System.currentTimeMillis()}.fossedit")
                }
                Panel.RELINK -> {
                    oldSource = requireNotNull(source).source.value
                    relink.launch(arrayOf("video/*"))
                }
            }
        }) { Text(label) }
    }, dismissButton = { TextButton(onClick = { nav.panel = null }) { Text(stringResource(R.string.cancel)) } })
}
