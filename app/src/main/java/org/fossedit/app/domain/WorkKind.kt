// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.model.EditorState
import org.fossedit.app.model.UserMessage

/** Only an explicit long-running operation starts a foreground service. */
enum class WorkKind(val mediaProcessing: Boolean) {
    EXPORT(true), PROXIES(true), BACKUP(false), RESTORE(false), COPY(false), RECOVERY(true), VERIFY(false), REVERSE(true);

    companion object {
        fun forAction(action: EditorAction, state: EditorState): WorkKind? = when (action) {
            is EditorAction.ExportMp4 -> EXPORT
            is EditorAction.BuildProxies -> PROXIES
            is EditorAction.SetReverse -> REVERSE.takeIf { action.reversed }
            EditorAction.PrepareReverse -> REVERSE
            is EditorAction.Backup -> BACKUP
            is EditorAction.Restore -> RESTORE
            is EditorAction.CopyProject -> COPY
            is EditorAction.ImportVideo -> when {
                state.unavailable.isNotEmpty() -> VERIFY.takeIf { state.project?.recovery?.isNotEmpty() == true }
                else -> COPY.takeIf { state.project?.keepCopies == true }
            }
            EditorAction.CheckSources -> VERIFY.takeIf { state.project?.recovery?.isNotEmpty() == true }
            is EditorAction.Relink -> COPY.takeIf { state.project?.keepCopies == true || state.project?.recoveryFor(action.old) != null }
            is EditorAction.SetRecovery -> if (action.quality == RecoveryQuality.LOW) RECOVERY else VERIFY
            is EditorAction.UseRecovery -> VERIFY
            else -> null
        }
    }
}

enum class WorkOutcome { FINISHED, FAILED, CANCELLED, PAUSED, SAVED_WITH_WARNING }

/** Protect the return to the editor as well as the write. A dispatcher switch alone can cancel on return. */
internal suspend fun clearTaskReceipt(clear: () -> Boolean) = withContext(NonCancellable) {
    withContext(Dispatchers.IO) { runCatching(clear).getOrDefault(false) }
}

/** A service completing without an MP4 or with missing inputs must not announce success. */
fun WorkKind.outcome(message: UserMessage?, paused: Boolean, missing: Boolean): WorkOutcome = when {
    message?.problem != null && message.savedName != null -> WorkOutcome.SAVED_WITH_WARNING
    message?.problem != null || message?.interrupted == true -> WorkOutcome.FAILED
    paused && this == WorkKind.PROXIES -> WorkOutcome.PAUSED
    message?.cancelled == true -> WorkOutcome.CANCELLED
    this == WorkKind.EXPORT && message?.savedName == null -> WorkOutcome.FAILED
    this == WorkKind.BACKUP && message?.backupSaved != true -> WorkOutcome.FAILED
    this == WorkKind.RESTORE && message?.restored != true -> WorkOutcome.FAILED
    (this == WorkKind.PROXIES || this == WorkKind.REVERSE) && missing -> WorkOutcome.FAILED
    else -> WorkOutcome.FINISHED
}
