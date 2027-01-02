// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.fossedit.app.R
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.Clip
import org.fossedit.app.domain.OutputCatalog
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.ProxySize
import org.fossedit.app.domain.RecoveryCopy
import org.fossedit.app.domain.RecoveryQuality
import org.fossedit.app.domain.RecoverySession
import org.fossedit.app.domain.Section
import org.fossedit.app.domain.Span
import org.fossedit.app.domain.Timeline
import org.fossedit.app.domain.protectableMedia
import org.fossedit.app.domain.recoveryFor
import org.fossedit.app.domain.recoverySelection
import org.fossedit.app.media.VideoInspector
import org.fossedit.app.media.outputCatalog
import org.fossedit.app.model.EditorState

internal fun recoveryTitle(quality: RecoveryQuality?) = when (quality) {
    RecoveryQuality.LOW -> R.string.recovery_low
    RecoveryQuality.FULL -> R.string.recovery_full
    else -> R.string.recovery_off
}

@Composable
internal fun RecoveryLabel(copy: RecoveryCopy) {
    Text(stringResource(R.string.recovered_file, stringResource(recoveryTitle(copy.quality)),
        copy.original.displayName.ifBlank { stringResource(R.string.unnamed_video) },
        copy.stored.displayWidth, copy.stored.displayHeight), style = MaterialTheme.typography.labelLarge)
}

@Composable
internal fun RecoveryBanner(session: RecoverySession) {
    Text(stringResource(if (session.low) R.string.recovered_low else R.string.recovered_full),
        color = if (session.low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall)
}

@Composable
internal fun RecoveryDialog(state: EditorState, dispatch: (EditorAction) -> Unit) {
    val project = state.project ?: return
    val nav = LocalNavigation.current
    val close = { nav.panel = null }
    val original = remember(project, nav.sourceIndex) { project.protectableMedia().getOrNull(nav.sourceIndex) } ?: return
    val record = project.recoveryFor(original.source)
    val missing = original.source in state.unavailable || state.recovered?.missing?.contains(original.source) == true
    val context = LocalContext.current.applicationContext
    val proxy = OutputSettings.quickProxy
    val size = ProxySize.forVideo(original)
    val result by produceState<Result<OutputCatalog>?>(null, original, record, missing) {
        value = null
        if (record == null && !missing) {
            value = try {
                Result.success(withContext(Dispatchers.IO) {
                    VideoInspector(context).outputCatalog(Timeline(listOf(Clip(listOf(Span(original))))), proxy = true)
                })
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { Result.failure(e) }
        }
    }
    val catalog = result?.getOrNull()
    val low = catalog?.supported(proxy, proxy = true) == true
    fun bytes(n: Long?) = n?.let { Formatter.formatFileSize(context, it) } ?: context.getString(R.string.not_reported)
    var choice by remember(original, record) { mutableStateOf(RecoveryQuality.OFF) }
    var removing by remember(original, record) { mutableStateOf(false) }
    val available = state.task == null && !missing
    if (record != null && removing) {
        AlertDialog(onDismissRequest = { removing = false }, title = { Text(stringResource(R.string.recovery_remove)) },
            text = { Text(stringResource(R.string.recovery_confirm, original.displayName, bytes(record.stored.sizeBytes)),
                Modifier.verticalScroll(rememberScrollState())) }, confirmButton = {
                TextButton(enabled = available, onClick = {
                    close()
                    dispatch(EditorAction.SetRecovery(project.id, project.revision, original.source, RecoveryQuality.OFF, record.stored.source))
                }) { Text(stringResource(R.string.recovery_remove)) }
            }, dismissButton = { TextButton(onClick = { removing = false }) { Text(stringResource(R.string.cancel)) } })
        return
    }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.recovery_title)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.source_info, original.displayName.ifBlank { stringResource(R.string.unnamed_video) },
                preciseTime(original.durationMs), original.displayWidth, original.displayHeight))
            if (record != null) {
                Text(stringResource(R.string.recovery_current, stringResource(recoveryTitle(record.quality)),
                    bytes(record.stored.sizeBytes)), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.recovery_change))
            } else {
                FilterChip(choice == RecoveryQuality.OFF, { choice = RecoveryQuality.OFF },
                    label = { Text(stringResource(R.string.recovery_off)) })
                FilterChip(choice == RecoveryQuality.LOW, { choice = RecoveryQuality.LOW }, enabled = low,
                    label = { Text(stringResource(R.string.recovery_low)) })
                if (low && size != null) Text(stringResource(R.string.recovery_estimate, size.width, size.height,
                    bytes(catalog.estimate(proxy, proxy = true))))
                else if (catalog != null) Text(stringResource(R.string.recovery_unavailable))
                FilterChip(choice == RecoveryQuality.FULL, { choice = RecoveryQuality.FULL }, enabled = catalog != null,
                    label = { Text(stringResource(R.string.recovery_full)) })
                Text(stringResource(R.string.recovery_cost, bytes(original.sizeBytes ?: catalog?.first?.sizeBytes)))
                if (result == null && !missing) Text(stringResource(R.string.read_formats))
            }
            if (missing || result?.isFailure == true) {
                Text(stringResource(R.string.error_recovery_original), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { nav.panel = Panel.RELINK }) { Text(stringResource(R.string.relink)) }
            }
            Text(stringResource(R.string.recovery_hint), style = MaterialTheme.typography.bodySmall)
            FindButton(Section.RECOVERY)
        }
    }, confirmButton = {
        if (record != null) {
            TextButton(enabled = available, onClick = { removing = true }) { Text(stringResource(R.string.recovery_remove)) }
        } else {
            TextButton(enabled = available && catalog != null && (choice == RecoveryQuality.FULL ||
                (choice == RecoveryQuality.LOW && low)), onClick = {
                close()
                dispatch(EditorAction.SetRecovery(project.id, project.revision, original.source, choice))
            }) { Text(stringResource(R.string.recovery_save)) }
        }
    }, dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } })
}

