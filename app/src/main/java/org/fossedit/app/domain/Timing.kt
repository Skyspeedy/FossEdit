// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.abs
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.model.VideoInfo

/** Integer ratios keep cut and roll arithmetic independent of playback's floating point clock. */
enum class Speed(val source: Int, val played: Int) {
    HALF(1, 2), NORMAL(1, 1), DOUBLE(2, 1);

    val factor get() = source.toFloat() / played
    fun sourceDelta(ms: Long) = ms * source / played
    fun timelineDelta(ms: Long) = ms * played / source
    fun duration(ms: Long) = (ms * played + source - 1) / source
}

/** Half-open source interval. A freeze points to one source millisecond, never a stored picture. */
data class Span(val media: VideoInfo, val fromMs: Long = 0, val untilMs: Long = media.durationMs,
                val framing: Framing = Framing(), val speed: Speed = Speed.NORMAL, val holdMs: Long = 0,
                val reversed: Boolean = false) {
    val frozen get() = holdMs != 0L
    val hasAudio get() = !frozen && media.hasAudio
    val sourceLengthMs get() = untilMs - fromMs

    init {
        require(fromMs >= 0 && fromMs < untilMs && untilMs <= media.durationMs)
        if (reversed) require(canReverse())
        if (frozen) require(holdMs in MIN_HOLD..MAX_HOLD && speed == Speed.NORMAL && sourceLengthMs == 1L && media.canFreeze())
    }

    val lengthMs = if (frozen) holdMs else speed.duration(sourceLengthMs)
    internal val playedUs get() = if (frozen) holdMs * 1000 else speed.timelineDelta(sourceLengthMs * 1000)

    /** ExoPlayer positions are relative to the clipped source, or to the image's own display time. */
    fun playerMs(localMs: Long): Long {
        val offset = localMs.coerceIn(0L, lengthMs)
        return if (frozen) offset else speed.sourceDelta(offset).coerceAtMost(sourceLengthMs)
    }

    fun timelineMs(playerMs: Long): Long = when {
        frozen -> playerMs.coerceIn(0L, lengthMs)
        playerMs >= sourceLengthMs -> lengthMs
        else -> speed.timelineDelta(playerMs.coerceAtLeast(0L))
    }

    fun canReverse() = !frozen && sourceLengthMs <= MAX_REVERSE_MS && media.width >= 16 && media.height >= 16 &&
        media.width % 2 == 0 && media.height % 2 == 0 && media.width.toLong() * media.height <= MAX_STILL_PIXELS

    // Source boundaries stay ascending on disk. The left edge in played time can be the high boundary.
    val startSource get() = if (reversed) untilMs else fromMs
    val endSource get() = if (reversed) fromMs else untilMs
    val direction get() = if (reversed) -1 else 1
    fun boundaryMs(localMs: Long) = if (frozen) fromMs else startSource + direction * playerMs(localMs)
    fun frameMs(localMs: Long) = (boundaryMs(localMs) - if (reversed) 1 else 0).coerceIn(fromMs, untilMs - 1)
    fun withStart(at: Long) = if (reversed) copy(untilMs = at) else copy(fromMs = at)
    fun withEnd(at: Long) = if (reversed) copy(fromMs = at) else copy(untilMs = at)

    fun splitAt(ms: Long): Pair<Span, Span> {
        require(ms in 1 until lengthMs)
        if (frozen) return copy(holdMs = ms) to copy(holdMs = holdMs - ms)
        val point = boundaryMs(ms)
        return withEnd(point) to withStart(point)
    }

    fun merge(next: Span): Span? {
        if (media != next.media || framing != next.framing || speed != next.speed || reversed != next.reversed) return null
        if (frozen || next.frozen) return if (frozen && next.frozen && fromMs == next.fromMs && holdMs + next.holdMs <= MAX_HOLD)
            copy(holdMs = holdMs + next.holdMs) else null
        if (endSource != next.startSource || reversed && sourceLengthMs + next.sourceLengthMs > MAX_REVERSE_MS) return null
        // Two independently rounded odd-length 2× pieces must not lose a millisecond on join.
        return withEnd(next.endSource).takeIf { it.lengthMs == lengthMs + next.lengthMs }
    }

    companion object {
        const val MIN_HOLD = 100L
        const val MAX_HOLD = 30_000L
        const val MAX_REVERSE_MS = 30_000L
    }
}

internal fun roundedMs(us: Long) = us / 1000 + if (us % 1000 >= 500) 1 else 0

/** Bound a decoded 4-byte SDR still to 8,294,400 bytes before requesting it from Android. */
internal const val MAX_STILL_PIXELS = 1920L * 1080
fun VideoInfo.canFreeze() = width.toLong() * height <= MAX_STILL_PIXELS

