// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.model

import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.Project
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.ProjectEntry
import org.fossedit.app.domain.Usage
import org.fossedit.app.domain.PreviewStatus
import org.fossedit.app.domain.ProxyMap
import org.fossedit.app.domain.RecoverySession

data class VideoInfo(
    val source: LocalContentUri,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val hasAudio: Boolean,
    val rotation: Int = 0,
    val sizeBytes: Long? = null,
) {
    init {
        require(durationMs in 1..Long.MAX_VALUE / 1000 && width > 0 && height > 0)
        require(rotation in listOf(0, 90, 180, 270))
    }
    val displayWidth get() = if (rotation % 180 == 0) width else height
    val displayHeight get() = if (rotation % 180 == 0) height else width

    fun sameMedia(other: VideoInfo): Boolean = source == other.source && durationMs == other.durationMs &&
        width == other.width && height == other.height && rotation == other.rotation && hasAudio == other.hasAudio &&
        (sizeBytes == null || other.sizeBytes == null || sizeBytes == other.sizeBytes)
}

enum class TaskStep {
    READING, PREPARING, EXPORTING, CHECKING, SAVING, FINISHING, CLEANING, CANCELLING,
    OPENING, WRITING_EDIT, CHECKING_LINKS, RETRY_ENCODER, COPYING, BACKING_UP, RESTORING, DELETING,
    PROXY_SCAN, PROXY_BUILD, PROXY_CHECK, PROXY_RETRY,
    RECOVERY_BUILD, RECOVERY_CHECK,
    REVERSE_CHECK, REVERSE_AUDIO, REVERSE_VIDEO,
}

data class TaskProgress(
    val step: TaskStep,
    val fraction: Float? = null,
    val cancellable: Boolean = true,
    val item: Int = 0,
    val items: Int = 0,
) {
    init { require(fraction == null || (fraction.isFinite() && fraction in 0f..1f)) }
    val isProxy get() = step == TaskStep.PROXY_SCAN || step == TaskStep.PROXY_BUILD ||
        step == TaskStep.PROXY_CHECK || step == TaskStep.PROXY_RETRY
}

enum class Problem {
    BUSY, SELECT_VIDEO, LOCAL_VIDEO, READ_VIDEO, UNSUPPORTED_VIDEO, PREVIEW, ENCODE,
    LOW_SPACE, SAVE, OUTPUT_CHECK, PERMISSION, CLEANUP, GENERIC,
    PERSIST_ACCESS, GRANT_LIMIT, PROJECT_READ, PROJECT_WRITE, PROJECT_SYNC, UNSUPPORTED_PROJECT, INVALID_EDIT, WRONG_SOURCE,
    BACKUP, RESTORE, COPY, RELINK, CACHE_CHANGED, DELETE_PROJECT, BACKUP_CLEANUP, PRIVATE_COPY,
    PROXY_BUILD, PROXY_LIMIT, PROXY_CHECK, PROXY_LOST, CACHE_CLEANUP,
    OUTPUT_SETTINGS, HDR_VIDEO, FRAMING_PREVIEW, TIMING_PREVIEW,
    REVERSE_LIMIT, REVERSE_FORMAT, REVERSE_CHANGED, REVERSE_CHECK,
    BACKGROUND_START, TASK_TIMEOUT, TASK_INTERRUPTED, TASK_RECEIPT,
    RECOVERY, RECOVERY_ORIGINAL, RECOVERY_CHANGED, RECOVERY_WARNING, RECOVERY_CLEANUP,
}

/** Contains safe codes only, never raw exceptions, credentials or personal paths. */
data class UserMessage(
    val problem: Problem? = null,
    val code: String = "",
    val savedName: String? = null,
    val copiedVideo: Boolean? = null,
    val cancelled: Boolean = false,
    val interrupted: Boolean = false,
    val cleaned: Boolean = false,
    val projectSaved: Boolean = false,
    val sourcesRestored: Boolean = false,
    val backupSaved: Boolean = false,
    val restored: Boolean = false,
    val protectedBytes: Long? = null,
    val freed: Long? = null,
)

data class EditorState(
    val project: Project? = null,
    val projects: List<ProjectEntry> = emptyList(),
    val selectedId: String? = null,
    val unavailable: Set<LocalContentUri> = emptySet(),
    val recovered: RecoverySession? = null,
    val trimming: Boolean = false,
    val zoom: Int = 1,
    val snapping: Boolean = true,
    val usage: Usage = Usage(),
    val preview: PreviewStatus = PreviewStatus(),
    val proxies: ProxyMap = emptyMap(),
    val proxiesPaused: Boolean = false,
    val proxySettings: OutputSettings = OutputSettings.quickProxy,
    val output: OutputSettings = OutputSettings(),
    val task: TaskProgress? = null,
    val taskStartedMs: Long = 0,
    val background: Boolean = false,
    val notifications: Boolean = false,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val previewReady: Boolean = false,
    val reversePending: Boolean = false,
    val message: UserMessage? = null,
) {
    val selected get() = project?.clips?.firstOrNull { it.id == selectedId }
    val playback get() = recovered?.media ?: project?.timeline
}

class MediaFailure(val problem: Problem, val safeCode: String = "") : Exception(problem.name)
