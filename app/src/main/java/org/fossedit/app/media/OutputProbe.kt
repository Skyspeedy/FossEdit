// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecProfileLevel
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.DefaultMuxer
import androidx.media3.transformer.EncoderUtil
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.fossedit.app.domain.Dimensions
import org.fossedit.app.domain.EncoderRange
import org.fossedit.app.domain.OutputCatalog
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.ProxySize
import org.fossedit.app.domain.RecoverySession
import org.fossedit.app.domain.Timeline
import org.fossedit.app.domain.VideoCodec
import org.fossedit.app.domain.dimensions
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem

/** Run off the main thread, both when presenting settings and again at the point of use. */
@OptIn(UnstableApi::class)
internal suspend fun VideoInspector.outputCatalog(timeline: Timeline, proxy: Boolean = false,
                                                 recovered: RecoverySession? = null): OutputCatalog {
    val formats = timeline.sources.associateWith { id ->
        val read = readFormat(id, timeline.spans.singleOrNull()?.fromMs)
        val copy = recovered?.copies?.firstOrNull { it.stored.source == id }
        val format = if (copy != null && copy.stored.sameMedia(read.video)) read.copy(video = copy.playback) else read
        if (!timeline.matchesSource(format.video)) throw MediaFailure(Problem.WRONG_SOURCE)
        format
    }
    val muxer = DefaultMuxer.Factory()
    val videoTypes = muxer.getSupportedSampleMimeTypes(C.TRACK_TYPE_VIDEO)
    val formatsInMp4 = VideoCodec.entries.filter { it.mime in videoTypes }.toSet()
    val audio = MimeTypes.AUDIO_AAC in muxer.getSupportedSampleMimeTypes(C.TRACK_TYPE_AUDIO) &&
        (timeline.spans.singleOrNull()?.let { formats.getValue(it.media.source).audioMime == MimeTypes.AUDIO_AAC } == true ||
            EncoderUtil.getSupportedEncoders(MimeTypes.AUDIO_AAC).isNotEmpty())
    val sizes = buildSet {
        if (proxy) {
            for (source in formats.values) for (side in OutputSettings.sides.filter { it <= 720 }) {
                ProxySize.forVideo(source.video, side)?.let { add(Dimensions(it.width, it.height)) }
            }
        } else {
            val first = timeline.spans.first().media.dimensions()
            add(first)
            OutputSettings.sides.filter { it < first.shortSide }.forEach { add(first.smaller(it)) }
        }
    }
    val devices = mutableListOf<EncoderRange>()
    for (codec in formatsInMp4) {
        if (proxy && codec != VideoCodec.AVC) continue
        for (encoder in EncoderUtil.getSupportedEncoders(codec.mime)) {
            val caps = runCatching { encoder.getCapabilitiesForType(codec.mime) }.getOrNull() ?: continue
            if (MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface !in caps.colorFormats ||
                caps.encoderCapabilities?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) != true ||
                caps.profileLevels.none { codec.sdrProfile(it.profile) }) continue
            val video = caps.videoCapabilities ?: continue
            for (size in sizes) {
                currentCoroutineContext().ensureActive()
                // Media3 encodes portrait with a landscape buffer and rotation metadata.
                val w = maxOf(size.width, size.height)
                val h = size.shortSide
                val rates = runCatching {
                    if (EncoderUtil.isSizeSupported(encoder, codec.mime, w, h)) video.getSupportedFrameRatesFor(w, h) else null
                }.getOrNull() ?: continue
                devices.add(EncoderRange(encoder.name, codec, size, rates.lower, rates.upper,
                    video.bitrateRange.lower, video.bitrateRange.upper))
            }
        }
    }
    return OutputCatalog(timeline, formats, devices, formatsInMp4, audio)
}

private fun VideoCodec.sdrProfile(profile: Int) = when (this) {
    VideoCodec.AVC -> profile == CodecProfileLevel.AVCProfileBaseline || profile == CodecProfileLevel.AVCProfileMain ||
        profile == CodecProfileLevel.AVCProfileHigh || (Build.VERSION.SDK_INT >= 27 &&
        (profile == CodecProfileLevel.AVCProfileConstrainedBaseline || profile == CodecProfileLevel.AVCProfileConstrainedHigh))
    VideoCodec.HEVC -> profile == CodecProfileLevel.HEVCProfileMain
}
