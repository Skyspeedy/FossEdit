// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.Timeline
import org.fossedit.app.domain.ProxyMap
import org.fossedit.app.domain.ProxySize
import org.fossedit.app.model.VideoInfo

/** Shared clip boundaries, order and canvas for ExoPlayer and Transformer. */
@OptIn(UnstableApi::class)
class MediaPlan(private val timeline: Timeline) {
    private val canvas = timeline.spans.first().media
    /** Only the player may request substitutes; composition() never takes preview choices. */
    fun items(proxies: ProxyMap = emptyMap()) = timeline.spans.mapIndexed { index, span ->
        val proxy = proxies[span.media.source]
        val uri = if (proxy == null) Uri.parse(span.media.source.value) else Uri.fromFile(proxy.file)
        MediaItem.Builder().setMediaId(index.toString()).setUri(uri)
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(span.fromMs).setEndPositionMs(span.untilMs).build())
            .build()
    }

    fun composition(settings: OutputSettings, copyVideo: Boolean): Composition {
        val items = items()
        val size = settings.size(canvas)
        val edited = items.mapIndexed { index, item ->
            val span = timeline.spans[index]
            // Only an exact, independently verified sync sample can skip start-of-cut decoding.
            val input = if (copyVideo && items.size == 1) item.buildUpon().setClippingConfiguration(
                item.clippingConfiguration.buildUpon().setStartsAtKeyFrame(true).build()).build() else item
            val builder = EditedMediaItem.Builder(input).setDurationUs(span.media.durationMs * 1000)
            settings.rate?.let { builder.setFrameRate(it) }
            if (items.size > 1 || settings.side != null) {
                // As in the preview, fit inside the first clip's displayed rectangle, never crop.
                val fit = Presentation.createForWidthAndHeight(size.width, size.height,
                    Presentation.LAYOUT_SCALE_TO_FIT)
                builder.setEffects(Effects(emptyList(), listOf(fit)))
            }
            builder.build()
        }
        val sequence = if (timeline.hasAudio) EditedMediaItemSequence.withAudioAndVideoFrom(edited)
            else EditedMediaItemSequence.withVideoFrom(edited)
        return Composition.Builder(sequence).build()
    }

    companion object {
        /** Generate the entire file once so a trim can extend in either direction without re-encoding. */
        fun proxy(original: VideoInfo, size: ProxySize, rate: Int?): Composition {
            val fit = Presentation.createForWidthAndHeight(size.width, size.height, Presentation.LAYOUT_SCALE_TO_FIT)
            val item = EditedMediaItem.Builder(MediaItem.fromUri(original.source.value))
                .setDurationUs(original.durationMs * 1000)
                .apply { rate?.let { setFrameRate(it) } }
                .setEffects(Effects(emptyList(), listOf(fit))).build()
            val sequence = if (original.hasAudio) EditedMediaItemSequence.withAudioAndVideoFrom(listOf(item))
                else EditedMediaItemSequence.withVideoFrom(listOf(item))
            return Composition.Builder(sequence).build()
        }
    }
}
