// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import android.app.Application
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.google.common.util.concurrent.Futures
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.Edge
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.Project
import org.fossedit.app.domain.PreviewOptions
import org.fossedit.app.domain.PreviewStatus
import org.fossedit.app.domain.RecoveryCopy
import org.fossedit.app.domain.RecoveryQuality
import org.fossedit.app.domain.RecoverySession
import org.fossedit.app.domain.ReverseInputs
import org.fossedit.app.domain.Timeline
import org.fossedit.app.domain.TaskControl
import org.fossedit.app.domain.Usage
import org.fossedit.app.domain.WorkKind
import org.fossedit.app.domain.allows
import org.fossedit.app.domain.clearTaskReceipt
import org.fossedit.app.domain.previewCanvas
import org.fossedit.app.domain.timeAnchor
import org.fossedit.app.domain.recoveryFor
import org.fossedit.app.domain.recoverySelection
import org.fossedit.app.domain.retainProxies
import org.fossedit.app.domain.reverseRanges
import org.fossedit.app.domain.withRecovery
import org.fossedit.app.media.MediaPlan
import org.fossedit.app.media.Mp4Exporter
import org.fossedit.app.media.ProjectLibrary
import org.fossedit.app.media.ProjectTransfers
import org.fossedit.app.media.FramedRenderers
import org.fossedit.app.media.PieceEffects
import org.fossedit.app.media.StillFrames
import org.fossedit.app.media.PreviewEngine
import org.fossedit.app.media.ProxyBuilder
import org.fossedit.app.media.RecoveryTransfers
import org.fossedit.app.media.ReverseBuilder
import org.fossedit.app.media.editingCache
import org.fossedit.app.media.outputCatalog
import org.fossedit.app.media.VideoInspector
import org.fossedit.app.model.EditorState
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.TaskStep
import org.fossedit.app.model.UserMessage
import org.fossedit.app.model.VideoInfo

