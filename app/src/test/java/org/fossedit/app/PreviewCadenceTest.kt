// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import kotlin.math.roundToLong
import org.fossedit.app.domain.PreviewCadence
import org.junit.Assert.*
import org.junit.Test

class PreviewCadenceTest {
    @Test fun repeatedSourceCutsKeepTheFirstAndKnownFinalFramesWithoutLosingTheFrameBudget() {
        val cadence = PreviewCadence()
        for (target in listOf(15, 24, 30)) for (cut in 0..1) {
            val stream = 1_000_000_000_000L + cut * 8_000_000L
            val kept = (0 until 192).filter { frame ->
                val time = stream + (frame * 1_000_000.0 / 24).roundToLong()
                cadence.keep(stream, time, target.toFloat(), frame == 191)
            }
            assertEquals(0, kept.first())
            assertEquals(191, kept.last())
            assertEquals(8 * minOf(target, 24), kept.size)
        }
    }

    @Test fun seeksRetriesAndIrregularTimestampsNeverRequireAFollowingFrame() {
        val cadence = PreviewCadence()
        fun keep(us: Long, last: Boolean = false) = cadence.keep(0, us, 15f, last)
        assertTrue(keep(101))
        assertTrue(keep(101))
        assertFalse(keep(32011))
        assertTrue(keep(75000))
        assertTrue(keep(75000))
        assertTrue(keep(81200, true))
        cadence.reset()
        assertTrue(keep(81900))
        assertTrue(keep(1200))
        assertTrue(cadence.keep(1, 1210, 15f, false))
        assertTrue(cadence.keep(1, 1211, 0f, false))
    }
}
