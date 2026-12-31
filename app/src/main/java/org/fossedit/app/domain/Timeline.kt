// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.util.UUID
import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.model.VideoInfo

internal fun newId(): String = UUID.randomUUID().toString()
internal fun validId(value: String) = value.length == 36 && runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

/** A join groups spans without filling gaps, modifying source files or baking in an export. */
data class Clip(val spans: List<Span>, val id: String = newId()) {
    init { require(validId(id) && spans.isNotEmpty()) }
    val lengthMs = spans.fold(0L) { sum, span -> Math.addExact(sum, span.lengthMs) }
    internal val playedMs get() = roundedMs(spans.sumOf { it.playedUs })
    val first get() = spans.first()
    val last get() = spans.last()

    fun range(edge: Edge): LongRange = when (edge) {
        Edge.START -> when {
            first.frozen -> first.fromMs..first.fromMs
            first.reversed -> (first.fromMs + 1)..minOf(first.media.durationMs, first.fromMs + Span.MAX_REVERSE_MS)
            else -> 0L until first.untilMs
        }
        Edge.END -> when {
            last.frozen -> last.untilMs..last.untilMs
            last.reversed -> maxOf(0L, last.untilMs - Span.MAX_REVERSE_MS) until last.untilMs
            else -> (last.fromMs + 1)..last.media.durationMs
        }
    }

    fun trim(edge: Edge, sourceMs: Long): Clip {
        require(sourceMs in range(edge))
        val pieces = spans.toMutableList()
        when (edge) {
            Edge.START -> pieces[0] = first.withStart(sourceMs)
            Edge.END -> pieces[pieces.lastIndex] = last.withEnd(sourceMs)
        }
        return if (pieces == spans) this else Clip(pieces)
    }

    fun canSplit(offsetMs: Long): Boolean {
        if (offsetMs !in 1 until lengthMs) return false
        var at = offsetMs
        for (span in spans) {
            if (at == span.lengthMs) return true
            if (at < span.lengthMs) return if (span.frozen) at in Span.MIN_HOLD..(span.lengthMs - Span.MIN_HOLD)
                else span.playerMs(at) in 1 until span.sourceLengthMs
            at -= span.lengthMs
        }
        return false
    }

    fun split(offsetMs: Long): List<Clip> {
        require(offsetMs in 1 until lengthMs)
        var remaining = offsetMs
        for ((i, span) in spans.withIndex()) {
            if (remaining == span.lengthMs) return listOf(Clip(spans.take(i + 1)), Clip(spans.drop(i + 1)))
            if (remaining < span.lengthMs) {
                val (left, right) = span.splitAt(remaining)
                return listOf(Clip(spans.take(i) + left), Clip(listOf(right) + spans.drop(i + 1)))
            }
            remaining -= span.lengthMs
        }
        error("Invalid split")
    }

    fun join(next: Clip): Clip {
        // Rejoin an exact split as one trimmable piece. Never restore a deleted gap.
        val merged = last.merge(next.first)
        val pieces = if (merged != null) {
            spans.dropLast(1) + merged + next.spans.drop(1)
        } else spans + next.spans
        return Clip(pieces)
    }
}

data class PlayPosition(val index: Int, val localMs: Long)

/** Shared ordered cuts. Saved timelines reference originals; recovery is an explicit session projection. */
class Timeline(val clips: List<Clip>, val style: CanvasStyle = CanvasStyle(), val transitions: Map<Int, Transition> = emptyMap()) {
    init {
        // Check counts before flattening references from a restored project.
        require(clips.size <= MAX_SPANS && clips.sumOf { it.spans.size.toLong() } <= MAX_SPANS)
        require(clips.distinctBy { it.id }.size == clips.size)
        require(transitions.keys.all { it in 0 until clips.lastIndex })
    }
    val spans = clips.flatMap { it.spans }
    val canvas: Dimensions get() = style.aspect.size(spans.first())
    fun layout(span: Span) = FrameLayout(span.media.dimensions(), span.framing, canvas, style.background)
    val durationMs = spans.fold(0L) { sum, span -> Math.addExact(sum, span.lengthMs) }
    val hasAudio = spans.any { it.hasAudio }
    val hasStills = spans.any { it.frozen }
    val hasReverse = spans.any { it.reversed }
    val retimed = hasStills || hasReverse || spans.any { it.speed != Speed.NORMAL }
    private val originals = spans.groupBy { it.media.source }
    val sources get() = originals.keys
    private val spanStarts = spans.runningFold(0L) { t, s -> t + s.lengthMs }
    private val clipStarts = clips.runningFold(0L) { t, c -> t + c.lengthMs }

