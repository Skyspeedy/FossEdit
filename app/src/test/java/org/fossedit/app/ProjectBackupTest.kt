// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.*
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectBackupTest {
    @get:Rule val temp = TemporaryFolder()
    private val body = ByteArray(312345) { (it % 43).toByte() }
    private val first = source(17).copy(sizeBytes = body.size.toLong())
    private val last = source(23).copy(sizeBytes = null)
    private val start = Project("Travel").append(first)
    private val cuts = start.edit(EditorAction.Split(start.clips.single().id, 800)).append(last).edit(EditorAction.Undo)
    private val media get() = ProjectMedia(File(temp.root, "copies"), "sample.project")
    private val store get() = ProjectStore(File(temp.root, "projects"))

    private fun backup(options: BackupOptions): ByteArray = ByteArrayOutputStream().also { out ->
        ProjectBackup.write(cuts, options, out, {}, { body.inputStream() }, { _, _ -> })
    }.toByteArray()

    @Test fun pathFreeDefaultBackupOmitsClipsOnlyInHistoryAndNeverOpensVideos() {
        val bytes = ByteArrayOutputStream()
        ProjectBackup.write(cuts, BackupOptions(false), bytes, {}, { error("unexpected read") }, { _, _ -> })
        val text = bytes.toString("ISO-8859-1")
        assertFalse(text.contains(last.displayName))
        assertFalse(text.contains(cuts.id))
        assertFalse(text.contains("content://"))
        val restored = ProjectBackup.read(bytes.toByteArray().inputStream(), {}) { _, _, _ -> error("unexpected copy") }
        assertNotEquals(cuts.id, restored.id)
        assertTrue(restored.history.isEmpty())
        assertEquals(2, restored.clips.size)
        assertEquals(1, restored.allMedia().size)
        val link = restored.allMedia().single().source
        assertTrue(link.value.startsWith(ProjectBackup.MISSING))
        assertEquals(cuts.timeline.spans, restored.relink(link, first).timeline.spans)
    }

    @Test fun fullRestoreStreamsEachSourceOnceAndRetainsUndoRedoAsAnIndependentProject() {
        store.commit(null, cuts)
        val archive = backup(BackupOptions(media = true, history = true))
        assertTrue(archive.size in (2 * body.size)..(2 * body.size + 1000))
        val restored = ProjectBackup.read(archive.inputStream(), {}) { id, info, input ->
            media.copy(id, info, input, {}, { _, _ -> })
        }
        assertTrue(restored.keepCopies)
        assertEquals(2, restored.allMedia().size)
        for (m in restored.allMedia()) {
            assertTrue(media.belongsTo(restored.id, m.source))
            assertArrayEquals(body, media.resolve(m.source).readBytes())
        }
        store.commit(null, restored)
        val loaded = store.open(restored.id)
        assertEquals(cuts.cursor, loaded.cursor)
        assertEquals(3, loaded.edit(EditorAction.Redo).clips.size)
        assertEquals(first.durationMs, loaded.edit(EditorAction.Undo).clips.single().lengthMs)
        assertEquals(cuts, store.open(cuts.id))
        val cache = PreviewCache(temp.newFolder())
        cache.clear()
        assertEquals(loaded, store.open(restored.id))
        assertArrayEquals(body, media.resolve(loaded.clips.first().first.media.source).readBytes())
    }

    @Test fun relinkUpdatesEveryOccurrenceAndBothHistoryBranchesInOneCommit() {
        store.commit(null, cuts)
        val moved = first.copy(source = LocalContentUri("content://sample/relocated"), displayName = "Moved")
        val relinked = cuts.relink(first.source, moved)
        store.commit(cuts, relinked)
        val saved = store.open(cuts.id)
        assertEquals(cuts.cursor, saved.cursor)
        assertTrue(saved.allClips().none { clip -> clip.spans.any { it.media.source == first.source } })
        assertEquals(moved, saved.edit(EditorAction.Undo).clips.single().first.media)
        assertEquals(last, saved.edit(EditorAction.Redo).clips.last().first.media)
        assertThrows(IllegalArgumentException::class.java) { saved.relink(moved.source, first.copy(sizeBytes = 17)) }
        assertThrows(IllegalArgumentException::class.java) { saved.relink(moved.source, first.copy(rotation = 0)) }
        assertEquals(saved, store.open(cuts.id))
    }

    @Test fun rejectsTruncatedUnknownDamagedAndTrailingDataWithoutPublishingAProject() {
        store.commit(null, cuts)
        val bytes = backup(BackupOptions(media = false, history = true))
        val variants = listOf(bytes.copyOf(14), bytes.copyOf(bytes.size - 2), bytes + 1.toByte(),
            bytes.clone().apply { this[7] = 9 }, bytes.clone().apply { this[12] = 55 })
        for (bad in variants) assertThrows(Exception::class.java) {
            ProjectBackup.read(bad.inputStream(), {}) { _, _, _ -> error("unexpected copy") }
        }
        assertEquals(listOf(cuts.entry), store.list())
        assertEquals(cuts, store.open(cuts.id))
    }

    @Test fun fullDiskCancellationAndWrongLengthLeaveNoPrivateFootageBehind() {
        val root = temp.newFolder()
        val small = ProjectMedia(root, "sample.project", { ExportPolicy.MIN_FREE_BYTES + 100 })
        val low = assertThrows(MediaFailure::class.java) {
            small.copy(cuts.id, first, body.inputStream(), {}, { _, _ -> })
        }
        assertEquals(Problem.LOW_SPACE, low.problem)
        val files = ProjectMedia(root, "sample.project")
        var stop = false
        assertThrows(CancellationException::class.java) {
            files.copy(cuts.id, first, body.inputStream(), { if (stop) throw CancellationException() }, { n, _ -> stop = n > 0 })
        }
        assertThrows(IOException::class.java) { files.copy(cuts.id, first, body.copyOf(10).inputStream(), {}, { _, _ -> }) }
        assertTrue(root.walk().none { it.isFile })
    }

    @Test fun privateCopyCleanupCannotCrossProjectOrProviderBoundaries() {
        val m = media.copy(cuts.id, first, body.inputStream(), {}, { _, _ -> })
        val malformed = LocalContentUri("content://sample.project/${cuts.id}/../other")
        assertThrows(IllegalArgumentException::class.java) { media.resolve(malformed) }
        assertThrows(IllegalArgumentException::class.java) { media.resolve(first.source) }
        media.discard(newId(), listOf(m.source, malformed, first.source))
        assertTrue(media.resolve(m.source).isFile)
        media.discard(cuts.id, listOf(m.source))
        assertFalse(media.resolve(m.source).exists())
    }

    @Test fun interruptedMediaBackupCannotBeRestoredAsAnApparentlyCompleteProject() {
        val bytes = ByteArrayOutputStream()
        var stop = false
        assertThrows(CancellationException::class.java) {
            ProjectBackup.write(cuts, BackupOptions(true, true), bytes,
                { if (stop) throw CancellationException() }, { body.inputStream() }, { done, _ -> stop = done > 0 })
        }
        assertThrows(IOException::class.java) {
            ProjectBackup.read(bytes.toByteArray().inputStream(), {}) { id, info, stream ->
                media.copy(id, info, stream, {}, { _, _ -> })
            }
        }
        assertTrue(store.list().isEmpty())
        assertTrue(temp.root.walk().none { it.isFile })
    }

    @Test fun cacheGrowthAfterTheConfirmationWasShownRequiresANewSize() {
        val cache = PreviewCache(temp.newFolder()) { 300L shl 20 }
        val current = PreviewSlice.near(cuts.timeline, 0)!!
        val tile = Tile(ByteArray(30), byteArrayOf())
        assertTrue(cache.put(cache.key(current, 1), tile))
        val shown = cache.size()
        assertTrue(cache.put(cache.key(current, 2), tile))
        assertFalse(cache.clear(shown))
        assertEquals(2 * shown, cache.size())
        assertTrue(cache.clear(cache.size()))
        assertEquals(0L, cache.size())
    }

    @Test fun processRestartReclaimsOnlyUnpublishedTransfersAndPreservesRedoAndUnreadableProjects() {
        val project = Project("Copied", keepCopies = true)
        fun stage(id: String) = media.copy(id, first, body.inputStream(), {}, { _, _ -> })
        val saved = stage(project.id)
        val redo = project.append(saved).edit(EditorAction.Undo)
        store.commit(null, redo)
        val orphan = stage(project.id)
        val failedRestore = stage(newId())
        val folder = media.resolve(saved.source).parentFile!!
        val part = File(folder, "incoming-${newId()}.part").apply { writeText("partial") }
        val unknown = File(folder, newId()).apply { writeText("keep") }
        val damagedProject = Project("Unknown")
        val keep = stage(damagedProject.id)
        store.commit(null, damagedProject.append(keep))
        File(temp.root, "projects/${damagedProject.id}/project.index").writeText("unreadable")
        assertTrue(media.cleanIncomplete(store))
        assertFalse(part.exists())
        assertFalse(media.resolve(orphan.source).exists())
        assertFalse(media.resolve(failedRestore.source).exists())
        assertArrayEquals(body, media.resolve(keep.source).readBytes())
        assertEquals("keep", unknown.readText())
        assertEquals(saved, store.open(project.id).edit(EditorAction.Redo).clips.single().first.media)
        assertArrayEquals(body, media.resolve(saved.source).readBytes())
        assertFalse(media.cleanIncomplete(store))
    }
}
