// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.model.VideoInfo

enum class VideoCodec(val mime: String) { AVC("video/avc"), HEVC("video/hevc") }

/** Read at setup time, never appended to old project records or inferred from a proxy. */
data class SourceFormat(val video: VideoInfo, val mime: String, val fps: Double?, val videoBps: Int?,
                        val audioMime: String?, val audioBps: Int?, val profile: Int?, val transfer: Int?,
                        val syncAtMs: Long? = null) {
    val fileBps: Long? get() = video.sizeBytes?.takeIf { it > 0 }?.let { (it * 8000.0 / video.durationMs).roundToLong() }
}

data class Dimensions(val width: Int, val height: Int) {
    init { require(width > 0 && height > 0) }
    val shortSide get() = minOf(width, height)

    /** Choose a short edge in display orientation. The long edge is rounded to a codec-friendly even size. */
    fun smaller(side: Int): Dimensions {
        require(side in 1 until shortSide && side % 2 == 0)
        fun fit(input: Int) = (input.toDouble() * side / shortSide / 2).roundToInt().coerceAtMost(input / 2) * 2
        return Dimensions(fit(width), fit(height))
    }
}

fun VideoInfo.dimensions() = Dimensions(displayWidth, displayHeight)

/** Null means keep the source setting. A chosen rate is a cap; a bitrate is a VBR target. */
data class OutputSettings(val codec: VideoCodec = VideoCodec.AVC, val side: Int? = null,
                          val rate: Int? = null, val bitrate: Int? = null) {
    init {
        require(side == null || side in sides)
        require(rate == null || rate in rates)
        require(bitrate == null || bitrate in bitrates)
    }
    val original get() = side == null && rate == null && bitrate == null
    fun size(source: VideoInfo) = size(source.dimensions())
    fun size(canvas: Dimensions) = side?.let { canvas.smaller(it) } ?: canvas

    // Clipping restarts the drop schedule. Each piece can contribute one boundary frame.
    fun validFrameCount(frames: Int, durationMs: Long, pieces: Int = 1): Boolean = rate == null ||
        (frames > 0 && frames <= ceil(durationMs * rate.toDouble() / 1000) + pieces)

    companion object {
        val sides = listOf(240, 360, 480, 540, 720, 1080, 1440, 2160)
        val rates = listOf(12, 15, 20, 24, 25, 30, 48, 50, 60, 90, 120)
        val bitrates = listOf(500, 1000, 1500, 2000, 3000, 4000, 6000, 8000, 12000, 16000, 24000, 32000, 48000, 64000)
            .map { it * 1000 }
        val quickProxy = OutputSettings(side = 360)
    }
}

/** One option is valid only if one encoder supports *all* of its requirements at the same time. */
data class EncoderRange(val name: String, val codec: VideoCodec, val size: Dimensions,
                        val minRate: Double, val maxRate: Double, val minBits: Int, val maxBits: Int) {
    fun accepts(settings: OutputSettings, output: Dimensions, fps: Double?) = codec == settings.codec && size == output &&
        (fps == null || fps in minRate..maxRate) && (settings.bitrate == null || settings.bitrate in minBits..maxBits)
}