    init {
        require(durationMs <= Long.MAX_VALUE / 1000)
    }

    // Keep a distinct edit position even for a 1 ms source at 2x. Only round elapsed
    // time after summing exact piece durations, including half-millisecond boundaries.
    private val playedStartsUs = LongArray(spans.size + 1).apply {
        for (i in spans.indices) this[i + 1] = this[i] + spans[i].playedUs
    }
    internal val durationUs get() = playedStartsUs.last()
    internal val playedMs get() = roundedMs(durationUs)
    internal fun playedStartUs(piece: Int) = playedStartsUs[piece]
    internal fun playedPositionMs(editMs: Long): Long {
        if (editMs <= 0) return 0
        if (editMs >= durationMs) return playedMs
        val point = position(editMs)
        return roundedMs(playedStartUs(point.index)) + point.localMs
    }

    internal val curves = dipCurves()
    val framed = curves.isNotEmpty() || style != CanvasStyle() || spans.any { it.framing != Framing() }
    fun fittedTransition(index: Int) = transitions[index]?.fitted(clips[index].last, clips[index + 1].first)

    fun startMs(index: Int) = clipStarts[index]

    fun snapSeek(time: Long, tolerance: Long): Long {
        val raw = time.coerceIn(0, durationMs)
        val offset = clipStarts.binarySearch(raw)
        if (offset >= 0) return raw
        val right = -offset - 1
        return snap(raw, tolerance, listOf(clipStarts[right - 1], clipStarts[right]))
    }

    fun sourceMarks(clip: Clip, edge: Edge, atMs: Long): List<Long> {
        val span = if (edge == Edge.START) clip.first else clip.last
        val playhead = position(atMs)
        val here = spans.getOrNull(playhead.index)
        return buildList {
            if (here?.media?.source == span.media.source) add(here.boundaryMs(playhead.localMs))
            add(0L); add(span.media.durationMs)
            originals[span.media.source].orEmpty().forEach { add(it.fromMs); add(it.untilMs) }
        }
    }

    fun junction(leftIndex: Int): Junction {
        require(leftIndex in 0 until clips.lastIndex)
        return Junction(clips[leftIndex], clips[leftIndex + 1], startMs(leftIndex + 1))
    }

    fun matchesSource(media: VideoInfo) = originals[media.source]?.all { it.media.sameMedia(media) } == true

    fun unavailable(granted: Set<LocalContentUri>, inspected: Map<LocalContentUri, VideoInfo>): Set<LocalContentUri> =
        sources.filterTo(mutableSetOf()) { source ->
            val actual = inspected[source]
            source !in granted || actual == null || actual.source != source || !matchesSource(actual)
        }

    fun clipAt(timeMs: Long): Clip? = clips.getOrNull(locate(clipStarts, timeMs).index)

    fun position(timeMs: Long): PlayPosition = locate(spanStarts, timeMs)

    /** A handle inside the loaded span can seek its clipped item directly. End times are exclusive. */
    fun seekWithin(index: Int, source: LocalContentUri, sourceMs: Long): Long? {
        val span = spans.getOrNull(index) ?: return null
        if (span.frozen || span.media.source != source || sourceMs !in span.fromMs until span.untilMs) return null
        return if (span.reversed) span.untilMs - 1 - sourceMs else sourceMs - span.fromMs
    }

    fun globalMs(index: Int, localMs: Long): Long = if (index in spans.indices) {
        spanStarts[index] + localMs.coerceIn(0L, spans[index].lengthMs)
    } else 0L

    private fun locate(starts: List<Long>, time: Long): PlayPosition {
        if (starts.size == 1) return PlayPosition(-1, 0)
        val position = time.coerceIn(0, durationMs)
        val point = starts.binarySearch(position)
        val index = (if (point >= 0) point else -point - 2).coerceAtMost(starts.size - 2)
        return PlayPosition(index, position - starts[index])
    }

    companion object { const val MAX_SPANS = 4096 }
}

/** One splice, or one move. A move references the same clip at two different positions. */
data class Change(
    val action: String, val from: Int, val to: Int, val before: List<Clip>, val after: List<Clip>,
    val id: String = newId(), val canvas: CanvasChange? = null,
    val removedCuts: Map<Int, Transition> = emptyMap(), val addedCuts: Map<Int, Transition> = emptyMap(),
) {
    init {
        require(validId(id) && from in 0..Timeline.MAX_SPANS && to in 0..Timeline.MAX_SPANS && before.size <= 2 && after.size <= 3)
        validateCuts()
    }

    fun applyTo(clips: List<Clip>, forward: Boolean): List<Clip> {
        val start = if (forward) from else to
        val destination = if (forward) to else from
        val remove = if (forward) before else after
        val insert = if (forward) after else before
        val result = clips.toMutableList()
        require(start <= result.size - remove.size && result.subList(start, start + remove.size) == remove)
        repeat(remove.size) { result.removeAt(start) }
        require(destination <= result.size)
        result.addAll(destination, insert)
        return result
    }
}

