// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import android.app.Application
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.WorkKind
import org.fossedit.app.domain.newId
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.UserMessage

/** A window and a running service can share the same private, in-memory edit session. */
class EditorWindow(application: Application) : AndroidViewModel(application) {
    val editor = EditorSession.attach(application)
    var pending: EditorAction? = null

    override fun onCleared() {
        EditorSession.detach()
        super.onCleared()
    }
}

/** Main-thread ownership. No service restart can reconstruct or replay a job from an intent. */
internal object EditorSession {
    private val store = ViewModelStore()
    private var windows = 0
    private var result: UserMessage? = null
    var work: BackgroundWork? = null
        private set

    fun attach(app: Application): EditorViewModel {
        windows++
        val factory = ViewModelProvider.AndroidViewModelFactory(app)
        return ViewModelProvider.create(store, factory)[EditorViewModel::class.java]
    }

    fun detach() {
        windows--
        clearIfIdle()
    }

    fun reserve(task: BackgroundWork) {
        check(work == null)
        work = task
    }

    fun takeResult(): UserMessage? = result.also { result = null }

    fun release(task: BackgroundWork, message: UserMessage?) {
        if (work !== task) return
        work = null
        // Let the finishing coroutine release the player and commit its final state first.
        if (windows == 0) Handler(Looper.getMainLooper()).post {
            if (windows == 0 && work == null) result = message
            clearIfIdle()
        }
    }

    private fun clearIfIdle() {
        if (windows == 0 && work == null) store.clear()
    }
}

internal class BackgroundWork(val editor: EditorViewModel, val kind: WorkKind) {
    val id = newId()
    private val ready = CompletableDeferred<Boolean>()
    private var owner: TaskService? = null
    var stopReason: Problem? = null
        private set

    suspend fun start(app: Application) {
        EditorSession.reserve(this)
        try {
            app.startForegroundService(Intent(app, TaskService::class.java).setAction(id))
        } catch (_: RuntimeException) { throw MediaFailure(Problem.BACKGROUND_START) }
        // Even an immediate tap on Cancel must let Android's start request reach startForeground.
        val connected = withContext(NonCancellable) { withTimeoutOrNull(10_000) { ready.await() } }
        if (connected != true) throw MediaFailure(Problem.BACKGROUND_START)
    }

    fun connected(service: TaskService) {
        owner = service
        ready.complete(true)
    }

    fun lost(reason: Problem) {
        // Retain the result notifier through cleanup. The service itself has already stopped.
        if (!ready.complete(false) && EditorSession.work === this && stopReason == null) {
            stopReason = reason
            editor.stopBackground(this)
        }
    }

    fun finish(message: UserMessage?, paused: Boolean) {
        try { owner?.finish(this, message, paused) }
        finally {
            owner = null
            EditorSession.release(this, message)
        }
    }
}
