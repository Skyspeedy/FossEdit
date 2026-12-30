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

class FramingTest {
    @get:Rule val temp = TemporaryFolder()
    private val video = source(1).copy(width = 1280, height = 720, rotation = 0)
    private val base = Project("Studio").append(video)
    private val id = base.clips.single().id
    private val rotated = Framing(left = 25, turns = 1)
    private val square = CanvasStyle(Aspect.SQUARE, Backdrop.WHITE)
    private val action = EditorAction.SetFraming(id, 0, rotated, square)

    @Test fun clockwiseRotationUsesDisplaySpaceAfterCroppingAndAllFourCornersStayInside() {
        val crop = Framing(10, 20, 30, 40)
        val corners = listOf(.1f to .2f, .7f to .2f, .7f to .6f, .1f to .6f)
        for ((i, xy) in listOf(0 to 0, 1 to 0, 1 to 1, 0 to 1).withIndex()) {
            for (turns in 0..3) assertEquals(corners[(i - turns + 4) % 4], crop.copy(turns = turns).corner(xy.first, xy.second))
        }
        assertEquals(Dimensions(720, 960), base.edit(action.copy(canvas = CanvasStyle())).timeline.canvas)
        assertEquals(Dimensions(1280, 720), Aspect.AUTO.size(Span(video.copy(rotation = 90), framing = Framing(turns = 3))))
        assertThrows(IllegalArgumentException::class.java) { Framing(left = 75, right = 16) }
        assertThrows(IllegalArgumentException::class.java) { Framing(top = -1) }
        assertThrows(IllegalArgumentException::class.java) { Framing(turns = 4) }
        assertThrows(IllegalArgumentException::class.java) { base.edit(action.copy(piece = 1)) }
        assertSame(base, base.edit(action.copy(framing = Framing(), canvas = CanvasStyle())))
    }

    @Test fun canvasPresetsRespectBothSourceAxesAndFitOrFillWithoutStretching() {
        assertEquals(listOf(Dimensions(1280, 720), Dimensions(1280, 720), Dimensions(720, 1280), Dimensions(720, 720),
            Dimensions(960, 720), Dimensions(720, 900)), Aspect.entries.map { it.size(Span(video)) })
        val squareInput = video.copy(width = 720)
        assertEquals(Dimensions(720, 406), Aspect.WIDE.size(Span(squareInput)))
        val fit = base.edit(action).timeline
        val visible = fit.layout(fit.spans.single())
        assertEquals(.75f, visible.x, 0.00001f)
        assertEquals(1f, visible.y, 0f)
        assertEquals(Backdrop.WHITE, visible.background)
        val cover = fit.layout(fit.spans.single().copy(framing = rotated.copy(fill = true)))
        assertEquals(1f, cover.x, 0f)
        assertEquals(4f / 3, cover.y, 0.00001f)
    }

    @Test fun joinNeverCoalescesDifferentPicturesAndRollTrimDuplicatePreserveFraming() {
        val split = base.edit(EditorAction.Split(id, 2000))
        val edit = split.edit(action.copy(id = split.clips.first().id))
        val roll = edit.edit(EditorAction.Roll(edit.clips.first().id, edit.clips.last().id, 550))
        val joined = roll.edit(EditorAction.Join(roll.clips.first().id))
        assertEquals(listOf(Span(video, 0, 2550, rotated), Span(video, 2550, 5000)), joined.clips.single().spans)
        val both = joined.edit(action.copy(id = joined.clips.single().id, piece = 1, framing = Framing(turns = 2)))
        val trim = both.edit(EditorAction.Trim(both.clips.single().id, Edge.START, 200))
        val twice = trim.edit(EditorAction.Duplicate(trim.clips.single().id))
        assertEquals(listOf(1, 2, 1, 2), twice.timeline.spans.map { it.framing.turns })
        assertEquals(9600L, twice.timeline.durationMs)
        assertEquals(square, twice.style)
        val same = base.edit(action)
        val parts = same.edit(EditorAction.Split(same.clips.single().id, 1200))
        assertEquals(same.timeline.spans, parts.edit(EditorAction.Join(parts.clips.first().id)).timeline.spans)
    }

