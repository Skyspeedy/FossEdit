// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.fossedit.app.R
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.ResultOrder
import org.fossedit.app.domain.SearchItem
import org.fossedit.app.domain.Section
import org.fossedit.app.domain.TRANSITION_ACTION
import org.fossedit.app.domain.protectableMedia
import org.fossedit.app.domain.recoveryFor
import org.fossedit.app.domain.recoverySelection
import org.fossedit.app.domain.search
import org.fossedit.app.model.EditorState

internal enum class Panel { NEW, SAVE, HISTORY, PREVIEW, LEGAL, COPY, BACKUP, RESTORE, DELETE, RELINK, CLEAN, OUTPUT, PROXY, RECOVERY, FRAMING, SPEED, FREEZE, REVERSE, TRANSITION, AUDIO, TRIM, INFO }

/** Shared destinations: finding an edit reveals the control; it never performs the edit. */
internal class Navigation {
    var find by mutableStateOf<Section?>(null)
    var panel by mutableStateOf<Panel?>(null)
    var target by mutableStateOf("")
    var sourceIndex by mutableStateOf(-1)
    var cutIndex by mutableStateOf(-1)

    fun open(item: SearchItem, dispatch: (EditorAction) -> Unit) {
        if (panel != Panel.TRANSITION) cutIndex = -1
        dispatch(EditorAction.SetPreviewPlaying(false))
        find = null
        panel = null
        target = item.key
        dispatch(EditorAction.Visit(item.key))
        when (item.key) {
            "project.new" -> panel = Panel.NEW
            "project.save" -> panel = Panel.SAVE
            "project.copy" -> panel = Panel.COPY
            "project.close" -> dispatch(EditorAction.CloseProject)
            "project.backup" -> panel = Panel.BACKUP
            "project.restore" -> panel = Panel.RESTORE
            "project.delete" -> panel = Panel.DELETE
            "project.relink" -> find = Section.SOURCES
            "project.recovery" -> find = Section.RECOVERY
            "project.use_recovery" -> Unit // Highlight the fallback after the relink choices.
            "storage.free_space" -> panel = Panel.CLEAN
            "project.open" -> find = Section.PROJECTS
            "timeline.select" -> find = Section.CLIPS
            "timeline.framing" -> panel = Panel.FRAMING
            "timeline.trim" -> panel = Panel.TRIM
            "timeline.speed" -> panel = Panel.SPEED
            "timeline.freeze" -> panel = Panel.FREEZE
            "timeline.reverse" -> panel = Panel.REVERSE
            "history.show", "history.clear", "history.limit" -> panel = Panel.HISTORY
            "preview.options" -> panel = Panel.PREVIEW
            "preview.proxy_settings" -> panel = Panel.PROXY
            "export.settings" -> { sourceIndex = -1; panel = Panel.OUTPUT }
            "audio.sounds" -> panel = Panel.AUDIO
            "project.check_sources", "editor.info" -> panel = Panel.INFO
            "legal.show" -> panel = Panel.LEGAL
            else -> when (item.section) {
                Section.PROJECTS -> dispatch(EditorAction.OpenProject(item.key.substringAfter('.')))
                Section.CLIPS, Section.MISSING -> {
                    dispatch(EditorAction.SelectClip(item.key.substringAfter('.')))
                    target = "timeline.select"
                }
                Section.HISTORY -> panel = Panel.HISTORY
                Section.SOURCES -> {
                    sourceIndex = item.sourceIndex
                    panel = Panel.RELINK
                }
                Section.RECOVERY -> { sourceIndex = item.sourceIndex; panel = Panel.RECOVERY }
                Section.PREVIEW -> panel = Panel.PREVIEW
                Section.FRAMING -> panel = Panel.FRAMING
                Section.TIMING -> panel = Panel.SPEED
                Section.TRANSITIONS -> panel = Panel.TRANSITION
                Section.OUTPUT -> { sourceIndex = item.sourceIndex; panel = Panel.OUTPUT }
                Section.LEGAL -> panel = Panel.LEGAL
                Section.EDITOR -> Unit
            }
        }
    }
}

internal val LocalNavigation = compositionLocalOf<Navigation> { error("Missing editor navigation") }

@Composable
internal fun Modifier.spotlight(key: String): Modifier {
    val nav = LocalNavigation.current
    if (nav.target != key) return this
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(key) {
        delay(100)
        requester.bringIntoView()
    }
    return bringIntoViewRequester(requester).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
        MaterialTheme.shapes.small)
}

