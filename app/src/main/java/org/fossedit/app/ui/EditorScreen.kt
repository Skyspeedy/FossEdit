// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.fossedit.app.R
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.model.EditorState
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.TaskStep
import org.fossedit.app.model.UserMessage

@OptIn(UnstableApi::class)
@Composable
fun EditorScreen(
    state: EditorState,
    player: Player,
    onAction: (EditorAction) -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8AD4C3), background = Color(0xFF101418))) {
        val scroll = rememberScrollState()
        LaunchedEffect(state.task != null) {
            if (state.task != null) scroll.scrollTo(0)
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(scroll).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.title), style = MaterialTheme.typography.headlineLarge)
                Text(stringResource(R.string.stage_label), color = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.intro))
                state.task?.let { progress -> TaskPanel(progress, state.taskStartedMs) { onAction(EditorAction.CancelTask) } }
                state.message?.let { message -> MessagePanel(message) { onAction(EditorAction.DismissMessage) } }
                Button(onClick = onImport, enabled = state.task == null,
                    modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)) { Text(stringResource(R.string.import_video)) }

                val video = state.video
                Box(Modifier.fillMaxWidth().height(240.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                    if (video == null) Text(stringResource(R.string.empty_preview))
                    else {
                        val description = stringResource(R.string.preview_description)
                        AndroidView(
                            factory = { context -> PlayerView(context).apply {
                                useController = false
                                this.player = player
                                contentDescription = description
                            } },
                            modifier = Modifier.fillMaxSize(),
                            onReset = null,
                            onRelease = { it.player = null },
                            update = { if (it.player !== player) it.player = player },
                        )
                    }
                }
                if (video != null) {
                    Text(stringResource(R.string.selected_video, video.displayName.ifBlank { stringResource(R.string.unnamed_video) }))
                    PreviewControls(state, onAction)
                }
                Button(onClick = onExport, enabled = video != null && state.task == null && state.previewReady,
                    modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)) { Text(stringResource(R.string.export_mp4)) }
                Text(stringResource(R.string.output_hint), style = MaterialTheme.typography.bodySmall)

                Text(stringResource(R.string.privacy_warning), style = MaterialTheme.typography.bodySmall)
                LegalNotice()
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun PreviewControls(state: EditorState, onAction: (EditorAction) -> Unit) {
    val duration = state.video?.durationMs ?: 1L
    var dragging by remember(state.video?.source) { mutableStateOf(false) }
    var fraction by remember(state.video?.source) { mutableFloatStateOf(0f) }
    val positionLabel = stringResource(R.string.position_description,
        ExportPolicy.formatTime(state.positionMs), ExportPolicy.formatTime(duration))
    val seekLabel = stringResource(R.string.seek_description)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        OutlinedButton(onClick = { onAction(EditorAction.SetPreviewPlaying(!state.playing)) },
            enabled = state.task == null && state.previewReady, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
            Text(stringResource(if (state.playing) R.string.pause else R.string.play))
        }
        Text(stringResource(R.string.position_text, ExportPolicy.formatTime(state.positionMs), ExportPolicy.formatTime(duration)),
            modifier = Modifier.weight(1f))
    }
    Slider(
        value = if (dragging) fraction else (state.positionMs.toDouble() / duration.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f),
        onValueChange = { dragging = true; fraction = it },
        onValueChangeFinished = { onAction(EditorAction.SeekPreview((duration * fraction).toLong())); dragging = false },
        enabled = state.task == null && state.previewReady,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = seekLabel; stateDescription = positionLabel },
    )
}

@Composable
private fun TaskPanel(task: TaskProgress, startedMs: Long, cancel: () -> Unit) {
    var elapsed by remember(startedMs) { mutableLongStateOf(0) }
    LaunchedEffect(startedMs) {
        while (isActive) { elapsed = (SystemClock.elapsedRealtime() - startedMs).coerceAtLeast(0); delay(1000) }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(when (task.step) {
                TaskStep.READING -> R.string.step_reading
                TaskStep.PREPARING -> R.string.step_preparing
                TaskStep.EXPORTING -> R.string.step_exporting
                TaskStep.CHECKING -> R.string.step_checking
                TaskStep.SAVING -> R.string.step_saving
                TaskStep.FINISHING -> R.string.step_finishing
                TaskStep.CLEANING -> R.string.step_cleaning
                TaskStep.CANCELLING -> R.string.step_cancelling
            }), style = MaterialTheme.typography.titleMedium)
            val fraction = task.fraction
            if (fraction == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.progress_unknown))
            } else {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.progress_percent, (fraction * 100).toInt()))
            }
            Text(stringResource(R.string.elapsed_time, ExportPolicy.formatTime(elapsed)))
            OutlinedButton(onClick = cancel, enabled = task.cancellable,
                modifier = Modifier.sizeIn(minHeight = 48.dp)) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@Composable
private fun MessagePanel(message: UserMessage, dismiss: () -> Unit) {
    Card(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (message.problem != null) Text(stringResource(R.string.error_title),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
            if (message.problem != null && message.savedName != null) {
                Text(stringResource(R.string.export_saved, message.savedName))
            }
            Text(messageText(message))
            TextButton(onClick = dismiss, modifier = Modifier.sizeIn(minHeight = 48.dp)) { Text(stringResource(R.string.dismiss)) }
        }
    }
}

@Composable
private fun messageText(message: UserMessage): String {
    val problem = message.problem
    return when {
        problem == Problem.PREVIEW -> stringResource(R.string.error_preview, message.code)
        problem == Problem.ENCODE -> stringResource(R.string.error_encode, message.code)
        problem != null -> stringResource(when (problem) {
            Problem.BUSY -> R.string.error_busy
            Problem.SELECT_VIDEO -> R.string.error_select_video
            Problem.LOCAL_VIDEO -> R.string.error_local_video
            Problem.READ_VIDEO -> R.string.error_read_video
            Problem.UNSUPPORTED_VIDEO -> R.string.error_unsupported_video
            Problem.LOW_SPACE -> R.string.error_low_space
            Problem.SAVE -> R.string.error_save
            Problem.OUTPUT_CHECK -> R.string.error_output_check
            Problem.PERMISSION -> R.string.error_permission
            Problem.CLEANUP -> R.string.error_cleanup
            else -> R.string.error_generic
        })
        message.savedName != null -> stringResource(R.string.export_saved, message.savedName)
        message.interrupted -> stringResource(R.string.task_interrupted)
        message.cancelled -> stringResource(R.string.task_cancelled)
        message.cleaned -> stringResource(R.string.legacy_cleanup_notice)
        else -> stringResource(R.string.video_ready)
    }
}

@Composable
private fun LegalNotice() {
    var visible by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val context = LocalContext.current
    Text(stringResource(R.string.legal_summary), style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { visible = true }, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
        Text(stringResource(R.string.licenses))
    }
    if (visible) {
        LaunchedEffect(Unit) {
            text = withContext(Dispatchers.IO) {
                listOf("NOTICE.md", "LICENSE", "APACHE-2.0.txt").joinToString("\n\n") { name ->
                    context.assets.open(name).bufferedReader().use { it.readText() }
                }
            }
        }
        AlertDialog(onDismissRequest = { visible = false }, title = { Text(stringResource(R.string.licenses)) },
            text = { Text(text, modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { visible = false }) { Text(stringResource(R.string.close)) } })
    }
}
