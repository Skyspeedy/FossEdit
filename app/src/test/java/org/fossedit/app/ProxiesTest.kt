// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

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

class ProxiesTest {
    @get:Rule val temp = TemporaryFolder()
    private val original = source(1)
    private val key = "a".repeat(64)
    private fun cache(budget: Long = 1000L) = ProxyCache(temp.root, { ProxyCache.RESERVE * 2 }, budget)

    @Test fun cappedProxiesSkipRedundantEffectsWithoutDisablingThemForOtherClips() {
        val one = Project("Test").append(original)
        val file = cache().store(30)
        val video = ProxyVideo(original, ProxySize(360, 640), file, file.length(), 1L, OutputSettings(side = 360, rate = 15))
        val map = mapOf(original.source to video)
        val auto = PreviewQuality(540, 24)
        assertEquals(PreviewQuality(), auto.remaining(one.timeline, map))
        assertEquals(PreviewQuality(0, 12), PreviewQuality(360, 12).remaining(one.timeline, map))
        assertEquals(auto, auto.remaining(one.append(source(2)).timeline, map))
        assertEquals(PreviewQuality(0, 24), auto.remaining(one.timeline, map.mapValues { video.copy(settings = OutputSettings.quickProxy) }))
    }

    @Test fun trimSeeksReuseTheLoadedCutOnlyInsideItsTrueHalfOpenSourceRange() {
        val spans = listOf(Span(original, 300, 700), Span(source(2)), Span(original, 900, 4100))
        val timeline = Timeline(listOf(Clip(spans)))
        assertEquals(0L, timeline.seekWithin(0, original.source, 300))
        assertEquals(3199L, timeline.seekWithin(2, original.source, 4099))
        assertNull(timeline.seekWithin(0, original.source, 700))
        assertNull(timeline.seekWithin(1, original.source, 450))
        assertNull(timeline.seekWithin(2, original.source, 899))
        assertNull(timeline.seekWithin(-1, original.source, 900))
    }

    private fun ProxyCache.store(bytes: Int, id: String = key, keep: Set<File> = emptySet()): File {
        val pending = begin(keep)
        try {
            pending.writeBytes(ByteArray(bytes) { it.toByte() })
            return publish(id, pending, keep) {}
        } finally { abandon(pending) }
    }

    @Test fun displayOrientationEvenPixelsAndNoUpscaling() {
        assertEquals(ProxySize(360, 640), ProxySize.forVideo(original))
        assertEquals(ProxySize(640, 360), ProxySize.forVideo(original.copy(rotation = 0)))
        assertEquals(ProxySize(360, 360), ProxySize.forVideo(original.copy(width = 800, height = 800)))
        assertNull(ProxySize.forVideo(original.copy(width = 640, height = 360)))
        assertNull(ProxySize.forVideo(original.copy(width = 2048, height = 20)))
        val size = ProxySize.forVideo(original.copy(width = 854, height = 481))!!
        assertTrue(size.height <= 640 && size.width <= 360 && size.width % 2 == 0 && size.height % 2 == 0)
    }

    @Test fun editsReapplyFullSourcePreviewsWithoutTouchingTheExportCutListOrSavedReferences() {
        val project = Project("Sample").append(original)
        val cuts = project.edit(EditorAction.Split(project.clips.first().id, 2000))
        val mixed = cuts.edit(EditorAction.Duplicate(cuts.clips[0].id)).append(source(2).copy(width = 360, height = 240))
        assertEquals(listOf(original), mixed.timeline.proxyInputs())
        val file = cache().store(32)
        val map = mapOf(original.source to ProxyVideo(original, ProxySize(360, 640), file, file.length(), 12))
        assertEquals(map, mixed.timeline.retainProxies(map))
        val store = ProjectStore(temp.newFolder())
        store.commit(null, mixed)
        assertEquals(listOf(Span(original, 0, 2000), Span(original, 0, 2000), Span(original, 2000, 5000)),
            store.open(mixed.id).timeline.spans.take(3))
        val moved = mixed.relink(original.source, original.copy(source = LocalContentUri("content://test/moved")))
        assertTrue(moved.timeline.retainProxies(map).isEmpty())
        assertTrue(mixed.timeline.retainProxies(map.mapValues { it.value.copy(original = original.copy(durationMs = 17)) }).isEmpty())
        assertEquals(setOf(original.source), mixed.timeline.unavailable(setOf(source(2).source),
            mapOf(source(2).source to mixed.clips.last().first.media)))
    }

