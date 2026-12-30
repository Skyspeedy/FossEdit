// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.*
import org.fossedit.app.model.EditorState
import org.junit.Assert.*
import org.junit.Test

class OutputSettingsTest {
    private val clip = source(1)
    private val format = SourceFormat(clip, "video/avc", 30.0, 8_000_000, "audio/mp4a-latm", 128_000, 1, 3, 0L)
    private val original = OutputSettings()
    private val smaller = OutputSettings(side = 360, rate = 15, bitrate = 1_000_000)
    private val hd = EncoderRange("one", VideoCodec.AVC, Dimensions(1080, 1920), 1.0, 30.0, 128_000, 12_000_000)
    private val sd = hd.copy(size = Dimensions(360, 640))
    private fun catalog(span: Span = Span(clip), encoders: List<EncoderRange> = listOf(hd, sd)) =
        OutputCatalog(Timeline(listOf(Clip(listOf(span)))), mapOf(clip.source to format), encoders,
            setOf(VideoCodec.AVC, VideoCodec.HEVC), true)

    @Test fun separateDefaultsRotationAndNoInventedDetail() {
        assertTrue(EditorState().proxies.isEmpty())
        assertEquals(original, EditorAction.ExportMp4("id", 4).settings)
        assertEquals(VideoCodec.AVC, original.codec)
        assertEquals(Dimensions(1080, 1920), original.size(clip))
        assertEquals(Dimensions(360, 640), smaller.size(clip))
        assertEquals(Dimensions(854, 480), Dimensions(1920, 1080).smaller(480))
        assertFalse(catalog().supported(OutputSettings(side = 1080)))
        assertFalse(catalog().supported(OutputSettings(rate = 30)))
        assertFalse(catalog().supported(OutputSettings(bitrate = 12_000_000)))
        assertThrows(IllegalArgumentException::class.java) { OutputSettings(bitrate = -1) }
        assertFalse(catalog().supported(original, proxy = true))
    }

    @Test fun cannotMixOneEncodersRateWithAnothersBitrateOrUseAnUnmuxableCodec() {
        val a = sd.copy(maxRate = 15.0)
        val b = sd.copy(name = "two", maxBits = 500_000)
        val c = catalog(encoders = listOf(a, b))
        assertTrue(c.supported(smaller))
        assertEquals(listOf("one"), c.candidates(smaller))
        assertFalse(c.supported(smaller.copy(rate = 24)))
        assertTrue(c.supported(smaller.copy(rate = 24, bitrate = 500_000)))
        assertFalse(c.copy(aac = false).supported(smaller))
        val hevc = smaller.copy(codec = VideoCodec.HEVC)
        assertFalse(c.supported(hevc))
        val withHevc = c.copy(encoders = listOf(a.copy(codec = VideoCodec.HEVC)))
        assertTrue(withHevc.supported(hevc))
        assertFalse(withHevc.copy(mp4Video = setOf(VideoCodec.AVC)).supported(hevc))
        assertFalse(withHevc.supported(hevc, proxy = true))
    }

    @Test fun videoCopyRequiresOneExactSyncCutMatchingCodecAndNoSliders() {
        val head = catalog(Span(clip, 0, 3000), emptyList())
        assertTrue(head.supported(original))
        val middle = catalog(Span(clip, 1000, 3000), emptyList())
        assertFalse(middle.supported(original))
        assertFalse(middle.copy(formats = mapOf(clip.source to format.copy(syncAtMs = 999))).canCopyVideo(original))
        val exact = middle.copy(formats = mapOf(clip.source to format.copy(syncAtMs = 1000)))
        assertTrue(exact.canCopyVideo(original))
        assertFalse(exact.canCopyVideo(original.copy(rate = 24)))
        assertFalse(exact.canCopyVideo(OutputSettings(codec = VideoCodec.HEVC)))
        val twice = Project("Test").append(clip).append(clip)
        assertFalse(head.copy(timeline = twice.timeline).canCopyVideo(original))
    }

    @Test fun proxyStorageUsesFullSourcesOnceWhereasExportUsesEditedTime() {
        val p = Project("Test").append(clip)
        val trim = p.edit(EditorAction.Trim(p.clips.single().id, org.fossedit.app.actions.Edge.END, 2000))
        val pair = trim.edit(EditorAction.Duplicate(trim.clips.single().id))
        val c = catalog().copy(timeline = pair.timeline)
        assertEquals(564_000L, c.estimate(smaller))
        assertEquals(705_000L, c.estimate(smaller, proxy = true))
        assertEquals(2_064_000L, c.estimate(smaller.copy(bitrate = null, side = null)))
        val unknown = clip.copy(sizeBytes = null)
        val u = c.copy(timeline = Project("Test").append(unknown).timeline,
            formats = mapOf(clip.source to format.copy(video = unknown, videoBps = null, fps = null)))
        assertNull(u.estimate(original))
        assertTrue(u.rates.isEmpty() && u.bitrates.isEmpty())
        assertFalse(u.supported(smaller))
    }

    @Test fun aCustomPreviewDoesNotReuseTheWrongRateBitrateOrResolution() {
        val key = "a".repeat(64)
        val quick = OutputSettings.quickProxy
        assertEquals(key, quick.proxyKey(key))
        assertEquals(5, listOf(quick, smaller, smaller.copy(rate = 12), smaller.copy(bitrate = 500_000),
            smaller.copy(side = 240)).map { it.proxyKey(key) }.distinct().size)
        assertEquals(ProxySize(240, 426), ProxySize.forVideo(clip, 240))
        assertFalse(smaller.validFrameCount(0, 8000))
        assertTrue(smaller.validFrameCount(120, 8000))
        assertFalse(smaller.validFrameCount(240, 8000))
    }

    @Test fun proxySupportCoversEveryEligibleSourceAndChecksShapeSeparately() {
        val square = source(2).copy(width = 720, height = 720)
        val both = Project("Test").append(clip).append(square)
        val c = catalog().copy(timeline = both.timeline, formats = mapOf(clip.source to format,
            square.source to format.copy(video = square)))
        assertTrue(c.supported(smaller))
        assertFalse(c.supported(smaller, proxy = true))
        assertTrue(c.copy(encoders = listOf(sd, sd.copy(size = Dimensions(360, 360)))).supported(smaller, proxy = true))
    }
}
