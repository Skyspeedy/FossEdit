// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.fossedit.app.R
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.OutputCatalog
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.Section
import org.fossedit.app.domain.SourceFormat
import org.fossedit.app.domain.VideoCodec
import org.fossedit.app.media.VideoInspector
import org.fossedit.app.media.outputCatalog
import org.fossedit.app.model.EditorState

@Composable
private fun codecLabel(codec: VideoCodec) = stringResource(if (codec == VideoCodec.AVC) R.string.h264 else R.string.h265)

@Composable
private fun valueLabel(value: Int?, unit: Int): String = when {
    value == null -> stringResource(R.string.proxy_original)
    unit == R.string.bps_value -> stringResource(unit, value / 1000)
    else -> stringResource(unit, value)
}

@Composable
internal fun outputLabel(settings: OutputSettings): String {
    val codec = codecLabel(settings.codec)
    return if (settings.original) stringResource(R.string.original_summary, codec)
    else stringResource(R.string.custom_summary, codec, valueLabel(settings.side, R.string.side_value),
        valueLabel(settings.rate, R.string.fps_value), valueLabel(settings.bitrate, R.string.bps_value))
}

@Composable
internal fun OutputDialog(state: EditorState, proxy: Boolean, dispatch: (EditorAction) -> Unit) {
    val project = state.project ?: return
    val timeline = state.playback ?: return
    val nav = LocalNavigation.current
    val context = LocalContext.current.applicationContext
    val close = { nav.panel = null }
    var draft by remember(project.id, project.revision, proxy) { mutableStateOf(when {
        !proxy -> state.output
        state.proxies.isNotEmpty() || state.proxiesPaused -> state.proxySettings
        else -> OutputSettings()
    }) }
    val result by produceState<Result<OutputCatalog>?>(null, timeline, proxy) {
        value = null
        value = try {
            Result.success(withContext(Dispatchers.IO) { VideoInspector(context).outputCatalog(timeline, proxy, state.recovered) })
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { Result.failure(e) }
    }
    val catalog = result?.getOrNull()
    val originals = proxy && draft.side == null
    val supported = catalog != null && (originals || catalog.supported(draft, proxy))
    val estimate by produceState<Long?>(null, catalog, draft) {
        value = null
        val settings = draft
        value = if (originals) 0L else withContext(Dispatchers.Default) { catalog?.estimate(settings, proxy) }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (proxy) R.string.proxy_settings else R.string.export_settings),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    FindButton(if (proxy) Section.PREVIEW else Section.OUTPUT)
                    TextButton(onClick = close) { Text(stringResource(R.string.close)) }
                }
                // Keep actions by the title, clear of transient navigation bars and the tablet taskbar.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { draft = OutputSettings() }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.reset_original)) }
                    Button(onClick = {
                        dispatch(when {
                            originals -> EditorAction.UseOriginals
                            proxy -> EditorAction.BuildProxies(project.id, project.revision, draft)
                            else -> EditorAction.SetOutput(project.id, project.revision, draft)
                        })
                        close()
                    }, enabled = supported, modifier = Modifier.weight(1f)) {
                        Text(stringResource(if (proxy && !originals) R.string.build_custom_proxy else R.string.apply_settings))
                    }
                }
                HorizontalDivider()
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (supported) {
                        Text(if (originals) stringResource(R.string.proxy_original) else outputLabel(draft), color = MaterialTheme.colorScheme.primary)
                        Text(stringResource(if (proxy) R.string.proxy_estimate else R.string.output_estimate,
                            estimate?.let { Formatter.formatFileSize(context, it) } ?: stringResource(R.string.not_reported)))
                    }
                    state.recovered?.let { RecoveryBanner(it) }
                    when {
                        result == null -> Text(stringResource(R.string.read_formats))
                        catalog == null -> Text(stringResource(R.string.read_formats_failed), color = MaterialTheme.colorScheme.error)
                        else -> {
                            if (!proxy) {
                                val files = remember(catalog) { catalog.formats.values.toList() }
                                var index by remember(files, nav.sourceIndex) { mutableIntStateOf(nav.sourceIndex.takeIf { it in files.indices }
                                    ?: files.indexOfFirst { it.video.source == timeline.clipAt(state.positionMs)?.first?.media?.source }.coerceAtLeast(0)) }
                                val copy = state.recovered?.copies?.firstOrNull { it.stored.source == files[index].video.source }
                                SourceDetails(files[index], index, files.size, copy != null) { index = it }
                                HorizontalDivider()
                            }
                            QualityOptions(catalog, draft, proxy) { draft = it }
                            if (!supported) Text(stringResource(R.string.output_unsupported), color = MaterialTheme.colorScheme.error)
                            if (proxy) Text(stringResource(R.string.proxy_quality_hint))
                            else {
                                if (supported) {
                                    val size = draft.size(timeline.canvas)
                                    Text(stringResource(R.string.export_dimensions, size.width, size.height))
                                }
                                Text(stringResource(if (catalog.canCopyVideo(draft)) R.string.copy_possible else R.string.encode_required))
                                Text(stringResource(R.string.format_hint))
                            }
                            Text(stringResource(R.string.output_limits), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QualityOptions(c: OutputCatalog, draft: OutputSettings, proxy: Boolean, change: (OutputSettings) -> Unit) {
    if (!proxy) {
        Text(stringResource(R.string.output_codec), Modifier.spotlight("export.codec"), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (codec in VideoCodec.entries) {
                val next = draft.copy(codec = codec)
                FilterChip(draft.codec == codec, { change(next) }, enabled = c.supported(next), label = { Text(codecLabel(codec)) })
            }
        }
    }
    Text(stringResource(if (proxy) R.string.proxy_slider_hint else R.string.export_slider_hint), style = MaterialTheme.typography.bodySmall)
    val side = if (proxy) c.proxySides else c.sides
    val suggestion = if (proxy || c.timeline.canvas.shortSide <= 720) 360 else 720
    SettingSlider("export.size", R.string.output_resolution, draft.side, side, R.string.side_value, suggestion,
        allowed = { if (proxy && it == null) true else c.supported(draft.copy(side = it), proxy) }) {
        change(if (proxy && it == null) OutputSettings() else draft.copy(side = it))
    }
    if (proxy && draft.side == null) return
    val rates = if (proxy) c.proxyRates else c.rates
    SettingSlider("export.rate", R.string.output_fps, draft.rate, rates, R.string.fps_value,
        if (proxy || 30 !in rates) 15 else 30, allowed = { c.supported(draft.copy(rate = it), proxy) }) {
        change(draft.copy(rate = it))
    }
    SettingSlider("export.bitrate", R.string.output_bps, draft.bitrate, c.bitrates, R.string.bps_value,
        if (proxy) 1_000_000 else 4_000_000, allowed = { c.supported(draft.copy(bitrate = it), proxy) }) {
        change(draft.copy(bitrate = it))
    }
}

@Composable
private fun SettingSlider(key: String, name: Int, selected: Int?, values: List<Int>, unit: Int,
                          suggestion: Int, allowed: (Int?) -> Boolean, change: (Int?) -> Unit) {
    val choices = values.filter(allowed)
    val stops: List<Int?> = if (allowed(null)) choices + listOf(null) else choices
    val label = stringResource(name)
    val current = valueLabel(selected, unit)
    val best = choices.minByOrNull { kotlin.math.abs(it - suggestion) }
    Column(Modifier.spotlight(key)) {
        Text(stringResource(R.string.setting_value, label, current), style = MaterialTheme.typography.titleSmall)
        if (stops.size > 1 && selected in stops) {
            Slider(value = stops.indexOf(selected).toFloat(), onValueChange = { change(stops[it.roundToInt().coerceIn(stops.indices)]) },
                valueRange = 0f..stops.lastIndex.toFloat(), steps = stops.size - 2,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label; stateDescription = current })
        }
        if (best != null) TextButton(onClick = { change(best) }) {
            Text(stringResource(R.string.suggested_setting, valueLabel(best, unit)))
        } else if (stops.size <= 1) Text(stringResource(R.string.no_other_values), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SourceDetails(f: SourceFormat, index: Int, count: Int, recovered: Boolean, select: (Int) -> Unit) {
    val context = LocalContext.current
    val unknown = stringResource(R.string.not_reported)
    val title = stringResource(R.string.unnamed_video)
    val video = f.video
    val codec = VideoCodec.entries.firstOrNull { it.mime == f.mime }?.let { codecLabel(it) } ?: f.mime
    Text(stringResource(if (recovered) R.string.recovered_details else R.string.original_details, index + 1, count),
        style = MaterialTheme.typography.titleMedium)
    Text(video.displayName.ifBlank { title })
    val fps = f.fps?.let { stringResource(R.string.source_fps, it) } ?: unknown
    val bitrate = f.videoBps?.let { stringResource(R.string.bps_value, it / 1000) }
        ?: f.fileBps?.let { stringResource(R.string.file_bps, it / 1000) } ?: unknown
    Text(stringResource(R.string.details_line, video.displayWidth, video.displayHeight, fps, codec, bitrate,
        video.sizeBytes?.let { Formatter.formatFileSize(context, it) } ?: unknown, preciseTime(video.durationMs)),
        style = MaterialTheme.typography.bodyMedium)
    if (count > 1) Row {
        TextButton(onClick = { select(index - 1) }, enabled = index > 0) { Text(stringResource(R.string.previous_file)) }
        TextButton(onClick = { select(index + 1) }, enabled = index + 1 < count) { Text(stringResource(R.string.next_file)) }
    }
}
