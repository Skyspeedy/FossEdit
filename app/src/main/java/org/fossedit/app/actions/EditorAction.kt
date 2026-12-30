// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.actions

import java.net.URI

/** A local provider grant, not a path to overwrite or a network URL. */
@JvmInline
value class LocalContentUri(val value: String) {
    init {
        val parsed = runCatching { URI(value) }.getOrNull()
        require(parsed?.scheme == "content" && !parsed.authority.isNullOrBlank()) {
            "A content URI from the local system picker is required"
        }
    }
}

/** Stable action names + typed inputs are the shared button/future-tool boundary. */
sealed interface EditorAction {
    val name: String

    data class ImportVideo(val source: LocalContentUri) : EditorAction {
        override val name = "media.import"
    }

    data class SetPreviewPlaying(val playing: Boolean) : EditorAction {
        override val name = "preview.set_playing"
    }

    data class SeekPreview(val positionMs: Long) : EditorAction {
        init { require(positionMs >= 0) }
        override val name = "preview.seek"
    }

    data class ExportMp4(val source: LocalContentUri) : EditorAction {
        override val name = "export.mp4"
    }

    data object CancelTask : EditorAction {
        override val name = "task.cancel"
    }

    data object DismissMessage : EditorAction {
        override val name = "message.dismiss"
    }
}
