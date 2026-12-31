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

class TimingTest {
    @get:Rule val temp = TemporaryFolder()
    private val video = source(1, 10001).copy(width = 1280, height = 720, rotation = 0)
    private val moving = Span(video, 1000, 9001, Framing(turns = 1))
    private val clip = Clip(listOf(moving))
    private val original = Project("Timing", clips = listOf(clip))
    private val slow = original.edit(EditorAction.SetSpeed(clip.id, 0, Speed.HALF))
    private val pause = EditorAction.FreezeFrame(slow.clips.single().id, 0, 6000, 2000, 4000)

    @Test fun playedClockMapsToClippedPlayerAndSourceAtEverySpeed() {
        val fast = moving.copy(speed = Speed.DOUBLE)
        val timeline = Timeline(listOf(Clip(listOf(fast)), slow.clips.single()))
        assertEquals(20003L, timeline.durationMs)
        assertEquals(PlayPosition(1, 0), timeline.position(4001))
        assertEquals(9000L, fast.frameMs(4000))
        assertEquals(9000L, fast.frameMs(4001))
        assertEquals(8001L, fast.playerMs(4001))
        assertEquals(4001L, fast.timelineMs(8001))
        val half = timeline.spans.last()
        assertEquals(9000L, half.frameMs(16002))
        assertEquals(1000L, half.frameMs(1))
        assertEquals(1275L, half.frameMs(550))
        assertEquals(550L, half.timelineMs(275))
        assertEquals(275L, timeline.seekWithin(1, video.source, 1275))
        assertTrue(1275L in timeline.sourceMarks(clip, Edge.START, 4551))
        assertEquals(0L, fast.playerMs(-1))
        assertEquals(8001L, fast.playerMs(Long.MAX_VALUE))
        assertFalse(original.timeline.retimed)
        assertSame(original, original.edit(EditorAction.SetSpeed(clip.id, 0, Speed.NORMAL)))
    }

    @Test fun playedTimeRoundsOnceAcrossOddFastCutsHoldsAndSlowMotion() {
        val clips = List(480) {
            Clip(listOf(Span(video, 0, 251, speed = Speed.DOUBLE, reversed = true),
                Span(video, 251, 252, holdMs = 100), Span(video, 251, 502, speed = Speed.HALF)))
        }
        val t = Timeline(clips)
        // 125.5 + 100 + 502 ms per group, not 728 ms per group.
        assertEquals(349440L, t.durationMs)
        assertEquals(349200L, t.playedMs)
        assertEquals(349200000L, t.durationUs)
        for (i in clips.indices) {
            val start = t.startMs(i)
            val expected = i * 727500L
            assertEquals(expected, t.playedStartUs(3 * i))
            assertEquals(expected + 125500, t.playedStartUs(3 * i + 1))
            assertEquals((expected + 500) / 1000, t.playedPositionMs(start))
            assertEquals((expected + 226000) / 1000, t.playedPositionMs(start + 226))
        }
        assertEquals(t.playedMs, t.playedPositionMs(t.durationMs))
    }

    @Test fun adjacentHalfMillisecondPiecesKeepIndependentEditPositions() {
        val a = Span(video, 0, 1, speed = Speed.DOUBLE)
        val clip = Clip(listOf(a, a.copy(fromMs = 1, untilMs = 2)))
        val t = Timeline(listOf(clip))
        assertEquals(1L, clip.playedMs)
        assertEquals(2L, t.durationMs)
        assertEquals(PlayPosition(1, 0), t.position(1))
        assertEquals(500L, t.playedStartUs(1))
        assertEquals(1000L, Timeline(clip.split(1)).durationUs)
        assertEquals(listOf(0L, 1L, 1L), (0L..2L).map(t::playedPositionMs))
        assertEquals(0L, Timeline(emptyList()).playedPositionMs(1))
    }

