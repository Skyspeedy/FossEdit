// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import org.fossedit.app.R
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.Aspect
import org.fossedit.app.domain.Backdrop
import org.fossedit.app.domain.CanvasStyle
import org.fossedit.app.domain.Dimensions
import org.fossedit.app.domain.FrameLayout
import org.fossedit.app.domain.Framing
import org.fossedit.app.domain.Section
import org.fossedit.app.domain.dimensions
import org.fossedit.app.media.PreviewTiles
import org.fossedit.app.model.EditorState

/** Draw the same three defining corners as the video shader. Never bake edits into the source tile. */
@Composable
internal fun FramePicture(image: Bitmap, canvas: Dimensions, layout: FrameLayout, modifier: Modifier) {
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    Canvas(modifier) {
        val scale = minOf(size.width / canvas.width, size.height / canvas.height)
        val w = canvas.width * scale / 2
        val h = canvas.height * scale / 2
        val x = w * layout.x
        val y = h * layout.y
        val src = FloatArray(6)
        for (i in 0..2) {
            val (u, v) = layout.edit.corner(i % 2, i / 2)
            src[i * 2] = u * image.width
            src[i * 2 + 1] = v * image.height
        }
        val matrix = Matrix()
        if (!matrix.setPolyToPoly(src, 0, floatArrayOf(-x, -y, x, -y, -x, y), 0, 3)) return@Canvas
        val target = drawContext.canvas.nativeCanvas
        val mark = target.save()
        target.translate(center.x, center.y)
        target.clipRect(-w, -h, w, h)
        target.drawColor(layout.background.rgb or android.graphics.Color.BLACK)
        target.clipRect(-x, -y, x, y)
        target.drawBitmap(image, matrix, paint)
        target.restoreToCount(mark)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FramingDialog(state: EditorState, dispatch: (EditorAction) -> Unit) {
    val project = state.project ?: return
    val timeline = state.playback ?: return
    val clip = project.timeline.clipAt(state.positionMs) ?: return
    val point = timeline.position(state.positionMs)
    val span = timeline.spans[point.index]
    val start = project.timeline.startMs(project.index(clip.id))
    val piece = point.index - timeline.position(start).index
    val nav = LocalNavigation.current
    val close = { nav.panel = null }
    var crop by remember(clip.id, piece) { mutableStateOf(span.framing) }
    var style by remember(project.id, project.revision) { mutableStateOf(project.style) }
    val first = if (point.index == 0) span.copy(framing = crop) else timeline.spans.first()
    val dimensions = style.aspect.size(first)
    val layout = FrameLayout(span.media.dimensions(), crop, dimensions, style.background)
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val proxy = state.proxies[span.media.source]?.file
    val time = span.fromMs + point.localMs.coerceAtMost(span.lengthMs - 1)
    var complete by remember(span, time, proxy) { mutableStateOf(false) }
    val still by produceState<Bitmap?>(null, span, time, proxy, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                value = PreviewTiles(context).still(span.media, proxy, time)
                complete = true
                awaitCancellation()
            } finally { value = null; complete = false }
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.framing), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    FindButton(Section.FRAMING)
                }
                val height = (LocalConfiguration.current.screenHeightDp / 4).coerceAtMost(200)
                val label = stringResource(R.string.draft_picture)
                Box(Modifier.fillMaxWidth().height(height.dp), contentAlignment = Alignment.Center) {
                    val bitmap = still
                    if (bitmap != null) FramePicture(bitmap, dimensions, layout,
                        Modifier.fillMaxSize().semantics { contentDescription = label })
                    else Text(stringResource(if (complete) R.string.draft_unavailable else R.string.tile_loading))
                }
                Text(stringResource(R.string.framing_summary, dimensions.width, dimensions.height, crop.turns * 90),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.frame_scope, project.index(clip.id) + 1, piece + 1, clip.spans.size),
                        style = MaterialTheme.typography.titleMedium)
                    FlowRow(Modifier.spotlight("frame.rotate"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { crop = crop.copy(turns = (crop.turns + 3) % 4) }) { Text(stringResource(R.string.rotate_left)) }
                        OutlinedButton(onClick = { crop = crop.copy(turns = (crop.turns + 1) % 4) }) { Text(stringResource(R.string.rotate_right)) }
                    }
                    FlowRow(Modifier.spotlight("frame.fit"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!crop.fill, { crop = crop.copy(fill = false) }, label = { Text(stringResource(R.string.frame_fit)) })
                        FilterChip(crop.fill, { crop = crop.copy(fill = true) }, label = { Text(stringResource(R.string.frame_fill)) })
                    }
                    Text(stringResource(R.string.crop_edges), Modifier.spotlight("frame.crop"), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.frame_hint), style = MaterialTheme.typography.bodySmall)
                    CropSlider(R.string.crop_left, crop.left, crop.right) { crop = crop.copy(left = it) }
                    CropSlider(R.string.crop_right, crop.right, crop.left) { crop = crop.copy(right = it) }
                    CropSlider(R.string.crop_top, crop.top, crop.bottom) { crop = crop.copy(top = it) }
                    CropSlider(R.string.crop_bottom, crop.bottom, crop.top) { crop = crop.copy(bottom = it) }
                    TextButton(onClick = { crop = Framing() }) { Text(stringResource(R.string.reset_piece)) }
                    HorizontalDivider()
                    Text(stringResource(R.string.aspect), Modifier.spotlight("frame.aspect"), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.canvas_hint), style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (aspect in Aspect.entries) FilterChip(style.aspect == aspect, { style = style.copy(aspect = aspect) },
                            label = { Text(if (aspect == Aspect.AUTO) stringResource(R.string.auto_canvas)
                                else stringResource(R.string.ratio_value, aspect.w, aspect.h)) })
                    }
                    Text(stringResource(R.string.background_colour), Modifier.spotlight("frame.background"),
                        style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (colour in Backdrop.entries) FilterChip(style.background == colour,
                            { style = style.copy(background = colour) }, label = { Text(stringResource(colour.label())) })
                    }
                    TextButton(onClick = { style = CanvasStyle() }) { Text(stringResource(R.string.reset_canvas)) }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = close) { Text(stringResource(R.string.cancel)) }
                    Button(enabled = crop != span.framing || style != project.style, onClick = {
                        close()
                        dispatch(EditorAction.SetFraming(clip.id, piece, crop, style))
                    }) { Text(stringResource(R.string.apply_settings)) }
                }
            }
        }
    }
}

@Composable
private fun CropSlider(title: Int, value: Int, opposite: Int, change: (Int) -> Unit) {
    val label = stringResource(title)
    val current = stringResource(R.string.crop_value, label, value)
    val maximum = 90 - opposite
    Text(current, style = MaterialTheme.typography.labelLarge)
    Slider(value.toFloat(), { change(it.roundToInt().coerceIn(0, maximum)) }, enabled = maximum > 0,
        valueRange = 0f..maximum.coerceAtLeast(1).toFloat(), steps = (maximum - 1).coerceAtLeast(0),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label; stateDescription = current })
}

private fun Backdrop.label() = when (this) {
    Backdrop.BLACK -> R.string.backdrop_black
    Backdrop.WHITE -> R.string.backdrop_white
    Backdrop.BLUE -> R.string.backdrop_blue
    Backdrop.CYAN -> R.string.backdrop_cyan
    Backdrop.YELLOW -> R.string.backdrop_yellow
}
