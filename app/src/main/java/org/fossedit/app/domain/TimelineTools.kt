// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import kotlin.math.abs
import kotlin.math.roundToLong
import org.fossedit.app.actions.Edge

/** Shifts are in played time. Each side consumes its own amount of source footage. */
data class Junction(val left: Clip, val right: Clip, val timeMs: Long) {
    private val step = maxOf(left.last.speed.played, right.first.speed.played)
    private fun onGrid(value: Long) = value / step * step
    private fun Span.shorter() = if (frozen) holdMs - Span.MIN_HOLD else speed.timelineDelta(sourceLengthMs - 1)
    private fun Span.longer(available: Long) = if (frozen) Span.MAX_HOLD - holdMs else speed.timelineDelta(available)

    private val extendRight = if (right.first.reversed) right.range(Edge.START).last - right.first.startSource else right.first.fromMs
    private val extendLeft = if (left.last.reversed) left.last.endSource - left.range(Edge.END).first
        else left.last.media.durationMs - left.last.untilMs
    val range = -onGrid(minOf(left.last.shorter(), right.first.longer(extendRight)))..
        onGrid(minOf(left.last.longer(extendLeft), right.first.shorter()))
    val movable get() = range.first != range.last

    fun valid(delta: Long) = delta in range && delta == onGrid(delta)

    fun previewMs(delta: Long): Long {
        require(valid(delta))
        val span = if (delta < 0) right.first else left.last
        if (span.frozen) return span.fromMs
        val boundary = if (delta < 0) span.startSource else span.endSource
        return boundary + span.direction * span.speed.sourceDelta(delta) - if ((delta < 0) == span.reversed) 1 else 0
    }

    fun shift(delta: Long): List<Clip> {
        require(valid(delta))
        val a = left.last
        val b = right.first
        val earlier = if (a.frozen) left.replacePiece(left.spans.lastIndex, a.copy(holdMs = a.holdMs + delta))
            else left.trim(Edge.END, a.endSource + a.direction * a.speed.sourceDelta(delta))
        val later = if (b.frozen) right.replacePiece(0, b.copy(holdMs = b.holdMs - delta))
            else right.trim(Edge.START, b.startSource + b.direction * b.speed.sourceDelta(delta))
        return listOf(earlier, later)
    }

    fun snapShift(delta: Long, playhead: Long, tolerance: Long, window: LongRange = range): Long {
        require(0L in window && window.first >= range.first && window.last <= range.last)
        return onGrid(snap(delta.coerceIn(window), tolerance,
            listOf(playhead - timeMs, 0L, range.first, range.last).filter { it in window }))
    }
}

/** Targets are edit timestamps (bounded by Timeline). Ties prefer the first marker. */
internal fun snap(raw: Long, tolerance: Long, markers: List<Long>): Long {
    if (tolerance <= 0) return raw
    val nearest = markers.minByOrNull { abs(it - raw) } ?: return raw
    return if (abs(nearest - raw) <= tolerance) nearest else raw
}

/** A zoomed source window retains the handle and shifts inward at the source boundaries. */
internal fun editWindow(range: LongRange, center: Long, zoom: Int): LongRange {
    require(center in range && zoom > 0)
    if (zoom == 1 || range.first == range.last) return range
    val width = ((range.last - range.first) / zoom).coerceAtLeast(1)
    val start = (center - width / 2).coerceIn(range.first, range.last - width)
    return start..start + width
}

internal fun timeAt(range: LongRange, fraction: Float): Long = range.first +
    ((range.last - range.first) * fraction.coerceIn(0f, 1f).toDouble()).roundToLong()