    @Test fun splitAndJoinRespectRatesRoundingAndOriginalTrimHandles() {
        for (speed in Speed.entries) {
            val group = Clip(listOf(moving, moving.copy(speed = speed)))
            val halves = group.split(8001 + 1234L)
            assertEquals(group.lengthMs, halves.sumOf { it.lengthMs })
            assertEquals(group.spans, halves.first().join(halves.last()).spans)
            assertEquals(speed, halves.last().first.speed)
            assertEquals(halves.first().last.untilMs, halves.last().first.fromMs)
            assertEquals(0L, halves.last().trim(Edge.START, 0).first.fromMs)
        }
        val first = Clip(listOf(Span(video, 0, 999, speed = Speed.DOUBLE)))
        val second = Clip(listOf(Span(video, 999, 2000, speed = Speed.DOUBLE)))
        assertEquals(1001L, first.join(second).lengthMs)
        assertEquals(2, first.join(Clip(listOf(Span(video, 999, 2000)))).spans.size)
        assertEquals(2, first.join(second).spans.size)
        assertEquals(2, slow.clips.single().split(3).first().lengthMs)
        assertFalse(slow.clips.single().canSplit(1))
        assertTrue(slow.clips.single().canSplit(2))
        assertThrows(IllegalArgumentException::class.java) { slow.clips.single().split(1) }
    }

    @Test fun rollingChangesBothSourceEdgesOnACommonGridAndPreservesPlayedLength() {
        for (a in Speed.entries) for (b in Speed.entries) {
            val left = Clip(listOf(moving.copy(speed = a)))
            val right = Clip(listOf(moving.copy(speed = b)))
            val junction = Junction(left, right, left.lengthMs)
            for (delta in listOf(junction.range.first, -2L, 0L, 2L, junction.range.last)) {
                val (earlier, later) = junction.shift(delta)
                assertEquals(left.lengthMs + delta, earlier.lengthMs)
                assertEquals(right.lengthMs - delta, later.lengthMs)
                assertEquals(if (delta < 0) later.first.fromMs else earlier.last.untilMs - 1, junction.previewMs(delta))
            }
            if (Speed.HALF in listOf(a, b)) {
                assertEquals(-10L, junction.snapShift(-11, 0, 0))
                assertEquals(10L, junction.snapShift(11, junction.timeMs + 12, 2, -9L..11L))
                assertThrows(IllegalArgumentException::class.java) { junction.shift(11) }
            }
            assertThrows(IllegalArgumentException::class.java) { junction.shift(junction.range.last + 1) }
        }
    }

    @Test fun freezeInsertsOneSilentClipAndDoesNotConsumeMovingFootage() {
        val edit = slow.edit(pause)
        val (first, still, last) = edit.clips
        val held = still.first
        assertEquals(listOf(6000L, 2000L, 10002L), edit.clips.map { it.lengthMs })
        assertEquals(slow.clips.single().spans, first.join(last).spans)
        assertEquals(4000L, held.fromMs)
        assertEquals(moving.framing, held.framing)
        assertEquals(4000L, held.frameMs(1999))
        assertEquals(1999L, held.playerMs(1999))
        assertFalse(Timeline(listOf(still)).hasAudio)
        assertTrue(edit.timeline.hasAudio)
        assertEquals(slow.clips, edit.edit(EditorAction.Undo).clips)
        assertEquals(edit.clips, edit.edit(EditorAction.Undo).edit(EditorAction.Redo).clips)
        val resize = edit.edit(EditorAction.FreezeFrame(still.id, 0, 999, 3000, 4000))
        assertEquals(19002L, resize.timeline.durationMs)
        assertEquals(3, resize.clips.size)
        assertEquals(4000L, resize.clips[1].first.frameMs(2500))
        val (l, r) = still.split(550)
        assertFalse(still.canSplit(99))
        assertTrue(still.canSplit(1900))
        assertFalse(still.canSplit(1901))
        assertEquals(still.spans, l.join(r).spans)
        assertEquals(18002L, edit.edit(EditorAction.Roll(first.id, still.id, 900)).timeline.durationMs)
        assertEquals(18002L, edit.edit(EditorAction.Roll(still.id, last.id, -800)).timeline.durationMs)
        assertThrows(IllegalArgumentException::class.java) { edit.edit(EditorAction.SetSpeed(still.id, 0, Speed.HALF)) }
        assertThrows(IllegalArgumentException::class.java) { still.trim(Edge.START, 3000) }
    }

