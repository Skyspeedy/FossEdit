// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CancellationException
import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.*
import org.fossedit.app.model.EditorState
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecoveryTest {
    @get:Rule val temp = TemporaryFolder()
    private val original = source(1)
    private val bytes = ByteArray(1000) { it.toByte() }
    private val digest = streamDigest(bytes.inputStream(), {})
    private val hash = "a".repeat(64)
    private val small = original.copy(source = LocalContentUri("content://example.projectmedia/other"),
        width = 360, height = 640, rotation = 0, sizeBytes = bytes.size.toLong(), durationMs = 4992)
    private val low = RecoveryCopy(original, small, RecoveryQuality.LOW, hash, digest)

    @Test fun changedBytesAtTheSameDocumentAndSameLengthCannotStandInForTheOriginal() {
        val exact = low.copy(sourceHash = digest)
        assertTrue(exact.matchesOriginal(bytes.inputStream(), {}))
        assertFalse(exact.matchesOriginal(bytes.reversedArray().inputStream(), {}))
        assertThrows(CancellationException::class.java) {
            exact.matchesOriginal(bytes.inputStream(), { throw CancellationException() })
        }
        val cached = ProxyVideo(original, ProxySize(360, 640), temp.newFile("v1-$hash-$digest.mp4"), 1000L, null)
        assertTrue(cached.matchesRecovery(hash, digest))
        assertFalse(cached.copy(settings = OutputSettings(side = 360, rate = 15)).matchesRecovery(hash, digest))
        assertFalse(cached.matchesRecovery(digest, digest))
        assertFalse(cached.matchesRecovery(hash, hash))
    }

    @Test fun explicitRemovalMustTargetTheKnownFileAndBackgroundTypeMatchesTheWork() {
        val p = Project("Protected").append(original).protect(low)
        val state = EditorState(project = p)
        val save = EditorAction.SetRecovery(p.id, p.revision, original.source, RecoveryQuality.LOW)
        assertEquals(WorkKind.RECOVERY, WorkKind.forAction(save, state))
        assertEquals(WorkKind.VERIFY, WorkKind.forAction(save.copy(quality = RecoveryQuality.FULL), state))
        assertThrows(IllegalArgumentException::class.java) { save.copy(quality = RecoveryQuality.OFF) }
        assertThrows(IllegalArgumentException::class.java) { save.copy(remove = small.source) }
        assertEquals(WorkKind.VERIFY, WorkKind.forAction(save.copy(quality = RecoveryQuality.OFF, remove = small.source), state))
        assertEquals(WorkKind.VERIFY, WorkKind.forAction(EditorAction.CheckSources, state))
        assertNull(WorkKind.forAction(EditorAction.CheckSources, EditorState()))
        assertEquals(WorkKind.VERIFY, WorkKind.forAction(EditorAction.UseRecovery(p.id, p.revision, setOf(original.source)), state))
    }

    @Test fun integrityChecksRejectTimelineAliasesAndMismatchedHistoryBeforePublication() {
        val store = ProjectStore(temp.root)
        val base = Project("Guard").append(original).protect(low).edit(EditorAction.Undo)
        store.commit(null, base)
        assertThrows(IllegalArgumentException::class.java) { store.commit(base, base.append(small)) }
        val wrong = low.copy(original = original.copy(sizeBytes = 2000L))
        assertThrows(IllegalArgumentException::class.java) {
            store.commit(base, base.copy(revision = base.revision + 1, recovery = listOf(wrong)))
        }
        assertEquals(base, store.open(base.id))
        val forgotten = base.edit(EditorAction.ClearHistory)
        val moved = original.copy(source = source(2).source)
        val linked = forgotten.relink(original.source, moved, hash)
        assertTrue(linked.clips.isEmpty() && linked.history.isEmpty())
        assertEquals(listOf(moved), linked.protectableMedia())
        assertEquals(setOf(moved.source, small.source), linked.retainedSources())
    }

    @Test fun recoveryRequiresAllMissingInputsAndExplicitPerSessionExportConsent() {
        val project = Project("Original").append(original).append(source(2)).protect(low)
        assertNull(project.recoverySelection(emptySet()))
        assertNull(project.recoverySelection(project.timeline.sources))
        assertNull(project.recoverySelection(setOf(source(3).source)))
        val copies = requireNotNull(project.recoverySelection(setOf(original.source)))
        val session = RecoverySession(copies, project.timeline)
        val regular = EditorAction.ExportMp4(project.id, project.revision)
        assertTrue(regular.allows(null))
        assertFalse(regular.allows(session))
        val explicit = regular.copy(recoverySession = session.id)
        assertFalse(explicit.allows(session))
        val approved = explicit.copy(acceptLowResolution = true)
        assertTrue(approved.allows(session))
        assertFalse(approved.allows(RecoverySession(copies, project.timeline)))
        assertFalse(approved.allows(null))
        val full = RecoveryCopy(original, original.copy(source = small.source), RecoveryQuality.FULL, hash, hash)
        val fullSession = RecoverySession(listOf(full), project.timeline)
        assertFalse(regular.allows(fullSession))
        assertTrue(regular.copy(recoverySession = fullSession.id).allows(fullSession))
    }

    @Test fun rejectIncompleteWrongShapeMissingAudioCorruptionAndCancelledVerification() {
        for (invalid in listOf(small.copy(durationMs = 4000), small.copy(width = 640), small.copy(hasAudio = false),
            small.copy(source = original.source), small.copy(sizeBytes = 0))) {
            assertThrows(IllegalArgumentException::class.java) { low.copy(stored = invalid) }
        }
        assertThrows(IllegalArgumentException::class.java) { low.copy(quality = RecoveryQuality.FULL) }
        assertThrows(IllegalArgumentException::class.java) { low.copy(storedHash = "bad") }
        val saved = temp.newFile()
        assertFalse(low.intact(saved, {}))
        saved.writeBytes(bytes)
        assertTrue(low.intact(saved, {}))
        assertThrows(CancellationException::class.java) { low.intact(saved, { throw CancellationException() }) }
        saved.writeBytes(bytes.reversedArray())
        assertFalse(low.intact(saved, {}))
        saved.writeBytes(bytes.copyOf(999))
        assertFalse(low.intact(saved, {}))
    }

    @Test fun explicitRecoveryPreservesCutsOtherSourcesAndBothOriginalHistoryBranches() {
        val base = Project("Original").append(original)
        val project = base.edit(EditorAction.Trim(base.clips.single().id, Edge.START, 877)).append(source(2))
            .append(original).edit(EditorAction.Undo)
        val protected = project.protect(low)
        assertSame(project.history, protected.history)
        assertEquals(project.timeline.spans, protected.timeline.withRecovery(emptyList()).spans)
        val playing = protected.timeline.withRecovery(listOf(low))
        assertEquals(project.timeline.durationMs, playing.durationMs)
        assertEquals(Span(low.playback, 877, 5000), playing.spans.first())
        assertEquals(source(2), playing.spans.last().media)
        assertEquals(original, protected.edit(EditorAction.Redo).timeline.spans.last().media)
        assertThrows(IllegalArgumentException::class.java) { protected.protect(low) }
        assertThrows(IllegalArgumentException::class.java) { protected.unprotect(low, digest) }
        assertTrue(protected.unprotect(low, hash).recovery.isEmpty())
    }

    @Test fun relinkNeedsTheProtectedOriginalBytesAndKeepsProtectionThroughRedo() {
        val missing = Project("Lost").append(original).protect(low).edit(EditorAction.Undo)
        val moved = original.copy(source = LocalContentUri("content://example.test/moved"))
        assertThrows(IllegalArgumentException::class.java) { missing.relink(original.source, moved, digest) }
        val next = missing.relink(original.source, moved, hash)
        assertEquals(moved, next.recovery.single().original)
        assertEquals(moved, next.edit(EditorAction.Redo).timeline.spans.single().media)
    }

    @Test fun postPublicationCrashAndCacheCleanupPreserveTheProtectedFileAndGrant() {
        val store = ProjectStore(temp.newFolder("projects"))
        val media = ProjectMedia(temp.newFolder("media"), "example.projectmedia", { Long.MAX_VALUE })
        val project = Project("Kept").append(original)
        val copied = bytes.inputStream().use { media.copy(project.id, small, it, {}) { _, _ -> } }
        val record = low.copy(stored = copied)
        val next = project.protect(record).edit(EditorAction.Undo).edit(EditorAction.ClearHistory)
        store.commit(null, next)
        media.cleanIncomplete(store)
        val cache = EditingCache(PreviewCache(temp.newFolder("tiles"), { Long.MAX_VALUE }),
            ProxyCache(temp.newFolder("proxies"), { Long.MAX_VALUE }))
        val partial = cache.proxies.begin(emptySet()).apply { writeBytes(bytes) }
        val cached = cache.proxies.publish(hash, partial, emptySet(), {})
        assertTrue(cache.clear(cache.size()))
        assertFalse(cached.exists())
        assertTrue(record.intact(media.resolve(copied.source), {}))
        assertEquals(listOf(original), store.open(next.id).protectableMedia())
        assertTrue(store.unused(setOf(original.source)).isEmpty())
    }

    @Test fun failedRemovalDoesNotDestroyFullQualityProtectionOrLeakItIntoArchives() {
        val stored = original.copy(source = small.source)
        val record = RecoveryCopy(original, stored, RecoveryQuality.FULL, hash, hash)
        val protected = Project("Private").append(original).protect(record)
        val root = temp.newFolder()
        val store = ProjectStore(root)
        store.commit(null, protected)
        val broken = ProjectStore(root) { throw IOException() }
        assertThrows(IOException::class.java) { broken.commit(protected, protected.unprotect(record, hash)) }
        assertEquals(protected, store.open(protected.id))
        val out = ByteArrayOutputStream()
        ProjectBackup.write(protected, BackupOptions(false, true), out, {}, { error("Unexpected media access") }) { _, _ -> }
        assertFalse(out.toString("ISO-8859-1").contains(hash))
        val restored = ProjectBackup.read(out.toByteArray().inputStream(), {}, { _, _, _ -> error("Unexpected copy") })
        assertTrue(restored.recovery.isEmpty())
        assertTrue(restored.timeline.sources.single().value.startsWith(ProjectBackup.MISSING))
    }
}
