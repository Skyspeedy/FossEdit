// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.image.ExternallyLoadedImageDecoder
import androidx.media3.exoplayer.image.ImageDecoder
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.exoplayer.video.VideoSink
import java.nio.ByteBuffer
import org.fossedit.app.domain.PreviewCadence
import org.fossedit.app.domain.Speed

@OptIn(UnstableApi::class)
internal class PieceEffects(private val effects: List<Effect>, val rate: Float, private val ratio: Speed) {
    val speed get() = ratio.factor

    fun atStream(offsetUs: Long, positionInWindowUs: Long, adjustmentUs: Long) = effects.map {
        if (it is FramingEffect) it.forPlayer(offsetUs, positionInWindowUs, adjustmentUs, ratio) else it
    }
}

@OptIn(UnstableApi::class)
private fun Timeline.piece(id: MediaSource.MediaPeriodId): PieceEffects {
    val period = getPeriodByUid(id.periodUid, Timeline.Period())
    val item = getWindow(period.windowIndex, Timeline.Window()).mediaItem
    return item.localConfiguration?.tag as PieceEffects
}

/** Switch at the decoded stream boundary, not in a delayed UI playlist callback. */
@OptIn(UnstableApi::class)
internal class FramedRenderers(context: Context, private val timed: Boolean, private val stills: StillFrames?) :
    DefaultRenderersFactory(context) {
    override fun getImageDecoderFactory(context: Context): ImageDecoder.Factory {
        val loader = stills ?: return super.getImageDecoderFactory(context)
        return ExternallyLoadedImageDecoder.Factory { loader.loadBitmap(it.uri) }
    }

    override fun buildAudioRenderers(context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector,
                                     enableDecoderFallback: Boolean, audioSink: AudioSink, eventHandler: Handler,
                                     eventListener: AudioRendererEventListener, out: ArrayList<Renderer>) {
        if (!timed) return super.buildAudioRenderers(context, extensionRendererMode, mediaCodecSelector,
            enableDecoderFallback, audioSink, eventHandler, eventListener, out)
        // Passthrough and offload can bypass speed processing. Demand decoded PCM on time-edited timelines.
        val pcm = object : ForwardingAudioSink(audioSink) {
            override fun supportsFormat(format: Format) = format.sampleMimeType == MimeTypes.AUDIO_RAW && super.supportsFormat(format)
            override fun getFormatOffloadSupport(format: Format) = AudioOffloadSupport.DEFAULT_UNSUPPORTED
        }
        out.add(object : MediaCodecAudioRenderer(context, codecAdapterFactory, mediaCodecSelector, enableDecoderFallback,
            eventHandler, eventListener, pcm) {
            private val speeds = mutableMapOf<Long, PlaybackParameters>()

            override fun onStreamChanged(formats: Array<Format>, startPositionUs: Long, offsetUs: Long,
                                         mediaPeriodId: MediaSource.MediaPeriodId) {
                val speed = timeline.piece(mediaPeriodId).speed
                speeds[startPositionUs] = PlaybackParameters(speed, speed)
                super.onStreamChanged(formats, startPositionUs, offsetUs, mediaPeriodId)
            }

            override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
                val rate = speeds[outputStreamStartPositionUs] ?: playbackParameters
                if (rate != super.getPlaybackParameters()) super.setPlaybackParameters(rate)
            }

            override fun onOutputStreamOffsetUsChanged(outputStreamOffsetUs: Long) {
                super.onOutputStreamOffsetUsChanged(outputStreamOffsetUs)
                // The sink drains the previous PCM before switching at the next buffer's timestamp.
                setPlaybackParameters(speeds.getValue(outputStreamStartPositionUs))
                speeds.keys.removeAll { it < outputStreamStartPositionUs }
            }

            override fun onPositionReset(positionUs: Long, joining: Boolean, sampleStreamIsResetToKeyFrame: Boolean) {
                super.onPositionReset(positionUs, joining, sampleStreamIsResetToKeyFrame)
                speeds[outputStreamStartPositionUs]?.let { setPlaybackParameters(it) }
            }

            override fun onDisabled() {
                speeds.clear()
                super.onDisabled()
            }
        })
    }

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
    private class Stream(val piece: PieceEffects, val positionInWindowUs: Long)
    private val pieces = mutableMapOf<Long, Stream>()
    private val cadence = PreviewCadence()

    override fun onStreamChanged(formats: Array<Format>, startPositionUs: Long, offsetUs: Long,
                                 mediaPeriodId: MediaSource.MediaPeriodId) {
        val period = timeline.getPeriodByUid(mediaPeriodId.periodUid, Timeline.Period())
        pieces[startPositionUs] = Stream(timeline.piece(mediaPeriodId), period.positionInWindowUs)
        super.onStreamChanged(formats, startPositionUs, offsetUs, mediaPeriodId)
    }

    override fun changeVideoSinkInputStream(videoSink: VideoSink, inputType: Int, format: Format,
                                            firstFrameReleaseInstruction: Int) {
        val start = outputStreamStartPositionUs
        val stream = pieces.getValue(start)
        pieces.keys.removeAll { it < start }
        // The first decoded buffer after a seek is not necessarily the first frame of its cut.
        val effects = stream.piece.atStream(outputStreamOffsetUs, stream.positionInWindowUs, bufferTimestampAdjustmentUs)
        videoSink.onInputStreamChanged(inputType, format, start, firstFrameReleaseInstruction, effects)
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
                pieces.getValue(start).piece.rate, isLastBuffer)) {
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