    @Test fun undoAndRedoAnchorJoinedSpeedEditsAndSelectTheInsertedOrResizedStill() {
        val grouped = Clip(listOf(moving, moving))
        val before = Project("Project", clips = listOf(clip, grouped))
        val fast = before.edit(EditorAction.SetSpeed(grouped.id, 1, Speed.DOUBLE))
        val rate = fast.history.last()
        assertEquals(17002L, rate.timeAnchor(18002, fast.timeline, false))
        assertEquals(18002L, rate.timeAnchor(17002, before.timeline, true))
        assertEquals(16002L, rate.timeAnchor(0, fast.timeline, false))
        val freeze = fast.edit(pause.copy(id = fast.clips.last().id, piece = 1, localMs = 710, frameMs = 2420))
        val insert = freeze.history.last()
        val selected = requireNotNull(insert.timeAnchor(0, freeze.timeline, false))
        assertEquals(16712L, selected)
        assertEquals(freeze.clips[2], freeze.timeline.clipAt(selected))
        assertEquals(selected, insert.timeAnchor(selected + 600, fast.timeline, true))
        val resize = freeze.edit(pause.copy(id = freeze.clips[2].id, localMs = 400, durationMs = 200, frameMs = 2420))
        assertEquals(selected, resize.history.last().timeAnchor(selected + 400, resize.timeline, false))
        for (offset in listOf(0L, 16002L)) {
            val edge = slow.edit(pause.copy(localMs = offset, frameMs = if (offset == 0L) 1000 else 9000))
            assertEquals(offset, edge.history.last().timeAnchor(0L, edge.timeline, false))
        }
    }

    @Test fun freezeAtEndpointsAndInsideJoinedFastFootageStaysInRange() {
        for ((offset, frame) in listOf(0L to 1000L, 16002L to 9000L)) {
            val edit = slow.edit(pause.copy(localMs = offset, frameMs = frame))
            assertEquals(2, edit.clips.size)
            assertEquals(frame, edit.timeline.spans.single { it.frozen }.fromMs)
            assertEquals(slow.timeline.spans, edit.timeline.spans.filterNot { it.frozen })
        }
        val grouped = Clip(listOf(moving, moving.copy(speed = Speed.DOUBLE)))
        val edit = Project("Join", clips = listOf(grouped)).edit(pause.copy(id = grouped.id, piece = 1, localMs = 444, frameMs = 1888))
        assertEquals(1888L, edit.clips[1].first.fromMs)
        assertEquals(14002L, edit.timeline.durationMs)
        assertEquals(grouped.spans, edit.clips.first().join(edit.clips.last()).spans)
    }

    @Test fun nearestFreezeSampleStaysInsideTrimWithoutMovingTheCut() {
        val span = moving.copy(fromMs = 1001, untilMs = 4000)
        val samples = sequenceOf(1_000_000L, 1_083_333L, 1_041_667L, 4_000_000L, 3_958_333L)
        assertEquals(1041L, span.freezeSampleMs(1001, samples))
        assertEquals(3958L, span.freezeSampleMs(3999, samples))
        assertEquals(1970L, span.freezeSampleMs(2000, sequenceOf(2_030_000, 1_970_000)))
        assertNull(span.freezeSampleMs(1001, sequenceOf(1_000_999, 4_000_000)))
        val held = slow.edit(pause.copy(frameMs = 3980))
        assertEquals(3980L, held.clips[1].first.fromMs)
        assertEquals(4000L, held.clips[0].last.untilMs)
        assertEquals(4000L, held.clips[2].first.fromMs)
        assertThrows(IllegalArgumentException::class.java) { slow.edit(pause.copy(frameMs = moving.untilMs)) }
    }