data class OutputCatalog(val timeline: Timeline, val formats: Map<LocalContentUri, SourceFormat>,
                         val encoders: List<EncoderRange>, val mp4Video: Set<VideoCodec>, val aac: Boolean) {
    val first = timeline.spans.first().media
    private val proxyRate = formats.values.mapNotNull { it.fps }.maxOrNull()
    private val playedRates = timeline.spans.map { span ->
        if (span.frozen) STILL_FPS.toDouble() else formats[span.media.source]?.fps?.times(span.speed.factor)
    }
    private val maxRate = playedRates.filterNotNull().maxOrNull()
    /** Media3 can forward the first decoder's unedited rate as an encoder hint, even on a mixed timeline. */
    fun editedRate(settings: OutputSettings): Float? {
        if (!timeline.retimed || null in playedRates) return null
        val maximum = maxRate?.toFloat() ?: return null
        return settings.rate?.toFloat()?.coerceAtMost(maximum) ?: maximum
    }
    private val maxBits = formats.values.mapNotNull { it.videoBps?.toLong() ?: it.fileBps }.maxOrNull()
    val sides = OutputSettings.sides.filter { it < timeline.canvas.shortSide }
    val rates = OutputSettings.rates.filter { null !in playedRates && maxRate != null && it < maxRate }
    val proxyRates = OutputSettings.rates.filter { formats.values.all { f -> f.fps != null } && proxyRate != null && it < proxyRate }
    val bitrates = OutputSettings.bitrates.filter { maxBits != null && it <= maxBits }
    private val ranges = encoders.groupBy { it.size }
    private val previewSizes = OutputSettings.sides.filter { it <= 720 }.associateWith { side ->
        formats.values.mapNotNull { format ->
            ProxySize.forVideo(format.video, side)?.let { format to Dimensions(it.width, it.height) }
        }
    }
    val proxySides = previewSizes.filterValues { it.isNotEmpty() }.keys.toList()
    private val previewRequirements = previewSizes.mapValues { (_, inputs) -> inputs.distinctBy { it.second to it.first.fps } }

    init {
        require(formats.keys == timeline.sources && formats.all { (id, f) -> id == f.video.source && timeline.matchesSource(f.video) })
    }

    fun canCopyVideo(settings: OutputSettings): Boolean {
        if (!settings.original || timeline.spans.size != 1 || timeline.framed || timeline.retimed) return false
        val piece = timeline.spans.single()
        val original = formats.getValue(piece.media.source)
        return original.mime == settings.codec.mime && original.syncAtMs == piece.fromMs
    }

    private fun valid(settings: OutputSettings, proxy: Boolean = false) = settings.codec in mp4Video &&
        (aac || !(if (proxy) formats.values.any { it.video.hasAudio } else timeline.hasAudio)) &&
        (settings.rate == null || settings.rate in (if (proxy) proxyRates else rates)) &&
        (settings.bitrate == null || settings.bitrate in bitrates)

    private fun matches(settings: OutputSettings, size: Dimensions, fps: Double?): List<EncoderRange> {
        val target = if (settings.rate != null && fps != null) minOf(settings.rate.toDouble(), fps) else fps
        return ranges[size].orEmpty().filter { it.accepts(settings, size, target) }
    }

    fun candidates(settings: OutputSettings): List<String> {
        if (!valid(settings) || (settings.side != null && settings.side !in sides)) return emptyList()
        return matches(settings, settings.size(timeline.canvas), maxRate).map { it.name }.distinct()
    }

    fun proxyCandidates(settings: OutputSettings, video: VideoInfo, size: ProxySize): List<String> =
        matches(settings, Dimensions(size.width, size.height), formats.getValue(video.source).fps).map { it.name }.distinct()

    fun supported(settings: OutputSettings, proxy: Boolean = false): Boolean {
        if (!valid(settings, proxy)) return false
        if (!proxy) return canCopyVideo(settings) || candidates(settings).isNotEmpty()
        if (settings.codec != VideoCodec.AVC || settings.side !in proxySides) return false
        val inputs = previewRequirements.getValue(requireNotNull(settings.side))
        return inputs.all { (f, size) -> matches(settings, size, f.fps).isNotEmpty() }
    }

    /** Approximate compressed bytes, never a free-space guarantee. Unknown inputs stay unknown. */
    fun estimate(settings: OutputSettings, proxy: Boolean = false): Long? {
        if (!supported(settings, proxy)) return null
        var bytes = 0.0
        fun add(format: SourceFormat, size: Dimensions, lengthMs: Double, fps: Double? = format.fps): Boolean {
            val hasAudio = if (proxy) format.video.hasAudio else timeline.hasAudio
            val audio = if (hasAudio) format.audioBps ?: 128000 else 0
            val video = settings.bitrate?.toDouble() ?: run {
                val bits = format.videoBps?.toDouble() ?: format.fileBps?.minus(audio)?.takeIf { it > 0 }?.toDouble()
                    ?: return false
                val pixels = size.width.toDouble() * size.height / format.video.width / format.video.height
                val rate = if (settings.rate != null && fps != null) minOf(1.0, settings.rate / fps) else 1.0
                bits * pixels * rate
            }
            bytes += (video + audio) * lengthMs / 8000.0
            return true
        }
        if (proxy) {
            for ((format, size) in previewSizes.getValue(requireNotNull(settings.side))) {
                if (!add(format, size, format.video.durationMs.toDouble())) return null
            }
        } else {
            val size = settings.size(timeline.canvas)
            for ((index, piece) in timeline.spans.withIndex()) {
                if (!add(formats.getValue(piece.media.source), size, piece.playedUs / 1000.0, playedRates[index])) return null
            }
        }
        return if (bytes.isFinite() && bytes in 1.0..Long.MAX_VALUE.toDouble()) bytes.roundToLong() else null
    }

    companion object { const val STILL_FPS = 24 }
}
