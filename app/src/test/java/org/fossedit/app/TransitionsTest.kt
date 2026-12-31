// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TransitionsTest {
    @get:Rule val temp = TemporaryFolder()
    private val source = source(1, 8000).copy(rotation = 0)
    private val left = Clip(listOf(Span(source, 0, 4000)))
    private val right = Clip(listOf(Span(source, 4000, 8000)))
    private val split = Project("Chart", clips = listOf(left, right))
    private val black = Transition(Dip.BLACK, 2000)
    private val white = Transition(Dip.WHITE, 1000)
    private fun Project.set(i: Int, value: Transition?) = edit(EditorAction.SetTransition(clips[i].id, clips[i + 1].id, value))
    private val faded = split.set(0, black)

    @Test fun aDipChangesNeitherCutNorClockAndEditsOnlyTheRequestedJunction() {
        assertSame(split, split.set(0, null))
        assertSame(faded, faded.set(0, black))
        assertEquals("timeline.transition", faded.history.single().action)
        assertEquals(2500L, faded.history.single().timeAnchor(8000, faded.timeline, false))
        assertEquals(3500L, faded.history.single().timeAnchor(0, split.timeline, true))
        assertTrue(faded.timeline.framed)
        assertEquals(split.clips, faded.clips)
        assertEquals(split.timeline.durationMs, faded.timeline.durationMs)
        assertTrue(faded.timeline.hasAudio)
        val changed = faded.set(0, white)
        val removed = changed.set(0, null)
        assertFalse(removed.timeline.framed)
        assertEquals(mapOf(0 to white), removed.edit(EditorAction.Undo).transitions)
        assertEquals(faded.transitions, changed.edit(EditorAction.Undo).transitions)
        assertTrue(faded.edit(EditorAction.Undo).transitions.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { split.edit(EditorAction.SetTransition(left.id, left.id, black)) }
        assertThrows(IllegalArgumentException::class.java) { faded.edit(EditorAction.SetTransition(right.id, left.id, null)) }
        for (ms in listOf(0L, 100, 199, 301, 4100, Long.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { Transition(Dip.WHITE, ms) }
        }
    }

    @Test fun movingTheCutShortensThenSuspendsAndRestoresTheSameRequest() {
        fun Project.roll(by: Long) = edit(EditorAction.Roll(clips[0].id, clips[1].id, by))
        val short = faded.roll(3050)
        assertEquals(short.timeline.fittedTransition(0), black.fitted(left.last, right.first, 3050))
        assertEquals(8000L, short.timeline.durationMs)
        assertEquals(7050L, short.timeline.startMs(1))
        assertEquals(900L, short.timeline.fittedTransition(0)?.durationMs)
        val off = short.roll(800)
        assertEquals(faded.transitions, off.transitions)
        assertFalse(off.timeline.framed)
        assertNull(off.timeline.fittedTransition(0))
        assertTrue(off.timeline.curves.isEmpty())
        assertEquals(black, off.roll(-3850).timeline.fittedTransition(0))
        val undo = off.edit(EditorAction.Undo)
        assertEquals(short.timeline.fittedTransition(0), undo.timeline.fittedTransition(0))
        assertEquals(off.clips, undo.edit(EditorAction.Redo).clips)
        assertThrows(IllegalArgumentException::class.java) { off.roll(150) }
        assertTrue(off.set(0, null).transitions.isEmpty())
    }

    @Test fun adjacentDipsMeetWithoutOverlapEvenOnAHoldOrAnOddDoubleSpeedCut() {
        val odd = Span(source, 1000, 2999, speed = Speed.DOUBLE, reversed = true)
        assertEquals(999500L, odd.playedUs)
        val still = Span(source, 3000, 3001, holdMs = 1000)
        for (piece in listOf(odd, still)) {
            val project = Project("Middle", clips = listOf(left, Clip(listOf(piece)), right)).set(0, black).set(1, white)
            val side = if (piece.frozen) 500000L else 450000L
            val curves = project.timeline.curves
            assertEquals(3, curves.size)
            val incoming = curves.getValue(1)
            assertEquals(-1f, incoming.opacity(0))
            assertEquals(-.5f, incoming.opacity(side / 2))
            assertEquals(0f, incoming.opacity(side))
            assertEquals(0f, incoming.opacity(piece.playedUs / 2))
            assertEquals(.5f, incoming.opacity(piece.playedUs - side / 2))
            assertEquals(1f, incoming.opacity(piece.playedUs))
            assertEquals(-.5f, curves.getValue(0).opacity(left.lengthMs * 1000 - side / 2))
            assertEquals(.5f, curves.getValue(2).opacity(side / 2))
        }
    }

    @Test fun trimmedRendererSeekAndCompositionClockAgreeAtEverySpeed() {
        val curve = DipCurve(3000000, black, white)
        val compositionStart = 7899500L
        val export = DipClock(curve, compositionStart)
        val renderer = 1_000_000_000_000L
        for (speed in Speed.entries) for (trim in listOf(0L, 23000000L)) {
            // Start the player in the middle of the first dip or arrive from an earlier item.
            for (seek in listOf(500000L, -5000000L)) {
                val preview = export.forPlayer(renderer - trim - seek, -trim, -renderer, speed)
                for (played in 0L..3000000L step 12500L) {
                    val timestamp = speed.sourceDelta(played) - seek
                    if (timestamp >= 0) assertEquals(export.opacity(compositionStart + played), preview.opacity(timestamp))
                }
            }
        }
        assertEquals(-.75f, export.opacity(compositionStart + 250000))
        assertEquals(.75f, export.opacity(compositionStart + 2875000))
    }

    @Test fun trimsSpeedAndFreezeRefitOnlyThePiecesTouchingTheCut() {
        val trimmed = faded.edit(EditorAction.Trim(right.id, Edge.END, 5550))
        assertEquals(1500L, trimmed.timeline.fittedTransition(0)?.durationMs)
        val fast = trimmed.edit(EditorAction.SetSpeed(trimmed.clips[1].id, 0, Speed.DOUBLE))
        assertEquals(700L, fast.timeline.fittedTransition(0)?.durationMs)
        val slow = fast.edit(EditorAction.SetSpeed(fast.clips[1].id, 0, Speed.HALF))
        assertEquals(black, slow.timeline.fittedTransition(0))
        val held = faded.edit(EditorAction.FreezeFrame(left.id, 0, 3250, 1000, 3250))
        assertEquals(mapOf(2 to black), held.transitions)
        assertEquals(700L, held.timeline.fittedTransition(2)?.durationMs)
        val joined = held.edit(EditorAction.Join(held.clips[1].id))
        assertEquals(mapOf(1 to black), joined.transitions)
        assertEquals(700L, joined.timeline.fittedTransition(1)?.durationMs)
        assertEquals(setOf(2, 3), joined.timeline.curves.keys)
        val rejoin = joined.edit(EditorAction.Join(joined.clips[1].id))
        assertTrue(rejoin.transitions.isEmpty())
        assertEquals(joined.transitions, rejoin.edit(EditorAction.Undo).transitions)
    }

    @Test fun structuralEditsCarryTheFacingBordersAndNeverTransferEffectsToNewNeighbours() {
        val third = Clip(listOf(Span(source)))
        val marked = Project("Cuts", clips = listOf(left, right, third)).set(0, black).set(1, white)
        val splitAgain = marked.edit(EditorAction.Split(right.id, 1000))
        assertEquals(mapOf(0 to black, 2 to white), splitAgain.transitions)
        assertEquals(marked.transitions, splitAgain.edit(EditorAction.Join(splitAgain.clips[1].id)).transitions)
        val duplicate = marked.edit(EditorAction.Duplicate(left.id))
        assertEquals(mapOf(2 to white), duplicate.transitions)
        val deleted = marked.edit(EditorAction.Delete(right.id))
        assertTrue(deleted.transitions.isEmpty())
        assertEquals(marked.transitions, deleted.history.last().removedCuts)
        for (changed in listOf(splitAgain, duplicate, deleted)) {
            changed.validateHistory()
            val restored = changed.edit(EditorAction.Undo)
            assertEquals(marked.transitions, restored.transitions)
            assertEquals(changed.transitions, restored.edit(EditorAction.Redo).transitions)
        }
    }

    @Test fun movingOneClipLosesAtMostThreeJunctionsAndDoesNotJournalTheOthers() {
        val clips = List(12) { Clip(listOf(Span(source))) }
        val marks = (0 until clips.lastIndex).associateWith { Transition(Dip.WHITE, 200L + it * 100) }
        val marked = Project("Move", clips = clips, transitions = marks)
        val pairs = clips.zipWithNext().zip(marks.values).toMap()
        for (moving in clips) for (index in clips.indices) {
            val moved = marked.edit(EditorAction.Move(moving.id, index))
            if (marked === moved) continue
            val kept = moved.clips.zipWithNext().mapIndexedNotNull { i, pair -> pairs[pair]?.let { i to it } }.toMap()
            assertEquals(kept, moved.transitions)
            val change = moved.history.single()
            assertEquals(marks.size - kept.size, change.removedCuts.size)
            assertTrue(change.removedCuts.size <= 3 && change.addedCuts.isEmpty())
            assertEquals(marks, moved.edit(EditorAction.Undo).transitions)
        }
    }

    @Test fun persistentUndoAndRedoRelinkAndOptionalBackupKeepTheRightCut() {
        val store = ProjectStore(temp.root)
        val changed = faded.set(0, white).edit(EditorAction.Delete(right.id))
        store.commit(null, changed)
        val undo = store.open(changed.id).edit(EditorAction.Undo)
        store.commit(changed, undo)
        val saved = store.open(changed.id)
        assertEquals(undo, saved)
        assertTrue(saved.edit(EditorAction.Redo).transitions.isEmpty())
        assertEquals(faded.transitions, saved.edit(EditorAction.Undo).transitions)
        for (include in listOf(false, true)) {
            val data = ByteArrayOutputStream()
            ProjectBackup.write(saved, BackupOptions(false, include), data, {}, { error("media") }) { _, _ -> }
            assertFalse(data.toString("ISO-8859-1").contains(source.source.value))
            val restored = ProjectBackup.read(data.toByteArray().inputStream(), {}, { _, _, _ -> error("media") })
            val relinked = restored.relink(restored.timeline.sources.single(), source)
            relinked.validateHistory()
            assertEquals(white, relinked.timeline.fittedTransition(0))
            assertEquals(include, relinked.canUndo)
            assertEquals(include, relinked.canRedo)
            if (include) {
                assertEquals(faded.transitions, relinked.edit(EditorAction.Undo).transitions)
                assertEquals(changed.transitions, relinked.edit(EditorAction.Redo).transitions)
            }
        }
        val recovery = RecoveryCopy(source, source.copy(source = source(2).source, width = 640, height = 360),
            RecoveryQuality.LOW, "a".repeat(64), "b".repeat(64))
        val playback = saved.timeline.withRecovery(listOf(recovery))
        assertEquals(white, playback.fittedTransition(0))
        assertEquals(1f, playback.curves.getValue(1).opacity(0))
        assertEquals(640, playback.canvas.width)
    }

    @Test fun clippingHistoryDoesNotEraseLiveTransitionsOrPoisonANewBranch() {
        val limited = faded.set(0, white).edit(EditorAction.LimitHistory(1))
        val undo = limited.edit(EditorAction.Undo)
        assertEquals(faded.transitions, undo.transitions)
        assertFalse(undo.canUndo)
        val branch = undo.edit(EditorAction.Roll(left.id, right.id, 3000))
        assertFalse(branch.canRedo)
        assertEquals(1000L, branch.timeline.fittedTransition(0)?.durationMs)
        assertEquals(branch.transitions, branch.edit(EditorAction.ClearHistory).transitions)
    }

    @Test fun frozenV5BackupKeepsAnInactiveRequestAndRejectsConflictingRedoDespiteValidChecksum() {
        fun restore(previous: String): Project {
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out -> with(out) {
                writeBytes("FEBA"); writeInt(5); writeUTF("Cuts"); writeInt(10); writeInt(0)
                writeBoolean(false); writeBoolean(false); writeUTF("AUTO"); writeUTF("BLACK")
                writeInt(1); writeInt(0); writeUTF("WHITE"); writeInt(2000)
                writeInt(1); writeUTF("Synthetic"); writeLong(8000); writeInt(1280); writeInt(720)
                writeBoolean(true); writeInt(0); writeLong(-1)
                writeInt(2)
                repeat(2) { i ->
                    writeInt(1); writeInt(0); writeLong(if (i == 0) 0 else 100); writeLong(if (i == 0) 100 else 8000)
                    write(ByteArray(6)); writeUTF("NORMAL"); writeLong(0); writeByte(0)
                }
                writeInt(2); writeInt(0); writeInt(1)
                writeInt(1); writeUTF("timeline.transition"); writeInt(0); writeInt(0)
                repeat(2) { writeInt(2); writeInt(0); writeInt(1) }; writeBoolean(false)
                writeInt(1); writeInt(0); writeUTF(previous); writeInt(2000); writeInt(0)
                writeLong(CRC32().apply { update(bytes.toByteArray()) }.value)
            } }
            return ProjectBackup.read(bytes.toByteArray().inputStream(), {}, { _, _, _ -> error("media") })
        }
        val saved = restore("WHITE")
        assertTrue(saved.timeline.curves.isEmpty())
        assertEquals(Transition(Dip.WHITE, 2000), saved.transitions[0])
        assertTrue(saved.edit(EditorAction.Redo).transitions.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { restore("BLACK") }
    }

    @Test fun inconsistentOrOversizedRecordsFailBeforeHistoryCanBeUsed() {
        assertThrows(IllegalArgumentException::class.java) { faded.copy(transitions = mapOf(1 to black)) }
        assertThrows(IllegalArgumentException::class.java) { faded.copy(transitions = mapOf(0 to white)).validateHistory() }
        assertThrows(IllegalArgumentException::class.java) { faded.copy(transitions = emptyMap()).validateHistory() }
        assertThrows(IllegalArgumentException::class.java) { split.copy(history = faded.history, transitions = faded.transitions).validateHistory() }
        val removed = faded.edit(EditorAction.Delete(right.id))
        assertThrows(IllegalArgumentException::class.java) {
            removed.copy(history = listOf(removed.history.last().copy(removedCuts = mapOf(3 to black))), cursor = 1).validateHistory()
        }
        fun read(size: Int, i: Int = 0, type: String = "WHITE", ms: Int = 200): Map<Int, Transition> {
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.writeInt(size)
                repeat(2) { out.writeInt(i); out.writeUTF(type); out.writeInt(ms) }
            }
            return DataInputStream(bytes.toByteArray().inputStream()).readCuts(3)
        }
        assertThrows(IllegalArgumentException::class.java) { read(Int.MAX_VALUE) }
        assertThrows(IllegalArgumentException::class.java) { read(2) }
        assertThrows(IllegalArgumentException::class.java) { read(1, -1) }
        assertThrows(IllegalArgumentException::class.java) { read(1, type = "unknown") }
        assertThrows(IllegalArgumentException::class.java) { read(1, ms = 4001) }
    }
}
