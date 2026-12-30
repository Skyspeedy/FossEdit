// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.CancellationException
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.copyWithProgress
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.TaskStep
import org.junit.Assert.*
import org.junit.Test

class Stage1PolicyTest {
    @Test fun acceptsOnlyContentGrants() {
        assertEquals("content://media/video/1", LocalContentUri("content://media/video/1").value)
        for (bad in listOf("", "https://example.org/video", "file:///personal/video", "content:bad")) {
            assertThrows(IllegalArgumentException::class.java) { LocalContentUri(bad) }
        }
    }

    @Test fun actionsHaveStableUniqueNamesAndTypedInputs() {
        val source = LocalContentUri("content://media/video/1")
        val actions = listOf(
            EditorAction.ImportVideo(source), EditorAction.SetPreviewPlaying(true),
            EditorAction.SeekPreview(100), EditorAction.ExportMp4("project", 1),
            EditorAction.CancelTask, EditorAction.DismissMessage,
        )
        assertEquals(actions.size, actions.map { it.name }.toSet().size)
        assertEquals(source, (actions[0] as EditorAction.ImportVideo).source)
        assertThrows(IllegalArgumentException::class.java) { EditorAction.SeekPreview(-1) }
    }

    @Test fun stage1RejectsHdrProtectedAndAmbiguousTracks() {
        assertTrue(ExportPolicy.validStage1Video(1, 1, 1000, 1920, 1080, false))
        assertTrue(ExportPolicy.validStage1Video(1, 0, 1000, 1920, 1080, false))
        assertFalse(ExportPolicy.validStage1Video(1, 1, 1000, 1920, 1080, true))
        assertFalse(ExportPolicy.validStage1Video(2, 1, 1000, 1920, 1080, false))
        assertFalse(ExportPolicy.validStage1Video(1, 2, 1000, 1920, 1080, false))
        assertFalse(ExportPolicy.validStage1Video(1, 1, 0, 1920, 1080, false))
        assertFalse(ExportPolicy.validStage1Video(1, 1, 1000, 0, 1080, false))
    }

    @Test fun unknownProgressIsNeverInvented() {
        assertNull(ExportPolicy.progress(20, null))
        assertNull(ExportPolicy.progress(20, 0))
        assertEquals(0.5f, ExportPolicy.progress(50, 100)!!, 0f)
        assertEquals(1f, ExportPolicy.progress(200, 100)!!, 0f)
        assertThrows(IllegalArgumentException::class.java) { TaskProgress(TaskStep.SAVING, Float.NaN) }
        assertThrows(IllegalArgumentException::class.java) { TaskProgress(TaskStep.EXPORTING, -0.1f) }
    }

    @Test fun newOutputNamesCannotIncludeSourcePaths() {
        val name = ExportPolicy.newFileName(LocalDateTime.of(2026, 12, 30, 12, 34, 56), "012345abcdef")
        assertEquals("FossEdit-test-20261230-123456-012345abcdef.mp4", name)
        assertFalse(name.contains('/'))
        assertThrows(IllegalArgumentException::class.java) {
            ExportPolicy.newFileName(unique = "../../secret")
        }
    }

    @Test fun copyReportsRealBytesAndLeavesSourceUnchanged() {
        val bytes = ByteArray(300_000) { (it % 251).toByte() }
        val original = bytes.copyOf()
        val output = ByteArrayOutputStream()
        val counts = mutableListOf<Long>()
        val written = copyWithProgress(ByteArrayInputStream(bytes), output, bytes.size.toLong(), {}, { n, _ -> counts += n })
        assertEquals(bytes.size.toLong(), written)
        assertArrayEquals(original, bytes)
        assertArrayEquals(bytes, output.toByteArray())
        assertEquals(0L, counts.first())
        assertEquals(written, counts.last())
    }

    @Test fun cancellationStopsBeforeWritingAnotherChunk() {
        var checks = 0
        val output = ByteArrayOutputStream()
        assertThrows(CancellationException::class.java) {
            copyWithProgress(ByteArrayInputStream(ByteArray(400_000)), output, null,
                { if (++checks > 2) throw CancellationException() }, { _, total -> assertNull(total) })
        }
        assertEquals(128 * 1024, output.size())
    }

    @Test fun writeErrorsCannotBeReportedAsSuccess() {
        val broken = object : ByteArrayOutputStream() {
            override fun write(buffer: ByteArray, offset: Int, length: Int) { throw IOException("simulated") }
        }
        assertThrows(IOException::class.java) {
            copyWithProgress(ByteArrayInputStream(byteArrayOf(1)), broken, 1, {}, { _, _ -> })
        }
    }

    @Test fun unknownSizeCopyReportsBytesWithoutInventingAPercent() {
        val bytes = byteArrayOf(1, 2, 3)
        val output = ByteArrayOutputStream()
        var last = -1L
        copyWithProgress(ByteArrayInputStream(bytes), output, null, {}, { n, total ->
            last = n
            assertNull(ExportPolicy.progress(n, total))
        })
        assertEquals(3L, last)
        assertArrayEquals(bytes, output.toByteArray())
    }

    @Test fun flushErrorsCannotBeReportedAsSuccess() {
        val broken = object : ByteArrayOutputStream() {
            override fun flush() { throw IOException("simulated") }
        }
        assertThrows(IOException::class.java) {
            copyWithProgress(ByteArrayInputStream(byteArrayOf(1)), broken, 1, {}, { _, _ -> })
        }
    }

    @Test fun timeFormattingHandlesLongVideos() {
        assertEquals("0:00", ExportPolicy.formatTime(-10))
        assertEquals("1:05", ExportPolicy.formatTime(65_000))
        assertEquals("1:01:01", ExportPolicy.formatTime(3_661_000))
    }
}
