// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListenableFutureTask
import java.io.IOException
import java.util.concurrent.Callable
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import org.fossedit.app.domain.Dimensions
import org.fossedit.app.domain.FrameLayout
import org.fossedit.app.domain.MAX_STILL_PIXELS
import org.fossedit.app.domain.Timeline
import org.fossedit.app.domain.canFreeze
import org.fossedit.app.model.VideoInfo

// API 26 thumbnails also require full-size decoding. Share the queue with preview and export holds.
internal val pictureDispatcher = Dispatchers.IO.limitedParallelism(1)

internal fun MediaMetadataRetriever.fullPicture(timeUs: Long, expected: VideoInfo?): Bitmap {
    // Check the actual file before allocating, even if it changed since the project was opened.
    val w = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: throw IOException()
    val h = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: throw IOException()
    if (w <= 0 || h <= 0 || w.toLong() * h > MAX_STILL_PIXELS) throw IOException()
    if (expected != null && (w != expected.width || h != expected.height)) throw IOException()
    val raw = getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST) ?: throw IOException()
    if (raw.allocationByteCount > MAX_STILL_PIXELS * 4) {
        raw.recycle()
        throw IOException()
    }
    return raw
}

/** Map the same three corners as the video shader, for thumbnails, drafts and paused images. */
internal fun Canvas.drawPictureFrame(image: Bitmap, canvas: Dimensions, layout: FrameLayout, width: Float,
                                     height: Float, paint: Paint) {
    val scale = minOf(width / canvas.width, height / canvas.height)
    val w = canvas.width * scale / 2
    val h = canvas.height * scale / 2
    val x = w * layout.x
    val y = h * layout.y
    val src = FloatArray(6)
    for (i in 0..2) {
        val (u, v) = layout.edit.corner(i % 2, i / 2)
        src[i * 2] = u * image.width
        src[i * 2 + 1] = v * image.height
    }
    val matrix = Matrix()
    if (!matrix.setPolyToPoly(src, 0, floatArrayOf(-x, -y, x, -y, -x, y), 0, 3)) return
    val mark = save()
    translate(width / 2, height / 2)
    clipRect(-w, -h, w, h)
    drawColor(layout.background.rgb or Color.BLACK)
    clipRect(-x, -y, x, y)
    drawBitmap(image, matrix, paint)
    restoreToCount(mark)
}

/** Only resolve local item numbers against this playback/export snapshot. Never save an image file. */
@OptIn(UnstableApi::class)
internal class StillFrames(private val context: Context, private val timeline: Timeline,
                           private val preview: Dimensions? = null) : BitmapLoader {
    override fun supportsMimeType(mimeType: String) = mimeType == MimeTypes.IMAGE_RAW
    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = Futures.immediateFailedFuture(IOException())

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val task = ListenableFutureTask.create(Callable {
            val index = uri.schemeSpecificPart.toInt()
            require(uri == address(index))
            val span = timeline.spans[index]
            require(span.frozen && span.media.canFreeze())
            val reader = MediaMetadataRetriever()
            val raw = try {
                reader.setDataSource(context, Uri.parse(span.media.source.value))
                reader.fullPicture(span.fromMs * 1000, span.media)
            } finally { reader.release() }
            // Export uses the normal video shader. ExoPlayer's image track bypasses that shader.
            if (preview == null) return@Callable raw
            try {
                val ratio = minOf(1.0, 1024.0 / maxOf(preview.width, preview.height))
                val w = (preview.width * ratio).roundToInt().coerceAtLeast(1)
                val h = (preview.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { result ->
                    Canvas(result).drawPictureFrame(raw, timeline.canvas, timeline.layout(span), w.toFloat(), h.toFloat(),
                        Paint(Paint.FILTER_BITMAP_FLAG))
                }
            } finally { raw.recycle() }
        })
        decoder.execute(task)
        return task
    }

    companion object {
        private val decoder = pictureDispatcher.asExecutor()
        fun address(index: Int): Uri = Uri.fromParts("fossedit-still", index.toString(), null)
    }
}
