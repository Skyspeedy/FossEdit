// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

/** Null is adaptive. Zero leaves that dimension at the source setting. Never used by an export. */
data class PreviewOptions(val side: Int? = null, val rate: Int? = null, val cache: Boolean = true) {
    init { require(side in sides && rate in rates) }

    fun choose(probe: DeviceProbe?, underLoad: Boolean): PreviewQuality {
        val auto = when {
            underLoad || probe?.hot == true || probe?.lowMemory == true -> PreviewQuality(360, 15)
            probe == null -> PreviewQuality()
            !probe.decoderSupported || probe.freeMiB < 128 || probe.availableMiB < 600 || probe.firstFrameMs > 800 ->
                PreviewQuality(360, 15)
            probe.totalMiB < 4096 || probe.hardwareDecoder == false || probe.firstFrameMs > 350 -> PreviewQuality(540, 24)
            else -> PreviewQuality()
        }
        return PreviewQuality(side ?: auto.side, rate ?: auto.rate)
    }

    companion object {
        val sides = listOf(null, 0, 720, 540, 360)
        val rates = listOf(null, 0, 30, 24, 15)
    }
}

data class PreviewQuality(val side: Int = 0, val rate: Int = 0) {
    val effects get() = side != 0 || rate != 0

    /** Avoid a second scaling/frame-drop graph when every playback source already meets the target. */
    fun remaining(timeline: Timeline, proxies: ProxyMap): PreviewQuality {
        if (!effects || proxies.isEmpty()) return this
        val scale = side > 0 && timeline.spans.any { span ->
            val size = proxies[span.media.source]?.size.takeUnless { span.reversed }
            minOf(size?.width ?: span.media.width, size?.height ?: span.media.height) > side
        }
        val drop = rate > 0 && timeline.spans.any { span ->
            !span.frozen && (span.reversed || (proxies[span.media.source]?.settings?.rate ?: Int.MAX_VALUE) * span.speed.factor > rate)
        }
        return PreviewQuality(if (scale) side else 0, if (drop) rate else 0)
    }
}

/** Keep framing in project coordinates, even when rendering a smaller intermediate texture. */
fun Timeline.previewCanvas(quality: PreviewQuality, proxies: ProxyMap): Dimensions {
    val original = canvas
    val proxy = proxies[spans.first().media.source]?.size.takeUnless { spans.first().reversed }
    val limit = minOf(quality.side.takeIf { it > 0 } ?: original.shortSide,
        if (proxy == null) original.shortSide else minOf(proxy.width, proxy.height))
    return if (limit in 2 until original.shortSide) original.smaller(limit) else original
}

data class DeviceProbe(val totalMiB: Long, val availableMiB: Long, val lowMemory: Boolean,
                       val freeMiB: Long, val decoderSupported: Boolean, val hardwareDecoder: Boolean?,
                       val firstFrameMs: Long, val hot: Boolean)

data class PreviewSample(val quality: PreviewQuality = PreviewQuality(), val firstFrameMs: Long? = null,
                         val heapMiB: Long? = null, val drops: Int = 0, val playMs: Long = 0)

data class PreviewStatus(val options: PreviewOptions = PreviewOptions(), val probe: DeviceProbe? = null,
                         val limited: Boolean = false, val fallback: Boolean = false,
                         val sample: PreviewSample = PreviewSample(), val previous: PreviewSample? = null) {
    val quality get() = if (fallback) PreviewQuality() else options.choose(probe, limited)

    fun applyQuality(reset: Boolean = false): PreviewStatus {
        if (!reset && quality == sample.quality) return this
        return copy(sample = PreviewSample(quality), previous = sample.takeIf { it.firstFrameMs != null } ?: previous)
    }
}

/** One bounded slice of one visible cut. Never decode a whole source for a waveform. */
data class PreviewSlice(val span: Span, val fromMs: Long, val untilMs: Long, val timelineMs: Long) {
    init { require(fromMs >= span.fromMs && untilMs <= span.untilMs && untilMs - fromMs in 1..SLICE_MS) }
    val lengthMs get() = untilMs - fromMs
    val playedMs get() = if (span.frozen) span.holdMs else span.speed.duration(lengthMs)

    companion object {
        const val SLICE_MS = 4000L
        const val BUCKETS = 80

        fun near(timeline: Timeline, timeMs: Long): PreviewSlice? {
            val point = timeline.position(timeMs)
            val span = timeline.spans.getOrNull(point.index) ?: return null
            val start = if (span.frozen) 0L else span.playerMs(point.localMs).coerceAtMost(span.sourceLengthMs - 1) / SLICE_MS * SLICE_MS
            if (span.reversed) {
                val end = span.untilMs - start
                return PreviewSlice(span, maxOf(span.fromMs, end - SLICE_MS), end, timeline.globalMs(point.index, span.timelineMs(start)))
            }
            val from = span.fromMs + start
            return PreviewSlice(span, from, minOf(span.untilMs, from + SLICE_MS), timeline.globalMs(point.index, span.timelineMs(start)))
        }
    }
}

/** Absolute maximum across all channels at each source timestamp, excluding trimmed samples. */
class Peaks(private val slice: PreviewSlice) {
    val buckets = ByteArray(PreviewSlice.BUCKETS)
    var hasSamples = false
        private set

    fun append(timeUs: Long, level: Float) {
        val relative = timeUs - slice.fromMs * 1000
        if (relative !in 0 until slice.lengthMs * 1000 || !level.isFinite()) return
        val index = (relative * buckets.size / (slice.lengthMs * 1000)).toInt()
        val amplitude = (kotlin.math.abs(level).coerceAtMost(1f) * 127).toInt()
        if (buckets[index].toInt() < amplitude) buckets[index] = amplitude.toByte()
        hasSamples = true
    }
}
