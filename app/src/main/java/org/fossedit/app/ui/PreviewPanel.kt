// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import org.fossedit.app.R
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.PreviewOptions
import org.fossedit.app.domain.PreviewQuality
import org.fossedit.app.domain.PreviewSample
import org.fossedit.app.domain.PreviewSlice
import org.fossedit.app.domain.Section
import org.fossedit.app.domain.proxyInputs
import org.fossedit.app.media.PreviewTiles
import org.fossedit.app.media.TileImage
import org.fossedit.app.model.EditorState

@Composable
internal fun PreviewButton(state: EditorState, dispatch: (EditorAction) -> Unit) {
    val nav = LocalNavigation.current
    TextButton(onClick = {
        if (state.playing) dispatch(EditorAction.SetPreviewPlaying(false))
        dispatch(EditorAction.Visit("preview.options"))
        nav.panel = Panel.PREVIEW
    }, enabled = state.task == null && !state.trimming) { Text(stringResource(R.string.preview_settings)) }
}

@Composable
internal fun PreviewDialog(state: EditorState, dispatch: (EditorAction) -> Unit, dismiss: () -> Unit) {
    val status = state.preview
    val options = status.options
    AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.preview_settings)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ProxyOptions(state, dispatch, dismiss)
            HorizontalDivider()
            Text(stringResource(R.string.preview_hint), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.in_use, qualityText(status.quality)), color = MaterialTheme.colorScheme.primary)
            if (status.fallback) Text(stringResource(R.string.preview_direct), color = MaterialTheme.colorScheme.error)
            else if (status.limited) Text(stringResource(R.string.preview_limited))
            Options("preview.quality", R.string.preview_quality, PreviewOptions.sides, options.side) {
                dispatch(EditorAction.SetPreview(options.copy(side = it)))
            }
            Options("preview.rate", R.string.preview_rate, PreviewOptions.rates, options.rate) {
                dispatch(EditorAction.SetPreview(options.copy(rate = it)))
            }
            val cacheLabel = stringResource(R.string.preview_cache)
            Row(Modifier.spotlight("preview.cache"), verticalAlignment = Alignment.CenterVertically) {
                Text(cacheLabel, Modifier.weight(1f))
                Switch(options.cache, { dispatch(EditorAction.SetPreview(options.copy(cache = it))) },
                    modifier = Modifier.semantics { contentDescription = cacheLabel })
            }
            Text(stringResource(R.string.cache_hint), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text(stringResource(R.string.measurements), Modifier.spotlight("preview.measure"), style = MaterialTheme.typography.titleMedium)
            status.previous?.let { Reading(R.string.before, it) }
            Reading(R.string.current, status.sample)
            Text(stringResource(R.string.measurement_hint), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { dispatch(EditorAction.MeasurePreview); dismiss() },
                enabled = state.previewReady && state.task == null) { Text(stringResource(R.string.measure_again)) }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.close)) } },
        dismissButton = { FindButton(Section.PREVIEW) })
}

@Composable
private fun ProxyOptions(state: EditorState, dispatch: (EditorAction) -> Unit, dismiss: () -> Unit) {
    val project = state.project
    val nav = LocalNavigation.current
    if (state.recovered != null) {
        RecoveryBanner(state.recovered)
        TextButton(onClick = { dismiss(); dispatch(EditorAction.CheckSources) }) { Text(stringResource(R.string.check_links)) }
        return
    }
    val active = state.proxies.isNotEmpty()
    val preset = if (active || state.proxiesPaused) state.proxySettings else OutputSettings.quickProxy
    val eligible = remember(project?.timeline, preset) { project?.timeline?.proxyInputs(preset.side ?: 360)?.size ?: 0 }
    val ready = project != null && state.unavailable.isEmpty() && state.task == null && eligible > 0
    Text(stringResource(R.string.proxy_title), style = MaterialTheme.typography.titleMedium)
    FilterChip(!active, { dispatch(EditorAction.UseOriginals); dismiss() },
        modifier = Modifier.spotlight("preview.originals"), label = { Text(stringResource(R.string.proxy_original)) })
    FilterChip(active, {
        project?.let { dispatch(EditorAction.BuildProxies(it.id, it.revision, preset)) }
        dismiss()
    }, enabled = ready, modifier = Modifier.spotlight("preview.proxies"), label = {
        Text(stringResource(if (state.proxiesPaused) R.string.proxy_resume else R.string.proxy_make))
    })
    if (active) Text(stringResource(R.string.proxy_count, state.proxies.size, eligible))
    if (project != null && project.clips.isNotEmpty() && state.unavailable.isEmpty()) {
        OutlinedButton(onClick = {
            dispatch(EditorAction.Visit("preview.proxy_settings"))
            nav.panel = Panel.PROXY
        }) { Text(stringResource(R.string.proxy_settings)) }
        if (active || state.proxiesPaused) Text(outputLabel(preset), style = MaterialTheme.typography.bodySmall)
    }
    Text(stringResource(when {
        state.unavailable.isNotEmpty() -> R.string.proxy_missing
        eligible == 0 -> R.string.proxy_small
        else -> R.string.proxy_hint
    }), style = MaterialTheme.typography.bodySmall)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Options(key: String, label: Int, values: List<Int?>, active: Int?, choose: (Int?) -> Unit) {
    Column(Modifier.spotlight(key)) {
        Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            values.forEach { value ->
                FilterChip(active == value, { choose(value) }, label = { Text(optionText(value)) })
            }
        }
    }
}