    @Test fun timelineTilesStayBoundedByFourSourceSecondsAndExcludeSoundFromHolds() {
        val scene = slow.edit(pause).timeline
        val hold = requireNotNull(PreviewSlice.near(scene, 7800))
        assertEquals(1L, hold.lengthMs)
        assertEquals(2000L, hold.playedMs)
        assertEquals(6000L, hold.timelineMs)
        val quiet = PreviewCache(temp.root)
        val audible = hold.copy(span = hold.span.copy(holdMs = 0))
        assertNotEquals(quiet.key(hold, 2), quiet.key(audible, 2))
        val half = requireNotNull(PreviewSlice.near(scene, 16200))
        assertEquals(16000L, half.timelineMs)
        assertEquals(8000L, half.fromMs)
        assertEquals(2002L, half.playedMs)
        val fast = Timeline(listOf(Clip(listOf(moving.copy(speed = Speed.DOUBLE)))))
        val tile = requireNotNull(PreviewSlice.near(fast, 2100))
        assertEquals(2000L, tile.timelineMs)
        assertEquals(2000L, tile.playedMs)
        assertEquals(4000L, tile.lengthMs)
    }

    @Test fun reopenBackupRelinkRecoveryAndRedoPreserveSpeedAndThreeClipSplice() {
        val store = ProjectStore(temp.root)
        val edit = slow.edit(pause)
        store.commit(null, edit)
        val undone = store.open(edit.id).edit(EditorAction.Undo)
        store.commit(edit, undone)
        val reopened = store.open(edit.id)
        assertEquals(edit.clips, reopened.edit(EditorAction.Redo).clips)
        val bytes = ByteArrayOutputStream()
        ProjectBackup.write(reopened, BackupOptions(false, true), bytes, {}, { error("footage") }) { _, _ -> }
        val restored = ProjectBackup.read(bytes.toByteArray().inputStream(), {}, { _, _, _ -> error("copy") })
        val linked = restored.relink(restored.timeline.sources.single(), video).edit(EditorAction.Redo)
        assertEquals(edit.timeline.spans, linked.timeline.spans)
        val copy = RecoveryCopy(video, video.copy(source = source(2).source, width = 640, height = 360),
            RecoveryQuality.LOW, "a".repeat(64), "b".repeat(64))
        val recovered = linked.timeline.withRecovery(listOf(copy))
        assertEquals(18002L, recovered.durationMs)
        assertEquals(4000L, recovered.spans[1].frameMs(1600))
        assertEquals(640, recovered.spans[1].media.width)
        assertEquals(original.timeline.spans, linked.edit(EditorAction.Undo).edit(EditorAction.Undo).timeline.spans)
    }

    @Test fun timeChangesDisableCopyAndSeparateSourceFromEditedRateLimits() {
        val input = SourceFormat(video, "video/avc", 24.0, 4000000, "audio/mp4a-latm", 128000, 1, 3, 0L)
        val range = EncoderRange("test", VideoCodec.AVC, video.dimensions(), 1.0, 30.0, 1000, 10000000)
        val fast = Timeline(listOf(Clip(listOf(Span(video, speed = Speed.DOUBLE)))))
        val catalog = OutputCatalog(fast, mapOf(video.source to input), listOf(range), setOf(VideoCodec.AVC), true)
        assertFalse(catalog.canCopyVideo(OutputSettings()))
        assertFalse(catalog.supported(OutputSettings()))
        assertTrue(catalog.supported(OutputSettings(rate = 30)))
        assertTrue(30 in catalog.rates)
        assertEquals(48f, catalog.editedRate(OutputSettings()))
        assertEquals(30f, catalog.editedRate(OutputSettings(rate = 30)))
        assertFalse(30 in catalog.proxyRates)
        val still = catalog.copy(timeline = Timeline(listOf(Clip(listOf(Span(video, 0, 1, holdMs = 1000))))), aac = false)
        assertFalse(still.canCopyVideo(OutputSettings()))
        assertTrue(still.supported(OutputSettings()))
        assertEquals(24f, still.editedRate(OutputSettings()))
        assertFalse(still.supported(OutputSettings.quickProxy, true))
        val half = catalog.copy(timeline = Timeline(listOf(Clip(listOf(Span(video, speed = Speed.HALF))))))
        assertTrue(half.rates.isEmpty())
        assertEquals(12f, half.editedRate(OutputSettings()))
        assertTrue(15 in half.proxyRates)
    }

