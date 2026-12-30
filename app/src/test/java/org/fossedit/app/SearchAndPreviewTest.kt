// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import java.io.File
import java.util.Locale
import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SearchAndPreviewTest {
    @get:Rule val temp = TemporaryFolder()
    private val a = SearchItem("timeline.trim", Section.EDITOR, "Trim", aliases = "cut shorten recortar")
    private val b = SearchItem("timeline.split", Section.EDITOR, "Split", aliases = "cut divide dividir")
    private val c = SearchItem("project.open", Section.PROJECTS, "Café cut")
    private val items = listOf(a, b, c)
    private val all = Section.entries.toSet()
    private fun find(q: String, scope: Set<Section> = all) = search(items, q, scope, ResultOrder.ALPHABETICAL, Usage(), Locale.US)

    @Test fun localScopeRelatedWordsTyposAndTranslatedNames() {
        assertEquals(listOf(b, a), find("CUT", setOf(Section.EDITOR)))
        assertEquals(listOf(c, b, a), find("cut"))
        assertEquals(listOf(c), find("cafe cut"))
        for (q in listOf("splti", "slit", "splitt", "splut", "dividir")) assertEquals(listOf(b), find(q))
        assertEquals(listOf(a), find("RECORTAR"))
        assertTrue(find("split", setOf(Section.PROJECTS)).isEmpty())
        assertTrue(find("unrelated").isEmpty())
    }

    @Test fun recentsRoundTripOnlyStableKeysAndAreIndependentOfEdits() {
        val project = Project("Private title").append(source(12))
        val usage = Usage().touch(c.key, a.key).touch(b.key).touch(a.key, project.title, "content://example/document/123")
        assertEquals(listOf(a.key, b.key, c.key), usage.keys)
        assertEquals(usage, Usage.parse(usage.keys.joinToString(" ")))
        assertEquals(items, search(items, "", all, ResultOrder.RECENT, usage))
        assertEquals(listOf(c, b, a), search(items, "", all, ResultOrder.RECENT, Usage(), Locale.US))
        assertTrue(project.canUndo)
    }

    private val fast = DeviceProbe(6000, 1300, false, 10000, true, true, 120, false)

    @Test fun adaptivePreviewUsesDeviceSignalsWithoutOverridingEitherManualControl() {
        val auto = PreviewOptions()
        assertEquals(PreviewQuality(), auto.choose(fast, false))
        assertEquals(PreviewQuality(540, 24), auto.choose(fast.copy(totalMiB = 3000), false))
        for (probe in listOf(fast.copy(freeMiB = 32), fast.copy(decoderSupported = false), fast.copy(hot = true),
            fast.copy(lowMemory = true), fast.copy(firstFrameMs = 1100))) {
            assertEquals(PreviewQuality(360, 15), auto.choose(probe, false))
            assertEquals(PreviewQuality(0, 15), auto.copy(side = 0).choose(probe, false))
            assertEquals(PreviewQuality(360, 30), auto.copy(rate = 30).choose(probe, false))
        }
        assertEquals(PreviewQuality(360, 15), auto.choose(fast, true))
        assertEquals(PreviewQuality(720, 0), PreviewOptions(720, 0).choose(fast, true))
        assertThrows(IllegalArgumentException::class.java) { PreviewOptions(720, -1) }
    }

    @Test fun beforeAndAfterSamplesAreSeparateAndFallbackLeavesPreferencesIntact() {
        val before = PreviewSample(firstFrameMs = 380, heapMiB = 63, drops = 7, playMs = 4200)
        val changed = PreviewStatus(sample = before, options = PreviewOptions(360, 24)).applyQuality()
        assertEquals(before, changed.previous)
        assertEquals(PreviewSample(PreviewQuality(360, 24)), changed.sample)
        val direct = changed.copy(fallback = true).applyQuality()
        assertFalse(direct.quality.effects)
        assertEquals(changed.options, direct.options)
        assertEquals(before, direct.previous)
    }

    private val project = Project("Timeline").append(source(1, 9200)).append(source(2))
    private val tail = PreviewSlice.near(project.timeline, 9200 - 1L)!!

    @Test fun slicesNeverCrossAnEditEvenWhenGroupedAndPeaksExcludeTrimmedSamples() {
        val joined = project.edit(EditorAction.Join(project.clips.first().id))
        assertEquals(tail, PreviewSlice.near(joined.timeline, 9150))
        assertEquals(8000L, tail.fromMs)
        assertEquals(9200L, tail.untilMs)
        assertEquals(0L, PreviewSlice.near(joined.timeline, 9200)!!.fromMs)
        assertEquals(13200L, PreviewSlice.near(joined.timeline, joined.timeline.durationMs)!!.timelineMs)
        assertNull(PreviewSlice.near(Timeline(emptyList()), 0))
        val peaks = Peaks(tail)
        peaks.append(7999999, 1f); peaks.append(9200000, 1f)
        assertFalse(peaks.hasSamples)
        peaks.append(8000000, -0.75f); peaks.append(8000100, 0.25f); peaks.append(9199999, 2f)
        assertEquals(95, peaks.buckets.first().toInt())
        assertEquals(127, peaks.buckets.last().toInt())
        assertEquals(2, peaks.buckets.count { it != 0.toByte() })
    }

    @Test fun editedRangesAndSourceVersionsNeverReuseStaleThumbnails() {
        val dir = temp.newFolder()
        val cache = PreviewCache(dir) { 300L shl 20 }
        val key = cache.key(tail, 1)
        val tile = Tile(byteArrayOf(1, 2), ByteArray(80) { it.toByte() })
        assertTrue(cache.put(key, tile))
        assertArrayEquals(tile.peaks, cache.get(key)!!.peaks)
        assertArrayEquals(tile.jpeg, cache.get(key)!!.jpeg)
        assertNull(cache.get(cache.key(tail, 2)))
        val shorter = project.edit(EditorAction.Trim(project.clips.first().id, Edge.END, 9000))
        assertNull(cache.get(cache.key(PreviewSlice.near(shorter.timeline, 8800)!!, 1)))
        val damaged = File(dir, "$key.tile")
        damaged.writeBytes(damaged.readBytes().apply { this[11] = 123 })
        assertNull(cache.get(key))
        assertEquals(0, cache.size())
    }

    @Test fun constrainedStorageEvictsOnlyOwnedFilesAndNeverTouchesProjectsOrHistory() {
        var free = (64L shl 20) + 3200
        val cache = PreviewCache(temp.root) { free }
        val unrelated = File(temp.root, "unknown.tile").apply { writeText("keep") }
        val store = ProjectStore(temp.root)
        store.commit(null, project)
        val tile = Tile(ByteArray(60), byteArrayOf())
        val old = cache.key(tail, 1)
        val fresh = cache.key(tail, 2)
        assertTrue(cache.put(old, tile))
        assertTrue(cache.put(fresh, tile))
        assertNull(cache.get(old))
        assertTrue(cache.size() in 1L..100)
        free = 0L
        assertFalse(cache.put(old, tile))
        assertThrows(IllegalArgumentException::class.java) { cache.put("../file", tile) }
        cache.clear()
        assertEquals(0L, cache.size())
        assertEquals("keep", unrelated.readText())
        assertEquals(project, store.open(project.id))
    }
}