@OptIn(UnstableApi::class)
class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val mutableState = MutableStateFlow(EditorState())
    val state = mutableState.asStateFlow()
    private val inspector = VideoInspector(application)
    private val library = ProjectLibrary(application)
    private val transfers = ProjectTransfers(application, library)
    private val exporter = Mp4Exporter(application)
    private val proxyBuilder = ProxyBuilder(application, exporter)
    private val reverseBuilder = ReverseBuilder(application)
    private var reverseInputs: ReverseInputs = emptyMap()
    private val recovery = RecoveryTransfers(application, library, proxyBuilder)
    private var playAfterCheck = false
    private var pausingProxy = false
    private var taskJob: Job? = null
    private var taskControl: TaskControl? = null
    private var interrupted = false
    private var backgroundWork: BackgroundWork? = null
    private val receipt by lazy { application.getSharedPreferences("active-task", 0) }
    private var visible = true
    private var cleared = false
    private var needsPrepare = false
    private var trimPiece: Int? = null
    private val previewEngine = PreviewEngine(application)
    private var effectPipeline = false
    private var framedPipeline = false
    private var timedPipeline = false
    private var frameStart: Long? = null
    private var metricsStart: Long? = null
    private var counters: DecoderCounters? = null
    private var dropped = 0
    private var nextHeatCheck = 0L
    private var probe: Job? = null
    var player by mutableStateOf(newPlayer(application))
        private set

    private fun newPlayer(application: Application, effects: Boolean = false, timed: Boolean = false,
                          stills: StillFrames? = null): ExoPlayer = ExoPlayer.Builder(application,
        (if (effects || timed) FramedRenderers(application, timed, stills) else DefaultRenderersFactory(application))
            .setEnableDecoderFallback(true))
        .apply {
            // External here means our own in-memory decoder; there is no external file or network fetch.
            if (stills != null) setMediaSourceFactory(DefaultMediaSourceFactory(application).setExternalImageLoader {
                Futures.immediateVoidFuture()
            })
        }
        .setUseLazyPreparation(true)
        .setUsePlatformDiagnostics(false)
        .build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setHandleAudioBecomingNoisy(true)
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) metricsStart = SystemClock.elapsedRealtime() else samplePlayback()
                    mutableState.update { it.copy(playing = isPlaying) }
                }

                override fun onRenderedFirstFrame() { firstFrame() }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    // Silent pieces and stills use ExoPlayer's standalone clock. PCM switches in the renderer.
                    if (timed && mediaItem != null) {
                        val rate = (mediaItem.localConfiguration?.tag as? PieceEffects)?.speed ?: return
                        setPlaybackParameters(PlaybackParameters(rate, rate))
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    mutableState.update {
                        it.copy(previewReady = !it.trimming && (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED))
                    }
                    if (playbackState == Player.STATE_ENDED) {
                        updatePlayhead()
                        // A later slider seek should stay paused until the next explicit Play.
                        pause()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    val failed = this@apply
                    viewModelScope.launch {
                        yield()
                        // A completed trim may already have replaced the temporary scrub item.
                        if (cleared || player !== failed || failed.playerError !== error) return@launch
                        if (effectPipeline && !framedPipeline && !state.value.preview.fallback) {
                            directPlayback()
                        } else if (state.value.proxies.isNotEmpty()) {
                            useOriginals()
                            mutableState.update { it.copy(message = UserMessage(problem = Problem.PROXY_LOST,
                                code = error.errorCode.toString())) }
                        } else if (state.value.playback?.hasReverse == true) {
                            invalidateReverse()
                            preparePreview()
                            report(Problem.REVERSE_CHECK)
                        } else {
                            val problem = if (timedPipeline) Problem.TIMING_PREVIEW else if (framedPipeline) Problem.FRAMING_PREVIEW else Problem.PREVIEW
                            mutableState.update { it.copy(previewReady = false,
                                message = UserMessage(problem = problem, code = error.errorCode.toString())) }
                        }
                    }
                }
            })
        }

    init {
        runTask(TaskStep.CLEANING, cancellable = false) {
            val (projects, usage, options) = withContext(Dispatchers.IO) {
                val settings = application.getSharedPreferences("editor", 0)
                val side = settings.getInt("side", -1).takeIf { it in PreviewOptions.sides }
                val rate = settings.getInt("rate", -1).takeIf { it in PreviewOptions.rates }
                Triple(library.list(), Usage.parse(settings.getString("recents", "").orEmpty()),
                    PreviewOptions(side, rate, settings.getBoolean("tiles", true)))
            }
            mutableState.update { it.copy(projects = projects, usage = usage, preview = PreviewStatus(options).applyQuality()) }
            viewModelScope.launch(Dispatchers.IO) {
                val settings = application.getSharedPreferences("editor", 0)
                state.map { it.usage to it.preview.options }.distinctUntilChanged().collect { (recent, prefs) ->
                    settings.edit().putString("recents", recent.keys.joinToString(" "))
                        .putInt("side", prefs.side ?: -1).putInt("rate", prefs.rate ?: -1).putBoolean("tiles", prefs.cache).apply()
                }
            }
            val cleaned = exporter.cleanInterrupted() or withContext(Dispatchers.IO) {
                library.cleanInterrupted() or editingCache(application).proxies.cleanInterrupted() or reverseBuilder.cleanInterrupted()
            }
            val unfinished = withContext(Dispatchers.IO) {
                val pending = receipt.getBoolean("active", false)
                if (pending) receipt.edit().remove("active").commit()
                pending
            }
            val recent = withContext(Dispatchers.IO) {
                val prefs = application.getSharedPreferences("resume", 0)
                val id = prefs.getString("project", null)
                if (projects.any { it.id == id && it.readable }) {
                    runCatching { library.open(requireNotNull(id)) to prefs.getLong("position", 0L) }.getOrNull()
                } else null
            }
            if (recent != null) {
                val (project, time) = recent
                // Resume only a successfully saved, readable project. Never guess a replacement.
                val invalid = withContext(Dispatchers.IO) { library.invalidLinks(project) {} }
                load(project, invalid, time.coerceIn(0, project.timeline.durationMs))
            }
            viewModelScope.launch(Dispatchers.IO) {
                val prefs = application.getSharedPreferences("resume", 0)
                state.map { if (!it.playing && !it.trimming && it.task == null) it.project?.id.orEmpty() to it.positionMs else null }
                    .distinctUntilChanged().collect { selection ->
                        if (selection != null) prefs.edit().putString("project", selection.first)
                            .putLong("position", selection.second).apply()
                    }
            }
            val prior = EditorSession.takeResult()
            when {
                unfinished -> UserMessage(problem = Problem.TASK_INTERRUPTED)
                prior != null -> prior
                cleaned -> UserMessage(cleaned = true)
                else -> null
            }
        }
        viewModelScope.launch {
            while (isActive) {
                if (visible && player.isPlaying) {
                    updatePlayhead()
                    val now = SystemClock.elapsedRealtime()
                    if (now - (metricsStart ?: now) >= 1000) {
                        val lost = samplePlayback()
                        metricsStart = now
                        val hot = if (now >= nextHeatCheck) {
                            nextHeatCheck = now + 3000
                            withContext(Dispatchers.IO) { previewEngine.hot() }
                        } else false
                        if ((hot || lost >= 3) && !state.value.preview.limited && player.isPlaying) {
                            changePreview(state.value.preview.copy(limited = true))
                        }
                    }
                }
                delay(100)
            }
        }
    }

    /** Buttons, gestures and future callers use the same typed dispatch path. */
    fun submit(action: EditorAction) {
        if (cleared) return
        val current = state.value
        val longTask = WorkKind.forAction(action, current)
        if (current.task?.isProxy == true && (action == EditorAction.PauseProxies || action == EditorAction.SetPreviewPlaying(true))) {
            if (current.task.cancellable) {
                mutableState.update { it.copy(proxiesPaused = true) }
                pausingProxy = true
                playAfterCheck = action is EditorAction.SetPreviewPlaying
                cancelTask(hidden = false)
            }
            return
        }
        if (current.task != null && action != EditorAction.CancelTask && action != EditorAction.DismissMessage) return
        if (current.trimming && action !is EditorAction.PreviewTrim && action !is EditorAction.Trim &&
            action !is EditorAction.PreviewRoll && action !is EditorAction.Roll &&
            action != EditorAction.CancelTrim) return
        when (action) {
            is EditorAction.Visit -> rememberUse(action.key)
            is EditorAction.SelectClip -> rememberUse("clip.${action.id}", action.name)
            is EditorAction.PreviewRoll, is EditorAction.PreviewTrim, EditorAction.CancelTrim,
            EditorAction.CancelTask, EditorAction.DismissMessage, EditorAction.ClearUsage -> Unit
            else -> if (action.name != current.usage.keys.firstOrNull()) rememberUse(action.name)
        }
        when (action) {
            is EditorAction.Visit -> Unit
            EditorAction.ClearUsage -> mutableState.update { it.copy(usage = Usage()) }
            is EditorAction.SetPreview -> {
                val options = current.preview.options
                if (options.side != action.options.side) rememberUse("preview.quality")
                if (options.rate != action.options.rate) rememberUse("preview.rate")
                if (options.cache != action.options.cache) rememberUse("preview.cache")
                changePreview(current.preview.copy(options = action.options, fallback = false))
            }
            EditorAction.MeasurePreview -> changePreview(current.preview.copy(probe = null, limited = false, fallback = false), true)
            EditorAction.PrepareReverse -> {
                val project = current.project ?: return
                if (!project.timeline.hasReverse || current.unavailable.isNotEmpty()) return
                runTask(TaskStep.REVERSE_CHECK, kind = longTask) { control ->
                    prepareReverse(current, project, control)
                    null
                }
            }
            is EditorAction.BuildProxies -> {
                val project = current.project ?: return
                if (current.recovered != null) { report(Problem.RECOVERY_ORIGINAL); return }
                if (project.id != action.projectId || project.revision != action.revision) return
                runTask(TaskStep.CHECKING_LINKS, kind = longTask) { control ->
                    stopForSourceChange()
                    mutableState.update { it.copy(proxies = emptyMap(), proxiesPaused = false, proxySettings = action.settings) }
                    val invalid = checkSources(project)
                    if (invalid.isNotEmpty()) {
                        load(project, invalid, current.positionMs)
                        return@runTask null
                    }
                    val videos = withContext(Dispatchers.IO) {
                        proxyBuilder.build(project.timeline, action.settings, control, ::updateProgress)
                    }
                    val missing = checkSources(project)
                    if (missing.isNotEmpty()) {
                        load(project, missing, current.positionMs)
                        return@runTask null
                    }
                    control.beginCommit()
                    mutableState.update { it.copy(proxies = videos, preview = it.preview.applyQuality(true)) }
                    null
                }
            }
            EditorAction.UseOriginals -> useOriginals()
            EditorAction.PauseProxies -> Unit
            is EditorAction.SetRecovery -> {
                val project = current.project ?: return
                if (project.id != action.projectId || project.revision != action.revision) return
                if (action.source in current.unavailable || current.recovered?.missing?.contains(action.source) == true) {
                    report(Problem.RECOVERY_ORIGINAL)
                    return
                }
                runTask(TaskStep.RECOVERY_CHECK, kind = longTask) { control ->
                    if (action.quality == RecoveryQuality.LOW) {
                        if (current.proxies.isEmpty()) stopForSourceChange()
                        useOriginals()
                    }
                    val (next, synced) = withContext(Dispatchers.IO) {
                        recovery.change(project, action, control, ::updateProgress)
                    }
                    mutableState.update { it.copy(project = next) }
                    registerProject(next)
                    if (!synced) return@runTask UserMessage(problem = Problem.PROJECT_SYNC)
                    if (action.remove != null && withContext(Dispatchers.IO) {
                        library.media.resolve(action.remove).exists()
                    }) return@runTask UserMessage(problem = Problem.RECOVERY_CLEANUP)
                    UserMessage(protectedBytes = next.recoveryFor(action.source)?.stored?.sizeBytes ?: 0L)
                }
            }
            is EditorAction.UseRecovery -> {
                val project = current.project ?: return
                if (project.id != action.projectId || project.revision != action.revision || current.unavailable != action.missing) return
                runTask(TaskStep.RECOVERY_CHECK, kind = longTask) { control ->
                    val missing = checkSources(project)
                    if (missing != action.missing) {
                        load(project, missing, current.positionMs)
                        return@runTask UserMessage(problem = Problem.RECOVERY_CHANGED)
                    }
                    val selected = project.recoverySelection(missing) ?: throw MediaFailure(Problem.RECOVERY)
                    withContext(Dispatchers.IO) { recovery.verify(project, selected, ::updateProgress) }
                    control.beginCommit()
                    load(project, missing, current.positionMs, selected)
                    null
                }
            }
            is EditorAction.NewProject -> runTask(TaskStep.WRITING_EDIT, false) {
                val next = Project(action.title.trim(), keepCopies = action.keepCopies)
                save(null, next)
                load(next, emptySet(), 0)
                null
            }
            is EditorAction.SaveProject -> runTask(TaskStep.WRITING_EDIT, false) {
                val project = requireNotNull(current.project)
                val next = project.copy(title = action.title.trim(), revision = project.revision + 1, keepCopies = action.keepCopies)
                save(project, next)
                mutableState.update { it.copy(project = next) }
                UserMessage(projectSaved = true)
            }
            is EditorAction.OpenProject -> runTask(TaskStep.OPENING) {
                val project = withContext(Dispatchers.IO) { library.open(action.id) }
                val missing = checkSources(project)
                reverseInputs = emptyMap()
                mutableState.update { it.copy(proxies = emptyMap(), proxiesPaused = false, output = OutputSettings()) }
                load(project, missing, 0)
                rememberUse("project.${project.id}")
                null
            }
            EditorAction.CloseProject -> closeProject()
            is EditorAction.DeleteProject -> runTask(TaskStep.DELETING, false) {
                val project = requireNotNull(current.project)
                require(project.id == action.id && project.revision == action.revision)
                player.stop()
                player.clearMediaItems()
                needsPrepare = true
                val clean = withContext(NonCancellable + Dispatchers.IO) {
                    try { library.remove(project) } catch (_: Exception) { throw MediaFailure(Problem.DELETE_PROJECT) }
                }
                closeProject()
                mutableState.update { it.copy(projects = it.projects.filterNot { p -> p.id == project.id }) }
                if (!clean) UserMessage(problem = Problem.DELETE_PROJECT) else null
            }
            is EditorAction.FreeSpace -> runTask(TaskStep.CLEANING, false) {
                if (reverseInputs.isNotEmpty()) invalidateReverse()
                if (current.proxies.isNotEmpty()) stopForSourceChange()
                mutableState.update { it.copy(proxies = emptyMap(), proxiesPaused = false) }
                val cleared = withContext(Dispatchers.IO) {
                    try { editingCache(getApplication()).clear(action.shown) }
                    catch (_: Exception) { throw MediaFailure(Problem.CACHE_CLEANUP) }
                }
                if (cleared) UserMessage(freed = action.shown.total) else UserMessage(problem = Problem.CACHE_CHANGED)
            }
            is EditorAction.Backup -> runTask(TaskStep.BACKING_UP, kind = longTask) { control ->
                val project = requireNotNull(current.project)
                withContext(Dispatchers.IO) { transfers.backup(project, action, control, ::updateProgress) }
                UserMessage(backupSaved = true)
            }
            is EditorAction.Restore, is EditorAction.Relink, is EditorAction.CopyProject ->
                runTask(if (action is EditorAction.Restore) TaskStep.RESTORING else TaskStep.READING, kind = longTask) { control ->
                    transfer(current, action, control)
                    if (action is EditorAction.Restore) UserMessage(restored = true) else null
                }
            EditorAction.CheckSources -> runTask(TaskStep.CHECKING_LINKS, kind = longTask) {
                val project = requireNotNull(current.project)
                val missing = checkSources(project)
                if (reverseInputs.isNotEmpty()) invalidateReverse()
                if (current.proxies.isNotEmpty() && !withContext(Dispatchers.IO) { proxyBuilder.usable(current.proxies) }) {
                    mutableState.update { it.copy(proxies = emptyMap()) }
                    load(project, missing, current.positionMs)
                    return@runTask UserMessage(problem = Problem.PROXY_LOST)
                }
                load(project, missing, current.positionMs)
                if (missing.isEmpty()) UserMessage(sourcesRestored = true) else null
            }
            is EditorAction.ImportVideo -> runTask(TaskStep.READING, kind = longTask) { control ->
                if (current.project?.keepCopies == true && current.unavailable.isEmpty()) {
                    transfer(current, action, control)
                    return@runTask null
                }
                val media = withContext(Dispatchers.IO) { inspector.inspect(action.source) }
                val old = current.project
                if (old != null && current.unavailable.isNotEmpty()) {
                    // Reauthorize the exact document, never replace a missing original with a look-alike.
                    if (action.source !in current.unavailable || !old.timeline.matchesSource(media)) {
                        throw MediaFailure(Problem.WRONG_SOURCE)
                    }
                    withContext(Dispatchers.IO) { library.persist(media) }
                    val missing = checkSources(old)
                    load(old, missing, current.positionMs)
                    if (media.source in missing) return@runTask UserMessage(problem = Problem.WRONG_SOURCE)
                    if (missing.isEmpty()) UserMessage(sourcesRestored = true) else null
                } else {
                    val project = old ?: Project(media.displayName.take(80).trim().ifBlank {
                        getApplication<Application>().getString(R.string.untitled)
                    })
                    if (action.source in project.timeline.sources && !project.timeline.matchesSource(media)) {
                        load(project, setOf(action.source), current.positionMs)
                        return@runTask UserMessage(problem = Problem.WRONG_SOURCE)
                    }
                    val next = project.append(media)
                    control.beginCommit()
                    updateProgress(TaskProgress(TaskStep.WRITING_EDIT, cancellable = false))
                    save(old, next, media)
                    load(next, current.recovered?.missing.orEmpty(), project.timeline.durationMs, current.recovered?.copies)
                    null
                }
            }
            is EditorAction.Edit -> applyEdit(action, current)
            is EditorAction.SelectClip -> {
                val project = current.project ?: return
                val index = project.clips.indexOfFirst { it.id == action.id }
                if (index < 0) return
                player.pause()
                seek(project, project.timeline.startMs(index))
            }
            is EditorAction.PreviewTrim -> previewTrim(action, current)
            is EditorAction.SetZoom -> mutableState.update { it.copy(zoom = action.factor) }
            is EditorAction.SetSnapping -> mutableState.update { it.copy(snapping = action.enabled) }
            is EditorAction.PreviewRoll -> {
                val timeline = current.project?.timeline ?: return
                val index = timeline.clips.indexOfFirst { it.id == action.leftId }
                if (index !in 0 until timeline.clips.lastIndex || current.unavailable.isNotEmpty()) return
                val cut = timeline.junction(index)
                if (cut.right.id != action.rightId || !cut.valid(action.shiftMs)) return
                val time = cut.previewMs(action.shiftMs)
                val right = timeline.position(cut.timeMs).index
                previewFrame(if (action.shiftMs < 0) right else right - 1, time)
            }
            EditorAction.CancelTrim -> if (current.trimming) preparePreview()
            is EditorAction.SetPreviewPlaying -> {
                if (!current.previewReady) return
                if (action.playing && (current.proxies.isNotEmpty() || current.playback?.hasReverse == true)) {
                    verifyPlayback(play = true)
                    return
                }
                if (action.playing) startPreview() else {
                    player.pause()
                    updatePlayhead()
                }
            }
            is EditorAction.SeekPreview -> current.project?.let { seek(it, action.positionMs) }
            is EditorAction.SetOutput -> {
                val project = current.project ?: return
                if (project.id != action.projectId || project.revision != action.revision || project.clips.isEmpty()) return
                if (action.settings == OutputSettings()) {
                    mutableState.update { it.copy(output = action.settings) }
                    return
                }
                runTask(TaskStep.CHECKING_LINKS) { control ->
                    val supported = withContext(Dispatchers.IO) {
                        inspector.outputCatalog(requireNotNull(current.playback), recovered = current.recovered).supported(action.settings)
                    }
                    if (!supported) throw MediaFailure(Problem.OUTPUT_SETTINGS)
                    control.beginCommit()
                    mutableState.update { it.copy(output = action.settings) }
                    null
                }
            }
            is EditorAction.ExportMp4 -> {
                val project = current.project
                if (project == null || project.clips.isEmpty() || project.id != action.projectId ||
                    project.revision != action.revision) { report(Problem.SELECT_VIDEO); return }
                if (!action.allows(current.recovered)) { report(Problem.RECOVERY_WARNING); return }
                runTask(TaskStep.CHECKING_LINKS, kind = longTask) { control ->
                    val missing = checkSources(project)
                    val active = current.recovered
                    if (active != null) {
                        if (active.missing != missing) {
                            load(project, missing, current.positionMs)
                            return@runTask UserMessage(problem = Problem.RECOVERY_CHANGED)
                        }
                        verifyRecovery(current, project, missing)
                    } else if (missing.isNotEmpty()) {
                        load(project, missing, current.positionMs)
                        return@runTask null
                    }
                    // Never export a changed file under a stale proxy preview.
                    if (current.proxies.isNotEmpty() && !withContext(Dispatchers.IO) {
                        proxyBuilder.matchesOriginals(current.proxies, ::updateProgress)
                    }) {
                        useOriginals()
                        return@runTask UserMessage(problem = Problem.PROXY_LOST)
                    }
                    needsPrepare = true
                    player.stop()
                    player.clearMediaItems()
                    val timeline = active?.media ?: project.timeline
                    val checked = verifyReverse(timeline, control)
                    exporter.export(timeline, action.settings, control, ::updateProgress, active, checked)
                }
            }
            EditorAction.CancelTask -> cancelTask(hidden = false)
            EditorAction.DismissMessage -> mutableState.update { it.copy(message = null) }
        }
    }

    private fun stopForSourceChange() {
        probe?.cancel()
        player.pause()
        player.stop()
        player.clearMediaItems()
        needsPrepare = true
        frameStart = null
    }

    private fun useOriginals() {
        val active = state.value.proxies.isNotEmpty()
        mutableState.update { it.copy(proxies = emptyMap(), proxiesPaused = false,
            preview = if (active) it.preview.applyQuality(true) else it.preview) }
        if (active) {
            stopForSourceChange()
            if (visible && state.value.task == null) preparePreview()
        }
    }

    private fun startPreview() {
        val current = state.value
        val project = current.project ?: return
        // After export or reopening, Media3 can prepare the saved end position one microsecond
        // before the boundary. It reports READY there, even though the editor is at the end.
        if (current.positionMs >= project.timeline.durationMs || player.playbackState == Player.STATE_ENDED) {
            seek(project, 0L)
        }
        player.play()
    }

    private fun verifyPlayback(play: Boolean) {
        val current = state.value
        val project = current.project ?: return
        runTask(TaskStep.CHECKING_LINKS) { control ->
            val missing = checkSources(project)
            if (missing != current.recovered?.missing.orEmpty()) {
                load(project, missing, current.positionMs)
                return@runTask if (current.recovered != null) UserMessage(problem = Problem.RECOVERY_CHANGED) else null
            }
            if (current.proxies.isNotEmpty() && !withContext(Dispatchers.IO) {
                if (play) proxyBuilder.usable(current.proxies)
                else proxyBuilder.matchesOriginals(current.proxies, ::updateProgress)
            }) {
                useOriginals()
                return@runTask UserMessage(problem = Problem.PROXY_LOST)
            }
            verifyRecovery(current, project, missing)
            verifyReverse(requireNotNull(current.playback), control)
            playAfterCheck = play
            null
        }
    }

    private fun invalidateReverse() {
        stopForSourceChange()
        reverseInputs = emptyMap()
    }

    private suspend fun verifyRecovery(current: EditorState, project: Project, missing: Set<LocalContentUri>) {
        val active = current.recovered ?: return
        try { withContext(Dispatchers.IO) { recovery.verify(project, active.copies, ::updateProgress) } }
        catch (failure: MediaFailure) {
            load(project, missing, current.positionMs)
            throw failure
        }
    }

    private suspend fun verifyReverse(timeline: Timeline, control: TaskControl): ReverseInputs {
        if (!timeline.hasReverse) return emptyMap()
        val expected = reverseInputs
        return try {
            withContext(Dispatchers.IO) { reverseBuilder.resolve(timeline, control, ::updateProgress, expected) }
        } catch (e: MediaFailure) {
            invalidateReverse()
            throw e
        }
    }

    /** Complete and verify every required range before publishing a new direction to history. */
    private suspend fun prepareReverse(current: EditorState, next: Project, control: TaskControl) {
        val old = requireNotNull(current.project)
        val copies = current.recovered?.copies.orEmpty()
        val timeline = next.timeline.withRecovery(copies)
        suspend fun verifySources() {
            val missing = checkSources(old)
            if (missing != current.recovered?.missing.orEmpty()) {
                load(old, missing, current.positionMs)
                throw MediaFailure(if (copies.isEmpty()) Problem.REVERSE_CHANGED else Problem.RECOVERY_CHANGED)
            }
            verifyRecovery(current, old, missing)
        }
        invalidateReverse()
        verifySources()
        val resolved = withContext(Dispatchers.IO) { reverseBuilder.resolve(timeline, control, ::updateProgress) }
        verifySources()
        control.beginCommit()
        reverseInputs = resolved
    }

    private fun closeProject() {
        reverseInputs = emptyMap()
        probe?.cancel()
        player.pause()
        player.stop()
        player.clearMediaItems()
        needsPrepare = false
        trimPiece = null
        mutableState.update { it.copy(project = null, unavailable = emptySet(), recovered = null, selectedId = null,
            proxies = emptyMap(), proxiesPaused = false, output = OutputSettings(),
            positionMs = 0, playing = false, previewReady = false, trimming = false, reversePending = false) }
    }

    private suspend fun transfer(current: EditorState, action: EditorAction, control: TaskControl) {
        val (project, synced) = withContext(Dispatchers.IO) {
            transfers.save(current.project, action, control, ::updateProgress)
        }
        if (!synced) report(Problem.PROJECT_SYNC)
        registerProject(project)
        if (action is EditorAction.Relink) {
            reverseInputs = emptyMap()
            mutableState.update { it.copy(proxies = emptyMap(), proxiesPaused = false) }
        }
        val time = when (action) {
            is EditorAction.ImportVideo -> current.project?.timeline?.durationMs ?: 0L
            is EditorAction.Relink -> current.positionMs
            else -> 0L
        }
        val invalid = withContext(Dispatchers.IO) {
            library.invalidLinks(project) { updateProgress(TaskProgress(TaskStep.CHECKING_LINKS, it, false)) }
        }
        load(project, invalid, time, current.recovered?.copies.takeIf { action is EditorAction.ImportVideo })
    }

    private fun rememberUse(vararg keys: String) {
        mutableState.update { it.copy(usage = it.usage.touch(*keys)) }
    }

    private suspend fun checkSources(project: Project): Set<LocalContentUri> = withContext(Dispatchers.IO) {
        updateProgress(TaskProgress(TaskStep.CHECKING_LINKS))
        val missing = library.invalidLinks(project) { fraction -> updateProgress(TaskProgress(TaskStep.CHECKING_LINKS, fraction)) }
        if (project.recovery.isEmpty()) missing else recovery.changedOriginals(project, missing, ::updateProgress)
    }

    private suspend fun save(old: Project?, next: Project, media: VideoInfo? = null) {
        val synced = withContext(NonCancellable + Dispatchers.IO) { library.commit(old, next, media) }
        if (!synced) report(Problem.PROJECT_SYNC)
        registerProject(next)
    }

    private fun registerProject(next: Project) {
        rememberUse("project.${next.id}")
        mutableState.update { state -> state.copy(projects = listOf(next.entry) + state.projects.filterNot { it.id == next.id }) }
    }

    private fun applyEdit(action: EditorAction.Edit, current: EditorState) {
        val old = current.project ?: return
        if (current.trimming) needsPrepare = true
        val reverse = action is EditorAction.SetReverse && action.reversed
        runTask(if (reverse) TaskStep.REVERSE_CHECK else TaskStep.WRITING_EDIT, reverse,
            kind = WorkKind.forAction(action, current)) { control ->
            val next = old.edit(action)
            if (next === old) return@runTask null
            if (reverse) {
                prepareReverse(current, next, control)
                updateProgress(TaskProgress(TaskStep.WRITING_EDIT, cancellable = false))
            }
            save(old, next)
            if (old.clips == next.clips && old.style == next.style && old.transitions == next.transitions) {
                mutableState.update { it.copy(project = next) }
                return@runTask null
            }
            val index = when (action) {
                EditorAction.Undo -> old.history[old.cursor - 1].from
                is EditorAction.Split, is EditorAction.Roll -> next.history[next.cursor - 1].to + 1
                else -> next.history[next.cursor - 1].to
            }.coerceAtMost(next.clips.lastIndex)
            val delta = if (action == EditorAction.Undo) old.history[old.cursor - 1] else next.history[next.cursor - 1]
            val position = if (delta.action == "timeline.framing") current.positionMs.coerceIn(0L, next.timeline.durationMs)
                else delta.timeAnchor(current.positionMs, next.timeline, action == EditorAction.Undo)
                    ?: next.timeline.startMs(index.coerceAtLeast(0))
            // Undo or redo can bring a previously deleted, now missing source back into scope.
            val missing = if (action == EditorAction.Undo || action == EditorAction.Redo) {
                withContext(Dispatchers.IO) {
                    library.invalidLinks(next) { updateProgress(TaskProgress(TaskStep.CHECKING_LINKS, it, false)) }
                }
            } else (current.unavailable + current.recovered?.missing.orEmpty()).intersect(next.timeline.sources)
            load(next, missing, position, current.recovered?.copies)
            null
        }
    }

    private fun load(project: Project, missing: Set<LocalContentUri>, timeMs: Long, verified: List<RecoveryCopy>? = null) {
        needsPrepare = true
        probe?.cancel()
        val active = verified?.let { previous ->
            project.recoverySelection(missing)?.takeIf { previous.toSet().containsAll(it) }
                ?.let { RecoverySession(it, project.timeline) }
        }
        if (state.value.project?.id != project.id || missing.isNotEmpty() && active == null) reverseInputs = emptyMap()
        mutableState.update { it.copy(project = project, unavailable = if (active == null) missing else emptySet(),
            recovered = active, previewReady = false,
            output = if (it.project?.id == project.id) it.output else OutputSettings(),
            proxies = if (missing.isEmpty() && it.project?.id == project.id) project.timeline.retainProxies(it.proxies) else emptyMap(),
            proxiesPaused = it.proxiesPaused && it.project?.id == project.id && missing.isEmpty(),
            preview = if (it.project?.id != project.id) PreviewStatus(it.preview.options).applyQuality() else it.preview,
            positionMs = timeMs, selectedId = project.timeline.clipAt(timeMs)?.id, trimming = false) }
    }

    private fun heapMiB(): Long = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) shr 20 }

    private fun firstFrame() {
        val start = frameStart ?: return
        frameStart = null
        if (!visible || state.value.trimming || state.value.task != null || cleared) return
        val latency = (SystemClock.elapsedRealtime() - start).coerceAtLeast(0)
        val preview = state.value.preview
        val sample = preview.sample.copy(firstFrameMs = latency, heapMiB = heapMiB())
        mutableState.update { it.copy(preview = preview.copy(sample = sample)) }
        if (preview.probe != null) return
        val format = player.videoFormat
        probe?.cancel()
        probe = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { previewEngine.probe(format, latency) }.getOrNull() }
                ?: return@launch
            if (!cleared && visible && state.value.task == null && !state.value.trimming) {
                changePreview(state.value.preview.copy(probe = result))
            }
        }
    }

    private fun samplePlayback(): Int {
        val start = metricsStart ?: return 0
        metricsStart = null
        val current = player.videoDecoderCounters
        current?.ensureUpdated()
        val count = current?.droppedBufferCount ?: 0
        val lost = (count - if (counters === current) dropped else 0).coerceAtLeast(0)
        counters = current
        dropped = count
        val elapsed = SystemClock.elapsedRealtime() - start
        mutableState.update { state ->
            val p = state.preview
            state.copy(preview = p.copy(sample = p.sample.copy(heapMiB = heapMiB(), drops = p.sample.drops + lost,
                playMs = p.sample.playMs + elapsed)))
        }
        return lost
    }

    private fun changePreview(next: PreviewStatus, reset: Boolean = false) {
        val current = state.value.preview
        val resume = player.isPlaying
        val rebuild = reset || current.quality != next.quality
        if (rebuild) {
            updatePlayhead()
            player.pause()
            counters = null
            dropped = 0
        }
        mutableState.update { it.copy(preview = next.copy(sample = it.preview.sample).applyQuality(reset)) }
        if (rebuild) {
            needsPrepare = true
            if (visible && state.value.task == null && !state.value.trimming) {
                preparePreview()
                if (resume && player.mediaItemCount > 0) player.play()
            }
        }
    }

    private fun directPlayback() {
        mutableState.update { it.copy(preview = it.preview.copy(fallback = true).applyQuality(), trimming = false) }
        needsPrepare = true
        if (visible && state.value.task == null) preparePreview()
    }

    private fun updatePlayhead() {
        val current = state.value
        val project = current.project ?: return
        if (current.task != null || current.trimming || current.unavailable.isNotEmpty() || player.mediaItemCount == 0) return
        val index = player.currentMediaItemIndex
        val span = project.timeline.spans.getOrNull(index) ?: return
        val time = if (player.playbackState == Player.STATE_ENDED) project.timeline.durationMs
            else project.timeline.globalMs(index, span.timelineMs(player.currentPosition))
        mutableState.update { it.copy(positionMs = time, selectedId = project.timeline.clipAt(time)?.id) }
    }

    private fun seek(project: Project, timeMs: Long) {
        val time = timeMs.coerceIn(0, project.timeline.durationMs)
        val point = project.timeline.position(time)
        if (point.index in 0 until player.mediaItemCount && state.value.unavailable.isEmpty()) {
            player.seekTo(point.index, project.timeline.spans[point.index].playerMs(point.localMs))
        }
        mutableState.update { it.copy(positionMs = time, selectedId = project.timeline.clipAt(time)?.id) }
    }

    private fun previewTrim(action: EditorAction.PreviewTrim, current: EditorState) {
        val clip = current.selected ?: return
        if (clip.id != action.id || current.unavailable.isNotEmpty()) return
        val span = if (action.edge == Edge.START) clip.first else clip.last
        val high = (action.edge == Edge.END) != span.reversed
        val time = (action.sourceMs - if (high) 1 else 0).coerceIn(0, span.media.durationMs - 1)
        val project = current.project ?: return
        val first = project.timeline.position(project.timeline.startMs(project.index(clip.id))).index
        previewFrame(if (action.edge == Edge.START) first else first + clip.spans.lastIndex, time)
    }

    private fun previewFrame(index: Int, time: Long) {
        val current = state.value
        val timeline = current.playback ?: return
        val span = timeline.spans.getOrNull(index) ?: return
        val source = span.media.source
        frameStart = null
        if (!state.value.trimming) {
            probe?.cancel()
            player.pause()
            mutableState.update { it.copy(trimming = true, previewReady = false) }
        }
        // Keep a ready decoder for an in-range gesture. Only extending beyond a cut needs the full file.
        if (trimPiece == null && span.frozen && index < player.mediaItemCount) {
            player.seekTo(index, 0L)
            return
        }
        // A dip would hide the frame under a bracket. Scrub the unfaded input during this gesture.
        if (trimPiece == null && index !in timeline.curves && player.currentMediaItemIndex == index) {
            val local = timeline.seekWithin(index, source, time)
            if (local != null && player.mediaItemCount > 0) {
                player.seekTo(local)
                return
            }
        }
        val scrubMs = if (span.frozen) 0L else time
        if (trimPiece != index) {
            player.stop()
            trimPiece = index
            val item = MediaPlan(timeline).preview(current.proxies, current.preview.quality, index).single()
            player.setMediaItem(item, scrubMs)
            player.prepare()
        } else player.seekTo(scrubMs)
    }

    fun report(problem: Problem) {
        mutableState.update { it.copy(message = UserMessage(problem = problem)) }
    }

    fun onEditorHidden() {
        visible = false
        playAfterCheck = false
        probe?.cancel()
        frameStart = null
        player.pause()
        updatePlayhead()
        player.stop()
        needsPrepare = state.value.project != null
        if (backgroundWork == null) cancelTask(hidden = true)
    }

    fun onEditorVisible() {
        visible = true
        if (state.value.background) mutableState.update { it.copy(notifications = TaskService.visibleNotices(getApplication())) }
        if (needsPrepare && state.value.task == null) {
            val current = state.value
            if (!current.reversePending && current.unavailable.isEmpty() && (current.proxies.isNotEmpty() ||
                current.playback?.hasReverse == true && reverseInputs.isNotEmpty())) verifyPlayback(play = false) else preparePreview()
        }
    }

    private fun preparePreview() {
        probe?.cancel()
        needsPrepare = false
        trimPiece = null
        mutableState.update { it.copy(trimming = false, previewReady = false, reversePending = false) }
        player.pause()
        player.stop()
        player.clearMediaItems()
        val current = state.value
        val timeline = current.playback ?: return
        if (timeline.spans.isEmpty() || current.unavailable.isNotEmpty() || !visible) return
        if (timeline.hasReverse && !reverseInputs.keys.containsAll(timeline.reverseRanges)) {
            mutableState.update { it.copy(reversePending = true) }
            return
        }
        val position = timeline.position(current.positionMs)
        try {
            val quality = current.preview.quality.remaining(timeline, current.proxies)
            val effects = timeline.framed || quality.effects
            // stop() retains Media3's initialized sink. Reusing it on a new framed playlist can
            // register the previous format with the empty bootstrap effects during a surface resize.
            // Rebuild here, never between cuts in the same playlist or on ordinary play/seek.
            if (effectPipeline || effects || timedPipeline || timeline.retimed) {
                val old = player
                val stills = if (timeline.hasStills) StillFrames(getApplication(), timeline,
                    timeline.previewCanvas(quality, current.proxies)) else null
                player = newPlayer(getApplication(), effects, timeline.retimed, stills)
                old.release()
                effectPipeline = effects
                framedPipeline = timeline.framed
                timedPipeline = timeline.retimed
            }
            // An empty global list enables the video graph. PieceRenderer supplies each cut's actual edits.
            if (framedPipeline || quality.side > 0) player.setVideoEffects(emptyList())
            val start = timeline.spans[position.index].playerMs(position.localMs)
            player.setMediaItems(MediaPlan(timeline, reverseInputs).preview(current.proxies, quality), position.index, start)
            frameStart = SystemClock.elapsedRealtime()
            player.prepare()
        } catch (_: Exception) {
            if (timeline.retimed) report(Problem.TIMING_PREVIEW)
            else if (timeline.framed) report(Problem.FRAMING_PREVIEW)
            else if (effectPipeline && !current.preview.fallback) directPlayback() else report(Problem.READ_VIDEO)
        }
    }

    private fun updateProgress(progress: TaskProgress) {
        mutableState.update { old ->
            if (old.task?.step == TaskStep.CANCELLING) old else old.copy(task = progress)
        }
    }

    private fun cancelTask(hidden: Boolean) {
        if (mutableState.value.task?.cancellable != true) return
        if (taskControl?.requestCancel() != true) return
        interrupted = hidden
        mutableState.update { it.copy(task = TaskProgress(TaskStep.CANCELLING, cancellable = false)) }
        taskJob?.cancel()
    }

    internal fun stopBackground(task: BackgroundWork) {
        if (task === backgroundWork) cancelTask(hidden = false)
    }

    private fun runTask(
        step: TaskStep,
        cancellable: Boolean = true,
        kind: WorkKind? = null,
        block: suspend (TaskControl) -> UserMessage?,
    ) {
        if (mutableState.value.task != null) { report(Problem.BUSY); return }
        player.pause()
        interrupted = false
        val control = TaskControl(cancellable)
        taskControl = control
        val work = kind?.let { BackgroundWork(this, it) }
        backgroundWork = work
        val previous = if (step == TaskStep.CHECKING_LINKS && kind == null) state.value.message else null
        mutableState.update { it.copy(task = TaskProgress(step, cancellable = cancellable),
            taskStartedMs = SystemClock.elapsedRealtime(), message = null) }
        val execution = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                if (work != null) {
                    val app = getApplication<Application>()
                    work.start(app)
                    control.checkCancelled()
                    val notices = withContext(Dispatchers.IO) {
                        if (!receipt.edit().putBoolean("active", true).commit()) throw MediaFailure(Problem.BACKGROUND_START)
                        TaskService.visibleNotices(app)
                    }
                    mutableState.update { it.copy(background = true, notifications = notices) }
                    control.checkCancelled()
                }
                val message = block(control)
                mutableState.update {
                    if (it.message?.problem == Problem.PROJECT_SYNC) it else it.copy(message = message ?: it.message ?: previous)
                }
            } catch (_: CancellationException) {
                if (work?.stopReason != null) {
                    mutableState.update { it.copy(message = UserMessage(problem = work.stopReason, savedName = control.savedName)) }
                } else if (!pausingProxy) {
                    mutableState.update { it.copy(message = control.savedName?.let { name -> UserMessage(savedName = name) }
                        ?: UserMessage(cancelled = !interrupted, interrupted = interrupted)) }
                }
            } catch (failure: MediaFailure) {
                mutableState.update { it.copy(message = UserMessage(problem = failure.problem,
                    code = failure.safeCode, savedName = control.savedName)) }
            } catch (_: IllegalArgumentException) {
                report(if (step == TaskStep.READING || step == TaskStep.WRITING_EDIT) Problem.INVALID_EDIT else Problem.GENERIC)
            } catch (_: SecurityException) {
                mutableState.update { it.copy(message = UserMessage(savedName = control.savedName,
                    problem = if (step == TaskStep.READING) Problem.READ_VIDEO else Problem.PERMISSION)) }
            } catch (_: IOException) {
                val lowSpace = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                    getApplication<Application>().cacheDir.usableSpace < ExportPolicy.MIN_FREE_BYTES
                }
                mutableState.update { it.copy(message = UserMessage(savedName = control.savedName,
                    problem = if (lowSpace) Problem.LOW_SPACE else if (step == TaskStep.READING) Problem.READ_VIDEO else Problem.SAVE)) }
            } catch (_: Exception) {
                mutableState.update { it.copy(message = UserMessage(problem = Problem.GENERIC, savedName = control.savedName)) }
            } finally {
                if (work != null) {
                    mutableState.update { it.copy(task = it.task?.copy(cancellable = false)) }
                    val clearedReceipt = clearTaskReceipt { receipt.edit().remove("active").commit() }
                    if (!clearedReceipt && state.value.message?.problem == null) {
                        mutableState.update { it.copy(message = UserMessage(problem = Problem.TASK_RECEIPT,
                            savedName = control.savedName)) }
                    }
                    work.finish(state.value.message, pausingProxy)
                }
                backgroundWork = null
                taskJob = null
                taskControl = null
                mutableState.update { it.copy(task = null, taskStartedMs = 0, background = false, notifications = false) }
                if (!cleared && visible && needsPrepare) preparePreview()
                val resume = !cleared && visible && playAfterCheck && state.value.message == null && player.mediaItemCount > 0
                val checkReverse = pausingProxy && state.value.playback?.hasReverse == true
                playAfterCheck = false
                pausingProxy = false
                // Pause-and-play cancels the proxy encoder. Its cancelled job has not verified
                // the prepared reverse files against their sources, so check before starting.
                if (resume) {
                    if (checkReverse) verifyPlayback(play = true) else startPreview()
                }
            }
        }
        taskJob = execution
        execution.start()
    }

    override fun onCleared() {
        cleared = true
        taskJob?.cancel()
        player.release()
        super.onCleared()
    }
}
