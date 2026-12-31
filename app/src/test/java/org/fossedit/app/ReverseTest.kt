// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.zip.CRC32
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.*
import org.fossedit.app.model.EditorState
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReverseTest {
    @get:Rule val temp = TemporaryFolder()
    private val video = source(1, 60_000).copy(rotation = 0)
    private val span = Span(video, 1200, 9200, Framing(turns = 1), reversed = true)
    private val reversed = Clip(listOf(span))
    private val forward = Clip(listOf(span.copy(reversed = false)))
    private val original = Project("Reverse", clips = listOf(forward))
    private val action = EditorAction.SetReverse(forward.id, 0, true)

    @Test fun preservesAllPresentationIntervalsWithBFramesAndPartialLastFrame() {
        val order = ReverseOrder(640, 360, 11000, 161000,
            sequenceOf(0L, 100000L, 40000L, 70000L, 161000L, 145000L, 200000L))
        assertArrayEquals(longArrayOf(40000, 70000, 100000, 145000), order.times)
        val output = order.windows().flatMap { it.reversed().asSequence() }.map(order::ptsUs).toList()
        assertEquals(listOf(0L, 16000L, 61000L, 91000L), output)
        assertEquals(59000L, 150000 - output.last()) // Included first picture covers the initial partial interval.
    }

    @Test fun windowsCoverEveryIndexOnceAndNeverGrowWithDuration() {
        for ((w, h, capacity) in listOf(Triple(640, 360, 97), Triple(1280, 720, 24), Triple(1080, 1920, 10))) {
            val order = ReverseOrder(w, h, 0, 30_000_000, (0L until 1800L).asSequence().map { it * 1_000_000 / 60 })
            val windows = order.windows().toList()
            assertEquals(capacity, windows.first().count())
            assertTrue(windows.all { it.count() * order.frameBytes <= 32 * 1024 * 1024 })
            assertEquals((1799 downTo 0).toList(), windows.flatMap { it.reversed() })
            assertEquals(0L, order.ptsUs(1799))
        }
    }

    @Test fun refusesAmbiguousOutOfBoundsOrUnboundedInputs() {
        for (pts in listOf(sequenceOf(-1L, 10000L), sequenceOf(10L, 10L), (1L..1801).asSequence(), generateSequence { -1L })) {
            assertThrows(IllegalArgumentException::class.java) { ReverseOrder(640, 360, 0, 10000, pts) }
        }
        assertTrue(Span(video, 5000, 35000).canReverse())
        for (bad in listOf(Span(video, 5000, 35001), Span(video.copy(width = 1921), 0, 900),
            Span(video.copy(width = 1919), 0, 900), Span(video, 40, 41, holdMs = 1000))) {
            assertFalse(bad.canReverse())
            assertThrows(IllegalArgumentException::class.java) { bad.copy(reversed = true) }
        }
        assertThrows(IllegalArgumentException::class.java) { original.edit(action.copy(piece = 1)) }
    }

    @Test fun pcmKeepsTimestampsGapsStereoPairsAndBothCutEdges() {
        RandomAccessFile(temp.newFile(), "rw").use { file ->
            val audio = ReverseAudio(file, 48_000, 2, 400_000, 400_125) // six sample frames
            fun packet(vararg values: Int): ByteBuffer = ByteBuffer.allocate(values.size * 4).apply {
                values.forEach { putShort(it.toShort()); putShort((-it).toShort()) }; flip()
            }
            audio.write(399_979, packet(99, 1, 2))
            audio.write(400_063, packet(4, 5, 6, 100))
            val out = ByteBuffer.allocate(24)
            out.limit(11)
            assertEquals(8, audio.read(out))
            assertEquals(41L, audio.timeUs)
            out.limit(24)
            assertEquals(16, audio.read(out))
            assertEquals(125L, audio.timeUs)
            assertEquals(0, audio.read(out))
            assertArrayEquals(packet(6, 5, 4, 0, 2, 1).array(), out.array())
            assertEquals(24L, file.length())
        }
    }

    @Test fun aacFinishesShortLastBlocksAndRemovesTheAndroidEncoderDelay() {
        for (frames in listOf(1, 480, 576, 1024, 2049, 24_000, 576_000)) for (channels in 1..2) {
            // Model an encoder that ignores partial blocks at EOS, delays by two packets and
            // never reports negative PTS. Check the actual samples, including the very last one.
            RandomAccessFile(temp.newFile(), "rw").use { file ->
                val pcm = ReverseAudio(file, 48_000, channels, 0, (frames * 1_000_000L + 24_000) / 48_000)
                val source = ByteBuffer.allocate(frames * pcm.stride)
                repeat(frames) { i -> repeat(channels) { source.putShort((i * 2 + it + 1).toShort()) } }
                source.flip()
                pcm.write(0, source)
                val input = ReverseAacInput(pcm, true)
                val result = ByteArrayOutputStream()
                val block = ByteBuffer.allocate(1024 * pcm.stride)
                val delayed = Array(2) { ByteArray(block.capacity()) { -1 } }
                var i = 0
                while (true) {
                    val pts = input.timeUs
                    assertEquals(i * 1024L * 1_000_000 / 48_000, pts)
                    val bytes = input.read(block)
                    if (bytes == 0) break
                    assertEquals(block.capacity(), bytes)
                    val slot = delayed[i % 2]
                    if (input.keep(i, pts)) result.write(slot)
                    block.array().copyInto(slot)
                    i++
                }
                assertEquals(input.endUs, input.timeUs)
                assertEquals((frames + 1023) / 1024, input.packets)
                assertEquals(input.packets * block.capacity(), result.size())
                val received = ByteBuffer.wrap(result.toByteArray())
                for (frame in frames - 1 downTo 0) repeat(channels) {
                    assertEquals((frame * 2 + it + 1).toShort(), received.short)
                }
                while (received.hasRemaining()) assertEquals(0, received.get().toInt())
            }
        }
    }

    @Test fun explicitNegativeAacPrimingDoesNotMoveStereoOrPublishExtraPadding() {
        RandomAccessFile(temp.newFile(), "rw").use { file ->
            val pcm = ReverseAudio(file, 8000, 2, 0, 250)
            pcm.write(0, ByteBuffer.wrap(byteArrayOf(7, 8, 9, 10, 1, 2, 3, 4)))
            val input = ReverseAacInput(pcm, false)
            assertFalse(input.keep(0, -128000))
            assertTrue(input.keep(1, 0))
            assertEquals(1, input.packets)
            assertThrows(IllegalArgumentException::class.java) { input.read(ByteBuffer.allocate(4095)) }
            val block = ByteBuffer.allocate(4096)
            assertEquals(4096, input.read(block))
            val expected = byteArrayOf(1, 2, 3, 4, 7, 8, 9, 10).copyOf(4096)
            assertArrayEquals(expected, block.array())
        }
    }

    @Test fun croppedPlaneTransfersLeavePaddingAndAdjacentInterleavedChromaAlone() {
        val random = Random(25)
        repeat(200) {
            val step = random.nextInt(1, 3)
            val w = random.nextInt(2, 64)
            val h = random.nextInt(2, 48)
            val stride = (w + 3) * step + random.nextInt(0, 16)
            val until = 5 + (h + 1) * stride + (w + 2) * step + 1
            val plane = ByteBuffer.allocateDirect(until).apply { position(5) }
            val raw = random.nextBytes(7 + w * h)
            transferPlane(plane, stride, step, 3, 2, w, h, raw, 7, true)
            val expected = ByteArray(until)
            for (y in 0 until h) for (x in 0 until w) expected[5 + (y + 2) * stride + (x + 3) * step] = raw[7 + y * w + x]
            assertArrayEquals(expected, ByteArray(until).also { plane.duplicate().apply { rewind(); get(it) } })
            val packed = ByteArray(w * h)
            transferPlane(plane, stride, step, 3, 2, w, h, packed, 0, false)
            assertArrayEquals(raw.copyOfRange(7, raw.size), packed)
            plane.limit(until - 1)
            assertThrows(IllegalArgumentException::class.java) { transferPlane(plane, stride, step, 3, 2, w, h, packed, 0, false) }
        }
    }

    @Test fun directionsAffectSeeksAndSplitJoinButNotDurationOrAscendingSavedBounds() {
        for (speed in Speed.entries) {
            val part = span.copy(speed = speed)
            val timeline = Timeline(listOf(Clip(listOf(part))))
            assertEquals(9199L, part.frameMs(0))
            assertEquals(1200L, part.frameMs(part.lengthMs))
            assertEquals(9200L, part.boundaryMs(0))
            assertEquals(1200L, part.boundaryMs(part.lengthMs))
            for (played in 0 until part.lengthMs step 71) {
                assertEquals(part.playerMs(played), timeline.seekWithin(0, video.source, part.frameMs(played)))
            }
            assertNull(timeline.seekWithin(0, video.source, 9200))
            val (a, b) = timeline.clips.single().split(part.lengthMs / 2)
            assertEquals(5200L, a.first.fromMs)
            assertEquals(5200L, b.first.untilMs)
            assertEquals(listOf(part), a.join(b).spans)
            assertEquals(2, a.join(forward).spans.size)
            assertEquals(2, a.join(b.trim(Edge.START, 5100)).spans.size)
        }
    }

    @Test fun rollingAcrossDifferentDirectionsAndSpeedsRespectsBothSourceGrids() {
        val a = Clip(listOf(span.copy(speed = Speed.HALF)))
        val b = Clip(listOf(forward.first.copy(speed = Speed.DOUBLE)))
        for ((left, right) in listOf(a to b, b to a, a to a.copy(id = newId()))) {
            val cut = Junction(left, right, left.lengthMs)
            for (ms in listOf(cut.range.first, -12L, 0L, 14L, cut.range.last)) {
                val (first, second) = cut.shift(ms)
                assertEquals(left.lengthMs + ms, first.lengthMs)
                assertEquals(right.lengthMs - ms, second.lengthMs)
                val expected = if (ms < 0) second.first.frameMs(0) else first.last.frameMs(first.lengthMs)
                assertEquals(expected, cut.previewMs(ms))
            }
            assertFalse(cut.valid(1))
            assertFalse(cut.valid(cut.range.first - 2))
            assertFalse(cut.valid(cut.range.last + 2))
        }
        val full = Clip(listOf(Span(video, 5000, 35000, reversed = true)))
        assertFalse(Junction(full, full.copy(id = newId()), full.lengthMs).movable)
        assertThrows(IllegalArgumentException::class.java) { full.trim(Edge.START, 35001) }
        assertThrows(IllegalArgumentException::class.java) { full.trim(Edge.END, 4999) }
    }

    @Test fun reverseHoldChoosesTheDisplayedSampleAndResumesAtTheCut() {
        val project = original.edit(action)
        val point = span.frameMs(1200)
        assertEquals(7999L, point)
        val frame = span.freezeSampleMs(point, sequenceOf(8000000L, 7900000L, 7958000L, 8200000L))!!
        assertEquals(7958L, frame)
        assertEquals(7999L, span.freezeSampleMs(point, sequenceOf(7999667L, 7958000L, 8000000L)))
        val hold = project.edit(EditorAction.FreezeFrame(project.clips.single().id, 0, 1200, 2500, frame))
        assertEquals(listOf(1200L, 2500L, 6800L), hold.clips.map { it.lengthMs })
        val (a, still, b) = hold.timeline.spans
        assertTrue(a.reversed && b.reversed && !still.reversed && !still.hasAudio)
        assertEquals(8000L, a.fromMs)
        assertEquals(a.fromMs, b.untilMs)
        assertEquals(frame, still.fromMs)
        assertEquals(project.clips, hold.edit(EditorAction.Undo).clips)
        val first = PreviewSlice.near(project.timeline, 50)!!
        val last = PreviewSlice.near(project.timeline, 8000)!!
        assertEquals(5200L, first.fromMs)
        assertEquals(first.fromMs, last.untilMs)
        assertEquals(4000L, last.timelineMs)
    }

    @Test fun aReverseInAJoinedClipSnapsToThePlayedBoundaryOnUndoAndRedo() {
        val head = forward.first.copy(fromMs = 0, untilMs = 1200, speed = Speed.DOUBLE)
        val clip = Clip(listOf(head, forward.first))
        val project = Project("Joined", clips = listOf(clip, forward))
        val edit = project.edit(EditorAction.SetReverse(clip.id, 1, true))
        val delta = edit.history.single()
        assertEquals(600L, delta.timeAnchor(7500, edit.timeline, false))
        assertEquals(600L, delta.timeAnchor(90, project.timeline, true))
        val changed = edit.clips.first()
        val marks = edit.timeline.sourceMarks(changed, Edge.END, 2600)
        assertEquals(7200L, snap(7190, 20, marks))
        val cut = edit.timeline.junction(0)
        val shift = cut.snapShift(-201, 8400, 10)
        assertEquals(-200L, shift)
        val next = edit.edit(EditorAction.Roll(changed.id, forward.id, shift))
        assertEquals(1400L, next.clips.first().last.endSource)
        assertEquals(1000L, next.clips.last().first.startSource)
        assertEquals(edit.timeline.durationMs, next.timeline.durationMs)
        assertEquals(edit.clips, next.edit(EditorAction.Undo).clips)
    }

    @Test fun cursorBackupRelinkAndRecoveryKeepDirectionWithoutSavingReversedFiles() {
        val store = ProjectStore(temp.root)
        val project = original.edit(action)
        assertEquals("timeline.reverse", project.history.single().action)
        assertTrue(project.timeline.hasReverse)
        assertEquals(original.timeline.durationMs, project.timeline.durationMs)
        store.commit(null, project)
        val undo = store.open(project.id).edit(EditorAction.Undo)
        store.commit(project, undo)
        assertEquals(project.clips, store.open(project.id).edit(EditorAction.Redo).clips)
        val bytes = ByteArrayOutputStream()
        ProjectBackup.write(undo, BackupOptions(false, true), bytes, {}, { error("unexpected media") }) { _, _ -> }
        assertFalse(bytes.toString("ISO-8859-1").contains(video.source.value))
        val restored = ProjectBackup.read(bytes.toByteArray().inputStream(), {}, { _, _, _ -> error("copy") })
        val linked = restored.relink(restored.timeline.sources.single(), video).edit(EditorAction.Redo)
        assertEquals(listOf(span), linked.timeline.spans)
        val copy = RecoveryCopy(video, video.copy(source = source(2).source, width = 640, height = 360),
            RecoveryQuality.LOW, "a".repeat(64), "b".repeat(64))
        val recovered = linked.timeline.withRecovery(listOf(copy))
        assertEquals(copy.playback, recovered.reverseRanges.single().media)
        assertEquals(video, linked.timeline.reverseRanges.single().media)
        assertFalse(linked.edit(EditorAction.SetReverse(linked.clips.single().id, 0, false)).timeline.hasReverse)
    }

    @Test fun oldDirectionDefaultsToForwardAndNewFlagMustBeCanonical() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeLong(1); out.writeLong(501); out.write(ByteArray(6)); out.writeUTF("HALF"); out.writeLong(0)
        }
        fun read(version: Int, suffix: ByteArray) = DataInputStream((bytes.toByteArray() + suffix).inputStream()).readPiece(video, version)
        assertFalse(read(3, byteArrayOf()).reversed)
        assertEquals(Span(video, 1, 501, speed = Speed.HALF, reversed = true), read(4, byteArrayOf(1)))
        assertThrows(IllegalArgumentException::class.java) { read(4, byteArrayOf(2)) }
        assertThrows(java.io.EOFException::class.java) { read(4, byteArrayOf()) }
    }

    @Test fun frozenV4BackupRestoresJoinedPiecesAndRejectsInvalidDirectionsEvenWithValidChecksum() {
        fun restore(direction: Int, hold: Long = 0): Project {
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use {
                it.writeBytes("FEBA"); it.writeInt(4); it.writeUTF("Reverse"); it.writeInt(10); it.writeInt(0)
                it.writeBoolean(false); it.writeBoolean(false); it.writeUTF("AUTO"); it.writeUTF("BLACK")
                it.writeInt(1); it.writeUTF("Synthetic"); it.writeLong(5000); it.writeInt(1280); it.writeInt(720)
                it.writeBoolean(true); it.writeInt(0); it.writeLong(-1)
                it.writeInt(1); it.writeInt(2)
                it.writeInt(0); it.writeLong(100); it.writeLong(3100); it.write(ByteArray(6)); it.writeUTF("DOUBLE")
                it.writeLong(0); it.writeByte(0)
                it.writeInt(0); it.writeLong(3100); it.writeLong(if (hold == 0L) 4100 else 3101); it.write(ByteArray(6))
                it.writeUTF("NORMAL"); it.writeLong(hold); it.writeByte(direction)
                it.writeInt(1); it.writeInt(0); it.writeInt(0)
                it.writeLong(CRC32().apply { update(bytes.toByteArray()) }.value)
            }
            return ProjectBackup.read(bytes.toByteArray().inputStream(), {}, { _, _, _ -> error("copy") })
        }
        val restored = restore(1)
        assertEquals(2500L, restored.timeline.durationMs)
        assertFalse(restored.timeline.spans.first().reversed)
        assertEquals(4099L, restored.timeline.spans.last().frameMs(0))
        assertThrows(IllegalArgumentException::class.java) { restore(255) }
        assertThrows(IllegalArgumentException::class.java) { restore(1, 1000) }
    }

    @Test fun changedSourcesOrTrimsInvalidateCacheWhileSpeedAndFramingReuseIt() {
        val cut = span.reverseRange()
        val key = cut.key("a".repeat(64))
        assertNotEquals(key, cut.key("b".repeat(64)))
        assertNotEquals(key, span.copy(fromMs = 1210).reverseRange().key("a".repeat(64)))
        assertNotEquals(key, span.copy(untilMs = 9199).reverseRange().key("a".repeat(64)))
        val other = span.copy(speed = Speed.DOUBLE, framing = Framing())
        val timeline = Timeline(listOf(Clip(listOf(span, other))))
        assertEquals(listOf(cut), timeline.reverseRanges)
        val quality = PreviewQuality(540, 30)
        val proxies = mapOf(video.source to ProxyVideo(video, ProxySize(640, 360), temp.newFile(), 100, null,
            OutputSettings(side = 360, rate = 15)))
        assertEquals(quality, quality.remaining(timeline, proxies))
        assertEquals(540, timeline.previewCanvas(quality, proxies).shortSide)
        val format = SourceFormat(video, "video/avc", 24.0, 4000000, "audio/mp4a-latm", 128000, 1, 3, 1200)
        val catalog = OutputCatalog(Timeline(listOf(Clip(listOf(other.copy(speed = Speed.NORMAL))))),
            mapOf(video.source to format), emptyList(), setOf(VideoCodec.AVC), true)
        assertFalse(catalog.canCopyVideo(OutputSettings()))
    }

    @Test fun releaseOnlyTheMeasuredRebuildableFilesAndNeverAnActiveWindow() {
        val cache = ProxyCache(temp.newFolder(), { 300L shl 20 })
        val editing = EditingCache(PreviewCache(temp.newFolder()), ProxyCache(temp.newFolder()), cache)
        val pending = cache.begin(emptySet()).apply { writeBytes(ByteArray(100)) }
        val complete = cache.publish("a".repeat(64), pending, emptySet(), {})
        val shown = editing.size()
        assertEquals(CacheSize(0, 0, 100), shown)
        val window = cache.begin(setOf(complete))
        assertFalse(editing.clear(shown))
        cache.abandon(window)
        assertFalse(editing.clear(CacheSize(0, 100)))
        assertTrue(complete.isFile && editing.clear(shown))
        assertFalse(complete.exists())
        assertEquals(WorkKind.REVERSE, WorkKind.forAction(action, EditorState()))
        assertNull(WorkKind.forAction(action.copy(reversed = false), EditorState()))
        assertTrue(WorkKind.forAction(EditorAction.PrepareReverse, EditorState())!!.mediaProcessing)
        assertEquals(WorkOutcome.FAILED, WorkKind.REVERSE.outcome(null, false, true))
    }

    @Test fun scratchIsAnonymousAndNeitherCancellationNorSourceChangesPublishPartialFiles() {
        val root = temp.newFolder()
        var free = ProxyCache.RESERVE + ReverseOrder.WINDOW_BYTES - 1
        val cache = ProxyCache(root, { free })
        val key = span.reverseRange().key("a".repeat(64))
        fun build(cancel: Boolean, changed: Boolean) = runBlocking {
            val control = TaskControl()
            cache.makeReverse(key, emptySet(), { free }, control::checkCancelled, { file, scratch, room ->
                scratch.write(ByteArray(500))
                file.writeBytes(ByteArray(100))
                assertEquals(listOf(file), root.listFiles()!!.toList())
                assertTrue(cache.busy())
                room()
                if (cancel) control.requestCancel()
            }) { if (changed) throw MediaFailure(Problem.REVERSE_CHANGED) }
        }
        assertEquals(Problem.LOW_SPACE, assertThrows(MediaFailure::class.java) { build(false, false) }.problem)
        assertFalse(cache.busy())
        free++
        assertThrows(CancellationException::class.java) { build(true, false) }
        assertEquals(Problem.REVERSE_CHANGED, assertThrows(MediaFailure::class.java) { build(false, true) }.problem)
        assertTrue(root.listFiles()!!.isEmpty() && !cache.busy())
        val verified = build(false, false)
        assertEquals(verified, cache.find(key, {}))
        verified.writeBytes(ByteArray(100) { 1 })
        assertNull(cache.find(key, {}))
        assertFalse(verified.exists())
    }
}
