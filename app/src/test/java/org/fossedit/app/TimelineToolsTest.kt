// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.Clip
import org.fossedit.app.domain.Project
import org.fossedit.app.domain.ProjectStore
import org.fossedit.app.domain.Span
import org.fossedit.app.domain.editWindow
import org.fossedit.app.domain.snap
import org.fossedit.app.domain.timeAt
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TimelineToolsTest {
    @get:Rule val temp = TemporaryFolder()
    private val a = source(1)
    private val b = source(2, 2500)
    private val left = Clip(listOf(Span(a, 1000, 3000)))
    private val right = Clip(listOf(Span(b, 200, 1000)))
    private val project = Project("Roll", clips = listOf(left, right))

    @Test fun rollingRespectsSourceHandlesAndNeverCollapsesASpan() {
        val cut = project.timeline.junction(0)
        assertEquals(-200L..799L, cut.range)
        for (shift in listOf(-200L, -7L, 0L, 1L, 799L)) {
            val next = project.edit(EditorAction.Roll(left.id, right.id, shift))
            assertEquals(project.timeline.durationMs, next.timeline.durationMs)
            assertEquals(listOf(Span(a, 1000, 3000 + shift), Span(b, 200 + shift, 1000)), next.timeline.spans)
            if (shift == 0L) assertSame(project, next) else {
                assertEquals(1, next.cursor)
                assertEquals(project.clips, next.edit(EditorAction.Undo).clips)
            }
        }
        assertThrows(IllegalArgumentException::class.java) { cut.shift(-201) }
        assertThrows(IllegalArgumentException::class.java) { cut.shift(800) }
        assertThrows(IllegalArgumentException::class.java) { project.edit(EditorAction.Roll(left.id, left.id, 100)) }
        assertFalse(Project("Locked").append(a).append(b).timeline.junction(0).movable)
    }

    @Test fun groupedRollTouchesOnlyTheTwoAdjoiningSourceRanges() {
        val start = Clip(listOf(Span(b, 0, 500)))
        val end = Clip(listOf(Span(a, 3000, 4000)))
        val group = Project("G", clips = listOf(start.join(left), right.join(end)))
        val moved = group.timeline.junction(0).shift(600)
        assertEquals(listOf(start.first, Span(a, 1000, 3600), Span(b, 800, 1000), end.first), moved.flatMap { it.spans })
    }

    @Test fun duplicateAndRollSurviveReopenAsIndependentReversibleSteps() {
        val store = ProjectStore(temp.root)
        store.commit(null, project)
        val copied = project.edit(EditorAction.Duplicate(left.id))
        assertEquals(listOf(left.first, left.first, right.first), copied.timeline.spans)
        assertNotEquals(left.id, copied.clips[1].id)
        store.commit(project, copied)
        val rolled = copied.edit(EditorAction.Roll(copied.clips[1].id, right.id, 150))
        store.commit(copied, rolled)
        assertEquals(left, rolled.clips.first())
        val prior = store.open(project.id).edit(EditorAction.Undo).edit(EditorAction.Undo)
        assertEquals(project.clips, prior.clips)
        assertEquals(rolled.clips, prior.edit(EditorAction.Redo).edit(EditorAction.Redo).clips)
    }

    @Test fun preciseWindowRetainsBoundariesAndSnapCanBeDisabled() {
        assertEquals(0L..1000L, editWindow(0L..16000, 0, 16))
        assertEquals(15000L..16000L, editWindow(0L..16000, 15999, 16))
        assertEquals(-25L..25L, editWindow(-80L..120, 0, 4))
        assertEquals(0L..1L, editWindow(0L..1, 0, 16))
        assertEquals(80, timeAt(-20L..180, 0.5f))
        assertEquals(2000L, project.timeline.snapSeek(1975, 25))
        assertEquals(1975L, project.timeline.snapSeek(1975, 0))
        assertEquals(1974L, project.timeline.snapSeek(1974, 25))
        assertEquals(100L, project.timeline.junction(0).snapShift(105, 2100, 10))
        assertEquals(0L, project.timeline.junction(0).snapShift(-5, 2100, 10))
        val marks = project.timeline.sourceMarks(left, Edge.END, 540)
        assertEquals(1540L, snap(1550, 20, marks))
        assertFalse(200L in marks)
    }
}
