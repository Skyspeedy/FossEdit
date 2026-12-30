// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EncoderSelector
import androidx.media3.transformer.EncoderUtil
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.TransformationRequest
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.TaskControl
import org.fossedit.app.domain.Timeline
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.TaskStep

@OptIn(UnstableApi::class)
class Mp4Exporter(private val context: Context) {
    private val folder = File(context.cacheDir, "stage1-exports")
    private val inspector = VideoInspector(context)
    private val outputs = LocalOutputStore(context)

    suspend fun cleanInterrupted(): Boolean = withContext(Dispatchers.IO) {
        var cleaned = false
        folder.listFiles()?.filter { it.name.startsWith(ExportPolicy.TEMP_PREFIX) && it.name.endsWith(".mp4") }
            ?.forEach {
                if (!it.delete()) throw MediaFailure(Problem.CLEANUP)
                cleaned = true
            }
        outputs.cleanInterruptedOutputs() || cleaned
    }

    suspend fun export(timeline: Timeline, control: TaskControl, progress: (TaskProgress) -> Unit): String {
        var temp: File? = null
        try {
            progress(TaskProgress(TaskStep.PREPARING))
            val outputFile = withContext(Dispatchers.IO) {
                if (context.cacheDir.usableSpace < ExportPolicy.MIN_FREE_BYTES) throw MediaFailure(Problem.LOW_SPACE)
                if (!folder.isDirectory && !folder.mkdirs()) throw MediaFailure(Problem.SAVE)
                File.createTempFile(ExportPolicy.TEMP_PREFIX, ".mp4", folder).also {
                    // Transformer creates the output itself and expects a path, not an open stream.
                    if (!it.delete()) throw MediaFailure(Problem.CLEANUP)
                }
            }
            temp = outputFile
            val composition = withContext(Dispatchers.Default) { MediaPlan(timeline).composition() }
            encode(composition, outputFile, control, progress)
            progress(TaskProgress(TaskStep.CHECKING))
            withContext(Dispatchers.IO) { inspector.checkOutput(outputFile, timeline) }
            return outputs.save(outputFile, control, progress)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                temp?.let { if (it.exists() && !it.delete()) throw MediaFailure(Problem.CLEANUP) }
            }
        }
    }

    /** Encode to an app-owned temporary file only. Publishing to Movies is exclusive to export(). */
    internal suspend fun encode(composition: Composition, outputFile: File, control: TaskControl,
                                progress: (TaskProgress) -> Unit, spaceCheck: () -> Unit = {}) {
        try {
            transform(composition, outputFile, progress, spaceCheck)
        } catch (failure: ExportException) {
            val code = failure.errorCode
            val info = failure.codecInfo
            if (info == null || !info.isVideo || info.isDecoder ||
                (code != ExportException.ERROR_CODE_ENCODER_INIT_FAILED &&
                    code != ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED)) {
                throw MediaFailure(Problem.ENCODE, code.toString())
            }
            // Retry a failed hardware initialization once, with identical output constraints.
            val software = withContext(Dispatchers.IO) {
                val mime = MimeTypes.VIDEO_H264
                val encoders = EncoderUtil.getSupportedEncoders(mime)
                val failed = info.name ?: EncoderSelector.DEFAULT.selectEncoderInfos(mime).firstOrNull()?.name
                if (encoders.none { it.name == failed && EncoderUtil.isHardwareAccelerated(it, mime) }) {
                    throw MediaFailure(Problem.ENCODE, code.toString())
                }
                val candidates = encoders.filterNot { EncoderUtil.isHardwareAccelerated(it, mime) }
                if (candidates.isEmpty()) throw MediaFailure(Problem.ENCODE, code.toString())
                if (outputFile.exists() && !outputFile.delete()) throw MediaFailure(Problem.CLEANUP)
                ImmutableList.copyOf(candidates)
            }
            control.checkCancelled()
            progress(TaskProgress(TaskStep.RETRY_ENCODER))
            try {
                transform(composition, outputFile, progress, spaceCheck, EncoderSelector { mime ->
                    if (mime == MimeTypes.VIDEO_H264) software else ImmutableList.of()
                })
            } catch (retry: ExportException) {
                throw MediaFailure(Problem.ENCODE, retry.errorCode.toString())
            }
        }
    }

    /** Transformer API calls stay on Main; Media3 performs encoding on its own worker threads. */
    private suspend fun transform(plan: Composition, file: File, progress: (TaskProgress) -> Unit,
                                  spaceCheck: () -> Unit,
                                  encoder: EncoderSelector = EncoderSelector.DEFAULT) =
        withContext(Dispatchers.Main.immediate) {
            coroutineScope {
                var transformer: Transformer? = null
                var monitor: Job? = null
                try {
                    suspendCancellableCoroutine<Unit> { completion ->
                        val listener = object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                if (completion.isActive) completion.resume(Unit)
                            }

                            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                if (completion.isActive) completion.resumeWithException(exportException)
                            }

                            override fun onFallbackApplied(
                                composition: Composition,
                                originalTransformationRequest: TransformationRequest,
                                fallbackTransformationRequest: TransformationRequest,
                            ) {
                                if (completion.isActive) completion.resumeWithException(MediaFailure(Problem.ENCODE, "fallback"))
                            }
                        }
                        val active = Transformer.Builder(context)
                            .setVideoMimeType(MimeTypes.VIDEO_H264)
                            .setAudioMimeType(MimeTypes.AUDIO_AAC)
                            .setUsePlatformDiagnostics(false)
                            .setEncoderFactory(DefaultEncoderFactory.Builder(context)
                                .setVideoEncoderSelector(encoder)
                                .setEnableFallback(false).setEnableFormatFallback(false).build())
                            .addListener(listener)
                            .build()
                        transformer = active
                        progress(TaskProgress(TaskStep.EXPORTING))
                        // Do not enable MP4 edit-list trimming: it can retain hidden, cut footage.
                        active.start(plan, file.absolutePath)
                        monitor = launch {
                            val holder = ProgressHolder()
                            while (isActive && completion.isActive) {
                                val available = active.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE
                                progress(TaskProgress(if (encoder === EncoderSelector.DEFAULT) TaskStep.EXPORTING else TaskStep.RETRY_ENCODER,
                                    if (available) holder.progress.coerceIn(0, 100) / 100f else null))
                                try {
                                    withContext(Dispatchers.IO) {
                                        spaceCheck()
                                        if (context.cacheDir.usableSpace < ExportPolicy.MIN_FREE_BYTES) throw MediaFailure(Problem.LOW_SPACE)
                                    }
                                } catch (e: MediaFailure) {
                                    if (completion.isActive) completion.resumeWithException(e)
                                    break
                                }
                                delay(300)
                            }
                        }
                    }
                } finally {
                    withContext(NonCancellable + Dispatchers.Main.immediate) {
                        monitor?.cancel()
                        transformer?.cancel()
                    }
                }
            }
        }
}