    @Test fun onlyActualFramingEditsRequireEncodingAndProbeChecksTheEditedSize() {
        val fmt = SourceFormat(video, "video/avc", 24.0, 6000000, "audio/mp4a-latm", 128000, 1, 3, 0L)
        val encoder = EncoderRange("square", VideoCodec.AVC, Dimensions(720, 720), 1.0, 30.0, 128000, 10000000)
        val catalog = OutputCatalog(base.timeline, mapOf(video.source to fmt), listOf(encoder), setOf(VideoCodec.AVC), true)
        val settings = OutputSettings()
        assertTrue(catalog.canCopyVideo(settings))
        val changed = catalog.copy(timeline = base.edit(action).timeline)
        assertFalse(changed.canCopyVideo(settings))
        assertEquals(listOf("square"), changed.candidates(settings))
        assertFalse(changed.copy(encoders = listOf(encoder.copy(size = video.dimensions()))).supported(settings))
        assertEquals(Dimensions(360, 360), OutputSettings(side = 360).size(changed.timeline.canvas))
        assertTrue(requireNotNull(changed.estimate(settings)) < requireNotNull(catalog.estimate(settings)))
        val rotationOnly = catalog.copy(timeline = base.edit(action.copy(canvas = CanvasStyle(), framing = Framing(turns = 2))).timeline)
        assertFalse(rotationOnly.canCopyVideo(settings))
    }

    @Test fun previewReductionsAndProxySelectionsNeverAffectOutputGeometry() {
        val movie = base.edit(action).timeline
        val file = temp.newFile()
        val proxy = ProxyVideo(video, ProxySize(640, 360), file, 1L, null)
        val choices = mapOf(video.source to proxy)
        assertEquals(Dimensions(360, 360), movie.previewCanvas(PreviewQuality(), choices))
        assertEquals(Dimensions(360, 360), movie.previewCanvas(PreviewQuality(540), choices))
        assertEquals(Dimensions(540, 540), movie.previewCanvas(PreviewQuality(540), emptyMap()))
        assertEquals(Dimensions(720, 720), movie.canvas)
        assertEquals(choices, movie.retainProxies(choices))
        val original = movie.layout(movie.spans.single())
        assertEquals(0.75f, original.x, .00001f)
        assertEquals(1f, original.y, 0f)
    }

    @Test fun closingHistoryBranchAndDuplicatingTheProjectPreserveTheCurrentCanvas() {
        val edited = base.edit(action)
        val undone = edited.edit(EditorAction.Undo)
        val alternate = undone.edit(action.copy(framing = Framing(), canvas = CanvasStyle(Aspect.CLASSIC)))
        val other = video.copy(source = source(3).source)
        val duplicate = alternate.mapMedia(mapOf(video.source to other)).copy(id = newId(), revision = 0)
        assertFalse(duplicate.canRedo)
        assertEquals(Dimensions(960, 720), duplicate.timeline.canvas)
        assertEquals(CanvasStyle(), duplicate.edit(EditorAction.Undo).style)
        assertEquals(square, undone.edit(EditorAction.Redo).style)
        val stream = ByteArrayOutputStream()
        ProjectBackup.write(edited, BackupOptions(false), stream, {}, { error("media") }) { _, _ -> }
        val restored = ProjectBackup.read(stream.toByteArray().inputStream(), {}, { _, _, _ -> error("copy") })
        assertTrue(restored.history.isEmpty())
        assertEquals(square, restored.style)
        assertEquals(rotated, restored.timeline.spans.single().framing)
    }

    @Test fun oneDurableDeltaRestoresBothScopesAndCanvasOnlyChangesKeepClipRecords() {
        val store = ProjectStore(temp.root)
        store.commit(null, base)
        val edited = base.edit(action)
        store.commit(base, edited)
        val second = edited.edit(action.copy(id = edited.clips.single().id, canvas = CanvasStyle(Aspect.TALL)))
        assertSame(edited.clips.single(), second.clips.single())
        store.commit(edited, second)
        val undo = store.open(base.id).edit(EditorAction.Undo)
        assertEquals(square, undo.style)
        store.commit(second, undo)
        val reopened = store.open(base.id)
        assertEquals(second.style, reopened.edit(EditorAction.Redo).style)
        val original = reopened.edit(EditorAction.Undo)
        assertEquals(base.clips, original.clips)
        assertEquals(CanvasStyle(), original.style)
        val stale = reopened.copy(style = CanvasStyle())
        assertThrows(java.io.IOException::class.java) { store.commit(stale, stale.edit(EditorAction.ClearHistory)) }
        assertThrows(IllegalArgumentException::class.java) { stale.validateHistory() }
        val cleared = reopened.edit(EditorAction.ClearHistory)
        store.commit(reopened, cleared)
        assertEquals(square, store.open(base.id).style)
    }

