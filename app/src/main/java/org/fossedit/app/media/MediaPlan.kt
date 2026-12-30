// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import org.fossedit.app.domain.Timeline

/** Shared clip boundaries, order and canvas for ExoPlayer and Transformer. */
@OptIn(UnstableApi::class)
class MediaPlan(private val timeline: Timeline) {
    private val canvas = timeline.spans.first().media
    val items = timeline.spans.mapIndexed { index, span ->
        MediaItem.Builder().setMediaId(index.toString()).setUri(span.media.source.value)
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(span.fromMs).setEndPositionMs(span.untilMs).build())
            .build()
    }

    fun composition(): Composition {
        val edited = items.mapIndexed { index, item ->
            val span = timeline.spans[index]
            val builder = EditedMediaItem.Builder(item).setDurationUs(span.media.durationMs * 1000)
            if (items.size > 1) {
                // As in the preview, fit inside the first clip's displayed rectangle, never crop.
                val fit = Presentation.createForWidthAndHeight(canvas.displayWidth, canvas.displayHeight,
                    Presentation.LAYOUT_SCALE_TO_FIT)
                builder.setEffects(Effects(emptyList(), listOf(fit)))
            }
            builder.build()
        }
        val sequence = if (timeline.hasAudio) EditedMediaItemSequence.withAudioAndVideoFrom(edited)
            else EditedMediaItemSequence.withVideoFrom(edited)
        return Composition.Builder(sequence).build()
    }
}
