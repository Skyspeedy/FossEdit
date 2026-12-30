// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import kotlin.math.abs
import kotlin.math.roundToLong
import org.fossedit.app.actions.Edge

/** A junction can only borrow real footage from either side, leaving both spans nonempty. */
data class Junction(val left: Clip, val right: Clip, val timeMs: Long) {
    val range = maxOf(1 - left.last.lengthMs, -right.first.fromMs)..
        minOf(left.last.media.durationMs - left.last.untilMs, right.first.lengthMs - 1)
    val movable get() = range.first != range.last

    fun shift(delta: Long): List<Clip> {
        require(delta in range)
        return listOf(left.trim(Edge.END, left.last.untilMs + delta),
            right.trim(Edge.START, right.first.fromMs + delta))
    }

    fun snapShift(delta: Long, playhead: Long, tolerance: Long): Long = snap(delta.coerceIn(range), tolerance,
        listOf(playhead - timeMs, 0L, range.first, range.last).filter { it in range })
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
