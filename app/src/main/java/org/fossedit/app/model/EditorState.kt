// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.model

import org.fossedit.app.actions.LocalContentUri

data class VideoInfo(
    val source: LocalContentUri,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val hasAudio: Boolean,
)

enum class TaskStep {
    READING, PREPARING, EXPORTING, CHECKING, SAVING, FINISHING, CLEANING, CANCELLING,
}

data class TaskProgress(
    val step: TaskStep,
    val fraction: Float? = null,
    val cancellable: Boolean = true,
) {
    init { require(fraction == null || (fraction.isFinite() && fraction in 0f..1f)) }
}

enum class Problem {
    BUSY, SELECT_VIDEO, LOCAL_VIDEO, READ_VIDEO, UNSUPPORTED_VIDEO, PREVIEW, ENCODE,
    LOW_SPACE, SAVE, OUTPUT_CHECK, PERMISSION, CLEANUP, GENERIC,
}

/** Contains safe codes only, never raw exceptions, credentials or personal paths. */
data class UserMessage(
    val problem: Problem? = null,
    val code: String = "",
    val savedName: String? = null,
    val cancelled: Boolean = false,
    val interrupted: Boolean = false,
    val imported: Boolean = false,
    val cleaned: Boolean = false,
)

data class EditorState(
    val video: VideoInfo? = null,
    val task: TaskProgress? = null,
    val taskStartedMs: Long = 0,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val previewReady: Boolean = false,
    val message: UserMessage? = null,
)

class MediaFailure(val problem: Problem, val safeCode: String = "") : Exception(problem.name)
