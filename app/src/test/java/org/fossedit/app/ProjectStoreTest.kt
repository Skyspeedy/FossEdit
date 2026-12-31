// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.Dip
import org.fossedit.app.domain.IncompatibleProject
import org.fossedit.app.domain.Project
import org.fossedit.app.domain.ProjectStore
import org.fossedit.app.domain.Span
import org.fossedit.app.domain.Transition
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val store get() = ProjectStore(temp.root)
    private val a = source(1)
    private val b = source(2, 4000, audio = false)

    @Test fun reopeningAfterEveryCommitRetainsCutsOrderUndoAndRedo() {
        var current = Project("Test فيلم 🎞")
        assertTrue(store.commit(null, current))
        fun save(next: Project) {
            assertTrue(store.commit(current, next))
            current = store.open(next.id)
            assertEquals(next, current)
        }
        save(current.append(a))
        save(current.append(b))
        save(current.edit(EditorAction.Trim(current.clips.first().id, Edge.START, 200)))
        save(current.edit(EditorAction.Split(current.clips.first().id, 800)))
        save(current.edit(EditorAction.Move(current.clips.last().id, 1)))
        save(current.edit(EditorAction.Join(current.clips.first().id)))
        val edited = current.clips
        assertEquals(listOf(Span(a, 200, 1000), Span(b), Span(a, 1000, 5000)), current.timeline.spans)
        save(current.edit(EditorAction.Delete(current.clips.first().id)))
        repeat(7) { save(current.edit(EditorAction.Undo)) }
        assertTrue(current.clips.isEmpty())
        repeat(6) { save(current.edit(EditorAction.Redo)) }
        assertEquals(edited, current.clips)
        save(current.copy(title = "Renamed", revision = current.revision + 1))
        assertTrue(current.canRedo)
        assertEquals("Renamed", store.list().single().title)
    }

    @Test fun failedWriteBeforeIndexSwitchPreservesBothHistoryBranches() {
        val saved = Project("Existing").append(a).append(b).edit(EditorAction.Undo)
        store.commit(null, saved)
        val interrupted = ProjectStore(temp.root) { throw IOException("simulated full volume") }
        val next = saved.edit(EditorAction.Split(saved.clips.single().id, 2500))
        assertThrows(IOException::class.java) { interrupted.commit(saved, next) }
        val restored = store.open(saved.id)
        assertEquals(saved, restored)
        assertEquals(2, restored.edit(EditorAction.Redo).clips.size)
        assertTrue(restored.edit(EditorAction.Undo).clips.isEmpty())
        val redone = restored.edit(EditorAction.Redo)
        store.commit(restored, redone)
        assertEquals(redone, store.open(saved.id))
        assertFalse(File(temp.root, saved.id).resolve("clip-${next.clips.first().id}").exists())
    }

    @Test fun postSwitchSyncFailureLeavesThePreviousRecordsAndReportsUnconfirmedDurability() {
        val initial = Project("Sync").append(a).edit(EditorAction.Undo)
        store.commit(null, initial)
        val priorFiles = File(temp.root, initial.id).list()!!.toSet()
        var calls = 0
        val unsynced = ProjectStore(temp.root) { if (++calls == 2) throw IOException() }
        val cleared = initial.edit(EditorAction.ClearHistory)
        assertFalse(unsynced.commit(initial, cleared))
        assertEquals(cleared, store.open(initial.id))
        assertTrue(File(temp.root, initial.id).list()!!.toSet().containsAll(priorFiles))
    }

    @Test fun staleEditorsCannotOverwriteANewerHistoryCursor() {
        val start = Project("One").append(a)
        store.commit(null, start)
        val other = store.open(start.id)
        val next = start.edit(EditorAction.Undo)
        store.commit(start, next)
        assertThrows(IOException::class.java) { store.commit(other, other.append(b)) }
        assertEquals(next, store.open(start.id))
    }

    @Test fun equalRevisionWithDifferentUndoBranchCannotOverwriteAProject() {
        val saved = Project("Same revision").append(a).append(b).edit(EditorAction.Undo)
        store.commit(null, saved)
        val stale = saved.copy(history = saved.history.take(saved.cursor))
        assertThrows(IOException::class.java) { store.commit(stale, stale.append(a)) }
        assertEquals(b, store.open(saved.id).edit(EditorAction.Redo).clips.last().first.media)
    }

    @Test fun cleanupLeavesUnrecognizedFutureRecordsAlone() {
        val initial = Project("Extensions").append(a)
        store.commit(null, initial)
        val reserved = File(temp.root, initial.id).resolve("clip-extensions")
        reserved.writeText("reserved")
        store.commit(initial, initial.edit(EditorAction.ClearHistory))
        assertEquals("reserved", reserved.readText())
    }

    @Test fun moveReferencesExistingRecordsAndClearPreservesOnlyLiveCuts() {
        val initial = Project("Order").append(a).append(b)
        store.commit(null, initial)
        val dir = File(temp.root, initial.id)
        val originalFiles = dir.list()!!.toSet()
        val next = initial.edit(EditorAction.Move(initial.clips.first().id, 1))
        store.commit(initial, next)
        assertEquals(setOf("delta-${next.history.last().id}"), dir.list()!!.toSet() - originalFiles)
        val deleted = next.edit(EditorAction.Delete(next.clips.first().id))
        store.commit(next, deleted)
        val cleared = deleted.edit(EditorAction.ClearHistory)
        store.commit(deleted, cleared)
        assertEquals(cleared, store.open(initial.id))
        assertEquals(setOf("project.index", "clip-${cleared.clips.single().id}"), dir.list()!!.toSet())
    }

    @Test fun sharedReadGrantsStayWhileAnyProjectHasAnUndoOrRedoReference() {
        val one = Project("One").append(a).edit(EditorAction.Undo)
        val second = Project("Two").append(a)
        val two = second.edit(EditorAction.Delete(second.clips.single().id))
        store.commit(null, one)
        store.commit(null, two)
        val both = setOf(a.source, b.source)
        assertEquals(setOf(b.source), store.unused(both))
        store.commit(two, two.edit(EditorAction.ClearHistory))
        assertEquals(setOf(b.source), store.unused(both))
        store.commit(one, one.edit(EditorAction.ClearHistory))
        assertEquals(both, store.unused(both))
    }

    @Test fun corruptIndexOrMissingDeltaCannotBeLoadedAsAnEmptyProject() {
        val valid = Project("Good").append(b)
        val damaged = Project("Bad").append(a)
        store.commit(null, valid)
        store.commit(null, damaged)
        val folder = File(temp.root, damaged.id)
        val delta = folder.resolve("delta-${damaged.history.single().id}")
        assertTrue(delta.delete())
        assertThrows(IOException::class.java) { store.open(damaged.id) }
        assertThrows(IOException::class.java) { store.commit(damaged, damaged.append(b)) }
        val head = folder.resolve("project.index")
        head.writeBytes(head.readBytes().dropLast(1).toByteArray())
        assertFalse(store.list().single { it.id == damaged.id }.readable)
        assertTrue(store.unused(setOf(a.source)).isEmpty())
        assertEquals(valid, store.open(valid.id))
    }

    @Test fun unknownFormatIsLeftIntactEvenIfAnOldEditorTriesToSave() {
        val old = Project("Older editor", id = projectId, revision = 2)
        fixture(99)
        val head = File(temp.root, projectId).resolve("project.index")
        val before = head.readBytes()
        assertThrows(IncompatibleProject::class.java) { store.open(projectId) }
        assertThrows(IncompatibleProject::class.java) { store.commit(old, old.append(a)) }
        assertArrayEquals(before, head.readBytes())
        assertTrue(store.unused(setOf(b.source)).isEmpty())
    }

    @Test fun v1IsReadWithoutMutationThenMigratedWithRedoIntact() {
        fixture(1)
        val head = File(temp.root, projectId).resolve("project.index")
        val before = head.readBytes()
        val old = store.open(projectId)
        assertArrayEquals(before, head.readBytes())
        assertEquals(50, old.limit)
        val resized = old.edit(EditorAction.LimitHistory(12))
        store.commit(old, resized)
        assertFalse(before.contentEquals(head.readBytes()))
        val reopened = store.open(projectId)
        assertEquals(12, reopened.limit)
        assertEquals(Span(a, 100, 4100), reopened.edit(EditorAction.Redo).clips.single().first)
    }

    @Test fun frozen2AIndexClipAndDeltaSurviveAnUpdateAndAnotherSave() {
        fixture(2)
        val old = store.open(projectId)
        assertEquals("Frozen 2A", old.title)
        assertEquals(20, old.limit)
        val next = old.edit(EditorAction.Redo)
        assertEquals(Span(a, 100, 4100), next.clips.single().first)
        store.commit(old, next)
        assertEquals(old.clips, store.open(projectId).edit(EditorAction.Undo).clips)
    }

    @Test fun oldProjectsStayLinkedAndNewCopyPreferenceSurvivesUndo() {
        fixture(2)
        val old = store.open(projectId)
        assertFalse(old.keepCopies)
        val next = old.copy(keepCopies = true, revision = old.revision + 1)
        store.commit(old, next)
        assertTrue(store.open(projectId).edit(EditorAction.Redo).keepCopies)
    }

    @Test fun frozenV3IndexLoadsWithPrivateMediaPreferenceAndExistingRedo() {
        fixture(3)
        val restored = store.open(projectId)
        assertTrue(restored.keepCopies)
        assertTrue(restored.canRedo)
        store.commit(restored, restored.edit(EditorAction.Redo))
        assertEquals(Span(a, 100, 4100), store.open(projectId).clips.single().first)
    }

    @Test fun frozenV4ProtectionAndRedoSurviveUpgradeAndSecondSave() {
        fixture(4)
        val restored = store.open(projectId)
        val record = restored.recovery.single()
        assertEquals(a, record.original)
        assertEquals("b".repeat(64), record.storedHash)
        assertEquals(640, record.stored.displayHeight)
        val next = restored.edit(EditorAction.Redo)
        store.commit(restored, next)
        val open = store.open(projectId)
        assertEquals(Span(a, 100, 4100), open.timeline.spans.single())
        store.commit(open, open.edit(EditorAction.Undo))
        assertEquals(record, store.open(projectId).recovery.single())
    }

    @Test fun frozenV5FrameAndCanvasChangeReplayWithAV1ClipOnTheOtherBranch() {
        fixture(5)
        val old = store.open(projectId)
        val redo = old.edit(EditorAction.Redo)
        assertEquals(Span(a, 100, 4100), old.clips.single().first)
        assertEquals(3, redo.clips.single().first.framing.turns)
        assertEquals(10, redo.clips.single().first.framing.left)
        assertTrue(redo.clips.single().first.framing.fill)
        assertEquals(1080, redo.timeline.canvas.width)
        assertEquals(1080, redo.timeline.canvas.height)
        assertEquals(0xffff00, redo.style.background.rgb)
        store.commit(old, redo)
        val open = store.open(projectId)
        assertEquals(old.style, open.edit(EditorAction.Undo).style)
        assertEquals(old.clips, open.edit(EditorAction.Undo).clips)
    }

    @Test fun frozenV6MixedRecordsCanRedoAThreeClipInsertionAndUndoAfterSaving() {
        fixture(6)
        val old = store.open(projectId)
        val redo = old.edit(EditorAction.Redo)
        assertEquals(listOf(1500L, 1200L, 2500L), redo.clips.map { it.lengthMs })
        assertFalse(redo.clips[1].first.hasAudio)
        assertEquals(1600L, redo.clips[1].first.frameMs(1150))
        store.commit(old, redo)
        val open = store.open(projectId)
        assertEquals(old.clips, open.edit(EditorAction.Undo).clips)
    }

    @Test fun frozenV7ReverseDeltaReusesTheForwardV1ClipAcrossSaves() {
        fixture(7)
        val old = store.open(projectId)
        val original = temp.root.resolve("$projectId/clip-$clipId")
        val bytes = original.readBytes()
        val reversed = old.edit(EditorAction.Redo)
        assertFalse(old.timeline.hasReverse)
        assertEquals(Span(a, 100, 4100, reversed = true), reversed.timeline.spans.single())
        store.commit(old, reversed)
        val reopened = store.open(projectId)
        assertEquals(reversed, reopened)
        store.commit(reopened, reopened.edit(EditorAction.Undo))
        assertEquals(old.clips, store.open(projectId).clips)
        assertArrayEquals(bytes, original.readBytes())
    }

    @Test fun frozenV8TransitionRedoRetainsBothOlderClipRecordsAndTheOriginalRequest() {
        fixture(8)
        val old = store.open(projectId)
        val folder = temp.root.resolve(projectId)
        val records = listOf(clipId, framedId).associate { "clip-$it" to folder.resolve("clip-$it").readBytes() }
        assertEquals(Transition(Dip.BLACK, 1000), old.timeline.fittedTransition(0))
        assertTrue(old.timeline.hasReverse)
        val redo = old.edit(EditorAction.Redo)
        assertEquals(Transition(Dip.WHITE, 2000), redo.timeline.fittedTransition(0))
        store.commit(old, redo)
        val opened = store.open(projectId)
        assertEquals(redo, opened)
        store.commit(opened, opened.edit(EditorAction.Undo))
        assertEquals(old.transitions, store.open(projectId).transitions)
        records.forEach { (name, bytes) -> assertArrayEquals(bytes, folder.resolve(name).readBytes()) }
    }

    @Test fun deleteRequiresAnExactKnownVersionAndDoesNotTouchOtherProjects() {
        val one = Project("One").append(a)
        val two = Project("Two").append(a)
        store.commit(null, one)
        store.commit(null, two)
        val three = one.append(b)
        store.commit(one, three)
        assertThrows(IOException::class.java) { store.remove(one) }
        val foreign = File(temp.root, one.id).resolve("future-data").apply { writeText("keep") }
        assertThrows(IncompatibleProject::class.java) { store.remove(three) }
        assertEquals("keep", foreign.readText())
        assertTrue(foreign.delete())
        assertTrue(store.remove(three))
        assertEquals(listOf(two.entry), store.list())
        assertEquals(setOf(b.source), store.unused(setOf(a.source, b.source)))
    }

    // Frozen layout independent of ProjectStore's writer. Keep these fixtures across upgrades.
    private val projectId = "00000000-0000-4000-8000-000000000001"
    private val clipId = "00000000-0000-4000-8000-000000000002"
    private val deltaId = "00000000-0000-4000-8000-000000000003"
    private val framedId = "00000000-0000-4000-8000-000000000004"

    private fun fixture(version: Int) {
        val dir = temp.newFolder(projectId)
        fun record(name: String, write: DataOutputStream.() -> Unit) {
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.write()
                out.writeLong(CRC32().apply { update(bytes.toByteArray()) }.value)
            }
            dir.resolve(name).writeBytes(bytes.toByteArray())
        }
        record("project.index") {
            writeBytes("FEIX"); writeInt(version); writeUTF("Frozen 2A"); writeLong(2); writeInt(0)
            if (version == 8) { writeInt(2); writeUTF(clipId); writeUTF(framedId) }
            else if (version in 5..7) { writeInt(1); writeUTF(clipId) } else writeInt(0)
            writeInt(1); writeUTF(deltaId)
            if (version != 1) writeInt(20)
            if (version == 3 || version == 4) writeBoolean(true)
            if (version in 5..8) { writeBoolean(false); writeInt(0); writeUTF("AUTO"); writeUTF("BLACK") }
            if (version == 8) { writeInt(1); writeInt(0); writeUTF("BLACK"); writeInt(1000) }
            if (version == 4) {
                writeInt(1)
                writeUTF("content://example.documents/document/1"); writeUTF("Example 1")
                writeLong(5000); writeInt(1920); writeInt(1080); writeBoolean(true); writeInt(90); writeLong(1234567)
                writeUTF("content://example.projectmedia/$projectId/$clipId"); writeUTF("Example 1")
                writeLong(4999); writeInt(360); writeInt(640); writeBoolean(true); writeInt(0); writeLong(98765)
                writeUTF("LOW"); writeUTF("a".repeat(64)); writeUTF("b".repeat(64))
            }
        }
        record("clip-$clipId") {
            writeBytes("FECL"); writeInt(1); writeInt(1)
            writeUTF("content://example.documents/document/1"); writeUTF("Example 1")
            writeLong(5000); writeInt(1920); writeInt(1080); writeBoolean(true); writeInt(90)
            writeLong(1234567); writeLong(100); writeLong(4100)
        }
        if (version == 7 || version == 8) {
            record("clip-$framedId") {
                writeBytes("FECL"); writeInt(4); writeInt(1)
                writeUTF("content://example.documents/document/1"); writeUTF("Example 1")
                writeLong(5000); writeInt(1920); writeInt(1080); writeBoolean(true); writeInt(90); writeLong(1234567)
                writeLong(100); writeLong(4100); write(ByteArray(6)); writeUTF("NORMAL"); writeLong(0); writeByte(1)
            }
            if (version == 8) record("delta-$deltaId") {
                writeBytes("FEDL"); writeInt(5); writeUTF("timeline.transition"); writeInt(0); writeInt(0)
                repeat(2) { writeInt(2); writeUTF(clipId); writeUTF(framedId) }; writeBoolean(false)
                writeInt(1); writeInt(0); writeUTF("BLACK"); writeInt(1000)
                writeInt(1); writeInt(0); writeUTF("WHITE"); writeInt(2000)
            } else record("delta-$deltaId") {
                writeBytes("FEDL"); writeInt(4); writeUTF("timeline.reverse"); writeInt(0); writeInt(0)
                writeInt(1); writeUTF(clipId); writeInt(1); writeUTF(framedId); writeBoolean(false)
            }
        } else if (version == 6) {
            val ids = (4..6).map { "00000000-0000-4000-8000-00000000000$it" }
            ids.forEachIndexed { i, key -> record("clip-$key") {
                writeBytes("FECL"); writeInt(3); writeInt(1)
                writeUTF("content://example.documents/document/1"); writeUTF("Example 1")
                writeLong(5000); writeInt(1920); writeInt(1080); writeBoolean(true); writeInt(90); writeLong(1234567)
                writeLong(if (i == 0) 100 else 1600); writeLong(listOf(1600L, 1601L, 4100L)[i])
                write(ByteArray(6)); writeUTF("NORMAL"); writeLong(if (i == 1) 1200 else 0)
            } }
            record("delta-$deltaId") {
                writeBytes("FEDL"); writeInt(3); writeUTF("timeline.freeze"); writeInt(0); writeInt(0)
                writeInt(1); writeUTF(clipId); writeInt(3); ids.forEach { writeUTF(it) }; writeBoolean(false)
            }
        } else if (version == 5) {
            record("clip-$framedId") {
                writeBytes("FECL"); writeInt(2); writeInt(1)
                writeUTF("content://example.documents/document/1"); writeUTF("Example 1")
                writeLong(5000); writeInt(1920); writeInt(1080); writeBoolean(true); writeInt(90)
                writeLong(1234567); writeLong(100); writeLong(4100)
                write(byteArrayOf(10, 20, 30, 0, 3, 1))
            }
            record("delta-$deltaId") {
                writeBytes("FEDL"); writeInt(2); writeUTF("timeline.framing"); writeInt(0); writeInt(0)
                writeInt(1); writeUTF(clipId); writeInt(1); writeUTF(framedId)
                writeBoolean(true); writeUTF("AUTO"); writeUTF("BLACK"); writeUTF("SQUARE"); writeUTF("YELLOW")
            }
        } else record("delta-$deltaId") {
            writeBytes("FEDL"); writeInt(1); writeUTF("media.import"); writeInt(0); writeInt(0)
            writeInt(0); writeInt(1); writeUTF(clipId)
        }
    }
}