internal fun historyTitle(key: String) = when (key) {
    "media.import" -> R.string.import_video
    "timeline.split" -> R.string.split
    "timeline.trim" -> R.string.history_trim
    "timeline.join_next" -> R.string.history_join
    "timeline.move" -> R.string.history_move
    "timeline.duplicate" -> R.string.duplicate
    "timeline.roll" -> R.string.history_roll
    "timeline.framing" -> R.string.framing
    "timeline.speed" -> R.string.speed
    "timeline.freeze" -> R.string.freeze_frame
    "timeline.reverse" -> R.string.reverse
    TRANSITION_ACTION -> R.string.transition
    "timeline.delete" -> R.string.delete_clip
    else -> R.string.history_change
}

private fun Section.label() = when (this) {
    Section.EDITOR -> R.string.editor
    Section.PROJECTS -> R.string.projects
    Section.CLIPS -> R.string.clips
    Section.HISTORY -> R.string.history
    Section.PREVIEW -> R.string.preview_settings
    Section.MISSING -> R.string.missing_title
    Section.LEGAL -> R.string.licenses
    Section.SOURCES -> R.string.relink
    Section.RECOVERY -> R.string.recovery_title
    Section.OUTPUT -> R.string.export_settings
    Section.FRAMING -> R.string.framing
    Section.TIMING -> R.string.time_edits
    Section.TRANSITIONS -> R.string.transition
}

internal val notices = mapOf("legal.notice" to "NOTICE.md", "legal.gpl" to "LICENSE", "legal.apache" to "APACHE-2.0.txt")