    @Test fun portableArchiveRelinkAndRecoveryCarryEditsAndCanvasInBothBranches() {
        val edited = base.edit(action)
        val undone = edited.edit(EditorAction.Undo)
        val stream = ByteArrayOutputStream()
        ProjectBackup.write(undone, BackupOptions(false, true), stream, {}, { error("media") }) { _, _ -> }
        val restored = ProjectBackup.read(stream.toByteArray().inputStream(), {}, { _, _, _ -> error("copy") })
        val linked = restored.relink(restored.timeline.sources.single(), video).edit(EditorAction.Redo)
        assertEquals(edited.timeline.spans, linked.timeline.spans)
        assertEquals(square, linked.style)
        val copy = RecoveryCopy(video, video.copy(source = source(2).source, width = 640, height = 360),
            RecoveryQuality.LOW, "a".repeat(64), "b".repeat(64))
        val recovered = linked.timeline.withRecovery(listOf(copy))
        assertEquals(Dimensions(360, 360), recovered.canvas)
        assertEquals(rotated, recovered.spans.single().framing)
        assertEquals(square, recovered.style)
        assertEquals(CanvasStyle(), linked.edit(EditorAction.Undo).style)
    }

    @Test fun frozenFramedBackupAllowsCanvasOnlyUndoAndKeepsExistingEdgeCuts() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use {
            it.writeBytes("FEBA"); it.writeInt(2); it.writeUTF("Framed"); it.writeInt(50); it.writeInt(1)
            it.writeBoolean(false); it.writeBoolean(false); it.writeUTF("TALL"); it.writeUTF("BLUE")
            it.writeInt(1); it.writeUTF("Fixture")
            it.writeLong(5000); it.writeInt(1280); it.writeInt(720); it.writeBoolean(true); it.writeInt(0); it.writeLong(-1)
            it.writeInt(1); it.writeInt(1); it.writeInt(0); it.writeLong(100); it.writeLong(4100)
            it.write(byteArrayOf(25, 0, 0, 0, 1, 0))
            it.writeInt(1); it.writeInt(0); it.writeInt(1); it.writeUTF("timeline.framing"); it.writeInt(0); it.writeInt(0)
            it.writeInt(1); it.writeInt(0); it.writeInt(1); it.writeInt(0)
            it.writeBoolean(true); it.writeUTF("AUTO"); it.writeUTF("BLACK"); it.writeUTF("TALL"); it.writeUTF("BLUE")
            it.writeLong(CRC32().apply { update(bytes.toByteArray()) }.value)
        }
        val restored = ProjectBackup.read(bytes.toByteArray().inputStream(), {}, { _, _, _ -> error("copy") })
        assertEquals(CanvasStyle(Aspect.TALL, Backdrop.BLUE), restored.style)
        assertEquals(Dimensions(720, 1280), restored.timeline.canvas)
        val undo = restored.edit(EditorAction.Undo)
        assertEquals(Dimensions(720, 960), undo.timeline.canvas)
        assertEquals(rotated, undo.timeline.spans.single().framing)
        assertEquals(4000L, undo.timeline.durationMs)
    }

    @Test fun frozenOriginalBackupLayoutAndStrictNewFields() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use {
            it.writeBytes("FEBA"); it.writeInt(1); it.writeUTF("Legacy"); it.writeInt(50); it.writeInt(0)
            it.writeBoolean(false); it.writeBoolean(false); it.writeInt(1); it.writeUTF("Fixture")
            it.writeLong(5000); it.writeInt(1280); it.writeInt(720); it.writeBoolean(true); it.writeInt(0); it.writeLong(-1)
            it.writeInt(1); it.writeInt(1); it.writeInt(0); it.writeLong(100); it.writeLong(4100)
            it.writeInt(0); it.writeInt(1); it.writeUTF("media.import"); it.writeInt(0); it.writeInt(0)
            it.writeInt(0); it.writeInt(1); it.writeInt(0)
            it.writeLong(CRC32().apply { update(bytes.toByteArray()) }.value)
        }
        val old = ProjectBackup.read(bytes.toByteArray().inputStream(), {}, { _, _, _ -> error("copy") })
        val redo = old.edit(EditorAction.Redo)
        assertFalse(redo.timeline.framed)
        assertEquals(4000L, redo.timeline.durationMs)
        assertEquals(video.dimensions(), redo.timeline.canvas)
        for (malformed in listOf(byteArrayOf(0, 0, 0, 0, 0, 2), byteArrayOf(35, 0, 60, 0, 0, 0))) {
            assertThrows(IllegalArgumentException::class.java) { DataInputStream(malformed.inputStream()).readFraming() }
        }
    }
}