/** The first action is always relinking. There is no automatic fallback, even to a full copy. */
@Composable
internal fun RecoveryFallback(state: EditorState, enabled: Boolean, dispatch: (EditorAction) -> Unit) {
    val project = state.project ?: return
    if (project.recovery.isEmpty()) return
    val copies = project.recoverySelection(state.unavailable)
    if (copies == null) {
        Text(stringResource(R.string.recovery_incomplete))
        return
    }
    var confirm by remember(project, state.unavailable) { mutableStateOf(false) }
    OutlinedButton(onClick = { confirm = true }, enabled = enabled, modifier = Modifier.spotlight("project.use_recovery")) {
        Text(stringResource(R.string.recovery_fallback))
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(stringResource(R.string.recovery_use)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.recovery_session))
                copies.forEach { RecoveryLabel(it) }
                if (copies.any { it.quality == RecoveryQuality.LOW }) Text(stringResource(R.string.recovery_warning))
            }
        }, confirmButton = {
            TextButton(enabled = enabled, onClick = {
                confirm = false
                dispatch(EditorAction.UseRecovery(project.id, project.revision, state.unavailable))
            }) { Text(stringResource(R.string.recovery_verify)) }
        }, dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } })
}

@Composable
internal fun ExportButton(state: EditorState, enabled: Boolean, dispatch: (EditorAction) -> Unit,
                          modifier: Modifier = Modifier) {
    val project = state.project ?: return
    val session = state.recovered
    val export = EditorAction.ExportMp4(project.id, project.revision, state.output, session?.id)
    var confirm by remember(export) { mutableStateOf(false) }
    val description = stringResource(R.string.export_mp4)
    Button(onClick = {
        if (session?.low == true) {
            if (state.playing) dispatch(EditorAction.SetPreviewPlaying(false))
            confirm = true
        } else dispatch(export)
    }, enabled = enabled, modifier = modifier.heightIn(min = 48.dp).spotlight("export.mp4").semantics { contentDescription = description }) {
        Text(stringResource(R.string.export_short))
    }
    if (confirm && session?.low == true) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.recovery_export_title)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.recovery_warning))
                session.copies.filter { it.quality == RecoveryQuality.LOW }.forEach { RecoveryLabel(it) }
            }
        }, confirmButton = {
            TextButton(enabled = enabled, onClick = {
                confirm = false
                dispatch(export.copy(acceptLowResolution = true))
            }) { Text(stringResource(R.string.recovery_export)) }
        }, dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } })
}
