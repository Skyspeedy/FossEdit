// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.fossedit.app.R
import org.fossedit.app.label
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.Section
import org.fossedit.app.domain.editWindow
import org.fossedit.app.domain.timeAt
import org.fossedit.app.model.EditorState
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.UserMessage

@OptIn(UnstableApi::class)
@Composable
fun EditorScreen(
    state: EditorState,
    buildNumber: Int,
    player: Player,
    onAction: (EditorAction) -> Unit,
    onImport: () -> Unit,
) = CompositionLocalProvider(LocalNavigation provides remember { Navigation() }) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8AD4C3), onPrimary = Color(0xFF00382F),
        primaryContainer = Color(0xFF205044), onPrimaryContainer = Color(0xFFB2F4DE),
        background = Color(0xFF101418), surface = Color(0xFF101418), surfaceVariant = Color(0xFF222C32))) {
        val project = state.project
        val nav = LocalNavigation.current
        LaunchedEffect(nav.target) { if (nav.target.isNotEmpty()) { delay(3000); nav.target = "" } }
        val editable = state.task == null && !state.trimming
        val timeline = state.playback?.takeIf { it.spans.isNotEmpty() }
        val linked = state.unavailable.isEmpty()
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ProjectMenu(state, editable, onAction)
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(project?.title ?: stringResource(R.string.title), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.stage_label, buildNumber), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    EditorIconButton(R.string.find, EditorSymbol.SEARCH, editable) {
                        if (state.playing) onAction(EditorAction.SetPreviewPlaying(false))
                        nav.find = Section.EDITOR
                    }
                    if (timeline != null) ExportButton(state, editable && linked && state.previewReady, onAction)
                }
                HorizontalDivider()
                if (timeline != null && linked) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        // Keep both work areas visible. Each area can scroll independently at large font sizes.
                        if (maxWidth >= 600.dp && maxWidth > maxHeight) {
                            Row(Modifier.fillMaxSize()) {
                                PreviewPane(state, player, onAction, Modifier.weight(1f).fillMaxHeight())
                                TimelineWorkspace(state, onAction, onImport, Modifier.weight(1f).fillMaxHeight())
                            }
                        } else {
                            Column(Modifier.fillMaxSize()) {
                                PreviewPane(state, player, onAction, Modifier.weight(1.15f).fillMaxWidth())
                                TimelineWorkspace(state, onAction, onImport, Modifier.weight(1f).fillMaxWidth())
                            }
                        }
                    }
                } else {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!linked) MissingSources(state, editable, onImport, onAction)
                        else {
                            Text(stringResource(if (project == null) R.string.intro else R.string.empty_preview),
                                style = MaterialTheme.typography.titleLarge)
                            Button(onClick = onImport, enabled = editable,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).spotlight("media.import")) {
                                Text(stringResource(R.string.import_video))
                            }
                            if (state.projects.isNotEmpty()) {
                                OutlinedButton(onClick = { nav.find = Section.PROJECTS }, enabled = editable,
                                    modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_project)) }
                            }
                        }
                        project?.let { TimelinePanel(state, it, onAction, onImport) }
                        PreviewButton(state, onAction)
                    }
                }
                HorizontalDivider()
                ClipToolTray(state, onAction)
            }
        }
        if (nav.panel == Panel.TRIM) TrimSheet(state, onAction) { nav.panel = null }
        if (nav.panel == Panel.INFO) EditorInfo(state, editable, onAction)
        LegalNotice(showSummary = false)
        if (nav.panel == Panel.PREVIEW) PreviewDialog(state, onAction) { nav.panel = null }
        if (nav.panel == Panel.FRAMING) FramingDialog(state, onAction)
        if (nav.panel == Panel.SPEED || nav.panel == Panel.FREEZE) TimingDialog(state, onAction)
        if (nav.panel == Panel.REVERSE) ReverseDialog(state, onAction)
        if (nav.panel == Panel.TRANSITION) TransitionDialog(state, onAction)
        if (nav.panel == Panel.RECOVERY) RecoveryDialog(state, onAction)
        if (nav.panel == Panel.OUTPUT || nav.panel == Panel.PROXY) OutputDialog(state, nav.panel == Panel.PROXY, onAction)
        if (nav.panel == Panel.AUDIO) AudioEffectsDialog { nav.panel = null }
        nav.find?.let { FindDialog(it, state, onAction) }
        val task = state.task
        if (task != null) {
            // Avoid moving the timeline or flashing a modal on every short journal commit.
            var show by remember(state.taskStartedMs) { mutableStateOf(false) }
            LaunchedEffect(state.taskStartedMs) { delay(250); show = true }
            if (show || task.cancellable) Dialog(onDismissRequest = {},
                properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
                TaskPanel(task, state.taskStartedMs, state.background, state.notifications, onAction)
            }
        } else if (!state.trimming) state.message?.let { message ->
            val dismiss = { onAction(EditorAction.DismissMessage) }
            Dialog(onDismissRequest = dismiss) { MessagePanel(message, dismiss) }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PreviewPane(state: EditorState, player: Player, onAction: (EditorAction) -> Unit, modifier: Modifier) {
    val timeline = state.playback ?: return
    val canvas = timeline.canvas
    val description = stringResource(R.string.preview_description)
    BoxWithConstraints(modifier) {
        val controlsHeight = minOf(172.dp, maxHeight * 0.55f)
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
                val ratio = canvas.width.toFloat() / canvas.height
                val width = minOf(maxWidth, maxHeight * ratio)
                val picture = Modifier.size(width, width / ratio)
                // A replacement video graph gets a new SurfaceView and buffer queue.
                key(player) {
                    AndroidView(factory = { context -> PlayerView(context).apply {
                        useController = false
                        this.player = player
                    } }, modifier = picture, onReset = null, onRelease = { it.player = null }, update = {
                        it.contentDescription = description
                        it.resizeMode = if (timeline.framed) AspectRatioFrameLayout.RESIZE_MODE_FILL
                            else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    })
                    if (!state.trimming) StillDip(player, timeline, picture)
                }
            }
            Column(Modifier.fillMaxWidth().heightIn(max = controlsHeight).verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)) { PreviewControls(state, onAction) }
        }
    }
}