/** Search names use the active resources, with related terms grouped by the same stable action key. */
private fun Context.directory(state: EditorState): List<SearchItem> = buildList {
    val p = state.project
    val linked = state.unavailable.isEmpty()
    fun tool(key: String, name: Int, aliases: Int, section: Section = Section.EDITOR) {
        add(SearchItem(key, section, getString(name), getString(section.label()), getString(aliases)))
    }
    tool("project.new", R.string.new_project, R.string.find_new, Section.PROJECTS)
    tool("project.restore", R.string.restore, R.string.find_restore, Section.PROJECTS)
    tool("storage.free_space", R.string.free_space, R.string.find_free, Section.PROJECTS)
    if (p != null) {
        tool("project.save", R.string.save_project, R.string.find_save, Section.PROJECTS)
        tool("project.copy", R.string.copy_project, R.string.find_copy_project, Section.PROJECTS)
        tool("project.close", R.string.close_project, R.string.find_close, Section.PROJECTS)
        tool("project.backup", R.string.backup, R.string.find_backup, Section.PROJECTS)
        tool("project.delete", R.string.delete_project, R.string.find_delete, Section.PROJECTS)
        val sources = p.protectableMedia()
        if (sources.isNotEmpty()) {
            tool("project.relink", R.string.relink, R.string.find_relink, Section.PROJECTS)
            tool("project.recovery", R.string.recovery_title, R.string.find_recovery, Section.PROJECTS)
        }
        if (p.recoverySelection(state.unavailable) != null) {
            tool("project.use_recovery", R.string.recovery_fallback, R.string.find_recovery, Section.MISSING)
        }
        sources.forEachIndexed { index, m ->
            val status = if (m.source in state.unavailable || state.recovered?.missing?.contains(m.source) == true)
                R.string.missing_title else R.string.relink
            val key = java.util.UUID.nameUUIDFromBytes((p.id + m.source.value).toByteArray())
            add(SearchItem("source.$key", Section.SOURCES, m.displayName.ifBlank { getString(R.string.unnamed_video) },
                "${getString(status)} · ${index + 1} · ${preciseTime(m.durationMs)}", getString(R.string.find_relink), index))
            val copy = p.recoveryFor(m.source)
            val cost = copy?.stored?.sizeBytes?.let { android.text.format.Formatter.formatFileSize(this@directory, it) }
            val label = getString(recoveryTitle(copy?.quality))
            add(SearchItem("recovery.$key", Section.RECOVERY, m.displayName.ifBlank { getString(R.string.unnamed_video) },
                "$label · ${cost ?: preciseTime(m.durationMs)} · ${index + 1}", getString(R.string.find_recovery), index))
        }
    }
    tool("project.open", R.string.open_project, R.string.find_open)
    tool("media.import", if (linked) R.string.import_video else R.string.grant_again, R.string.find_import)
    tool("preview.options", R.string.preview_settings, R.string.find_preview)
    tool("audio.sounds", R.string.sound_effects, R.string.find_sound_effects)
    if (state.recovered == null) {
        tool("preview.proxies", if (state.proxiesPaused) R.string.proxy_resume else R.string.proxy_make, R.string.find_proxies, Section.PREVIEW)
        tool("preview.originals", R.string.proxy_original, R.string.find_original, Section.PREVIEW)
    }
    tool("preview.quality", R.string.preview_quality, R.string.find_quality, Section.PREVIEW)
    tool("preview.rate", R.string.preview_rate, R.string.find_rate, Section.PREVIEW)
    tool("preview.cache", R.string.preview_cache, R.string.find_cache, Section.PREVIEW)
    tool("preview.measure", R.string.measurements, R.string.find_measure, Section.PREVIEW)
    tool("editor.info", R.string.editor_help, R.string.find_editor_help)
    tool("legal.show", R.string.licenses, R.string.find_legal)
    for ((key, file) in notices) add(SearchItem(key, Section.LEGAL, file, getString(R.string.licenses),
        runCatching { assets.open(file).bufferedReader().use { it.readText() } }.getOrDefault("")))
    state.projects.forEach {
        add(SearchItem("project.${it.id}", Section.PROJECTS,
            if (it.readable) it.title else getString(R.string.unreadable_project, it.id.take(8)),
            "${getString(R.string.open_project)} · ${it.id.take(6)}"))
    }
    if (p == null) return@buildList
    tool("history.show", R.string.history, R.string.find_history)
    tool("history.undo", R.string.undo, R.string.find_undo)
    tool("history.redo", R.string.redo, R.string.find_redo)
    tool("history.clear", R.string.history_clear, R.string.find_history, Section.HISTORY)
    tool("history.limit", R.string.history_limit, R.string.find_history, Section.HISTORY)
    p.history.forEachIndexed { i, change ->
        val file = (change.before.firstOrNull() ?: change.after.firstOrNull())?.first?.media?.displayName.orEmpty()
        add(SearchItem("change.${change.id}", Section.HISTORY, getString(historyTitle(change.action)),
            "${getString(R.string.history)} · ${i + 1} · $file"))
    }
    if (p.clips.isEmpty()) return@buildList
    tool("timeline.select", R.string.clips, R.string.find_clips)
    tool("timeline.set_zoom", R.string.zoom_in, R.string.find_zoom)
    tool("timeline.set_snapping", R.string.snapping, R.string.find_snap)
    tool("timeline.split", R.string.split, R.string.find_split)
    tool("timeline.delete", R.string.delete_clip, R.string.find_delete)
    if (p.clips.size > 1) tool("timeline.move", R.string.history_move, R.string.find_move)
    tool("project.check_sources", R.string.check_links, R.string.find_check)
    if (linked) {
        tool("timeline.framing", R.string.framing, R.string.find_framing)
        tool("timeline.speed", R.string.speed, R.string.find_speed, Section.TIMING)
        tool("timeline.freeze", R.string.freeze_frame, R.string.find_freeze, Section.TIMING)
        tool("timeline.reverse", R.string.reverse, R.string.find_reverse, Section.TIMING)
        if (state.reversePending) tool("preview.reverse", R.string.prepare_reverse, R.string.find_reverse)
        tool("frame.crop", R.string.crop_edges, R.string.find_crop, Section.FRAMING)
        tool("frame.rotate", R.string.rotate_right, R.string.find_rotate, Section.FRAMING)
        tool("frame.fit", R.string.frame_fit, R.string.find_fit, Section.FRAMING)
        tool("frame.aspect", R.string.aspect, R.string.find_aspect, Section.FRAMING)
        tool("frame.background", R.string.background_colour, R.string.find_background, Section.FRAMING)
        tool("timeline.trim", R.string.history_trim, R.string.find_trim)
        tool("timeline.join_next", R.string.join_next, R.string.find_join)
        tool("timeline.duplicate", R.string.duplicate, R.string.find_duplicate)
        if (p.clips.size > 1) {
            tool("timeline.roll", R.string.history_roll, R.string.find_roll)
            tool(TRANSITION_ACTION, R.string.transition, R.string.find_transition, Section.TRANSITIONS)
            tool("transition.black", R.string.dip_black, R.string.find_transition, Section.TRANSITIONS)
            tool("transition.white", R.string.dip_white, R.string.find_transition, Section.TRANSITIONS)
            tool("transition.off", R.string.no_transition, R.string.find_no_transition, Section.TRANSITIONS)
            tool("transition.duration", R.string.transition_duration, R.string.find_duration, Section.TRANSITIONS)
        }
        tool("preview.set_playing", R.string.play, R.string.find_play)
        tool("preview.seek", R.string.seek_description, R.string.find_seek)
        tool("export.mp4", R.string.export_mp4, R.string.find_export)
        tool("export.settings", R.string.export_settings, R.string.find_output)
        if (state.recovered == null) tool("preview.proxy_settings", R.string.proxy_settings, R.string.find_proxy_settings, Section.PREVIEW)
        tool("export.size", R.string.output_resolution, R.string.find_output, Section.OUTPUT)
        tool("export.rate", R.string.output_fps, R.string.find_rate, Section.OUTPUT)
        tool("export.bitrate", R.string.output_bps, R.string.find_output, Section.OUTPUT)
        tool("export.codec", R.string.output_codec, R.string.find_output, Section.OUTPUT)
        p.timeline.spans.distinctBy { it.media.source }.forEachIndexed { i, span ->
            val key = java.util.UUID.nameUUIDFromBytes((p.id + span.media.source.value).toByteArray())
            add(SearchItem("details.$key", Section.OUTPUT, span.media.displayName.ifBlank { getString(R.string.unnamed_video) },
                getString(if (state.recovered?.missing?.contains(span.media.source) == true) R.string.recovered_details
                    else R.string.original_details, i + 1, p.timeline.sources.size), getString(R.string.find_details), i))
        }
    }
    p.clips.forEachIndexed { i, clip ->
        val missing = clip.spans.any { it.media.source in state.unavailable }
        val title = clip.first.media.displayName.ifBlank { getString(R.string.unnamed_video) }
        val section = if (missing) Section.MISSING else Section.CLIPS
        add(SearchItem("clip.${clip.id}", section, title,
            "${getString(section.label())} · ${i + 1} · ${preciseTime(clip.playedMs)}",
            clip.spans.joinToString(" ") { it.media.displayName }))
    }
}