/** Select in presentation order, even when decoded samples arrive out of order. Never snap across a trim. */
internal fun Span.freezeSampleMs(requestMs: Long, timesUs: Sequence<Long>): Long? {
    require(requestMs in fromMs until untilMs)
    // Reverse frameMs is the millisecond immediately before the exclusive boundary.
    // A sample beginning within that millisecond (e.g. 41,667 us) is already on screen.
    val target = requestMs * 1000 + if (reversed) 999 else 0
    var selected: Long? = null
    for (time in timesUs) {
        if (time < fromMs * 1000 || time >= untilMs * 1000) continue
        val old = selected
        // In reverse a sample remains visible up to the next presentation timestamp.
        if (reversed) {
            if (old == null || time <= target && (old > target || time > old) || old > target && time < old) selected = time
        } else if (old == null || abs(time - target) < abs(old - target) ||
            (abs(time - target) == abs(old - target) && time < old)) selected = time
        if (time == target) break
    }
    return selected?.div(1000)
}

internal fun Clip.replacePiece(index: Int, span: Span): Clip = if (spans[index] == span) this else
    Clip(spans.toMutableList().apply { this[index] = span })

/** Select the changed piece even on Redo after reopening a project. The delta contains both clocks. */
internal fun Change.timeAnchor(previousMs: Long, next: Timeline, undo: Boolean): Long? {
    if (action == TRANSITION_ACTION) {
        val half = (next.fittedTransition(from)?.durationMs ?: 0L) / 2
        return maxOf(next.startMs(from), next.startMs(from + 1) - half - 500)
    }
    if (action != "timeline.speed" && action != "timeline.freeze" && action != "timeline.reverse") return null
    val original = before.singleOrNull() ?: return null
    if (from != to || from !in next.clips.indices) return null
    val start = next.startMs(from)
    if (action == "timeline.freeze" && after.size > 1) {
        // Insertion creates [optional prefix, still, optional suffix]. Undo selects the moving cut.
        val inserted = if (after.size == 2 && after.first().spans.singleOrNull()?.frozen == true) 0 else 1
        if (after[inserted].spans.singleOrNull()?.frozen != true) return null
        return (start + after.take(inserted).sumOf { it.lengthMs }).coerceAtMost(next.durationMs)
    }
    val changed = after.singleOrNull() ?: return null
    if (original.spans.size != changed.spans.size) return null
    val piece = original.spans.indices.firstOrNull { original.spans[it] != changed.spans[it] } ?: return null
    val old = if (undo) changed.spans[piece] else original.spans[piece]
    val new = if (undo) original.spans[piece] else changed.spans[piece]
    val anchor = start + original.spans.take(piece).sumOf { it.lengthMs }
    val local = previousMs - anchor
    val offset = if (action == "timeline.speed" && local in 0..old.lengthMs) new.timelineMs(old.playerMs(local)) else 0L
    return (anchor + offset).coerceAtMost(next.durationMs)
}

/** Insert a separately editable still without consuming moving footage or repeating its audio. */
internal fun Clip.freeze(action: EditorAction.FreezeFrame): List<Clip> {
    require(action.piece in spans.indices)
    val piece = spans[action.piece]
    require(action.localMs in 0..piece.lengthMs && action.frameMs in piece.fromMs until piece.untilMs)
    if (piece.frozen) return listOf(replacePiece(action.piece, piece.copy(holdMs = action.durationMs)))
    // Keep the chosen frame independent from the exact point where moving footage resumes.
    val at = action.frameMs
    val cut = piece.boundaryMs(action.localMs)
    val left = spans.take(action.piece) + listOfNotNull(if (cut != piece.startSource) piece.withEnd(cut) else null)
    val right = listOfNotNull(if (cut != piece.endSource) piece.withStart(cut) else null) + spans.drop(action.piece + 1)
    return buildList {
        if (left.isNotEmpty()) add(Clip(left))
        add(Clip(listOf(Span(piece.media, at, at + 1, piece.framing, holdMs = action.durationMs))))
        if (right.isNotEmpty()) add(Clip(right))
    }
}

internal fun DataOutputStream.writePiece(span: Span) {
    writeLong(span.fromMs); writeLong(span.untilMs); writeFraming(span.framing)
    writeUTF(span.speed.name); writeLong(span.holdMs); writeBoolean(span.reversed)
}

internal fun DataInputStream.readPiece(media: VideoInfo, version: Int) = Span(media, readLong(), readLong(),
    if (version >= 2) readFraming() else Framing(),
    if (version >= 3) Speed.valueOf(readUTF()) else Speed.NORMAL, if (version >= 3) readLong() else 0L,
    version >= 4 && readUnsignedByte().also { require(it <= 1) } == 1)
