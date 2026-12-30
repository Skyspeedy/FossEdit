// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import android.app.Application
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.TaskControl
import org.fossedit.app.media.Mp4Exporter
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
    private val exporter = Mp4Exporter(application)
    private var taskJob: Job? = null
    private var taskControl: TaskControl? = null
    private var interrupted = false
    private var visible = true
    private var cleared = false
    private var needsPrepare = false

    val player: ExoPlayer = ExoPlayer.Builder(application)
        .setUsePlatformDiagnostics(false)
        .build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setHandleAudioBecomingNoisy(true)
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    mutableState.update { it.copy(playing = isPlaying) }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    mutableState.update {
                        it.copy(previewReady = playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    mutableState.update { it.copy(previewReady = false,
                        message = UserMessage(problem = Problem.PREVIEW, code = error.errorCode.toString())) }
                }
            })
        }

    init {
        runTask(TaskStep.CLEANING, cancellable = false) {
            if (exporter.cleanInterrupted()) UserMessage(cleaned = true) else null
        }
        viewModelScope.launch {
            while (isActive) {
                if (visible && mutableState.value.task == null && mutableState.value.video != null) {
                    mutableState.update { it.copy(positionMs = player.currentPosition.coerceAtLeast(0)) }
                }
                delay(300)
            }
        }
    }

    /** UI and future callers use the same typed dispatch path; no AI/provider exists in stage 1. */
    fun submit(action: EditorAction) {
        when (action) {
            is EditorAction.ImportVideo -> runTask(TaskStep.READING) {
                player.pause()
                val video = withContext(Dispatchers.IO) { inspector.inspect(action.source) }
                mutableState.update { it.copy(video = video, positionMs = 0, previewReady = false) }
                if (visible) preparePreview(video, 0) else needsPrepare = true
                UserMessage(imported = true)
            }
            is EditorAction.SetPreviewPlaying -> {
                if (mutableState.value.task != null || !mutableState.value.previewReady) return
                if (action.playing && player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                player.playWhenReady = action.playing
            }
            is EditorAction.SeekPreview -> {
                val video = mutableState.value.video ?: return
                if (mutableState.value.task == null) {
                    player.seekTo(action.positionMs.coerceIn(0, video.durationMs))
                    mutableState.update { it.copy(positionMs = player.currentPosition.coerceAtLeast(0)) }
                }
            }
            is EditorAction.ExportMp4 -> {
                val video = mutableState.value.video
                if (video == null || video.source != action.source) { report(Problem.SELECT_VIDEO); return }
                val position = mutableState.value.positionMs
                runTask(TaskStep.PREPARING) { control ->
                    player.pause()
                    player.stop()
                    player.clearMediaItems()
                    try {
                        val name = exporter.export(video, control, ::updateProgress)
                        UserMessage(savedName = name)
                    } finally {
                        if (!cleared) {
                            if (visible) preparePreview(video, position) else needsPrepare = true
                        }
                    }
                }
            }
            EditorAction.CancelTask -> cancelTask(hidden = false)
            EditorAction.DismissMessage -> mutableState.update { it.copy(message = null) }
        }
    }

    fun report(problem: Problem) {
        mutableState.update { it.copy(message = UserMessage(problem = problem)) }
    }

    fun onEditorHidden() {
        visible = false
        player.pause()
        if (mutableState.value.task == null) {
            mutableState.update { it.copy(positionMs = player.currentPosition.coerceAtLeast(0)) }
        }
        player.stop()
        needsPrepare = mutableState.value.video != null
        cancelTask(hidden = true)
    }

    fun onEditorVisible() {
        visible = true
        val current = mutableState.value
        if (needsPrepare && current.task == null && current.video != null) {
            preparePreview(current.video, current.positionMs)
        }
    }

    private fun preparePreview(video: VideoInfo, position: Long) {
        needsPrepare = false
        player.setMediaItem(MediaItem.fromUri(video.source.value), position.coerceIn(0, video.durationMs))
        player.playWhenReady = false
        player.prepare()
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

    private fun runTask(
        step: TaskStep,
        cancellable: Boolean = true,
        block: suspend (TaskControl) -> UserMessage?,
    ) {
        if (mutableState.value.task != null) { report(Problem.BUSY); return }
        interrupted = false
        val control = TaskControl(cancellable)
        taskControl = control
        mutableState.update { it.copy(task = TaskProgress(step, cancellable = cancellable),
            taskStartedMs = SystemClock.elapsedRealtime(), message = null) }
        val execution = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val message = block(control)
                mutableState.update { it.copy(message = message) }
            } catch (_: CancellationException) {
                mutableState.update { it.copy(message = control.savedName?.let { name -> UserMessage(savedName = name) }
                    ?: UserMessage(cancelled = !interrupted, interrupted = interrupted)) }
            } catch (failure: MediaFailure) {
                mutableState.update { it.copy(message = UserMessage(problem = failure.problem,
                    code = failure.safeCode, savedName = control.savedName)) }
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
                taskJob = null
                taskControl = null
                mutableState.update { it.copy(task = null, taskStartedMs = 0) }
                if (!cleared && visible && needsPrepare) {
                    mutableState.value.video?.let { preparePreview(it, mutableState.value.positionMs) }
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
