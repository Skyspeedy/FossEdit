// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.Clip
import org.fossedit.app.domain.PlayPosition
import org.fossedit.app.domain.Project
import org.fossedit.app.domain.Span
import org.fossedit.app.model.VideoInfo
import org.junit.Assert.*
import org.junit.Test

internal fun source(number: Int, ms: Long = 5000, audio: Boolean = true) = VideoInfo(
    LocalContentUri("content://example.documents/document/$number"), "Example $number", ms,
    1920, 1080, audio, rotation = 90, sizeBytes = 1234567L,
)

class TimelineTest {
    private val a = source(1)
    private val b = source(2, 8000, audio = false)
    private val c = source(3, 2500)

    @Test fun trimRestoresOriginalBoundsAndRejectsInvertedOrEmptyIntervals() {
        val initial = Project("Cuts").append(a)
        val first = initial.clips.single()
        val shorter = initial.edit(EditorAction.Trim(first.id, Edge.START, 1250))
        val cut = shorter.edit(EditorAction.Trim(shorter.clips.single().id, Edge.END, 2250))
        val clip = cut.clips.single()
        assertEquals(1000L, cut.timeline.durationMs)
        assertEquals(Span(a), clip.trim(Edge.START, 0).trim(Edge.END, 5000).first)
        assertEquals(Span(a), first.first)
        assertSame(cut, cut.edit(EditorAction.Trim(clip.id, Edge.END, 2250)))
        for (time in listOf(-1L, 2250L, 3000L)) {
            assertThrows(IllegalArgumentException::class.java) { clip.trim(Edge.START, time) }
        }
        for (time in listOf(0L, 1250L, 5001L)) {
            assertThrows(IllegalArgumentException::class.java) { clip.trim(Edge.END, time) }
        }
        assertThrows(IllegalArgumentException::class.java) { cut.edit(EditorAction.Delete(first.id)) }
    }

    @Test fun exactSplitAndRejoinRestoreOneContinuousTrimmableSpan() {
        val clip = Clip(listOf(Span(a, 850, 4550)))
        val project = Project("A", clips = listOf(clip))
        val halves = project.edit(EditorAction.Split(clip.id, 1700))
        assertEquals(listOf(Span(a, 850, 2550), Span(a, 2550, 4550)), halves.timeline.spans)
        val joined = halves.edit(EditorAction.Join(halves.clips.first().id))
        assertEquals(clip.spans, joined.clips.single().spans)
        assertEquals(halves.clips, joined.edit(EditorAction.Undo).clips)
        assertThrows(IllegalArgumentException::class.java) { clip.split(0) }
        assertThrows(IllegalArgumentException::class.java) { clip.split(3700) }
        assertThrows(IllegalArgumentException::class.java) { project.edit(EditorAction.Join(clip.id)) }
    }

    @Test fun joinDoesNotRevealACutGapAndSplitWorksAtAndInsideAJoinedPiece() {
        val left = Clip(listOf(Span(a, 0, 800)))
        val right = Clip(listOf(Span(a, 2000, 4000)))
        val group = left.join(right).join(Clip(listOf(Span(b, 200, 1200))))
        assertEquals(3800L, group.lengthMs)
        assertEquals(listOf(left.first, right.first, Span(b, 200, 1200)), group.spans)
        assertEquals(listOf(800L, 3000L), group.split(800).map { it.lengthMs })
        val halves = group.split(3300)
        assertEquals(Span(b, 200, 700), halves.first().last)
        assertEquals(Span(b, 700, 1200), halves.last().first)
        assertEquals(3500L, group.trim(Edge.END, 900).lengthMs)
    }