@Composable
private fun TimelineWorkspace(state: EditorState, onAction: (EditorAction) -> Unit, onImport: () -> Unit, modifier: Modifier) {
    val project = state.project ?: return
    val scroll = rememberScrollState()
    LaunchedEffect(project.id) { scroll.scrollTo(0) }
    Column(modifier.verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        state.recovered?.let { RecoveryBanner(it) }
        TimelinePanel(state, project, onAction, onImport)
        PreviewStrip(state)
    }
}

@Composable
private fun EditorInfo(state: EditorState, enabled: Boolean, onAction: (EditorAction) -> Unit) {
    val nav = LocalNavigation.current
    AlertDialog(onDismissRequest = { nav.panel = null }, title = { Text(stringResource(R.string.editor_help)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.clip_help))
            Text(stringResource(R.string.split_help))
            Text(stringResource(R.string.project_note))
            Text(stringResource(R.string.privacy_warning))
            Text(stringResource(if (state.recovered == null) R.string.output_hint else R.string.recovered_output_hint,
                outputLabel(state.output)))
            if (state.project != null) OutlinedButton(onClick = {
                nav.panel = null
                onAction(EditorAction.CheckSources)
            }, enabled = enabled, modifier = Modifier.spotlight("project.check_sources")) { Text(stringResource(R.string.check_links)) }
            TextButton(onClick = { nav.panel = Panel.LEGAL }) { Text(stringResource(R.string.licenses)) }
        }
    }, confirmButton = { TextButton(onClick = { nav.panel = null }) { Text(stringResource(R.string.close)) } })
}

