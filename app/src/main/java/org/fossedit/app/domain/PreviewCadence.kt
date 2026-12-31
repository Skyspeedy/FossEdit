// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

/** One preview frame per target time interval. Decide before the video sink counts an input. */
internal class PreviewCadence {
    private var streamStartUs: Long? = null
    private var firstUs = 0L
    private var lastUs = 0L
    private var interval = 0L

    fun reset() { streamStartUs = null }

    fun keep(streamUs: Long, timeUs: Long, fps: Float, last: Boolean): Boolean {
        if (fps <= 0 || last) return true
        if (streamStartUs != streamUs || timeUs < lastUs) {
            streamStartUs = streamUs
            firstUs = timeUs
            lastUs = timeUs
            interval = 0
            return true
        }
        // A busy surface can ask for the same buffer again. Never skip an already accepted timestamp.
        if (timeUs == lastUs) return true
        // One microsecond accounts for rounded frame timestamps, e.g. 33333 us at 30 fps.
        val tick = ((timeUs - firstUs + 1) * fps.toDouble() / 1_000_000).toLong()
        if (tick == interval) return false
        interval = tick
        lastUs = timeUs
        return true
    }
}
