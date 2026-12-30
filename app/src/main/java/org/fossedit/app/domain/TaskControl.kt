// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.util.concurrent.CancellationException

/** One task's atomic cancel/commit boundary; independent of Android and coroutine dispatchers. */
class TaskControl(private val initiallyCancellable: Boolean = true) {
    private var cancellationRequested = false
    private var committing = false

    @Volatile
    var savedName: String? = null
        private set

    /** Once publishing starts, an ordinary cancel must not claim that no output was saved. */
    @Synchronized
    fun requestCancel(): Boolean {
        if (!initiallyCancellable || cancellationRequested || committing) return false
        cancellationRequested = true
        return true
    }

    @Synchronized
    fun checkCancelled() {
        if (cancellationRequested) throw CancellationException()
    }

    @Synchronized
    fun beginCommit() {
        checkCancelled()
        check(!committing)
        committing = true
    }

    /** Kept even if the owning coroutine is canceled just after the file was published. */
    @Synchronized
    fun recordSaved(name: String) {
        check(committing && savedName == null)
        require(name.isNotBlank())
        savedName = name
    }
}