data class ProjectEntry(val id: String, val title: String, val readable: Boolean = true)

data class Project(
    val title: String,
    val id: String = newId(),
    val revision: Long = 0,
    val clips: List<Clip> = emptyList(),
    val history: List<Change> = emptyList(),
    val cursor: Int = 0,
    val limit: Int = DEFAULT_LIMIT,
    val keepCopies: Boolean = false,
    val recovery: List<RecoveryCopy> = emptyList(),
    val style: CanvasStyle = CanvasStyle(),
    val transitions: Map<Int, Transition> = emptyMap(),
) {
    internal val protectionBySource = recovery.associateBy { it.original.source }

    init {
        require(validId(id) && revision >= 0 && title.isNotBlank() && title.length <= 80)
        require(limit in 1..MAX_HISTORY && history.size <= limit && cursor in 0..history.size)
        require(recovery.size <= Timeline.MAX_SPANS && protectionBySource.size == recovery.size &&
            recovery.distinctBy { it.stored.source }.size == recovery.size)
    }
    val timeline = Timeline(clips, style, transitions)
    val canUndo get() = cursor > 0
    val canRedo get() = cursor < history.size
    val entry get() = ProjectEntry(id, title)

    fun allClips() = (clips.asSequence() + history.asSequence().flatMap { it.before + it.after }).distinctBy { it.id }

    fun allMedia() = allClips().flatMap { it.spans.asSequence() }.map { it.media }.distinctBy { it.source }.toList()

    /** A link is shared by the live cut and both history branches. Replace immutable records together. */
    fun relink(old: LocalContentUri, replacement: VideoInfo, verifiedHash: String? = null): Project {
        val protected = recoveryFor(old)
        val referenced = allClips().flatMap { it.spans.asSequence() }.map { it.media }.filter { it.source == old }.toList() +
            listOfNotNull(protected?.original)
        require(referenced.isNotEmpty() && referenced.all { it.copy(source = replacement.source).sameMedia(replacement) })
        require(allMedia().none { it.source == replacement.source && !it.sameMedia(replacement) })
        if (protected != null) require(protected.sourceHash == verifiedHash)
        return mapMedia(mapOf(old to replacement)).copy(revision = revision + 1,
            recovery = recovery.map { if (it == protected) it.copy(original = replacement) else it })
    }

    fun mapMedia(replacements: Map<LocalContentUri, VideoInfo>): Project {
        val mapped = allClips().associate { clip ->
            val spans = clip.spans.map { span -> replacements[span.media.source]?.let { span.copy(media = it) } ?: span }
            clip.id to if (spans == clip.spans) clip else Clip(spans)
        }
        fun replace(list: List<Clip>) = list.map { mapped.getValue(it.id) }
        return copy(clips = replace(clips), history = history.map { change ->
            val before = replace(change.before)
            val after = replace(change.after)
            if (before == change.before && after == change.after) change
            else change.copy(id = newId(), before = before, after = after)
        })
    }

    fun validateHistory() {
        fun verify(branch: List<Change>, forward: Boolean) {
            var list = clips
            var cuts = transitions
            var canvas = style
            for (delta in branch) {
                list = delta.applyTo(list, forward)
                require(list.sumOf { it.spans.size } <= Timeline.MAX_SPANS && list.distinctBy { it.id }.size == list.size)
                require(list.fold(0L) { ms, clip -> Math.addExact(ms, clip.lengthMs) } <= Long.MAX_VALUE / 1000)
                canvas = delta.canvas?.apply(canvas, forward) ?: canvas
                cuts = delta.applyCuts(cuts, forward, list.size)
            }
        }
        verify(history.take(cursor).asReversed(), false)
        verify(history.drop(cursor), true)
    }

    fun append(media: VideoInfo): Project = record(Change(EditorAction.ImportVideo(media.source).name,
        clips.size, clips.size, emptyList(), listOf(Clip(listOf(Span(media))))))

    fun edit(action: EditorAction.Edit): Project = when (action) {
        EditorAction.Undo -> {
            require(canUndo)
            applyChange(history[cursor - 1], false, history, cursor - 1)
        }
        EditorAction.Redo -> {
            require(canRedo)
            applyChange(history[cursor], true, history, cursor + 1)
        }
        EditorAction.ClearHistory -> copy(revision = revision + 1, history = emptyList(), cursor = 0)
        is EditorAction.LimitHistory -> {
            require(action.count in 1..MAX_HISTORY)
            // Keep changes closest to the cursor, retaining applicable undo ahead of distant redo.
            val start = (cursor - action.count).coerceAtLeast(0)
            copy(revision = revision + 1, history = history.drop(start).take(action.count),
                cursor = cursor - start, limit = action.count)
        }
        is EditorAction.SetTransition -> {
            val i = index(action.leftId)
            require(i < clips.lastIndex && clips[i + 1].id == action.rightId)
            val previous = transitions[i]
            if (previous == action.transition) this else {
                val pair = listOf(clips[i], clips[i + 1])
                fun request(value: Transition?) = if (value == null) emptyMap() else mapOf(i to value)
                record(Change(action.name, i, i, pair, pair, removedCuts = request(previous), addedCuts = request(action.transition)))
            }
        }
        is EditorAction.SetReverse -> splice(action.id, action.name) { clip ->
            require(action.piece in clip.spans.indices)
            val span = clip.spans[action.piece]
            require(!span.frozen)
            listOf(clip.replacePiece(action.piece, span.copy(reversed = action.reversed)))
        }
        is EditorAction.SetSpeed -> splice(action.id, action.name) { clip ->
            require(action.piece in clip.spans.indices)
            val piece = clip.spans[action.piece]
            require(!piece.frozen)
            listOf(clip.replacePiece(action.piece, piece.copy(speed = action.speed)))
        }
        is EditorAction.FreezeFrame -> splice(action.id, action.name) { it.freeze(action) }
        is EditorAction.SetFraming -> {
            val i = index(action.id)
            val before = clips[i]
            require(action.piece in before.spans.indices)
            val piece = before.spans[action.piece]
            val after = before.replacePiece(action.piece, piece.copy(framing = action.framing))
            val canvas = if (style == action.canvas) null else CanvasChange(style, action.canvas)
            if (before === after && canvas == null) this else
                record(Change(action.name, i, i, listOf(before), listOf(after), canvas = canvas))
        }
        is EditorAction.Trim -> splice(action.id, action.name) { listOf(it.trim(action.edge, action.sourceMs)) }
        is EditorAction.Split -> splice(action.id, action.name) { it.split(action.offsetMs) }
        is EditorAction.Delete -> splice(action.id, action.name) { emptyList() }
        is EditorAction.Duplicate -> {
            val i = index(action.id) + 1
            record(Change(action.name, i, i, emptyList(), listOf(Clip(clips[i - 1].spans))))
        }
        is EditorAction.Roll -> {
            val i = index(action.leftId)
            val junction = timeline.junction(i)
            require(junction.right.id == action.rightId)
            if (action.shiftMs == 0L) this else record(Change(action.name, i, i,
                listOf(junction.left, junction.right), junction.shift(action.shiftMs)))
        }
        is EditorAction.Join -> {
            val i = index(action.id)
            require(i < clips.lastIndex)
            record(Change(action.name, i, i, clips.subList(i, i + 2).toList(),
                listOf(clips[i].join(clips[i + 1]))))
        }
        is EditorAction.Move -> {
            val i = index(action.id)
            require(action.to in clips.indices)
            val moving = listOf(clips[i])
            if (action.to == i) this else record(Change(action.name, i, action.to, moving, moving))
        }
    }

    fun index(clipId: String): Int = clips.indexOfFirst { it.id == clipId }.also { require(it >= 0) }

    private fun splice(clipId: String, name: String, replacement: (Clip) -> List<Clip>): Project {
        val i = index(clipId)
        val before = listOf(clips[i])
        val after = replacement(clips[i])
        return if (before == after) this else record(Change(name, i, i, before, after))
    }

    private fun record(edit: Change): Project {
        val change = edit.withLostCuts(transitions)
        val journal = (history.take(cursor) + change).takeLast(limit)
        return applyChange(change, true, journal, journal.size)
    }

    private fun applyChange(change: Change, forward: Boolean, journal: List<Change>, position: Int): Project {
        val result = change.applyTo(clips, forward)
        return copy(revision = revision + 1, clips = result, history = journal, cursor = position,
            style = change.canvas?.apply(style, forward) ?: style,
            transitions = change.applyCuts(transitions, forward, result.size))
    }

    companion object {
        const val DEFAULT_LIMIT = 50
        const val MAX_HISTORY = 200
    }
}
