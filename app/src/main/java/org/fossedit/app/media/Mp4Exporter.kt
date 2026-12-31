// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.media.metrics.LogSessionId
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Codec
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EncoderSelector
import androidx.media3.transformer.EncoderUtil
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.TransformationRequest
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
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
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.RecoverySession
import org.fossedit.app.domain.ReverseInputs
import org.fossedit.app.domain.TaskControl
import org.fossedit.app.domain.Timeline
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.TaskStep
import org.fossedit.app.model.UserMessage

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

    internal suspend fun export(timeline: Timeline, settings: OutputSettings, control: TaskControl,
                                progress: (TaskProgress) -> Unit, recovered: RecoverySession?, reverse: ReverseInputs): UserMessage {
        var temp: File? = null
        try {
            progress(TaskProgress(TaskStep.PREPARING))
            val catalog = withContext(Dispatchers.IO) { inspector.outputCatalog(timeline, recovered = recovered) }
            if (!catalog.supported(settings)) throw MediaFailure(Problem.OUTPUT_SETTINGS)
            val copyVideo = catalog.canCopyVideo(settings)
            val outputFile = withContext(Dispatchers.IO) {
                if (context.cacheDir.usableSpace < ExportPolicy.MIN_FREE_BYTES) throw MediaFailure(Problem.LOW_SPACE)
                if (!folder.isDirectory && !folder.mkdirs()) throw MediaFailure(Problem.SAVE)
                File.createTempFile(ExportPolicy.TEMP_PREFIX, ".mp4", folder).also {
                    // Transformer creates the output itself and expects a path, not an open stream.
                    if (!it.delete()) throw MediaFailure(Problem.CLEANUP)
                }
            }
            temp = outputFile
            val composition = withContext(Dispatchers.Default) { MediaPlan(timeline, reverse).composition(settings, copyVideo) }
            val stills = if (timeline.hasStills) StillFrames(context, timeline) else null
            val result = encode(composition, outputFile, control, progress, settings, catalog.candidates(settings),
                copyVideo, stills, catalog.editedRate(settings))
            progress(TaskProgress(TaskStep.CHECKING))
            if (!settings.validFrameCount(result.videoFrameCount, timeline.durationMs, timeline.spans.size)) {
                throw MediaFailure(Problem.OUTPUT_CHECK)
            }
            withContext(Dispatchers.IO) { inspector.checkOutput(outputFile, timeline, settings) }
            val name = outputs.save(outputFile, control, progress)
            // Media3 infers copy from a missing decoder name. Bitmap inputs have no codec decoder,
            // even though the output video containing the held picture went through an encoder.
            return UserMessage(savedName = name, copiedVideo = when {
                result.videoEncoderName != null || result.videoConversionProcess == ExportResult.CONVERSION_PROCESS_TRANSCODED -> false
                copyVideo && result.videoConversionProcess == ExportResult.CONVERSION_PROCESS_TRANSMUXED -> true
                else -> null
            })
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                temp?.let { if (it.exists() && !it.delete()) throw MediaFailure(Problem.CLEANUP) }
            }
        }
    }

    /** Encode to an app-owned temporary file only. Publishing to Movies is exclusive to export(). */
    internal suspend fun encode(composition: Composition, outputFile: File, control: TaskControl,
                                progress: (TaskProgress) -> Unit, settings: OutputSettings, allowed: List<String>,
                                copyVideo: Boolean = false, stills: StillFrames? = null, playedRate: Float? = null,
                                spaceCheck: () -> Unit = {}): ExportResult {
        val mime = settings.codec.mime
        val encoders = withContext(Dispatchers.IO) {
            EncoderUtil.getSupportedEncoders(mime).filter { it.name in allowed }
                .sortedByDescending { EncoderUtil.isHardwareAccelerated(it, mime) }
        }
        if (!copyVideo && encoders.isEmpty()) throw MediaFailure(Problem.OUTPUT_SETTINGS)
        suspend fun attempt(software: Boolean): ExportResult {
            val selected = ImmutableList.copyOf(if (software) encoders.filterNot { EncoderUtil.isHardwareAccelerated(it, mime) } else encoders)
            val selector = EncoderSelector { type -> if (type == mime) selected else ImmutableList.of() }
            return transform(composition, outputFile, progress, spaceCheck, selector, settings, copyVideo, software, stills, playedRate)
        }
        return try {
            attempt(false)
        } catch (failure: ExportException) {
            val code = failure.errorCode
            val info = failure.codecInfo
            if (info == null || !info.isVideo || info.isDecoder ||
                (code != ExportException.ERROR_CODE_ENCODER_INIT_FAILED &&
                    code != ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED)) {
                throw MediaFailure(Problem.ENCODE, code.toString())
            }
            // Retry a failed hardware initialization once, with identical output constraints.
            withContext(Dispatchers.IO) {
                val failed = info.name ?: encoders.firstOrNull()?.name
                if (encoders.none { it.name == failed && EncoderUtil.isHardwareAccelerated(it, mime) }) {
                    throw MediaFailure(Problem.ENCODE, code.toString())
                }
                if (encoders.all { EncoderUtil.isHardwareAccelerated(it, mime) }) throw MediaFailure(Problem.ENCODE, code.toString())
                if (outputFile.exists() && !outputFile.delete()) throw MediaFailure(Problem.CLEANUP)
            }
            control.checkCancelled()
            progress(TaskProgress(TaskStep.RETRY_ENCODER))
            try {
                attempt(true)
            } catch (retry: ExportException) {
                throw MediaFailure(Problem.ENCODE, retry.errorCode.toString())
            }
        }
    }

    /** Transformer API calls stay on Main; Media3 performs encoding on its own worker threads. */
    private suspend fun transform(plan: Composition, file: File, progress: (TaskProgress) -> Unit,
                                  spaceCheck: () -> Unit, encoder: EncoderSelector, settings: OutputSettings,
                                  copyVideo: Boolean, retry: Boolean, stills: StillFrames?, playedRate: Float?): ExportResult =
        withContext(Dispatchers.Main.immediate) {
            coroutineScope {
                var transformer: Transformer? = null
                var monitor: Job? = null
                try {
                    suspendCancellableCoroutine<ExportResult> { completion ->
                        val listener = object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                if (completion.isActive) completion.resume(exportResult)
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
                        val video = VideoEncoderSettings.Builder().apply { settings.bitrate?.let { setBitrate(it) } }.build()
                        val factory: Codec.EncoderFactory = DefaultEncoderFactory.Builder(context)
                            .setVideoEncoderSelector(encoder).setRequestedVideoEncoderSettings(video)
                            .setEnableFallback(false).setEnableFormatFallback(false).build()
                        // Media3's frame cap is applied to decoded video. A rate-only edit must also decode.
                        val strict = object : Codec.EncoderFactory by factory {
                            override fun videoNeedsEncoding() = !copyVideo || factory.videoNeedsEncoding()

                            override fun createForVideoEncoding(format: Format, logSessionId: LogSessionId?): Codec {
                                // The decoder drops frames, but the encoder request can still carry the input rate.
                                val cap = settings.rate?.toFloat()
                                val rate = playedRate ?: cap?.takeIf { format.frameRate <= 0 || format.frameRate > it }
                                val request = if (rate == null) format else format.buildUpon().setFrameRate(rate).build()
                                return factory.createForVideoEncoding(request, logSessionId)
                            }
                        }
                        val active = Transformer.Builder(context)
                            .apply { if (stills != null) setAssetLoaderFactory(DefaultAssetLoaderFactory(context, stills)) }
                            .setVideoMimeType(settings.codec.mime)
                            .setAudioMimeType(MimeTypes.AUDIO_AAC)
                            .setUsePlatformDiagnostics(false)
                            .setEncoderFactory(strict)
                            .addListener(listener)
                            .build()
                        transformer = active
                        val step = if (retry) TaskStep.RETRY_ENCODER else TaskStep.EXPORTING
                        progress(TaskProgress(step))
                        // Do not enable MP4 edit-list trimming: it can retain hidden, cut footage.
                        active.start(plan, file.absolutePath)
                        monitor = launch {
                            val holder = ProgressHolder()
                            while (isActive && completion.isActive) {
                                val available = active.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE
                                progress(TaskProgress(step,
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
