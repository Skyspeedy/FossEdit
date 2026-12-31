// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.ProxySize
import org.fossedit.app.domain.SourceFormat
import org.fossedit.app.domain.Timeline
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.VideoInfo

/** Blocking platform metadata work: callers must use Dispatchers.IO. No frames are decoded here. */
class VideoInspector(private val context: Context) {
    private data class Tracks(
        val videos: Int, val audios: Int, val durationMs: Long, val width: Int, val height: Int,
        val hdrOrProtected: Boolean, val videoMime: String?, val audioMime: String?,
        val rotation: Int, val videoIndex: Int, val hdr: Boolean, val fps: Double?, val videoBps: Int?,
        val audioBps: Int?, val profile: Int?, val transfer: Int?, val audioDurationMs: Long?,
    )

    suspend fun inspect(source: LocalContentUri): VideoInfo = readFormat(source, detailsRequested = false).video

    suspend fun readFormat(source: LocalContentUri, checkSyncMs: Long? = null, detailsRequested: Boolean = true): SourceFormat {
        currentCoroutineContext().ensureActive()
        val uri = Uri.parse(source.value)
        val extractor = MediaExtractor()
        var syncAtMs: Long? = null
        val tracks = try {
            extractor.setDataSource(context, uri, null)
            currentCoroutineContext().ensureActive()
            readTracks(extractor).also { info ->
                if (checkSyncMs != null && info.videos == 1 && !info.hdrOrProtected) {
                    // A nearby keyframe is not an exact cut. If seeking is inconclusive, encode.
                    syncAtMs = runCatching {
                        extractor.selectTrack(info.videoIndex)
                        val us = checkSyncMs * 1000
                        if (us > 0) extractor.seekTo(us, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                        checkSyncMs.takeIf { extractor.sampleTime == us &&
                            extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0 }
                    }.getOrNull()
                }
            }
        } catch (error: MediaFailure) {
            throw error
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) {
            throw MediaFailure(Problem.READ_VIDEO)
        } finally {
            extractor.release()
        }
        if (tracks.hdr) throw MediaFailure(Problem.HDR_VIDEO)
        if (!ExportPolicy.validStage1Video(
                tracks.videos, tracks.audios, tracks.durationMs, tracks.width, tracks.height,
                tracks.hdrOrProtected,
            )) throw MediaFailure(Problem.UNSUPPORTED_VIDEO)

        val details = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0).orEmpty().take(256) to
                        (if (cursor.isNull(1)) null else cursor.getLong(1).takeIf { it >= 0 }) else null
                }
        }.getOrNull()
        currentCoroutineContext().ensureActive()
        val info = VideoInfo(source, details?.first.orEmpty(), tracks.durationMs, tracks.width, tracks.height,
            tracks.audios == 1, tracks.rotation, details?.second)
        val fps = tracks.fps ?: if (detailsRequested && Build.VERSION.SDK_INT >= 28) runCatching {
            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(context, uri)
                reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()
                    ?.takeIf { it > 0 }?.let { it * 1000.0 / tracks.durationMs }
            } finally { reader.release() }
        }.getOrNull() else null
        return SourceFormat(info, requireNotNull(tracks.videoMime), fps, tracks.videoBps, tracks.audioMime,
            tracks.audioBps, tracks.profile, tracks.transfer, syncAtMs)
    }

    suspend fun checkOutput(file: File, timeline: Timeline, settings: OutputSettings) {
        val size = settings.size(timeline.canvas)
        val timed = timeline.retimed || timeline.curves.isNotEmpty()
        checkMp4(file, size.width, size.height, timeline.durationMs, timeline.hasAudio,
            max(120L, timeline.spans.size * 40L).coerceAtMost(if (timed) 200L else 1000L),
            settings.codec.mime, checkSoundLength = timed && timeline.hasAudio)
    }

    suspend fun checkProxy(file: File, info: VideoInfo, size: ProxySize) {
        checkMp4(file, size.width, size.height, info.durationMs, info.hasAudio, 100L, "video/avc")
    }

    internal suspend fun checkReverse(file: File, info: VideoInfo, durationMs: Long) {
        checkMp4(file, info.displayWidth, info.displayHeight, durationMs, info.hasAudio, 90L, "video/avc",
            checkSoundLength = info.hasAudio)
    }

    private suspend fun checkMp4(file: File, width: Int, height: Int, duration: Long, audio: Boolean, tolerance: Long,
                                 mime: String, checkSoundLength: Boolean = false) {
        currentCoroutineContext().ensureActive()
        if (!file.isFile || file.length() == 0L) throw MediaFailure(Problem.OUTPUT_CHECK)
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val result = readTracks(extractor)
            val rotated = result.rotation % 180 != 0
            val dimensionsMatch = (if (rotated) result.height else result.width) == width &&
                (if (rotated) result.width else result.height) == height
            if (result.videos != 1 || result.videoMime != mime || !dimensionsMatch ||
                result.hdrOrProtected || result.durationMs <= 0 || abs(result.durationMs - duration) > tolerance ||
                result.audios != (if (audio) 1 else 0) || (audio && result.audioMime != "audio/mp4a-latm") ||
                (checkSoundLength && (result.audioDurationMs == null || abs(result.audioDurationMs - duration) > tolerance ||
                    abs(result.audioDurationMs - result.durationMs) > tolerance))
            ) throw MediaFailure(Problem.OUTPUT_CHECK)
            currentCoroutineContext().ensureActive()
        } catch (error: MediaFailure) {
            throw error
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) {
            throw MediaFailure(Problem.OUTPUT_CHECK)
        } finally {
            extractor.release()
        }
    }

    private fun readTracks(extractor: MediaExtractor): Tracks {
        var videos = 0
        var audios = 0
        var duration = 0L
        var width = 0
        var height = 0
        var rotation = 0
        var encrypted = !extractor.psshInfo.isNullOrEmpty()
        var hdr = false
        var videoIndex = -1
        var fps: Double? = null
        var videoBps: Int? = null
        var audioBps: Int? = null
        var audioDurationMs: Long? = null
        var profile: Int? = null
        var transfer: Int? = null
        var videoMime: String? = null
        var audioMime: String? = null
        for (index in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(index)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            when {
                mime.startsWith("video/") -> {
                    videos++
                    videoIndex = index
                    videoMime = mime
                    width = format.intOrZero(MediaFormat.KEY_WIDTH)
                    height = format.intOrZero(MediaFormat.KEY_HEIGHT)
                    rotation = format.intOrZero(MediaFormat.KEY_ROTATION)
                    duration = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        format.getLong(MediaFormat.KEY_DURATION) / 1000L
                    } else 0L
                    fps = format.frameRate()
                    videoBps = format.positive(MediaFormat.KEY_BIT_RATE)
                    profile = format.positive(MediaFormat.KEY_PROFILE)
                    transfer = format.positive(MediaFormat.KEY_COLOR_TRANSFER)
                    hdr = hdr || transfer == MediaFormat.COLOR_TRANSFER_ST2084 ||
                        transfer == MediaFormat.COLOR_TRANSFER_HLG ||
                        (Build.VERSION.SDK_INT >= 29 && format.containsKey(MediaFormat.KEY_HDR10_PLUS_INFO)) ||
                        format.containsKey(MediaFormat.KEY_HDR_STATIC_INFO) || mime == "video/dolby-vision"
                }
                mime.startsWith("audio/") -> {
                    audios++
                    audioMime = mime
                    audioBps = format.positive(MediaFormat.KEY_BIT_RATE)
                    if (format.containsKey(MediaFormat.KEY_DURATION)) audioDurationMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                }
            }
            encrypted = encrypted || format.intOrZero("is-encrypted") != 0
        }
        return Tracks(videos, audios, duration, width, height, hdr || encrypted, videoMime, audioMime, rotation,
            videoIndex, hdr, fps, videoBps, audioBps, profile, transfer, audioDurationMs)
    }

    private fun MediaFormat.positive(key: String) = runCatching { intOrZero(key).takeIf { it > 0 } }.getOrNull()
    private fun MediaFormat.frameRate(): Double? = positive(MediaFormat.KEY_FRAME_RATE)?.toDouble() ?: runCatching {
        getFloat(MediaFormat.KEY_FRAME_RATE).toDouble().takeIf { it.isFinite() && it > 0 }
    }.getOrNull()
    private fun MediaFormat.intOrZero(key: String): Int = if (containsKey(key)) getInteger(key) else 0
}