@Composable
private fun optionText(value: Int?) = when (value) {
    null -> stringResource(R.string.automatic)
    0 -> stringResource(R.string.original)
    else -> value.toString()
}

@Composable
private fun qualityText(q: PreviewQuality) = stringResource(R.string.effective_quality, optionText(q.side), optionText(q.rate))

@Composable
private fun Reading(label: Int, sample: PreviewSample) {
    Text(stringResource(label) + " · " + qualityText(sample.quality), style = MaterialTheme.typography.labelLarge)
    val lag = sample.firstFrameMs
    val heap = sample.heapMiB
    if (lag == null || heap == null) Text(stringResource(R.string.no_measurement))
    else {
        Text(stringResource(R.string.lag_memory, lag, heap))
        if (sample.playMs > 0) Text(stringResource(R.string.drop_sample, sample.drops, preciseTime(sample.playMs)))
        else Text(stringResource(R.string.play_to_measure))
    }
}

/** Keep only the visible slice; recomposing the playback clock must not queue decoder jobs. */
@Composable
internal fun PreviewStrip(state: EditorState) {
    val timeline = state.playback ?: return
    state.recovered?.let { session ->
        val source = timeline.spans[timeline.position(state.positionMs).index].media.source
        session.copies.firstOrNull { it.stored.source == source }?.let { RecoveryLabel(it) }
    }
    if (state.proxies.isNotEmpty() || state.proxiesPaused) {
        val current = timeline.spans.getOrNull(timeline.position(state.positionMs).index)
        val proxy = state.proxies[current?.media?.source]?.takeUnless { current?.frozen == true || current?.reversed == true }
        val label = when {
            state.proxiesPaused -> stringResource(R.string.proxy_paused)
            proxy != null -> stringResource(R.string.proxy_active, proxy.size.width, proxy.size.height)
            else -> stringResource(R.string.proxy_mixed)
        }
        Text(label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }
    if (state.preview.fallback && !timeline.framed) Text(stringResource(R.string.preview_direct), style = MaterialTheme.typography.bodySmall)
    if (!state.preview.options.cache) return
    val context = LocalContext.current.applicationContext
    val tiles = remember(context, timeline) { PreviewTiles(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val idle = !state.playing && state.task == null && !state.trimming && state.previewReady
    val slice = if (idle) PreviewSlice.near(timeline, state.positionMs) else null
    var display by remember(tiles, slice) { mutableStateOf<TileImage?>(null) }
    var complete by remember(tiles, slice) { mutableStateOf(false) }
    LaunchedEffect(tiles, slice, lifecycle) {
        if (slice != null) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                delay(350)
                display = tiles.load(slice)
                complete = true
                awaitCancellation()
            } finally { display = null; complete = false }
        }
    }
    Row(Modifier.fillMaxWidth().height(54.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val tile = display
        if (tile == null || slice == null) {
            val label = when {
                !idle -> R.string.tile_paused
                complete -> R.string.tile_unavailable
                else -> R.string.tile_loading
            }
            Text(stringResource(label), style = MaterialTheme.typography.bodySmall)
        } else {
            tile.bitmap?.let { FramePicture(it, timeline.canvas, timeline.layout(slice.span), Modifier.size(86.dp, 50.dp)) }
            Column(Modifier.weight(1f)) {
                val interval = stringResource(R.string.tile_range, preciseTime(timeline.playedPositionMs(slice.timelineMs)),
                    preciseTime(timeline.playedPositionMs(slice.timelineMs + slice.playedMs)))
                Text(interval, style = MaterialTheme.typography.labelSmall)
                if (tile.peaks.isEmpty()) Text(stringResource(if (slice.span.hasAudio) R.string.wave_unavailable else R.string.no_audio),
                    style = MaterialTheme.typography.labelSmall)
                else {
                    val color = MaterialTheme.colorScheme.primary
                    val description = stringResource(R.string.waveform)
                    Canvas(Modifier.fillMaxWidth().height(30.dp).semantics { contentDescription = description }) {
                        fun x(fraction: Float) = size.width * if (layoutDirection == LayoutDirection.Rtl) 1f - fraction else fraction
                        val step = size.width / tile.peaks.size
                        val mid = size.height / 2
                        tile.peaks.forEachIndexed { i, peak ->
                            val at = x((i + 0.5f) / tile.peaks.size)
                            val amplitude = (peak * mid / 127).coerceAtLeast(0.5f)
                            drawLine(color, Offset(at, mid - amplitude), Offset(at, mid + amplitude), step * 0.72f)
                        }
                        val at = x(((state.positionMs - slice.timelineMs).toFloat() / slice.playedMs).coerceIn(0f, 1f))
                        drawLine(androidx.compose.ui.graphics.Color.White, Offset(at, 0f), Offset(at, size.height), 2.dp.toPx())
                    }
                }
            }
        }
    }
}