@Composable
private fun PreviewControls(state: EditorState, onAction: (EditorAction) -> Unit) {
    val project = state.project ?: return
    val duration = project.timeline.durationMs
    var heldRange by remember(project.id, project.revision, state.zoom) { mutableStateOf<LongRange?>(null) }
    val position = state.positionMs.coerceIn(0L, duration)
    val window = heldRange ?: editWindow(0L..duration, position, state.zoom)
    val width = (window.last - window.first).coerceAtLeast(1)
    val elapsed = preciseTime(project.timeline.playedPositionMs(position))
    val total = preciseTime(project.timeline.playedMs)
    val positionLabel = stringResource(R.string.position_description, elapsed, total)
    val seekLabel = stringResource(R.string.seek_description)
    if (state.reversePending) {
        Text(stringResource(R.string.reverse_pending), style = MaterialTheme.typography.bodySmall)
        Button(onClick = { onAction(EditorAction.PrepareReverse) }, enabled = state.task == null && !state.trimming,
            modifier = Modifier.spotlight("preview.reverse")) { Text(stringResource(R.string.prepare_reverse)) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        EditorIconButton(if (state.playing) R.string.pause else R.string.play,
            if (state.playing) EditorSymbol.PAUSE else EditorSymbol.PLAY,
            state.task == null && state.previewReady, Modifier.spotlight("preview.set_playing")) {
            onAction(EditorAction.SetPreviewPlaying(!state.playing))
        }
        Text(stringResource(R.string.position_text, elapsed, total),
            modifier = Modifier.weight(1f))
        val nav = LocalNavigation.current
        EditorIconButton(R.string.preview_settings, EditorSymbol.SETTINGS, state.task == null && !state.trimming,
            Modifier.spotlight("preview.options")) {
            if (state.playing) onAction(EditorAction.SetPreviewPlaying(false))
            onAction(EditorAction.Visit("preview.options"))
            nav.panel = Panel.PREVIEW
        }
    }
    if (state.zoom > 1) {
        Text(stringResource(R.string.visible_range, state.zoom, preciseTime(project.timeline.playedPositionMs(window.first)),
            preciseTime(project.timeline.playedPositionMs(window.last))),
            style = MaterialTheme.typography.labelMedium)
    }
    if (project.clips.size > 1 || state.zoom > 1) {
        val selected = MaterialTheme.colorScheme.primary
        val other = MaterialTheme.colorScheme.outline
        Canvas(Modifier.fillMaxWidth().height(10.dp).padding(horizontal = 8.dp)) {
            fun x(time: Long) = (size.width * ((time.coerceIn(window) - window.first).toDouble() / width)).toFloat().let {
                if (layoutDirection == LayoutDirection.Rtl) size.width - it else it
            }
            project.clips.forEachIndexed { i, clip ->
                if (project.timeline.startMs(i + 1) <= window.first || project.timeline.startMs(i) >= window.last) {
                    return@forEachIndexed
                }
                val a = x(project.timeline.startMs(i))
                val b = x(project.timeline.startMs(i + 1))
                drawRect(if (clip.id == state.selectedId) selected else other, Offset(minOf(a, b), 0f),
                    Size((kotlin.math.abs(b - a) - 2.dp.toPx()).coerceAtLeast(1f), size.height))
            }
            drawLine(Color.White, Offset(x(position), 0f), Offset(x(position), size.height), 2.dp.toPx())
        }
    }
    Slider(
        value = ((position - window.first).toDouble() / width).toFloat().coerceIn(0f, 1f),
        onValueChange = {
            if (heldRange == null && state.playing) onAction(EditorAction.SetPreviewPlaying(false))
            heldRange = window
            val raw = timeAt(window, it)
            val tolerance = if (state.snapping) (width / 50).coerceAtMost(150) else 0L
            onAction(EditorAction.SeekPreview(project.timeline.snapSeek(raw, tolerance).coerceIn(window)))
        },
        onValueChangeFinished = { heldRange = null },
        enabled = state.task == null && !state.trimming && (state.previewReady || state.reversePending || heldRange != null),
        modifier = Modifier.fillMaxWidth().spotlight("preview.seek").semantics { contentDescription = seekLabel; stateDescription = positionLabel },
    )
}

@Composable
private fun TaskPanel(task: TaskProgress, startedMs: Long, background: Boolean, notifications: Boolean,
                      onAction: (EditorAction) -> Unit) {
    var elapsed by remember(startedMs) { mutableLongStateOf(0) }
    LaunchedEffect(startedMs) {
        while (isActive) { elapsed = (SystemClock.elapsedRealtime() - startedMs).coerceAtLeast(0); delay(1000) }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(task.step.label()), style = MaterialTheme.typography.titleMedium)
            if (background) Text(stringResource(if (notifications) R.string.background_active else R.string.notices_off),
                style = MaterialTheme.typography.bodySmall)
            if (task.items > 0) Text(stringResource(R.string.proxy_progress, task.item, task.items))
            val fraction = task.fraction
            if (fraction == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.progress_unknown))
            } else {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.progress_percent, (fraction * 100).toInt()))
            }
            Text(stringResource(R.string.elapsed_time, ExportPolicy.formatTime(elapsed)))
            if (task.isProxy) {
                Text(stringResource(R.string.proxy_pause_hint))
                OutlinedButton(onClick = { onAction(EditorAction.PauseProxies) }, enabled = task.cancellable) {
                    Text(stringResource(R.string.proxy_pause))
                }
                OutlinedButton(onClick = { onAction(EditorAction.SetPreviewPlaying(true)) }, enabled = task.cancellable) {
                    Text(stringResource(R.string.proxy_pause_play))
                }
            }
            OutlinedButton(onClick = { onAction(EditorAction.CancelTask) }, enabled = task.cancellable,
                modifier = Modifier.sizeIn(minHeight = 48.dp)) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@Composable
