// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.ProxySize
import org.fossedit.app.domain.Timeline
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.VideoInfo

/** Blocking platform metadata work: callers must use Dispatchers.IO. No frames are decoded here. */
class VideoInspector(private val context: Context) {
    private data class Tracks(
        val videos: Int, val audios: Int, val durationMs: Long, val width: Int, val height: Int,
        val hdrOrProtected: Boolean, val videoMime: String?, val audioMime: String?,
        val rotation: Int,
    )

    suspend fun inspect(source: LocalContentUri): VideoInfo {
        currentCoroutineContext().ensureActive()
        val uri = Uri.parse(source.value)
        val extractor = MediaExtractor()
        val tracks = try {
            extractor.setDataSource(context, uri, null)
            currentCoroutineContext().ensureActive()
            readTracks(extractor)
        } catch (error: MediaFailure) {
            throw error
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) {
            throw MediaFailure(Problem.READ_VIDEO)
        } finally {
            extractor.release()
        }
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
        return VideoInfo(source, details?.first.orEmpty(), tracks.durationMs, tracks.width, tracks.height,
            tracks.audios == 1, tracks.rotation, details?.second)
    }

    suspend fun checkOutput(file: File, timeline: Timeline) {
        val canvas = timeline.spans.first().media
        checkMp4(file, canvas.displayWidth, canvas.displayHeight, timeline.durationMs, timeline.hasAudio,
            max(120L, timeline.spans.size * 40L).coerceAtMost(1000L))
    }

    suspend fun checkProxy(file: File, info: VideoInfo, size: ProxySize) {
        checkMp4(file, size.width, size.height, info.durationMs, info.hasAudio, 80L)
    }

    private suspend fun checkMp4(file: File, width: Int, height: Int, duration: Long, audio: Boolean, tolerance: Long) {
        currentCoroutineContext().ensureActive()
        if (!file.isFile || file.length() == 0L) throw MediaFailure(Problem.OUTPUT_CHECK)
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val result = readTracks(extractor)
            val rotated = result.rotation % 180 != 0
            val dimensionsMatch = (if (rotated) result.height else result.width) == width &&
                (if (rotated) result.width else result.height) == height
            if (result.videos != 1 || result.videoMime != "video/avc" || !dimensionsMatch ||
                result.hdrOrProtected || result.durationMs <= 0 || abs(result.durationMs - duration) > tolerance ||
                result.audios != (if (audio) 1 else 0) || (audio && result.audioMime != "audio/mp4a-latm")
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
        var hdr = !extractor.psshInfo.isNullOrEmpty()
        var videoMime: String? = null
        var audioMime: String? = null
        for (index in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(index)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            when {
                mime.startsWith("video/") -> {
                    videos++
                    videoMime = mime
                    width = format.intOrZero(MediaFormat.KEY_WIDTH)
                    height = format.intOrZero(MediaFormat.KEY_HEIGHT)
                    rotation = format.intOrZero(MediaFormat.KEY_ROTATION)
                    duration = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        format.getLong(MediaFormat.KEY_DURATION) / 1000L
                    } else 0L
                    val transfer = format.intOrZero(MediaFormat.KEY_COLOR_TRANSFER)
                    hdr = hdr || transfer == MediaFormat.COLOR_TRANSFER_ST2084 ||
                        transfer == MediaFormat.COLOR_TRANSFER_HLG ||
                        format.containsKey(MediaFormat.KEY_HDR_STATIC_INFO) || mime == "video/dolby-vision"
                }
                mime.startsWith("audio/") -> { audios++; audioMime = mime }
            }
            hdr = hdr || format.intOrZero("is-encrypted") != 0
        }
        return Tracks(videos, audios, duration, width, height, hdr, videoMime, audioMime, rotation)
    }

    private fun MediaFormat.intOrZero(key: String): Int = if (containsKey(key)) getInteger(key) else 0
}