@Composable
internal fun FindButton(section: Section, enabled: Boolean = true, pause: () -> Unit = {}) {
    val nav = LocalNavigation.current
    TextButton(enabled = enabled, onClick = { pause(); nav.find = section }) {
        Text(stringResource(if (section == Section.CLIPS) R.string.find_clips_title else R.string.find))
    }
}

@Composable
internal fun FindDialog(section: Section, state: EditorState, dispatch: (EditorAction) -> Unit) {
    val nav = LocalNavigation.current
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val entries by produceState<List<SearchItem>?>(null, state.project, state.projects, state.unavailable, state.recovered, locale) {
        value = withContext(Dispatchers.Default) { context.directory(state) }
    }
    var query by remember(section) { mutableStateOf("") }
    var global by remember(section) { mutableStateOf(false) }
    var order by remember { mutableStateOf(ResultOrder.RECENT) }
    val results by produceState<List<SearchItem>?>(null, entries, section, query, global, order, state.usage) {
        value = null
        val index = entries ?: return@produceState
        val scope = when {
            global -> Section.entries.toSet()
            section == Section.EDITOR -> setOf(Section.EDITOR, Section.CLIPS, Section.MISSING, Section.PROJECTS,
                Section.TIMING, Section.TRANSITIONS)
            section == Section.CLIPS -> setOf(Section.CLIPS, Section.MISSING)
            else -> setOf(section)
        }
        value = withContext(Dispatchers.Default) {
            val matches = search(index, query, scope, order, state.usage, locale)
            if (section == Section.PROJECTS && !global && query.isBlank()) {
                matches.sortedBy { when (it.key) { "project.new" -> 0; "project.save" -> 1; else -> 2 } }
            } else matches
        }
    }
    val list = rememberLazyListState()
    LaunchedEffect(query, order, global, section) { list.scrollToItem(0) }
    Dialog(onDismissRequest = { nav.find = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Keyboard and focus belong to this dialog window.
        val keyboard = LocalSoftwareKeyboardController.current
        val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val focus = LocalFocusManager.current
        fun leaveSearch() {
            keyboard?.hide()
            focus.clearFocus(force = true)
            nav.find = null
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!keyboardVisible) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(section.label()), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { leaveSearch() }) { Text(stringResource(R.string.close)) }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(query, { query = it.take(120) }, singleLine = true, modifier = Modifier.weight(1f),
                        label = { Text(stringResource(if (global) R.string.find_everywhere else R.string.find_here)) })
                    if (keyboardVisible) EditorIconButton(R.string.close, EditorSymbol.CLOSE) { leaveSearch() }
                }
                if (!keyboardVisible) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(global, { global = !global }, label = { Text(stringResource(R.string.whole_app)) })
                    val recent = order == ResultOrder.RECENT
                    FilterChip(recent, { order = if (recent) ResultOrder.ALPHABETICAL else ResultOrder.RECENT },
                        label = { Text(stringResource(if (recent) R.string.last_used else R.string.alphabetical)) })
                    TextButton(onClick = { dispatch(EditorAction.ClearUsage) }, enabled = state.usage.keys.isNotEmpty()) {
                        Text(stringResource(R.string.clear_usage), maxLines = 1)
                    }
                }
                val rows = results
                if (rows == null) Text(stringResource(R.string.searching))
                else if (rows.isEmpty()) Text(stringResource(R.string.no_results))
                LazyColumn(modifier = Modifier.weight(1f), state = list) {
                    items(rows.orEmpty(), key = { it.key }) { item ->
                        HorizontalDivider()
                        TextButton(onClick = {
                            leaveSearch()
                            nav.open(item, dispatch)
                        }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(item.detail, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