private fun MessagePanel(message: UserMessage, dismiss: () -> Unit) {
    Card(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (message.problem != null) Text(stringResource(R.string.error_title),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
            if (message.problem != null && message.savedName != null) {
                Text(stringResource(R.string.export_saved, message.savedName))
            }
            Text(messageText(message))
            if (message.problem == Problem.REVERSE_FORMAT && message.code.isNotEmpty()) {
                Text(stringResource(R.string.reverse_step, message.code))
            }
            if (message.problem in setOf(Problem.PROXY_LOST, Problem.FRAMING_PREVIEW, Problem.TIMING_PREVIEW) && message.code.isNotEmpty()) {
                Text(stringResource(R.string.proxy_player_code, message.code))
            }
            message.copiedVideo?.let { copied -> Text(stringResource(if (copied) R.string.video_copied else R.string.video_encoded)) }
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
            Problem.PERSIST_ACCESS -> R.string.error_persist_access
            Problem.GRANT_LIMIT -> R.string.error_grant_limit
            Problem.PROJECT_READ -> R.string.error_project_read
            Problem.PROJECT_WRITE -> R.string.error_project_write
            Problem.PROJECT_SYNC -> R.string.error_project_sync
            Problem.UNSUPPORTED_PROJECT -> R.string.error_project_version
            Problem.INVALID_EDIT -> R.string.error_edit
            Problem.WRONG_SOURCE -> R.string.error_wrong_source
            Problem.BACKUP -> R.string.error_backup
            Problem.BACKUP_CLEANUP -> R.string.error_backup_cleanup
            Problem.RESTORE -> R.string.error_restore
            Problem.COPY -> R.string.error_copy
            Problem.RELINK -> R.string.error_relink
            Problem.PRIVATE_COPY -> R.string.error_private_copy
            Problem.CACHE_CHANGED -> R.string.error_cache_changed
            Problem.DELETE_PROJECT -> R.string.error_delete_project
            Problem.PROXY_BUILD -> R.string.error_proxy_build
            Problem.PROXY_LIMIT -> R.string.error_proxy_limit
            Problem.PROXY_CHECK -> R.string.error_proxy_check
            Problem.PROXY_LOST -> R.string.error_proxy_lost
            Problem.CACHE_CLEANUP -> R.string.error_cache_cleanup
            Problem.OUTPUT_SETTINGS -> R.string.output_unsupported
            Problem.FRAMING_PREVIEW -> R.string.framing_failed
            Problem.TIMING_PREVIEW -> R.string.timing_failed
            Problem.REVERSE_LIMIT -> R.string.error_reverse_limit
            Problem.REVERSE_FORMAT -> R.string.error_reverse_format
            Problem.REVERSE_CHANGED -> R.string.error_reverse_changed
            Problem.REVERSE_CHECK -> R.string.error_reverse_check
            Problem.HDR_VIDEO -> R.string.error_hdr
            Problem.BACKGROUND_START -> R.string.error_background
            Problem.TASK_TIMEOUT -> R.string.error_timeout
            Problem.TASK_INTERRUPTED -> R.string.error_interruption
            Problem.TASK_RECEIPT -> R.string.error_receipt
            Problem.RECOVERY -> R.string.error_recovery
            Problem.RECOVERY_ORIGINAL -> R.string.error_recovery_original
            Problem.RECOVERY_CHANGED -> R.string.error_recovery_changed
            Problem.RECOVERY_WARNING -> R.string.error_recovery_warning
            Problem.RECOVERY_CLEANUP -> R.string.error_recovery_cleanup
            else -> R.string.error_generic
        })
        message.savedName != null -> stringResource(R.string.export_saved, message.savedName)
        message.interrupted -> stringResource(R.string.task_interrupted)
        message.cancelled -> stringResource(R.string.task_cancelled)
        message.cleaned -> stringResource(R.string.legacy_cleanup_notice)
        message.projectSaved -> stringResource(R.string.project_saved)
        message.backupSaved -> stringResource(R.string.backup_saved)
        message.restored -> stringResource(R.string.restored_project)
        message.protectedBytes == 0L -> stringResource(R.string.recovery_removed)
        message.protectedBytes != null -> stringResource(R.string.recovery_saved,
            android.text.format.Formatter.formatFileSize(LocalContext.current, message.protectedBytes))
        message.freed != null -> stringResource(R.string.cache_freed, android.text.format.Formatter.formatFileSize(LocalContext.current, message.freed))
        message.sourcesRestored -> stringResource(R.string.links_ok)
        else -> stringResource(R.string.error_generic)
    }
}

@Composable
private fun LegalNotice(showSummary: Boolean = true) {
    val nav = LocalNavigation.current
    var text by remember { mutableStateOf("") }
    val context = LocalContext.current
    if (showSummary) {
        Text(stringResource(R.string.legal_summary), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { nav.panel = Panel.LEGAL }, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
            Text(stringResource(R.string.licenses))
        }
    }
    if (nav.panel == Panel.LEGAL) {
        var file by remember { mutableStateOf(notices[nav.target]) }
        LaunchedEffect(nav.target) { notices[nav.target]?.let { file = it } }
        LaunchedEffect(file) {
            text = withContext(Dispatchers.IO) {
                (file?.let(::listOf) ?: notices.values).joinToString("\n\n") { name ->
                    context.assets.open(name).bufferedReader().use { it.readText() }
                }
            }
        }
        AlertDialog(onDismissRequest = { nav.panel = null }, title = { Text(file ?: stringResource(R.string.licenses)) },
            text = { androidx.compose.runtime.key(file) { Text(text, modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) } },
            dismissButton = { FindButton(Section.LEGAL) },
            confirmButton = { TextButton(onClick = { nav.panel = null }) { Text(stringResource(R.string.close)) } })
    }
}
