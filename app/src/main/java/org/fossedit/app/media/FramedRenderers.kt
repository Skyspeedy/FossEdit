// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.Format
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.exoplayer.video.VideoSink
import java.nio.ByteBuffer
import org.fossedit.app.domain.PreviewCadence

@OptIn(UnstableApi::class)
internal class PieceEffects(val effects: List<Effect>, val rate: Float)

/** Switch at the decoded stream boundary, not in a delayed UI playlist callback. */
@OptIn(UnstableApi::class)
internal class FramedRenderers(context: Context) : DefaultRenderersFactory(context) {
    override fun buildVideoRenderers(context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector,
                                     enableDecoderFallback: Boolean, eventHandler: Handler,
                                     eventListener: VideoRendererEventListener, allowedVideoJoiningTimeMs: Long,
                                     out: ArrayList<Renderer>) {
        val builder = MediaCodecVideoRenderer.Builder(context)
            .setCodecAdapterFactory(codecAdapterFactory).setMediaCodecSelector(mediaCodecSelector)
            .setAllowedJoiningTimeMs(allowedVideoJoiningTimeMs).setEnableDecoderFallback(enableDecoderFallback)
            .setEventHandler(eventHandler).setEventListener(eventListener)
            .setMaxDroppedFramesToNotify(MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY)
        out.add(PieceRenderer(builder))
    }
}

@OptIn(UnstableApi::class)
private class PieceRenderer(builder: Builder) : MediaCodecVideoRenderer(builder) {
    // Input can advance while the decoder still has frames from a previous cut. Match output using
    // renderer time, not URI or source offset (both may be identical for two halves of a split).
    private val pieces = mutableMapOf<Long, PieceEffects>()
    private val cadence = PreviewCadence()

    override fun onStreamChanged(formats: Array<Format>, startPositionUs: Long, offsetUs: Long,
                                 mediaPeriodId: MediaSource.MediaPeriodId) {
        val period = timeline.getPeriodByUid(mediaPeriodId.periodUid, Timeline.Period())
        val item = timeline.getWindow(period.windowIndex, Timeline.Window()).mediaItem
        pieces[startPositionUs] = item.localConfiguration?.tag as PieceEffects
        super.onStreamChanged(formats, startPositionUs, offsetUs, mediaPeriodId)
    }

    override fun changeVideoSinkInputStream(videoSink: VideoSink, inputType: Int, format: Format,
                                            firstFrameReleaseInstruction: Int) {
        val start = outputStreamStartPositionUs
        val piece = pieces.getValue(start)
        pieces.keys.removeAll { it < start }
        videoSink.onInputStreamChanged(inputType, format, start, firstFrameReleaseInstruction, piece.effects)
    }

    override fun onPositionReset(positionUs: Long, joining: Boolean, sampleStreamIsResetToKeyFrame: Boolean) {
        cadence.reset()
        super.onPositionReset(positionUs, joining, sampleStreamIsResetToKeyFrame)
    }

    override fun processOutputBuffer(positionUs: Long, elapsedRealtimeUs: Long, codec: MediaCodecAdapter?,
                                     buffer: ByteBuffer?, bufferIndex: Int, bufferFlags: Int, sampleCount: Int,
                                     bufferPresentationTimeUs: Long, isDecodeOnlyBuffer: Boolean,
                                     isLastBuffer: Boolean, format: Format): Boolean {
        // PlaybackVideoGraphWrapper waits for its final input timestamp to reappear at output.
        // Skip early, before registration, rather than dropping a texture after it has been counted.
        val start = outputStreamStartPositionUs
        if (!isDecodeOnlyBuffer && codec != null && !cadence.keep(start, bufferPresentationTimeUs,
                pieces.getValue(start).rate, isLastBuffer)) {
            skipOutputBuffer(codec, bufferIndex, bufferPresentationTimeUs - outputStreamOffsetUs)
            return true
        }
        return super.processOutputBuffer(positionUs, elapsedRealtimeUs, codec, buffer, bufferIndex, bufferFlags,
            sampleCount, bufferPresentationTimeUs, isDecodeOnlyBuffer, isLastBuffer, format)
    }

    override fun onDisabled() {
        pieces.clear()
        super.onDisabled()
    }
}