    @Test fun previewFrameBudgetAccountsForSpeedEvenWhenTheSourceProxyIsAlreadyCapped() {
        val proxy = ProxyVideo(video, ProxySize(640, 360), temp.newFile(), 100, null, OutputSettings(side = 360, rate = 15))
        val sessions = mapOf(video.source to proxy)
        val target = PreviewQuality(side = 360, rate = 15)
        assertFalse(target.remaining(slow.timeline, sessions).effects)
        val fast = original.edit(EditorAction.SetSpeed(clip.id, 0, Speed.DOUBLE))
        assertEquals(PreviewQuality(rate = 15), target.remaining(fast.timeline, sessions))
        val held = slow.edit(pause).clips[1]
        assertFalse(target.remaining(Timeline(listOf(held)), sessions).effects)
    }

    @Test fun frozenV3BackupRestoresSpeedAndSilentHoldWithoutTheWriter() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use {
            it.writeBytes("FEBA"); it.writeInt(3); it.writeUTF("Timing"); it.writeInt(20); it.writeInt(0)
            it.writeBoolean(false); it.writeBoolean(false); it.writeUTF("AUTO"); it.writeUTF("BLACK")
            it.writeInt(1); it.writeUTF("Synthetic"); it.writeLong(5000); it.writeInt(1280); it.writeInt(720)
            it.writeBoolean(true); it.writeInt(0); it.writeLong(-1)
            it.writeInt(1); it.writeInt(2)
            it.writeInt(0); it.writeLong(100); it.writeLong(3100); it.write(ByteArray(6)); it.writeUTF("DOUBLE"); it.writeLong(0)
            it.writeInt(0); it.writeLong(3100); it.writeLong(3101); it.write(ByteArray(6)); it.writeUTF("NORMAL"); it.writeLong(600)
            it.writeInt(1); it.writeInt(0); it.writeInt(0)
            it.writeLong(CRC32().apply { update(bytes.toByteArray()) }.value)
        }
        val restored = ProjectBackup.read(bytes.toByteArray().inputStream(), {}, { _, _, _ -> error("copy") })
        assertEquals(2100L, restored.timeline.durationMs)
        assertEquals(Speed.DOUBLE, restored.timeline.spans.first().speed)
        assertEquals(3100L, restored.timeline.spans.last().frameMs(555))
        assertFalse(restored.timeline.spans.last().hasAudio)
    }

    @Test fun invalidOrUnboundedTimingNeverBecomesPlayable() {
        assertThrows(IllegalArgumentException::class.java) { pause.copy(durationMs = 0) }
        assertThrows(IllegalArgumentException::class.java) { pause.copy(durationMs = 30001) }
        assertThrows(IllegalArgumentException::class.java) { slow.edit(pause.copy(localMs = 16003)) }
        assertThrows(IllegalArgumentException::class.java) { slow.edit(pause.copy(piece = 1)) }
        assertThrows(IllegalArgumentException::class.java) { Span(video.copy(width = 3840, height = 2160), 0, 1, holdMs = 100) }
        assertThrows(IllegalArgumentException::class.java) { Timeline(listOf(Clip(listOf(Span(video.copy(durationMs = Long.MAX_VALUE / 1000), speed = Speed.HALF))))) }
        for ((speed, hold) in listOf("UNKNOWN" to 0L, "HALF" to 1000L, "NORMAL" to -1L, "NORMAL" to 30001L)) {
            val record = ByteArrayOutputStream()
            DataOutputStream(record).use { out ->
                out.writeLong(100); out.writeLong(101); out.write(ByteArray(6)); out.writeUTF(speed); out.writeLong(hold)
            }
            assertThrows(IllegalArgumentException::class.java) { DataInputStream(record.toByteArray().inputStream()).readPiece(video, 3) }
        }
    }
}
