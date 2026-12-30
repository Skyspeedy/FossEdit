// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.util.UUID
import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.model.VideoInfo

internal fun newId(): String = UUID.randomUUID().toString()
internal fun validId(value: String) = value.length == 36 && runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

/** All source and timeline ranges are half-open millisecond intervals. */
data class Span(val media: VideoInfo, val fromMs: Long = 0, val untilMs: Long = media.durationMs) {
    init { require(fromMs >= 0 && fromMs < untilMs && untilMs <= media.durationMs) }
    val lengthMs get() = untilMs - fromMs
}

/** A join groups spans without filling gaps, modifying source files or baking in an export. */
data class Clip(val spans: List<Span>, val id: String = newId()) {
    init { require(validId(id) && spans.isNotEmpty()) }
    val lengthMs = spans.fold(0L) { sum, span -> Math.addExact(sum, span.lengthMs) }
    val first get() = spans.first()
    val last get() = spans.last()

    fun range(edge: Edge): LongRange = when (edge) {
        Edge.START -> 0L until first.untilMs
        Edge.END -> (last.fromMs + 1)..last.media.durationMs
    }

    fun trim(edge: Edge, sourceMs: Long): Clip {
        require(sourceMs in range(edge))
        val pieces = spans.toMutableList()
        when (edge) {
            Edge.START -> pieces[0] = first.copy(fromMs = sourceMs)
            Edge.END -> pieces[pieces.lastIndex] = last.copy(untilMs = sourceMs)
        }
        return if (pieces == spans) this else Clip(pieces)
    }

    fun split(offsetMs: Long): List<Clip> {
        require(offsetMs in 1 until lengthMs)
        var remaining = offsetMs
        for ((i, span) in spans.withIndex()) {
            if (remaining == span.lengthMs) return listOf(Clip(spans.take(i + 1)), Clip(spans.drop(i + 1)))
            if (remaining < span.lengthMs) {
                val point = span.fromMs + remaining
                return listOf(Clip(spans.take(i) + span.copy(untilMs = point)),
                    Clip(listOf(span.copy(fromMs = point)) + spans.drop(i + 1)))
            }
            remaining -= span.lengthMs
        }
        error("Invalid split")
    }

    fun join(next: Clip): Clip {
        // Rejoin an exact split as one trimmable piece. Never restore a deleted gap.
        val pieces = if (last.media == next.first.media && last.untilMs == next.first.fromMs) {
            spans.dropLast(1) + last.copy(untilMs = next.first.untilMs) + next.spans.drop(1)
        } else spans + next.spans
        return Clip(pieces)
    }
}

data class PlayPosition(val index: Int, val localMs: Long)

/** Sole ordered cut list shared by the player and exporter. No preview-only substitutions. */
class Timeline(val clips: List<Clip>) {
    val spans = clips.flatMap { it.spans }
    val durationMs = spans.fold(0L) { sum, span -> Math.addExact(sum, span.lengthMs) }
    val hasAudio = spans.any { it.media.hasAudio }
    private val originals = spans.groupBy { it.media.source }
    val sources get() = originals.keys
    private val spanStarts = spans.runningFold(0L) { t, s -> t + s.lengthMs }
    private val clipStarts = clips.runningFold(0L) { t, c -> t + c.lengthMs }

    init {
        require(durationMs <= Long.MAX_VALUE / 1000 && spans.size <= MAX_SPANS)
        require(clips.distinctBy { it.id }.size == clips.size)
    }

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
            if (here?.media?.source == span.media.source) add(here.fromMs + playhead.localMs)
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
    val id: String = newId(),
) {
    init { require(validId(id) && from >= 0 && to >= 0 && before.size <= 2 && after.size <= 2) }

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
) {
    init {
        require(validId(id) && revision >= 0 && title.isNotBlank() && title.length <= 80)
        require(limit in 1..MAX_HISTORY && history.size <= limit && cursor in 0..history.size)
    }
    val timeline = Timeline(clips)
    val canUndo get() = cursor > 0
    val canRedo get() = cursor < history.size
    val entry get() = ProjectEntry(id, title)

    fun allClips() = (clips.asSequence() + history.asSequence().flatMap { it.before + it.after }).distinctBy { it.id }

    fun append(media: VideoInfo): Project = record(Change(EditorAction.ImportVideo(media.source).name,
        clips.size, clips.size, emptyList(), listOf(Clip(listOf(Span(media))))))

    fun edit(action: EditorAction.Edit): Project = when (action) {
        EditorAction.Undo -> {
            require(canUndo)
            copy(revision = revision + 1, clips = history[cursor - 1].applyTo(clips, false), cursor = cursor - 1)
        }
        EditorAction.Redo -> {
            require(canRedo)
            copy(revision = revision + 1, clips = history[cursor].applyTo(clips, true), cursor = cursor + 1)
        }
        EditorAction.ClearHistory -> copy(revision = revision + 1, history = emptyList(), cursor = 0)
        is EditorAction.LimitHistory -> {
            require(action.count in 1..MAX_HISTORY)
            // Keep changes closest to the cursor, retaining applicable undo ahead of distant redo.
            val start = (cursor - action.count).coerceAtLeast(0)
            copy(revision = revision + 1, history = history.drop(start).take(action.count),
                cursor = cursor - start, limit = action.count)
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

    private fun record(change: Change): Project {
        val journal = (history.take(cursor) + change).takeLast(limit)
        return copy(revision = revision + 1, clips = change.applyTo(clips, true), history = journal, cursor = journal.size)
    }

    companion object {
        const val DEFAULT_LIMIT = 50
        const val MAX_HISTORY = 200
    }
}
