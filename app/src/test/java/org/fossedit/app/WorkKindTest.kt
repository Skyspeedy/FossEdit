// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.Project
import org.fossedit.app.domain.WorkKind
import org.fossedit.app.domain.WorkOutcome
import org.fossedit.app.domain.clearTaskReceipt
import org.fossedit.app.domain.outcome
import org.fossedit.app.model.EditorState
import org.fossedit.app.model.Problem
import org.fossedit.app.model.UserMessage
import org.junit.Assert.*
import org.junit.Test

class WorkKindTest {
    @Test fun cancelledJobCanStillReturnFromReceiptIoAndReleaseItsService() = runBlocking {
        val editor = Thread.currentThread()
        for (writeFails in listOf(false, true)) {
            var receiptThread: Thread? = null
            var finishedOn: Thread? = null
            var cleared: Boolean? = null
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                try { awaitCancellation() }
                finally {
                    cleared = clearTaskReceipt {
                        receiptThread = Thread.currentThread()
                        if (writeFails) error("Simulated storage failure")
                        true
                    }
                    finishedOn = Thread.currentThread()
                }
            }
            job.cancelAndJoin()
            assertNotNull(receiptThread)
            assertNotSame(editor, receiptThread)
            assertSame(editor, finishedOn)
            assertEquals(!writeFails, cleared)
        }
    }

    @Test fun onlyExplicitLongActionsRequestServiceTime() {
        val source = LocalContentUri("content://example.test/video")
        val empty = EditorState()
        val copies = EditorState(project = Project("Test", keepCopies = true))
        assertNull(WorkKind.forAction(EditorAction.SetPreviewPlaying(true), copies))
        assertNull(WorkKind.forAction(EditorAction.ImportVideo(source), empty))
        assertNull(WorkKind.forAction(EditorAction.CancelTask, empty))
        assertEquals(WorkKind.COPY, WorkKind.forAction(EditorAction.ImportVideo(source), copies))
        val missing = copies.copy(unavailable = setOf(source))
        assertNull(WorkKind.forAction(EditorAction.ImportVideo(source), missing)) // Reauthorizing, not copying.
        val replacement = LocalContentUri("content://example.test/moved")
        assertEquals(WorkKind.COPY, WorkKind.forAction(EditorAction.Relink("id", 1, source, replacement), missing))
        assertEquals(WorkKind.RESTORE, WorkKind.forAction(EditorAction.Restore(source), empty))
        assertTrue(WorkKind.forAction(EditorAction.ExportMp4("id", 1), empty)!!.mediaProcessing)
        assertTrue(WorkKind.forAction(EditorAction.BuildProxies("id", 1), empty)!!.mediaProcessing)
        assertFalse(WorkKind.COPY.mediaProcessing || WorkKind.BACKUP.mediaProcessing)
    }

    @Test fun noFalseCompletionForDeniedMissingCancelledOrInterruptedWork() {
        assertEquals(WorkOutcome.FAILED, WorkKind.EXPORT.outcome(null, false, true))
        assertEquals(WorkOutcome.FAILED, WorkKind.PROXIES.outcome(null, false, true))
        assertEquals(WorkOutcome.PAUSED, WorkKind.PROXIES.outcome(null, true, false))
        assertEquals(WorkOutcome.FINISHED, WorkKind.RESTORE.outcome(UserMessage(restored = true), false, true))
        assertEquals(WorkOutcome.FAILED, WorkKind.BACKUP.outcome(null, false, false))
        for (kind in WorkKind.entries) {
            assertEquals(WorkOutcome.CANCELLED, kind.outcome(UserMessage(cancelled = true), false, false))
            for (reason in listOf(Problem.TASK_TIMEOUT, Problem.TASK_INTERRUPTED, Problem.PERMISSION)) {
                assertEquals(WorkOutcome.FAILED, kind.outcome(UserMessage(problem = reason), false, false))
            }
        }
    }

    @Test fun successfulPublishIsNotUndoneByATemporaryFileCleanupFailure() {
        val saved = UserMessage(savedName = "new.mp4")
        assertEquals(WorkOutcome.FINISHED, WorkKind.EXPORT.outcome(saved, false, false))
        assertEquals(WorkOutcome.SAVED_WITH_WARNING, WorkKind.EXPORT.outcome(saved.copy(problem = Problem.CLEANUP), false, false))
    }
}