    @Test fun playerTimeAndClipSelectionFollowTheFlattenedExportEvenAtCuts() {
        val group = Clip(listOf(Span(a, 500, 1000), Span(b, 1000, 1500)))
        val last = Clip(listOf(Span(c, 1100, 1500)))
        val timeline = Project("AB", clips = listOf(group, last)).timeline
        assertEquals(listOf(a, b, c), timeline.spans.map { it.media })
        assertTrue(timeline.hasAudio)
        assertFalse(Project("Silent").append(b).timeline.hasAudio)
        assertEquals(1400L, timeline.durationMs)
        assertEquals(PlayPosition(1, 0), timeline.position(500))
        assertEquals(group, timeline.clipAt(500))
        assertEquals(last, timeline.clipAt(1000))
        assertEquals(PlayPosition(2, 400), timeline.position(2000))
        for (time in 0L..timeline.durationMs) {
            val position = timeline.position(time)
            assertEquals(time, timeline.globalMs(position.index, position.localMs))
        }
        assertEquals(1080, a.displayWidth)
        assertEquals(1920, a.displayHeight)
    }

    @Test fun movesAndDeletionUndoInBothDirectionsAndBranchingDropsOnlyRedo() {
        val initial = Project("Order").append(a).append(b).append(c)
        val head = initial.clips.first().id
        val moved = initial.edit(EditorAction.Move(head, 2))
        assertEquals(listOf(b, c, a), moved.timeline.spans.map { it.media })
        assertEquals(initial.clips, moved.edit(EditorAction.Move(head, 0)).clips)
        assertSame(moved, moved.edit(EditorAction.Move(head, 2)))
        val deleted = moved.edit(EditorAction.Delete(head))
        assertEquals(moved.clips, deleted.edit(EditorAction.Undo).clips)
        val undone = deleted.edit(EditorAction.Undo).edit(EditorAction.Undo)
        assertEquals(initial.clips, undone.clips)
        assertEquals(deleted.clips, undone.edit(EditorAction.Redo).edit(EditorAction.Redo).clips)
        val branched = undone.edit(EditorAction.Delete(head))
        assertFalse(branched.canRedo)
        assertEquals(initial.clips, branched.edit(EditorAction.Undo).clips)
        assertThrows(IllegalArgumentException::class.java) { initial.edit(EditorAction.Move(head, 3)) }
    }

    @Test fun emptyTimelineCanStillRedoTheFirstImport() {
        val initial = Project("Empty").append(a)
        val undone = initial.edit(EditorAction.Undo)
        assertNull(undone.timeline.clipAt(0))
        assertEquals(-1, undone.timeline.position(0).index)
        assertFalse(undone.canUndo)
        assertEquals(initial.clips, undone.edit(EditorAction.Redo).clips)
    }

    @Test fun historyBoundMaintainsAnApplicableWindowAcrossUndoAndRedo() {
        val all = Project("Limit").append(a).append(b).append(c)
        val mid = all.edit(EditorAction.Undo).edit(EditorAction.Undo).edit(EditorAction.LimitHistory(2))
        assertEquals(1, mid.cursor)
        assertTrue(mid.edit(EditorAction.Undo).clips.isEmpty())
        assertEquals(listOf(a, b), mid.edit(EditorAction.Redo).timeline.spans.map { it.media })
        val limited = all.edit(EditorAction.LimitHistory(2)).append(a)
        assertEquals(2, limited.history.size)
        val baseline = limited.edit(EditorAction.Undo).edit(EditorAction.Undo)
        assertFalse(baseline.canUndo)
        assertEquals(listOf(a, b), baseline.timeline.spans.map { it.media })
        assertThrows(IllegalArgumentException::class.java) { all.edit(EditorAction.LimitHistory(0)) }
    }

    @Test fun unavailableSourcesIncludeLostGrantsUnreadableAndChangedDocumentsButNotRenames() {
        val plan = Project("Links").append(a).append(b).append(a).timeline
        val grants = setOf(a.source, b.source)
        val inspected = mapOf(a.source to a.copy(displayName = "Renamed"), b.source to b)
        assertTrue(plan.unavailable(grants, inspected).isEmpty())
        assertEquals(setOf(a.source), plan.unavailable(setOf(b.source), inspected))
        assertEquals(setOf(b.source), plan.unavailable(grants, inspected - b.source))
        for (wrong in listOf(a.copy(durationMs = 5100), a.copy(sizeBytes = 123L), a.copy(rotation = 0),
            a.copy(hasAudio = false), a.copy(source = c.source))) {
            assertFalse(plan.matchesSource(wrong))
            assertEquals(setOf(a.source), plan.unavailable(grants, inspected + (a.source to wrong)))
        }
    }
}
