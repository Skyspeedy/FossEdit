// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import org.fossedit.app.domain.Dimensions
import org.fossedit.app.domain.DipClock
import org.fossedit.app.domain.OutputCatalog
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.PreviewQuality
import org.fossedit.app.domain.Timeline
import org.fossedit.app.domain.ProxyMap
import org.fossedit.app.domain.ProxySize
import org.fossedit.app.domain.ReverseInputs
import org.fossedit.app.domain.Speed
import org.fossedit.app.domain.playedUs
import org.fossedit.app.domain.previewCanvas
import org.fossedit.app.domain.reverseRange
import org.fossedit.app.model.VideoInfo

/** Shared clip boundaries, order and canvas for ExoPlayer and Transformer. */
@OptIn(UnstableApi::class)
internal class MediaPlan(private val timeline: Timeline, private val reverse: ReverseInputs = emptyMap()) {
    private val canvas = timeline.canvas

    private fun item(index: Int, proxies: ProxyMap): MediaItem.Builder {
        val span = timeline.spans[index]
        val proxy = proxies[span.media.source].takeUnless { span.reversed }
        val uri = if (proxy == null) Uri.parse(span.media.source.value) else Uri.fromFile(proxy.file)
        return MediaItem.Builder().setMediaId(index.toString()).setUri(uri)
    }

    private fun cut(index: Int, proxies: ProxyMap, preview: Boolean): MediaItem.Builder {
        val span = timeline.spans[index]
        if (span.frozen) return MediaItem.Builder().setMediaId(index.toString()).setUri(StillFrames.address(index))
            .setMimeType(if (preview) MimeTypes.APPLICATION_EXTERNALLY_LOADED_IMAGE else MimeTypes.IMAGE_RAW)
            .setImageDurationMs(span.holdMs)
        // Never fall through to a forward-moving piece, even when Android has cleared our cache.
        if (span.reversed) return MediaItem.Builder().setMediaId(index.toString())
            .setUri(Uri.fromFile(reverse.getValue(span.reverseRange()).file))
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(span.sourceLengthMs).build())
        return item(index, proxies).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(span.fromMs).setEndPositionMs(span.untilMs).build())
    }

    private fun framing(index: Int, size: Dimensions, startUs: Long, scrub: Boolean = false): FramingEffect {
        val dip = if (scrub) null else timeline.curves[index]?.let { DipClock(it, startUs) }
        return FramingEffect(timeline.layout(timeline.spans[index]), size, dip)
    }

    /** Only playback may use proxies. Keep one preview canvas across cuts, including full-file scrubs. */
    fun preview(proxies: ProxyMap, quality: PreviewQuality, scrub: Int? = null): List<MediaItem> {
        val size = if (timeline.framed) timeline.previewCanvas(quality, proxies) else canvas
        val indices = if (scrub == null) timeline.spans.indices else scrub..scrub
        return indices.map { index ->
            val span = timeline.spans[index]
            val builder = if (scrub == null || span.frozen) cut(index, proxies, preview = true) else item(index, proxies)
            val speed = if (scrub == null) span.speed else Speed.NORMAL
            // Cadence sees decoder time, so e.g. a 15 fps preview at 2× admits 7.5 source frames per second.
            val rate = if (scrub == null) quality.rate / speed.factor else 0f
            if (timeline.framed || timeline.retimed || quality.effects) builder.setTag(PieceEffects(buildList {
                if (timeline.framed) add(framing(index, size, 0, scrub != null))
                else if (quality.side > 0) {
                    // Unframed PlayerView already fits each source into the canvas. Preserve its aspect here.
                    val proxy = proxies[span.media.source]?.size.takeUnless { span.reversed }
                    val side = minOf(proxy?.width ?: span.media.width, proxy?.height ?: span.media.height)
                    if (quality.side < side) add(Presentation.createForShortSide(quality.side))
                }
            }, rate, speed))
            builder.build()
        }
    }

    fun composition(settings: OutputSettings, copyVideo: Boolean): Composition {
        require(!copyVideo || (!timeline.framed && !timeline.retimed))
        val items = timeline.spans.indices.map { cut(it, emptyMap(), preview = false).build() }
        val size = settings.size(canvas)
        // The Transformer graph adds the played duration of every preceding item to its timestamps.
        // Accumulate in microseconds; don't add one extra 500 µs per odd-length 2× cut.
        var playedUs = 0L
        val edited = items.mapIndexed { index, item ->
            val span = timeline.spans[index]
            // Only an exact, independently verified sync sample can skip start-of-cut decoding.
            val input = if (copyVideo && items.size == 1) item.buildUpon().setClippingConfiguration(
                item.clippingConfiguration.buildUpon().setStartsAtKeyFrame(true).build()).build() else item
            val builder = EditedMediaItem.Builder(input)
            if (span.frozen) {
                builder.setFrameRate(minOf(settings.rate ?: OutputCatalog.STILL_FPS, OutputCatalog.STILL_FPS))
            } else {
                builder.setDurationUs((if (span.reversed) span.sourceLengthMs else span.media.durationMs) * 1000)
                settings.rate?.let { builder.setFrameRate(it) }
                if (span.speed != Speed.NORMAL) builder.setSpeed(object : SpeedProvider {
                    override fun getSpeed(timeUs: Long) = span.speed.factor
                    override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
                })
            }
            if (timeline.framed) {
                builder.setEffects(Effects(emptyList(), listOf(framing(index, size, playedUs))))
            } else if (items.size > 1 || settings.side != null) {
                // As in the preview, fit inside the first clip's displayed rectangle, never crop.
                val fit = Presentation.createForWidthAndHeight(size.width, size.height,
                    Presentation.LAYOUT_SCALE_TO_FIT)
                builder.setEffects(Effects(emptyList(), listOf(fit)))
            }
            playedUs += span.playedUs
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
