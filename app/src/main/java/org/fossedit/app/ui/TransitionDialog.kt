// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import kotlin.math.abs
import kotlin.math.roundToInt
import org.fossedit.app.R
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.Dip
import org.fossedit.app.domain.DipCurve
import org.fossedit.app.domain.OutputCatalog
import org.fossedit.app.domain.Section
import org.fossedit.app.domain.Timeline
import org.fossedit.app.domain.Transition
import org.fossedit.app.model.EditorState

private fun Dip.label() = if (this == Dip.BLACK) R.string.dip_black else R.string.dip_white

@Composable
internal fun transitionSummary(request: Transition, fitted: Transition?): String {
    val name = stringResource(request.dip.label())
    val wanted = preciseTime(request.durationMs)
    return when (fitted) {
        null -> stringResource(R.string.dip_suspended, name, wanted)
        request -> stringResource(R.string.dip_length, name, wanted)
        else -> stringResource(R.string.dip_short, name, preciseTime(fitted.durationMs), wanted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransitionDialog(state: EditorState, dispatch: (EditorAction) -> Unit) {
    val nav = LocalNavigation.current
    val project = state.project ?: return
    if (project.clips.size < 2 || state.unavailable.isNotEmpty()) return
    val index = if (nav.cutIndex in 0 until project.clips.lastIndex) nav.cutIndex else
        project.index(state.selectedId ?: return).coerceAtMost(project.clips.lastIndex - 1)
    val cut = project.timeline.junction(index)
    val current = project.transitions[index]
    var dip by remember(cut) { mutableStateOf(current?.dip) }
    var duration by remember(cut) { mutableLongStateOf(current?.durationMs ?: 1000L) }
    val close = { nav.panel = null }
    LaunchedEffect(nav.target) {
        when (nav.target) {
            "transition.black" -> dip = Dip.BLACK
            "transition.white" -> dip = Dip.WHITE
            "transition.off" -> dip = null
            "transition.duration" -> if (dip == null) dip = Dip.BLACK
        }
    }
    val request = dip?.let { Transition(it, duration) }
    val fitted = request?.fitted(cut.left.last, cut.right.first)
    AlertDialog(onDismissRequest = close, title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.transition), Modifier.weight(1f))
            FindButton(Section.TRANSITIONS)
        }
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.cut_position, stringResource(R.string.transition_cut, index + 1, index + 2),
                preciseTime(project.timeline.playedPositionMs(cut.timeMs))), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(dip == null, { dip = null; dispatch(EditorAction.Visit("transition.off")) },
                    label = { Text(stringResource(R.string.no_transition)) })
                for (colour in Dip.entries) FilterChip(dip == colour, {
                    dip = colour
                    dispatch(EditorAction.Visit(if (colour == Dip.BLACK) "transition.black" else "transition.white"))
                }, label = { Text(stringResource(colour.label())) })
            }
            if (request != null) {
                val label = stringResource(R.string.transition_duration)
                val time = preciseTime(duration)
                Column(Modifier.spotlight("transition.duration")) {
                    Text(stringResource(R.string.dip_length, label, time))
                    Slider(duration.toFloat(), { duration = (it / Transition.STEP_MS).roundToInt() * Transition.STEP_MS },
                        valueRange = Transition.MIN_MS.toFloat()..Transition.MAX_MS.toFloat(),
                        steps = ((Transition.MAX_MS - Transition.MIN_MS) / Transition.STEP_MS).toInt() - 1,
                        onValueChangeFinished = { dispatch(EditorAction.Visit("transition.duration")) },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label; stateDescription = time })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (seconds in listOf(1, 2, 4)) FilterChip(duration == seconds * 1000L, {
                            duration = seconds * 1000L
                            dispatch(EditorAction.Visit("transition.duration"))
                        }, label = { Text(stringResource(R.string.dip_seconds, seconds)) })
                    }
                }
                if (fitted != request) {
                    Text(transitionSummary(request, fitted), color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.dip_refit))
                }
            }
            Text(stringResource(R.string.dip_help))
            if (current == request) TextButton(onClick = {
                close()
                nav.cutIndex = index
                nav.target = "timeline.roll"
                dispatch(EditorAction.Visit(nav.target))
            }) { Text(stringResource(R.string.adjust_cut, index + 1, index + 2)) }
        }
    }, confirmButton = {
        Button(enabled = current != request && (request == null || fitted != null), onClick = {
            close()
            dispatch(EditorAction.SetTransition(cut.left.id, cut.right.id, request))
        }) { Text(stringResource(R.string.apply_settings)) }
    }, dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } })
}

/** The player's image renderer bypasses video effects. Composite the same curve over the framed
 * still, sampling only its own clock while it plays. Moving video and all exports use the shader. */
@Composable
internal fun StillDip(player: Player, timeline: Timeline, modifier: Modifier) {
    if (!timeline.hasStills || timeline.curves.isEmpty()) return
    var active by remember(player, timeline) { mutableStateOf<DipCurve?>(null) }
    var opacity by remember(player, timeline) { mutableFloatStateOf(0f) }
    fun sample(curve: DipCurve): Float {
        val fps = OutputCatalog.STILL_FPS
        val frame = player.currentPosition.coerceAtLeast(0) * fps / 1000
        return curve.opacity(frame * 1_000_000 / fps)
    }
    DisposableEffect(player, timeline) {
        fun update() {
            val index = player.currentMediaItemIndex
            val curve = timeline.curves[index]?.takeIf { timeline.spans[index].frozen && player.mediaItemCount > 0 }
            opacity = curve?.let(::sample) ?: 0f
            active = curve?.takeIf { player.isPlaying }
        }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = update()
        }
        player.addListener(listener)
        update()
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player, active) {
        val curve = active ?: return@LaunchedEffect
        while (active === curve) withFrameNanos { if (active === curve) opacity = sample(curve) }
    }
    Canvas(modifier) {
        if (opacity != 0f) drawRect(if (opacity < 0f) Color.Black else Color.White, alpha = abs(opacity))
    }
}