    @Test fun cacheHitsAreBoundToBothSourceContentAndCompleteOutputBytes() {
        val bytes = ByteArray(140000) { it.toByte() }
        val first = streamDigest(bytes.inputStream(), {})
        bytes[87001]++
        val changed = streamDigest(bytes.inputStream(), {})
        val cache = cache()
        val file = cache.store(50, first)
        assertEquals(file, cache.find(first) {})
        assertNull(cache.find(changed) {})
        file.writeBytes(ByteArray(50))
        assertNull(cache.find(first) {})
        assertFalse(file.exists())
        assertThrows(IllegalArgumentException::class.java) { cache.find("../unknown") {} }
    }

    @Test fun cancelledOrEmptyFilesCannotBePublishedAndInterruptedWorkIsReclaimed() {
        val cache = cache()
        val pending = cache.begin(emptySet())
        pending.writeBytes(ByteArray(180000))
        var reads = 0
        assertThrows(CancellationException::class.java) {
            cache.publish(key, pending, emptySet()) { if (++reads > 1) throw CancellationException() }
        }
        assertNull(cache.find(key) {})
        val interrupted = File(temp.root, "making-${newId()}.part.mp4").apply { writeText("partial") }
        assertTrue(cache.cleanInterrupted())
        assertTrue(pending.exists())
        assertFalse(interrupted.exists())
        cache.abandon(pending)
        assertThrows(IOException::class.java) { cache.store(0) }
        assertEquals(0L, cache.size())
    }

    @Test fun evictOnlyRebuildableInactiveEntriesAndRefuseAnOversizeBatch() {
        val cache = cache(80)
        val protected = cache.store(40)
        val old = cache.store(30, "b".repeat(64))
        val kept = cache.store(35, "c".repeat(64), setOf(protected))
        assertTrue(protected.exists())
        assertFalse(old.exists())
        val large = assertThrows(MediaFailure::class.java) {
            cache.store(20, "d".repeat(64), setOf(protected, kept))
        }
        assertEquals(Problem.PROXY_LIMIT, large.problem)
        assertEquals(75L, cache.size())
        val low = ProxyCache(temp.root, { ProxyCache.RESERVE - 1 })
        assertEquals(Problem.LOW_SPACE, assertThrows(MediaFailure::class.java) { low.begin(setOf(protected, kept)) }.problem)
        assertTrue(kept.exists() && protected.exists())
    }

    @Test fun sizeFirstCleanupExcludesForeignNamesAndActiveTranscodesEvenWithTheSameTotal() {
        val cache = cache()
        val preview = PreviewCache(temp.newFolder()) { 300L shl 20 }
        val editing = EditingCache(preview, cache)
        val foreign = File(temp.root, "other.mp4").apply { writeText("private") }
        val project = Project("Cut").append(original)
        val store = ProjectStore(temp.newFolder())
        store.commit(null, project)
        assertTrue(preview.put(preview.key(PreviewSlice.near(project.timeline, 0)!!, 10), Tile(byteArrayOf(1), byteArrayOf())))
        val file = cache.store(42)
        val shown = editing.size()
        assertEquals(42L, shown.proxies)
        assertTrue(shown.tiles > 0)
        val active = cache.begin(emptySet())
        assertFalse(editing.clear(shown))
        cache.abandon(active)
        assertFalse(editing.clear(CacheSize(shown.tiles + 1, shown.proxies - 1)))
        assertTrue(file.isFile)
        assertTrue(editing.clear(shown))
        assertEquals(0L, editing.size().total)
        assertEquals("private", foreign.readText())
        assertEquals(project, store.open(project.id))
    }
}
