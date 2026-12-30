// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import org.fossedit.app.R
import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.Clip
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.Project
import org.fossedit.app.model.EditorState

internal fun preciseTime(ms: Long) = ExportPolicy.formatTime(ms) + "." + (ms % 1000).toString().padStart(3, '0')

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimelinePanel(state: EditorState, project: Project, onAction: (EditorAction) -> Unit, onImport: () -> Unit) {
    var history by remember(project.id) { mutableStateOf(false) }
    val enabled = state.task == null && !state.trimming
    val linked = state.unavailable.isEmpty()
    val current = state.selected
    val index = if (current != null) project.index(current.id) else -1
    if (current != null) ClipStrip(state, project, index, enabled, onAction)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (current != null && linked) TextButton(onClick = onImport, enabled = enabled) {
            Text(stringResource(R.string.add_video))
        }
        TextButton(onClick = { onAction(EditorAction.Undo) }, enabled = enabled && project.canUndo) {
            Text(stringResource(R.string.undo))
        }
        TextButton(onClick = { onAction(EditorAction.Redo) }, enabled = enabled && project.canRedo) {
            Text(stringResource(R.string.redo))
        }
        TextButton(onClick = {
            if (state.playing) onAction(EditorAction.SetPreviewPlaying(false))
            history = true
        }, enabled = enabled) { Text(stringResource(R.string.history)) }
    }
    if (history) HistoryDialog(project, onAction) { history = false }
    if (current == null) return
    Text(stringResource(R.string.clip_number, index + 1, project.clips.size),
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    if (linked) {
        Column {
            TrimHandle(current, Edge.START, state.task == null, onAction)
            TrimHandle(current, Edge.END, state.task == null, onAction)
        }
        if (current.spans.size > 1) Text(stringResource(R.string.trim_joined_note), style = MaterialTheme.typography.bodySmall)
    }
    val offset = state.positionMs - project.timeline.startMs(index)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onAction(EditorAction.Split(current.id, offset)) },
            enabled = enabled && !state.playing && offset in 1 until current.lengthMs) { Text(stringResource(R.string.split)) }
        OutlinedButton(onClick = { onAction(EditorAction.Join(current.id)) },
            enabled = enabled && linked && index < project.clips.lastIndex) { Text(stringResource(R.string.join_next)) }
        TextButton(onClick = { onAction(EditorAction.Delete(current.id)) }, enabled = enabled) {
            Text(stringResource(R.string.delete_clip), color = MaterialTheme.colorScheme.error)
        }
        if (project.clips.size > 1) {
            TextButton(onClick = { onAction(EditorAction.Move(current.id, index - 1)) }, enabled = enabled && index > 0) {
                Text(stringResource(R.string.move_earlier))
            }
            TextButton(onClick = { onAction(EditorAction.Move(current.id, index + 1)) },
                enabled = enabled && index < project.clips.lastIndex) { Text(stringResource(R.string.move_later)) }
        }
    }
    Text(stringResource(R.string.clip_help), style = MaterialTheme.typography.bodySmall)
    Text(stringResource(R.string.split_help), style = MaterialTheme.typography.bodySmall)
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
        modifier = Modifier.fillMaxWidth().pointerInput(clips, enabled, rtl) {
            if (!enabled || clips.size < 2) return@pointerInput
            detectDragGesturesAfterLongPress(
                onDragStart = { point ->
                    dispatch(EditorAction.SetPreviewPlaying(false))
                    finger = point.x
                    moving = target(finger)
                    destination = moving
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onDrag = { change, _ ->
                    change.consume()
                    finger = change.position.x
                    destination = target(finger)
                },
                onDragEnd = {
                    if (moving in clips.indices && destination in clips.indices && destination != moving) {
                        dispatch(EditorAction.Move(clips[moving].id, destination))
                    }
                    moving = -1
                },
                onDragCancel = { moving = -1 },
            )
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
            Surface(shape = shape, color = if (active || moving == i) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.width(124.dp).heightIn(min = 64.dp).border(2.dp, outline, shape)
                    .semantics { selected = active }.clickable(enabled = enabled) { onAction(EditorAction.SelectClip(clip.id)) }) {
                Column(Modifier.padding(10.dp)) {
                    val name = clip.first.media.displayName.ifBlank { stringResource(R.string.unnamed_video) }
                    Text(stringResource(R.string.clip_label, i + 1,
                        if (clip.spans.size == 1) name else stringResource(R.string.joined_name, name, clip.spans.size - 1)),
                        style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (missing) stringResource(R.string.missing_clip) else preciseTime(clip.lengthMs),
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    if (moving >= 0) Text(stringResource(R.string.moving_clip, moving + 1, destination + 1))
}

/** Each bracket uses its own source range, even when a joined clip has two different originals. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrimHandle(clip: Clip, edge: Edge, enabled: Boolean, onAction: (EditorAction) -> Unit) {
    val start = edge == Edge.START
    val span = if (start) clip.first else clip.last
    val original = if (start) span.fromMs else span.untilMs
    val range = clip.range(edge)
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
    DisposableEffect(clip.id) { onDispose { cancel() } }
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
                val ms = (range.first + (length * value.toDouble()).roundToLong()).coerceIn(range)
                draft = ms
                dispatch(EditorAction.PreviewTrim(clip.id, edge, ms))
            },
            onValueChangeFinished = {
                val ms = draft
                draft = null
                if (ms != null) dispatch(if (ms == original) EditorAction.CancelTrim else EditorAction.Trim(clip.id, edge, ms))
            },
            interactionSource = interaction, enabled = enabled && range.first < range.last,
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
