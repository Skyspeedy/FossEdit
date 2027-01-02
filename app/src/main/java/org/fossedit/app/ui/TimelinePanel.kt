// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import org.fossedit.app.R
import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.Clip
import org.fossedit.app.domain.Dip
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.Project
import org.fossedit.app.domain.Section
import org.fossedit.app.domain.Speed
import org.fossedit.app.domain.Junction
import org.fossedit.app.domain.TRANSITION_ACTION
import org.fossedit.app.domain.editWindow
import org.fossedit.app.domain.snap
import org.fossedit.app.domain.timeAt
import org.fossedit.app.model.EditorState

internal fun preciseTime(ms: Long) = ExportPolicy.formatTime(ms) + "." + (ms % 1000).toString().padStart(3, '0')

@Composable
internal fun TimelinePanel(state: EditorState, project: Project, onAction: (EditorAction) -> Unit, onImport: () -> Unit) {
    val nav = LocalNavigation.current
    val enabled = state.task == null && !state.trimming
    val linked = state.unavailable.isEmpty()
    val current = state.selected
    val index = if (current != null) project.index(current.id) else -1
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        if (current != null && linked) EditorIconButton(R.string.add_video, EditorSymbol.ADD, enabled,
            Modifier.spotlight("media.import"), onImport)
        EditorIconButton(R.string.undo, EditorSymbol.UNDO, enabled && project.canUndo,
            Modifier.spotlight("history.undo")) { onAction(EditorAction.Undo) }
        EditorIconButton(R.string.redo, EditorSymbol.REDO, enabled && project.canRedo,
            Modifier.spotlight("history.redo")) { onAction(EditorAction.Redo) }
        TextButton(onClick = {
            if (state.playing) onAction(EditorAction.SetPreviewPlaying(false))
            nav.panel = Panel.HISTORY
        }, enabled = enabled, modifier = Modifier.spotlight("history.show")) { Text(stringResource(R.string.history)) }
        if (current != null) {
            FindButton(Section.CLIPS, enabled) { if (state.playing) onAction(EditorAction.SetPreviewPlaying(false)) }
            Row(Modifier.spotlight("timeline.set_zoom"), verticalAlignment = Alignment.CenterVertically) {
                val less = stringResource(R.string.zoom_out)
                val more = stringResource(R.string.zoom_in)
                TextButton(onClick = { onAction(EditorAction.SetZoom(state.zoom / 2)) },
                    modifier = Modifier.semantics { contentDescription = less }, enabled = enabled && state.zoom > 1) {
                    Text("−", style = MaterialTheme.typography.titleLarge)
                }
                Text(stringResource(R.string.zoom_value, state.zoom))
                TextButton(onClick = { onAction(EditorAction.SetZoom(state.zoom * 2)) },
                    modifier = Modifier.semantics { contentDescription = more }, enabled = enabled && state.zoom < 16) {
                    Text("+", style = MaterialTheme.typography.titleLarge)
                }
            }
            Row(Modifier.spotlight("timeline.set_snapping"), verticalAlignment = Alignment.CenterVertically) {
                val snapping = stringResource(R.string.snapping)
                Text(snapping)
                Switch(checked = state.snapping, enabled = enabled, onCheckedChange = { onAction(EditorAction.SetSnapping(it)) },
                    modifier = Modifier.semantics { contentDescription = snapping })
            }
        }
    }
    if (nav.panel == Panel.HISTORY) HistoryDialog(project, onAction) { nav.panel = null }
    if (current != null && index >= 0) {
        ClipStrip(state, project, index, enabled, onAction)
        Text(stringResource(R.string.clip_number, index + 1, project.clips.size),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun ClipToolTray(state: EditorState, onAction: (EditorAction) -> Unit) {
    val project = state.project
    val current = state.selected
    val index = if (current != null && project != null) project.index(current.id) else -1
    val nav = LocalNavigation.current
    val enabled = state.task == null && !state.trimming
    val linked = state.unavailable.isEmpty()
    fun open(panel: Panel, key: String) {
        if (state.playing) onAction(EditorAction.SetPreviewPlaying(false))
        onAction(EditorAction.Visit(key))
        nav.sourceIndex = -1
        nav.panel = panel
    }
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (current != null && project != null && index >= 0) {
                val offset = state.positionMs - project.timeline.startMs(index)
                EditorToolButton(R.string.split, EditorSymbol.SPLIT,
                    enabled && !state.playing && current.canSplit(offset), Modifier.spotlight("timeline.split")) {
                    onAction(EditorAction.Split(current.id, offset))
                }
                EditorToolButton(R.string.history_trim, EditorSymbol.TRIM, enabled && linked,
                    Modifier.spotlight("timeline.trim")) { open(Panel.TRIM, "timeline.trim") }
            }
            EditorToolButton(R.string.sound_effects, EditorSymbol.SOUND, enabled,
                Modifier.spotlight("audio.sounds")) { open(Panel.AUDIO, "audio.sounds") }
            if (current != null && project != null && index >= 0) {
                EditorToolButton(R.string.framing, EditorSymbol.CROP, enabled && linked,
                    Modifier.spotlight("timeline.framing")) { open(Panel.FRAMING, "timeline.framing") }
                EditorToolButton(R.string.time_edits, EditorSymbol.TIME, enabled && linked,
                    Modifier.spotlight("timeline.speed").spotlight("timeline.freeze")) {
                    val frozen = project.timeline.spans[project.timeline.position(state.positionMs).index].frozen
                    open(if (frozen) Panel.FREEZE else Panel.SPEED, if (frozen) "timeline.freeze" else "timeline.speed")
                }
                EditorToolButton(R.string.reverse, EditorSymbol.REVERSE, enabled && linked,
                    Modifier.spotlight("timeline.reverse")) { open(Panel.REVERSE, "timeline.reverse") }
                EditorToolButton(R.string.duplicate, EditorSymbol.COPY, enabled && linked,
                    Modifier.spotlight("timeline.duplicate")) { onAction(EditorAction.Duplicate(current.id)) }
                EditorToolButton(R.string.join_next, EditorSymbol.JOIN, enabled && linked && index < project.clips.lastIndex,
                    Modifier.spotlight("timeline.join_next")) { onAction(EditorAction.Join(current.id)) }
                if (project.clips.size > 1) {
                    EditorToolButton(R.string.move_earlier, EditorSymbol.EARLIER, enabled && index > 0,
                        Modifier.spotlight("timeline.move")) { onAction(EditorAction.Move(current.id, index - 1)) }
                    EditorToolButton(R.string.move_later, EditorSymbol.LATER, enabled && index < project.clips.lastIndex) {
                        onAction(EditorAction.Move(current.id, index + 1))
                    }
                }
                EditorToolButton(R.string.delete_clip, EditorSymbol.DELETE, enabled,
                    Modifier.spotlight("timeline.delete")) { onAction(EditorAction.Delete(current.id)) }
                EditorToolButton(R.string.export_settings, EditorSymbol.SETTINGS, enabled && linked,
                    Modifier.spotlight("export.settings")) { open(Panel.OUTPUT, "export.settings") }
            }
            EditorToolButton(R.string.editor_help, EditorSymbol.INFO, enabled,
                Modifier.spotlight("editor.info")) { open(Panel.INFO, "editor.info") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrimSheet(state: EditorState, onAction: (EditorAction) -> Unit, dismiss: () -> Unit) {
    val project = state.project ?: return
    val clip = state.selected ?: return
    val nav = LocalNavigation.current
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.8f).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.history_trim), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) }
            }
            HorizontalDivider()
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.clip_number, project.index(clip.id) + 1, project.clips.size),
                    style = MaterialTheme.typography.labelLarge)
                Column(Modifier.spotlight("timeline.trim")) {
                    if (!clip.first.frozen) TrimHandle(clip, Edge.START, state, project, onAction)
                    if (!clip.last.frozen) TrimHandle(clip, Edge.END, state, project, onAction)
                }
                if (clip.first.frozen || clip.last.frozen) {
                    Text(stringResource(R.string.freeze_handle), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { nav.panel = Panel.FREEZE }) { Text(stringResource(R.string.freeze_frame)) }
                }
                if (clip.spans.size > 1) Text(stringResource(R.string.trim_joined_note), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.trim_sheet_help), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ClipStrip(state: EditorState, project: Project, selection: Int, enabled: Boolean, onAction: (EditorAction) -> Unit) {
    val list = rememberLazyListState()
    val clips = project.clips
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dispatch by rememberUpdatedState(onAction)
    var moving by remember(clips) { mutableIntStateOf(-1) }
    var destination by remember(clips) { mutableIntStateOf(-1) }
    var finger by remember { mutableFloatStateOf(0f) }
    var chosenCut by remember(clips) { mutableIntStateOf(-1) }
    val nav = LocalNavigation.current
    val targetKey = nav.target
    LaunchedEffect(targetKey) {
        if (targetKey == "timeline.roll" && clips.size > 1) {
            chosenCut = nav.cutIndex.takeIf { it in 0 until clips.lastIndex } ?: selection.coerceIn(0, clips.lastIndex - 1)
        }
    }
    var shift by remember(clips) { mutableStateOf<Long?>(null) }
    val junction = remember(clips, chosenCut) {
        if (chosenCut in 0 until clips.lastIndex) project.timeline.junction(chosenCut) else null
    }
    val linked = state.unavailable.isEmpty()
    val touchWidth = with(LocalDensity.current) { 48.dp.toPx() }
    val viewWidth = with(LocalDensity.current) { 280.dp.toPx() }
    val playhead by rememberUpdatedState(state.positionMs)
    fun preview(cut: Junction, raw: Long) {
        val window = editWindow(cut.range, 0, state.zoom)
        val tolerance = if (state.snapping) ((window.last - window.first) / 50).coerceAtMost(150) else 0L
        val delta = cut.snapShift(raw, playhead, tolerance, window)
        if (delta != shift) {
            if (delta != raw && state.snapping) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            shift = delta
            dispatch(EditorAction.PreviewRoll(cut.left.id, cut.right.id, delta))
        }
    }
    fun finish(commit: Boolean) {
        val delta = shift ?: return
        val cut = if (chosenCut in 0 until clips.lastIndex) project.timeline.junction(chosenCut) else null
        shift = null
        dispatch(if (commit && delta != 0L && cut != null) EditorAction.Roll(cut.left.id, cut.right.id, delta)
            else EditorAction.CancelTrim)
    }
    DisposableEffect(clips) { onDispose { finish(false) } }
    fun target(x: Float): Int {
        val info = list.layoutInfo
        val offset = if (rtl) info.viewportSize.width - x else x
        return info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2f - offset) }?.index ?: -1
    }
    LaunchedEffect(selection, project.id) {
        if (moving < 0 && list.layoutInfo.visibleItemsInfo.none { it.index == selection }) list.scrollToItem(selection)
    }
    LaunchedEffect(moving) {
        while (moving >= 0) {
            val width = list.layoutInfo.viewportSize.width
            val x = if (rtl) width - finger else finger
            val speed = when {
                x < width * 0.1f -> -width / 40f
                x > width * 0.9f -> width / 40f
                else -> 0f
            }
            if (speed != 0f && list.scrollBy(speed) != 0f) destination = target(finger)
            delay(32)
        }
    }
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().spotlight("timeline.select").pointerInput(clips, state.task == null, rtl, state.zoom, state.snapping, linked) {
            if (state.task != null || clips.size < 2) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                val info = list.layoutInfo
                finger = held.position.x
                val x = if (rtl) info.viewportSize.width - finger else finger
                val item = info.visibleItemsInfo.firstOrNull { x >= it.offset && x < it.offset + it.size }
                    ?: return@awaitEachGesture
                val onCut = item.index < clips.lastIndex && x >= item.offset + item.size - touchWidth
                if (onCut && !linked) return@awaitEachGesture
                dispatch(EditorAction.SetPreviewPlaying(false))
                chosenCut = if (onCut) item.index else -1
                val cut = if (onCut) project.timeline.junction(item.index) else null
                moving = if (onCut) -1 else item.index
                destination = moving
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                var released = false
                try {
                    // Before the hold, taps and scrolls belong to the children. After it, take
                    // motion before LazyRow's scroll detector can consume the first large move.
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (change.id != held.id || change.isConsumed) break
                        released = change.changedToUp()
                        change.consume()
                        if (!change.pressed) break
                        if (cut != null) {
                            if (!cut.movable) continue
                            val dx = (change.position.x - held.position.x) * if (rtl) -1 else 1
                            val window = editWindow(cut.range, 0, state.zoom)
                            val time = ((window.last - window.first) * dx.toDouble() / viewWidth).roundToLong()
                            preview(cut, time.coerceIn(window))
                        } else {
                            finger = change.position.x
                            destination = target(finger)
                        }
                    }
                } finally {
                    if (cut != null) finish(released)
                    else if (released && moving in clips.indices && destination in clips.indices && destination != moving) {
                        dispatch(EditorAction.Move(clips[moving].id, destination))
                    }
                    moving = -1
                }
            }
        }) {
        itemsIndexed(clips, key = { _, clip -> clip.id }) { i, clip ->
            val active = i == selection
            val missing = clip.spans.any { it.media.source in state.unavailable }
            val outline = when {
                moving >= 0 && destination == i -> Color(0xFFFFCA80)
                active -> MaterialTheme.colorScheme.primary
                else -> Color.Transparent
            }
            val shape = RoundedCornerShape(12.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = shape, color = if (active || moving == i) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.width((124 + (state.zoom - 1) * 8).dp).heightIn(min = 64.dp).border(2.dp, outline, shape)
                        .semantics { selected = active }.clickable(enabled = enabled) { onAction(EditorAction.SelectClip(clip.id)) }) {
                    Column(Modifier.padding(10.dp)) {
                        val name = clip.first.media.displayName.ifBlank { stringResource(R.string.unnamed_video) }
                        Text(stringResource(R.string.clip_label, i + 1,
                            if (clip.spans.size == 1) name else stringResource(R.string.joined_name, name, clip.spans.size - 1)),
                            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (missing) stringResource(R.string.missing_clip) else preciseTime(clip.playedMs),
                            style = MaterialTheme.typography.labelMedium)
                        if (clip.spans.size == 1 && (clip.first.frozen || clip.first.speed != Speed.NORMAL)) {
                            Text(stringResource(if (clip.first.frozen) R.string.freeze_frame else clip.first.speed.label()),
                                style = MaterialTheme.typography.labelSmall)
                        }
                        if (clip.spans.any { it.reversed }) Text(stringResource(R.string.reversed),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (i < clips.lastIndex) {
                    val description = stringResource(R.string.transition_cut, i + 1, i + 2)
                    val request = project.transitions[i]
                    val fitted = project.timeline.fittedTransition(i)
                    val status = if (request == null) stringResource(R.string.no_transition) else transitionSummary(request, fitted)
                    val symbol = when {
                        request == null -> "↔"
                        request != fitted -> "!"
                        request.dip == Dip.BLACK -> "◐"
                        else -> "◑"
                    }
                    TextButton(modifier = Modifier.width(48.dp).heightIn(min = 64.dp).semantics {
                        contentDescription = description; stateDescription = status; selected = chosenCut == i
                    }, enabled = enabled && linked, onClick = {
                        if (state.playing) onAction(EditorAction.SetPreviewPlaying(false))
                        chosenCut = -1
                        nav.cutIndex = i
                        nav.target = ""
                        nav.panel = Panel.TRANSITION
                        onAction(EditorAction.Visit(TRANSITION_ACTION))
                    }) { Text(symbol, style = MaterialTheme.typography.titleLarge) }
                }
            }
        }
    }
    if (moving >= 0) Text(stringResource(R.string.moving_clip, moving + 1, destination + 1))
    if (linked && project.transitions.isNotEmpty()) {
        val first = if (junction != null) chosenCut else selection - 1
        val last = if (junction != null) chosenCut else selection
        for (i in first..last) project.transitions[i]?.let { request ->
            val fitted = request.fitted(clips[i].last, clips[i + 1].first, shift ?: 0L)
            Text(stringResource(R.string.dip_summary, i + 1, i + 2, transitionSummary(request, fitted)),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
    if (linked && junction != null) {
        val label = stringResource(R.string.adjust_cut, chosenCut + 1, chosenCut + 2)
        val at = preciseTime(project.timeline.playedPositionMs(junction.timeMs) + (shift ?: 0L))
        Text(stringResource(R.string.cut_position, label, at), modifier = Modifier.spotlight("timeline.roll"),
            style = MaterialTheme.typography.labelLarge)
        if (!junction.movable) Text(stringResource(R.string.cut_locked))
        else {
            val window = editWindow(junction.range, 0, state.zoom)
            val gesture = remember(junction) { MutableInteractionSource() }
            LaunchedEffect(gesture) {
                gesture.interactions.collect { if (it is DragInteraction.Cancel) finish(false) }
            }
            Slider(value = (((shift ?: 0L) - window.first).toDouble() / (window.last - window.first)).toFloat(),
                onValueChange = { preview(junction, timeAt(window, it)) }, onValueChangeFinished = { finish(true) },
                interactionSource = gesture, enabled = state.task == null,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label; stateDescription = at })
        }
    }
}

/** Each bracket uses its own source range, even when a joined clip has two different originals. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrimHandle(clip: Clip, edge: Edge, state: EditorState, project: Project, onAction: (EditorAction) -> Unit) {
    val start = edge == Edge.START
    val span = if (start) clip.first else clip.last
    val original = if (start) span.startSource else span.endSource
    val range = editWindow(clip.range(edge), original, state.zoom)
    val targets = remember(clip.id, edge, state.positionMs, range, state.snapping) {
        if (state.snapping) project.timeline.sourceMarks(clip, edge, state.positionMs).filter { it in range } else emptyList()
    }
    val length = (range.last - range.first).coerceAtLeast(1)
    val label = stringResource(if (start) R.string.trim_start else R.string.trim_end)
    val description = stringResource(R.string.trim_description, label,
        span.media.displayName.ifBlank { stringResource(R.string.unnamed_video) })
    val haptics = LocalHapticFeedback.current
    val dispatch by rememberUpdatedState(onAction)
    val interaction = remember(clip.id) { MutableInteractionSource() }
    var draft by remember(clip.id) { mutableStateOf<Long?>(null) }
    fun cancel() {
        if (draft != null) {
            draft = null
            dispatch(EditorAction.CancelTrim)
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(clip.id, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) cancel() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); cancel() }
    }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { if (it is DragInteraction.Cancel) cancel() }
    }
    val time = preciseTime(draft ?: original)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(88.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(time, style = MaterialTheme.typography.labelLarge)
        }
        Slider(value = (((draft ?: original) - range.first).toDouble() / length).toFloat(),
            onValueChange = { value ->
                if (draft == null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val raw = timeAt(range, value)
                val ms = snap(raw, (length / 50).coerceAtMost(150), targets)
                if (ms != raw && ms != draft) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                draft = ms
                dispatch(EditorAction.PreviewTrim(clip.id, edge, ms))
            },
            onValueChangeFinished = {
                val ms = draft
                draft = null
                if (ms != null) dispatch(if (ms == original) EditorAction.CancelTrim else EditorAction.Trim(clip.id, edge, ms))
            },
            interactionSource = interaction, enabled = state.task == null && range.first < range.last,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics {
                contentDescription = description; stateDescription = time
            }, thumb = {
                val color = MaterialTheme.colorScheme.primary
                Canvas(Modifier.size(24.dp, 36.dp)) {
                    val left = start != (layoutDirection == LayoutDirection.Rtl)
                    val x = if (left) size.width * 0.28f else size.width * 0.72f
                    val endX = size.width - x
                    val stroke = 4.dp.toPx()
                    drawLine(color, Offset(x, 0f), Offset(x, size.height), stroke)
                    drawLine(color, Offset(x, stroke / 2), Offset(endX, stroke / 2), stroke)
                    drawLine(color, Offset(x, size.height - stroke / 2), Offset(endX, size.height - stroke / 2), stroke)
                }
            })
    }
}
