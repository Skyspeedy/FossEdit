// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import org.fossedit.app.R
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.Section
import org.fossedit.app.domain.Span
import org.fossedit.app.domain.Speed
import org.fossedit.app.domain.canFreeze
import org.fossedit.app.domain.roundedMs
import org.fossedit.app.media.FreezeDraft
import org.fossedit.app.media.PreviewTiles
import org.fossedit.app.model.EditorState

internal fun Speed.label() = when (this) {
    Speed.HALF -> R.string.speed_half
    Speed.NORMAL -> R.string.speed_normal
    Speed.DOUBLE -> R.string.speed_double
}

@Composable
internal fun ReverseDialog(state: EditorState, dispatch: (EditorAction) -> Unit) {
    val project = state.project ?: return
    val timeline = project.timeline
    val clip = timeline.clipAt(state.positionMs) ?: return
    val index = project.index(clip.id)
    val point = timeline.position(state.positionMs)
    val piece = point.index - timeline.position(timeline.startMs(index)).index
    val span = clip.spans[piece]
    val nav = LocalNavigation.current
    val close = { nav.panel = null }
    AlertDialog(onDismissRequest = close, title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.reverse), Modifier.weight(1f))
            FindButton(Section.TIMING)
        }
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.frame_scope, index + 1, piece + 1, clip.spans.size))
            Text(stringResource(R.string.reverse_interval, preciseTime(span.startSource), preciseTime(span.endSource)))
            Text(stringResource(when {
                span.reversed -> R.string.reverse_disable
                !span.canReverse() -> R.string.reverse_bounds
                else -> R.string.reverse_note
            }))
            if (!span.reversed && span.canReverse()) Text(stringResource(R.string.reverse_space))
        }
    }, confirmButton = {
        if (span.canReverse()) Button(onClick = {
            close()
            dispatch(EditorAction.SetReverse(clip.id, piece, !span.reversed))
        }) { Text(stringResource(if (span.reversed) R.string.play_forward else R.string.apply_reverse)) }
    }, dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimingDialog(state: EditorState, dispatch: (EditorAction) -> Unit) {
    val project = state.project ?: return
    val timeline = state.playback ?: return
    val clip = project.timeline.clipAt(state.positionMs) ?: return
    val clipIndex = project.index(clip.id)
    val point = timeline.position(state.positionMs)
    val piece = point.index - timeline.position(timeline.startMs(clipIndex)).index
    val span = timeline.spans[point.index]
    val nav = LocalNavigation.current
    val close = { nav.panel = null }
    var freeze by remember(clip.id, piece, nav.panel) { mutableStateOf(span.frozen || nav.panel == Panel.FREEZE) }
    var speed by remember(clip.id, piece) { mutableStateOf(span.speed) }
    var hold by remember(clip.id, piece) { mutableLongStateOf(if (span.frozen) span.holdMs else 2000L) }
    val allowed = clip.spans[piece].media.canFreeze()
    val current = span.frameMs(point.localMs)
    val remainingUs = timeline.durationUs - (if (span.frozen || !freeze) span.playedUs else 0L)
    val total = roundedMs(remainingUs + if (freeze) hold * 1000 else speed.timelineDelta(span.sourceLengthMs * 1000))
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var complete by remember(span, current, freeze) { mutableStateOf(false) }
    val draft by produceState<FreezeDraft?>(null, span, current, allowed, freeze, lifecycle) {
        if (allowed && freeze) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                value = PreviewTiles(context).freezeDraft(span, current)
                complete = true
                awaitCancellation()
            } finally { value = null; complete = false }
        }
    }
    AlertDialog(onDismissRequest = close, title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.time_edits), Modifier.weight(1f))
            FindButton(Section.TIMING)
        }
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.frame_scope, clipIndex + 1, piece + 1, clip.spans.size))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!freeze, { freeze = false }, enabled = !span.frozen, modifier = Modifier.spotlight("timeline.speed"),
                    label = { Text(stringResource(R.string.speed)) })
                FilterChip(freeze, { freeze = true }, modifier = Modifier.spotlight("timeline.freeze"),
                    label = { Text(stringResource(R.string.freeze_frame)) })
            }
            if (!freeze) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (option in Speed.entries) FilterChip(speed == option, { speed = option },
                        label = { Text(stringResource(option.label())) })
                }
                Text(stringResource(R.string.speed_note))
            } else if (!allowed) Text(stringResource(R.string.freeze_limit))
            else {
                draft?.let { FramePicture(it.picture, timeline.canvas, timeline.layout(span), Modifier.fillMaxWidth().height(120.dp)) }
                    ?: Text(stringResource(if (complete) R.string.freeze_unavailable else R.string.freeze_loading))
                Text(stringResource(if (span.frozen) R.string.freeze_change else R.string.freeze_note, preciseTime(draft?.frameMs ?: current)))
                val label = stringResource(R.string.freeze_duration)
                val duration = preciseTime(hold)
                Text(stringResource(R.string.freeze_time, duration), style = MaterialTheme.typography.titleMedium)
                Slider(hold.toFloat(), { hold = (it / 100).roundToInt() * 100L },
                    valueRange = Span.MIN_HOLD.toFloat()..Span.MAX_HOLD.toFloat(), steps = 298,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label; stateDescription = duration })
            }
            if (!freeze || allowed) Text(stringResource(R.string.time_result, preciseTime(timeline.playedMs),
                preciseTime(total)), color = MaterialTheme.colorScheme.primary)
        }
    }, confirmButton = {
        Button(onClick = {
            val action = if (freeze) EditorAction.FreezeFrame(clip.id, piece, point.localMs, hold, draft?.frameMs ?: return@Button)
                else EditorAction.SetSpeed(clip.id, piece, speed)
            close()
            dispatch(action)
        }, enabled = if (freeze) allowed && draft != null && hold != span.holdMs else speed != span.speed) {
            Text(stringResource(R.string.apply_settings))
        }
    }, dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
}
