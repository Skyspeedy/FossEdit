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
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.VideoInfo

/** Blocking platform metadata work: callers must use Dispatchers.IO. No frames are decoded here. */
class VideoInspector(private val context: Context) {
    private data class Tracks(
        val videos: Int, val audios: Int, val durationMs: Long, val width: Int, val height: Int,
        val hdrOrProtected: Boolean, val videoMime: String?, val audioMime: String?,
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

        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull().orEmpty()
        currentCoroutineContext().ensureActive()
        return VideoInfo(source, name, tracks.durationMs, tracks.width, tracks.height, tracks.audios == 1)
    }

    suspend fun checkOutput(file: File, original: VideoInfo) {
        currentCoroutineContext().ensureActive()
        if (!file.isFile || file.length() == 0L) throw MediaFailure(Problem.OUTPUT_CHECK)
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val result = readTracks(extractor)
            val dimensionsMatch = (result.width == original.width && result.height == original.height) ||
                (result.width == original.height && result.height == original.width)
            val durationTolerance = max(1000L, original.durationMs / 100)
            if (result.videos != 1 || result.videoMime != "video/avc" || !dimensionsMatch ||
                result.hdrOrProtected || abs(result.durationMs - original.durationMs) > durationTolerance ||
                result.audios != (if (original.hasAudio) 1 else 0) ||
                (original.hasAudio && result.audioMime != "audio/mp4a-latm")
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
        return Tracks(videos, audios, duration, width, height, hdr, videoMime, audioMime)
    }

    private fun MediaFormat.intOrZero(key: String): Int = if (containsKey(key)) getInteger(key) else 0
}
