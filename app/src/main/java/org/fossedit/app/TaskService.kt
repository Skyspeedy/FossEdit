// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.WorkKind
import org.fossedit.app.domain.WorkOutcome
import org.fossedit.app.domain.outcome
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.TaskStep
import org.fossedit.app.model.UserMessage

internal fun TaskStep.label() = when (this) {
    TaskStep.READING -> R.string.step_reading
    TaskStep.PREPARING -> R.string.step_preparing
    TaskStep.EXPORTING -> R.string.step_exporting
    TaskStep.RETRY_ENCODER -> R.string.step_retry_encoder
    TaskStep.CHECKING -> R.string.step_checking
    TaskStep.SAVING -> R.string.step_saving
    TaskStep.FINISHING -> R.string.step_finishing
    TaskStep.CLEANING -> R.string.step_cleaning
    TaskStep.CANCELLING -> R.string.step_cancelling
    TaskStep.OPENING -> R.string.step_opening
    TaskStep.WRITING_EDIT -> R.string.step_writing_edit
    TaskStep.CHECKING_LINKS -> R.string.step_checking_links
    TaskStep.COPYING -> R.string.step_copying
    TaskStep.BACKING_UP -> R.string.step_backup
    TaskStep.RESTORING -> R.string.step_restoring
    TaskStep.DELETING -> R.string.step_deleting
    TaskStep.PROXY_SCAN -> R.string.step_proxy_scan
    TaskStep.PROXY_BUILD -> R.string.step_proxy_build
    TaskStep.PROXY_CHECK -> R.string.step_proxy_check
    TaskStep.PROXY_RETRY -> R.string.step_proxy_retry
    TaskStep.RECOVERY_BUILD -> R.string.step_recovery_build
    TaskStep.RECOVERY_CHECK -> R.string.step_recovery_check
    TaskStep.REVERSE_CHECK -> R.string.step_reverse_check
    TaskStep.REVERSE_AUDIO -> R.string.step_reverse_audio
    TaskStep.REVERSE_VIDEO -> R.string.step_reverse_video
}

/** No URI, output path, project, or editing instructions ever travel in an intent or notification. */
class TaskService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val notifications by lazy { requireNotNull(getSystemService(NotificationManager::class.java)) }
    private var observation: Job? = null
    private var active: BackgroundWork? = null
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val task = EditorSession.work
        val action = intent?.action
        if (task != null && task === active && action == "cancel.${task.id}") {
            task.editor.submit(EditorAction.CancelTask)
        } else if (task != null && action == task.id && active == null) {
            try {
                active = task
                notifications.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.channel_tasks),
                    NotificationManager.IMPORTANCE_LOW))
                val first = notification(task, task.editor.state.value.task, null)
                if (Build.VERSION.SDK_INT >= 29) {
                    val type = if (Build.VERSION.SDK_INT >= 35 && task.kind.mediaProcessing) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                    } else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    startForeground(PROGRESS_ID, first, type)
                } else startForeground(PROGRESS_ID, first)
                notifications.cancel(RESULT_ID)
                val power = requireNotNull(getSystemService(PowerManager::class.java))
                wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FossEdit:LocalTask").also {
                    it.setReferenceCounted(false)
                    it.acquire(MAX_WORK_MS)
                }
                observation = scope.launch {
                    launch {
                        delay(MAX_WORK_MS)
                        interrupt(Problem.TASK_TIMEOUT)
                    }
                    task.editor.state.map { it.task }.distinctUntilChanged().collect { state ->
                        if (state != null && task === active) {
                            post(PROGRESS_ID, task, state, null)
                            delay(750)
                        }
                    }
                }
                task.connected(this)
            } catch (_: RuntimeException) { interrupt(Problem.BACKGROUND_START) }
        } else if (active == null) {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun notification(task: BackgroundWork, progress: TaskProgress?, outcome: WorkOutcome?): Notification {
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val title = when (task.kind) {
            WorkKind.EXPORT -> R.string.notice_export
            WorkKind.PROXIES -> R.string.notice_proxies
            WorkKind.REVERSE -> R.string.notice_reverse
            WorkKind.BACKUP -> R.string.notice_backup
            WorkKind.RESTORE -> R.string.notice_restore
            WorkKind.COPY -> R.string.notice_copy
            WorkKind.RECOVERY, WorkKind.VERIFY -> R.string.notice_recovery
        }
        val text = when (outcome) {
            WorkOutcome.FINISHED -> R.string.notice_finished
            WorkOutcome.SAVED_WITH_WARNING -> R.string.notice_saved_warning
            WorkOutcome.FAILED -> R.string.notice_failed
            WorkOutcome.PAUSED -> R.string.proxy_paused
            WorkOutcome.CANCELLED -> R.string.task_cancelled
            null -> progress?.step?.label() ?: R.string.notice_preparing
        }
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_task).setContentTitle(getString(title))
            .setContentText(getString(text)).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true).setOngoing(outcome == null).setAutoCancel(outcome != null)
            .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
        if (outcome == null) {
            if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            val percent = progress?.fraction?.let { (it * 100).toInt() }
            builder.setProgress(100, percent ?: 0, percent == null).setCategory(Notification.CATEGORY_PROGRESS)
            if (progress?.cancellable == true) {
                val cancel = Intent(this, TaskService::class.java).setAction("cancel.${task.id}")
                val button = PendingIntent.getService(this, 0, cancel, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
                builder.addAction(Notification.Action.Builder(null, getString(R.string.cancel), button).build())
            }
        }
        return builder.build()
    }

    private fun post(id: Int, task: BackgroundWork, state: TaskProgress?, outcome: WorkOutcome?) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        // Notifications are advisory. A mid-task permission or notification service failure cannot undo a save.
        try { notifications.notify(id, notification(task, state, outcome)) } catch (_: RuntimeException) { }
    }

    internal fun finish(task: BackgroundWork, message: UserMessage?, paused: Boolean) {
        if (EditorSession.work !== task) return
        val outcome = task.kind.outcome(message, paused, task.editor.state.value.unavailable.isNotEmpty())
        if (task === active) shutdown()
        if (outcome != WorkOutcome.PAUSED) post(RESULT_ID, task, null, outcome)
    }

    private fun shutdown() {
        active = null
        observation?.cancel()
        observation = null
        wake?.let { if (it.isHeld) it.release() }
        wake = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun interrupt(reason: Problem) {
        val task = active ?: return
        shutdown()
        // Stop promptly, but wait for the real outcome: a non-cancellable publish may have won.
        task.lost(reason)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        if (active == null) stopSelf(startId) else interrupt(Problem.TASK_TIMEOUT)
    }

    override fun onDestroy() {
        interrupt(Problem.TASK_INTERRUPTED)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "local_tasks"
        private const val PROGRESS_ID = 10
        private const val RESULT_ID = 11
        private const val MAX_WORK_MS = 5L * 60 * 60 * 1000

        fun visibleNotices(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return false
            return runCatching {
                manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
            }.getOrDefault(false)
        }
    }
}
