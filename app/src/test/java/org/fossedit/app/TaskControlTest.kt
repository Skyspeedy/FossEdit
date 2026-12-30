// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import java.util.concurrent.CancellationException
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.fossedit.app.domain.TaskControl
import org.junit.Assert.*
import org.junit.Test

class TaskControlTest {
    @Test fun cancelBeforeCommitPreventsPublishing() {
        val control = TaskControl()
        assertTrue(control.requestCancel())
        assertFalse(control.requestCancel())
        assertThrows(CancellationException::class.java) { control.checkCancelled() }
        assertThrows(CancellationException::class.java) { control.beginCommit() }
        assertNull(control.savedName)
    }

    @Test fun commitRejectsLateCancelAndKeepsSavedReceipt() {
        val control = TaskControl()
        control.beginCommit()
        assertFalse(control.requestCancel())
        control.recordSaved("new-file.mp4")
        assertEquals("new-file.mp4", control.savedName)
        assertThrows(IllegalStateException::class.java) { control.recordSaved("another.mp4") }
        assertThrows(IllegalStateException::class.java) { control.beginCommit() }
    }

    @Test fun cannotReportSavedBeforeCommit() {
        assertThrows(IllegalStateException::class.java) { TaskControl().recordSaved("not-saved.mp4") }
    }

    @Test fun startupCleanupCannotBeCancelledHalfway() {
        val control = TaskControl(initiallyCancellable = false)
        assertFalse(control.requestCancel())
        control.checkCancelled()
    }

    @Test fun racingCancelAndCommitHaveExactlyOneWinner() {
        val workers = Executors.newFixedThreadPool(2)
        try {
            repeat(32) {
                val control = TaskControl()
                val start = CyclicBarrier(2)
                val cancel = workers.submit<Boolean> { start.await(5, TimeUnit.SECONDS); control.requestCancel() }
                val commit = workers.submit<Boolean> {
                    start.await(5, TimeUnit.SECONDS)
                    try { control.beginCommit(); true } catch (_: CancellationException) { false }
                }
                val cancelled = cancel.get(5, TimeUnit.SECONDS)
                val committing = commit.get(5, TimeUnit.SECONDS)
                assertTrue("Exactly one of cancel and commit must win", cancelled.xor(committing))
                if (committing) {
                    control.recordSaved("new-file.mp4")
                    assertFalse(control.requestCancel())
                } else assertNull(control.savedName)
            }
        } finally {
            workers.shutdownNow()
        }
    }
}
