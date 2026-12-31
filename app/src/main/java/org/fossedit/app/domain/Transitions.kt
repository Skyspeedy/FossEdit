// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.DataInputStream
import java.io.DataOutputStream

enum class Dip { BLACK, WHITE }

/** Total played duration, centred on a cut. Never borrow hidden footage or overlap sound. */
data class Transition(val dip: Dip, val durationMs: Long) {
    init { require(durationMs in MIN_MS..MAX_MS && durationMs % STEP_MS == 0L) }

    // Preserve the request. Trimming or rolling back can restore a shortened or disabled dip.
    fun fitted(left: Span, right: Span, shiftMs: Long = 0): Transition? {
        // Use at most half of either touching piece so two adjacent dips cannot overlap.
        // At double speed the millisecond timeline rounds up; the video clock may be 500 us shorter.
        val usable = minOf(durationMs, left.playedUs / 1000 + shiftMs, right.playedUs / 1000 - shiftMs) / STEP_MS * STEP_MS
        return when {
            usable < MIN_MS -> null
            usable == durationMs -> this
            else -> copy(durationMs = usable)
        }
    }

    companion object {
        const val MIN_MS = 200L
        const val MAX_MS = 4000L
        const val STEP_MS = 100L
    }
}

internal val Span.playedUs: Long get() = if (frozen) holdMs * 1000 else speed.timelineDelta(sourceLengthMs * 1000)

/** Transformer supplies composition time after speed. ExoPlayer supplies adjusted renderer time
 * before speed. A seek can put the beginning of this piece *before* the graph's zero timestamp. */
internal class DipClock(private val curve: DipCurve, private val startUs: Long, private val speed: Speed = Speed.NORMAL) {
    fun opacity(ptsUs: Long) = curve.opacity(speed.timelineDelta(ptsUs - startUs))

    fun forPlayer(offsetUs: Long, positionInWindowUs: Long, adjustmentUs: Long, speed: Speed) =
        DipClock(curve, offsetUs + adjustmentUs - positionInWindowUs, speed)
}

/** One signed opacity for the whole canvas, including letterboxing. Negative is black, positive white. */
internal class DipCurve(private val lengthUs: Long, incoming: Transition?, outgoing: Transition?) {
    private val startUs = (incoming?.durationMs ?: 0) * 500
    private val endUs = (outgoing?.durationMs ?: 0) * 500
    private val startColour = if (incoming?.dip == Dip.WHITE) 1f else -1f
    private val endColour = if (outgoing?.dip == Dip.WHITE) 1f else -1f

    init { require(lengthUs > 0 && startUs + endUs in 1..lengthUs) }

    fun opacity(playedUs: Long): Float {
        val time = playedUs.coerceIn(0L, lengthUs)
        return when {
            time < startUs -> startColour * (startUs - time).toFloat() / startUs
            lengthUs - time < endUs -> endColour * (endUs - (lengthUs - time)).toFloat() / endUs
            else -> 0f
        }
    }
}

/** Compile once per timeline snapshot. A joined clip's internal cuts have no junction controls. */
internal fun Timeline.dipCurves(): Map<Int, DipCurve> {
    if (transitions.isEmpty()) return emptyMap()
    val edges = mutableMapOf<Int, Transition>()
    var index = -1
    for ((i, clip) in clips.withIndex()) {
        index += clip.spans.size
        val request = transitions[i] ?: continue
        request.fitted(clip.last, clips[i + 1].first)?.let { edges[index] = it }
    }
    return buildMap {
        for (edge in edges.keys) for (piece in edge..edge + 1) {
            if (piece !in this) put(piece, DipCurve(spans[piece].playedUs, edges[piece - 1], edges[piece]))
        }
    }
}

/** A junction belongs to two facing borders. A splice keeps the outside borders; a move keeps
 * only pairs still touching in the same order. Store only lost or explicitly edited junctions. */
private fun Change.mapCut(i: Int, forward: Boolean): Int? {
    val start = if (forward) from else to
    val dest = if (forward) to else from
    if (start != dest) {
        fun moved(index: Int) = when {
            index == start -> dest
            index > start && index <= dest -> index - 1
            index >= dest && index < start -> index + 1
            else -> index
        }
        return moved(i).takeIf { moved(i + 1) == it + 1 }
    }
    val removed = if (forward) before.size else after.size
    val added = if (forward) after.size else before.size
    return when {
        i < start - 1 -> i
        i >= start + removed -> i + added - removed
        removed == 0 || added == 0 -> null
        i == start - 1 || removed == added -> i
        i == start + removed - 1 -> start + added - 1
        else -> null
    }
}

internal fun Change.withLostCuts(current: Map<Int, Transition>): Change {
    if (current.isEmpty() || action == TRANSITION_ACTION) return this
    val lost = current.filterKeys { mapCut(it, true) == null }
    return if (lost.isEmpty()) this else copy(removedCuts = lost)
}

internal const val TRANSITION_ACTION = "timeline.transition"

internal fun Change.validateCuts() {
    if (from != to) require(before.size == 1 && before == after)
    if (action == TRANSITION_ACTION) {
        require(from == to && before.size == 2 && before == after && canvas == null)
        require(removedCuts != addedCuts && removedCuts.keys.all { it == from } && addedCuts.keys.all { it == from })
    } else {
        require(addedCuts.isEmpty() && removedCuts.size <= 3 && removedCuts.keys.all { mapCut(it, true) == null })
    }
}

internal fun Change.applyCuts(current: Map<Int, Transition>, forward: Boolean, clipCount: Int): Map<Int, Transition> {
    val remove = if (forward) removedCuts else addedCuts
    val add = if (forward) addedCuts else removedCuts
    if (action == TRANSITION_ACTION) require(current[from] == remove[from])
    if (current.isEmpty() && add.isEmpty() && remove.isEmpty()) return emptyMap()
    require(remove.all { (i, dip) -> current[i] == dip })
    return buildMap {
        for ((i, dip) in current) if (i !in remove) {
            val mapped = requireNotNull(mapCut(i, forward))
            require(put(mapped, dip) == null)
        }
        for ((i, dip) in add) require(put(i, dip) == null)
        require(keys.all { it in 0 until clipCount - 1 })
    }
}

internal fun DataOutputStream.writeCuts(cuts: Map<Int, Transition>) {
    writeInt(cuts.size)
    for ((i, dip) in cuts) {
        writeInt(i); writeUTF(dip.dip.name); writeInt(dip.durationMs.toInt())
    }
}

internal fun DataInputStream.readCuts(maximum: Int): Map<Int, Transition> {
    val size = readInt().also { require(it in 0..maximum) }
    return buildMap {
        repeat(size) {
            val i = readInt().also { require(it in 0 until Timeline.MAX_SPANS - 1) }
            require(put(i, Transition(Dip.valueOf(readUTF()), readInt().toLong())) == null)
        }
    }
}
