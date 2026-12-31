// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.actions

import java.net.URI
import org.fossedit.app.domain.BackupOptions
import org.fossedit.app.domain.CacheSize
import org.fossedit.app.domain.CanvasStyle
import org.fossedit.app.domain.Framing
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.PreviewOptions
import org.fossedit.app.domain.RecoveryQuality
import org.fossedit.app.domain.Span
import org.fossedit.app.domain.Speed
import org.fossedit.app.domain.TRANSITION_ACTION
import org.fossedit.app.domain.Transition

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

    data class ExportMp4(val projectId: String, val revision: Long, val settings: OutputSettings = OutputSettings(),
                         val recoverySession: String? = null, val acceptLowResolution: Boolean = false) : EditorAction {
        override val name = "export.mp4"
    }
    data class SetOutput(val projectId: String, val revision: Long, val settings: OutputSettings) : EditorAction {
        override val name = "export.settings"
    }

    data class NewProject(val title: String, val keepCopies: Boolean = false) : EditorAction { override val name = "project.new" }
    data class SaveProject(val title: String, val keepCopies: Boolean) : EditorAction { override val name = "project.save" }
    data class CopyProject(val title: String, val keepCopies: Boolean) : EditorAction { override val name = "project.copy" }
    data class DeleteProject(val id: String, val revision: Long) : EditorAction { override val name = "project.delete" }
    data object CloseProject : EditorAction { override val name = "project.close" }
    data class Relink(val projectId: String, val revision: Long, val old: LocalContentUri, val new: LocalContentUri) : EditorAction {
        override val name = "project.relink"
    }
    data class Backup(val projectId: String, val revision: Long, val destination: LocalContentUri, val options: BackupOptions) : EditorAction {
        override val name = "project.backup"
    }
    data class Restore(val source: LocalContentUri) : EditorAction { override val name = "project.restore" }
    data class FreeSpace(val shown: CacheSize) : EditorAction { override val name = "storage.free_space" }
    data class SetRecovery(val projectId: String, val revision: Long, val source: LocalContentUri,
                           val quality: RecoveryQuality, val remove: LocalContentUri? = null) : EditorAction {
        init { require((quality == RecoveryQuality.OFF) == (remove != null)) }
        override val name = "project.recovery"
    }
    data class UseRecovery(val projectId: String, val revision: Long, val missing: Set<LocalContentUri>) : EditorAction {
        init { require(missing.isNotEmpty()) }
        override val name = "project.use_recovery"
    }
    data class BuildProxies(val projectId: String, val revision: Long, val settings: OutputSettings = OutputSettings.quickProxy) : EditorAction {
        override val name = "preview.proxies"
    }
    data object UseOriginals : EditorAction { override val name = "preview.originals" }
    data object PauseProxies : EditorAction { override val name = "preview.pause_proxies" }
    data class OpenProject(val id: String) : EditorAction { override val name = "project.open" }
    data object CheckSources : EditorAction { override val name = "project.check_sources" }
    data class Visit(val key: String) : EditorAction { override val name = "search.visit" }
    data object ClearUsage : EditorAction { override val name = "search.clear_usage" }
    data class SetPreview(val options: PreviewOptions) : EditorAction { override val name = "preview.options" }
    data object MeasurePreview : EditorAction { override val name = "preview.measure" }
    data object PrepareReverse : EditorAction { override val name = "preview.reverse" }
    data class SelectClip(val id: String) : EditorAction { override val name = "timeline.select" }
    data class PreviewTrim(val id: String, val edge: Edge, val sourceMs: Long) : EditorAction {
        override val name = "timeline.preview_trim"
    }
    data object CancelTrim : EditorAction { override val name = "timeline.cancel_trim" }
    data class SetZoom(val factor: Int) : EditorAction {
        init { require(factor in listOf(1, 2, 4, 8, 16)) }
        override val name = "timeline.set_zoom"
    }
    data class SetSnapping(val enabled: Boolean) : EditorAction { override val name = "timeline.set_snapping" }
    data class PreviewRoll(val leftId: String, val rightId: String, val shiftMs: Long) : EditorAction {
        override val name = "timeline.preview_roll"
    }

    sealed interface Edit : EditorAction
    data class SetTransition(val leftId: String, val rightId: String, val transition: Transition?) : Edit {
        override val name = TRANSITION_ACTION
    }
    data class SetReverse(val id: String, val piece: Int, val reversed: Boolean) : Edit {
        init { require(piece >= 0) }
        override val name = "timeline.reverse"
    }
    data class SetSpeed(val id: String, val piece: Int, val speed: Speed) : Edit {
        init { require(piece >= 0) }
        override val name = "timeline.speed"
    }
    data class FreezeFrame(val id: String, val piece: Int, val localMs: Long, val durationMs: Long, val frameMs: Long) : Edit {
        init { require(piece >= 0 && localMs >= 0 && frameMs >= 0 && durationMs in Span.MIN_HOLD..Span.MAX_HOLD) }
        override val name = "timeline.freeze"
    }
    data class SetFraming(val id: String, val piece: Int, val framing: Framing, val canvas: CanvasStyle) : Edit {
        init { require(piece >= 0) }
        override val name = "timeline.framing"
    }
    data class Trim(val id: String, val edge: Edge, val sourceMs: Long) : Edit {
        override val name = "timeline.trim"
    }
    data class Split(val id: String, val offsetMs: Long) : Edit { override val name = "timeline.split" }
    data class Join(val id: String) : Edit { override val name = "timeline.join_next" }
    data class Move(val id: String, val to: Int) : Edit { override val name = "timeline.move" }
    data class Delete(val id: String) : Edit { override val name = "timeline.delete" }
    data class Duplicate(val id: String) : Edit { override val name = "timeline.duplicate" }
    data class Roll(val leftId: String, val rightId: String, val shiftMs: Long) : Edit {
        override val name = "timeline.roll"
    }
    data object Undo : Edit { override val name = "history.undo" }
    data object Redo : Edit { override val name = "history.redo" }
    data object ClearHistory : Edit { override val name = "history.clear" }
    data class LimitHistory(val count: Int) : Edit { override val name = "history.limit" }

    data object CancelTask : EditorAction {
        override val name = "task.cancel"
    }

    data object DismissMessage : EditorAction {
        override val name = "message.dismiss"
    }
}

enum class Edge { START, END }
