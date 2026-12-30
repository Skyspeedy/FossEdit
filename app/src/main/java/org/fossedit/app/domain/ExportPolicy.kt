// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

object ExportPolicy {
    const val MIN_FREE_BYTES = 16L * 1024L * 1024L
    const val TEMP_PREFIX = "stage1-export-"
    const val LEGACY_PART_PREFIX = ".FossEdit-part-"

    fun newFileName(
        time: LocalDateTime = LocalDateTime.now(),
        unique: String = UUID.randomUUID().toString().replace("-", "").take(12),
    ): String {
        require(unique.matches(Regex("[a-f0-9]{12}")))
        return "FossEdit-test-${time.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))}-$unique.mp4"
    }

    fun validStage1Video(
        videoTracks: Int,
        audioTracks: Int,
        durationMs: Long,
        width: Int,
        height: Int,
        hdrOrProtected: Boolean,
    ): Boolean = videoTracks == 1 && audioTracks in 0..1 && durationMs > 0 &&
        width > 0 && height > 0 && !hdrOrProtected

    fun progress(written: Long, total: Long?): Float? {
        require(written >= 0)
        return total?.takeIf { it > 0 }?.let {
            (written.toDouble() / it.toDouble()).coerceIn(0.0, 1.0).toFloat()
        }
    }

    fun formatTime(milliseconds: Long): String {
        val seconds = milliseconds.coerceAtLeast(0) / 1000
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val rest = seconds % 60
        return if (hours > 0) "%d:%02d:%02d".format(java.util.Locale.ROOT, hours, minutes, rest)
        else "%d:%02d".format(java.util.Locale.ROOT, minutes, rest)
    }
}
