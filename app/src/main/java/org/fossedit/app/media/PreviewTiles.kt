// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.fossedit.app.domain.Peaks
import org.fossedit.app.domain.PreviewCache
import org.fossedit.app.domain.PreviewSlice
import org.fossedit.app.domain.Span
import org.fossedit.app.domain.Tile
import org.fossedit.app.domain.freezeSampleMs
import org.fossedit.app.model.VideoInfo

data class TileImage(val bitmap: Bitmap?, val peaks: ByteArray)
internal data class FreezeDraft(val frameMs: Long, val picture: Bitmap)

/** Decode at most one small tile at a time, only while the timeline is idle. */
class PreviewTiles(private val context: Context) {
    private val cache by lazy { previewCache(context) }
    private val unknownVersion = System.nanoTime()

    suspend fun load(slice: PreviewSlice): TileImage? = withContext(Dispatchers.IO) {
        decoder.withLock {
            val uri = Uri.parse(slice.span.media.source.value)
            val modified = attempt {
                context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                    null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0).takeIf { it > 0 } else null }
            }
            val key = cache.key(slice, modified ?: unknownVersion)
            currentCoroutineContext().ensureActive()
            val tile = attempt { cache.get(key) } ?: run {
                val frame = withContext(pictureDispatcher) { attempt { frame(uri, slice) } } ?: byteArrayOf()
                currentCoroutineContext().ensureActive()
                val hasAudio = slice.span.hasAudio
                val peaks = if (hasAudio) attempt { audio(uri, slice) } ?: byteArrayOf() else byteArrayOf()
                currentCoroutineContext().ensureActive()
                if (frame.size > 128 * 1024 || frame.isEmpty() && peaks.isEmpty()) return@withLock null
                Tile(frame, peaks).also {
                    // A transient unavailable decoder should be retried when revisiting the cut.
                    if (frame.isNotEmpty() && (!hasAudio || peaks.isNotEmpty())) attempt { cache.put(key, it) }
                }
            }
            val bitmap = if (tile.jpeg.isEmpty()) null else attempt {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(tile.jpeg, 0, tile.jpeg.size, opts)
                require(opts.outWidth in 1..192 && opts.outHeight in 1..192)
                BitmapFactory.decodeByteArray(tile.jpeg, 0, tile.jpeg.size)
            }
            // Disk tiles use source time, including when the same source interval plays both ways.
            TileImage(bitmap, if (slice.span.reversed) tile.peaks.reversedArray() else tile.peaks)
        }
    }

    private inline fun <T> attempt(block: () -> T): T? = try { block() }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { null }

    /** Resolve a frame inside this piece before enabling Apply. Closest to the last ms can be the next cut. */
    internal suspend fun freezeDraft(span: Span, requestMs: Long): FreezeDraft? = withContext(Dispatchers.IO) {
        val uri = Uri.parse(span.media.source.value)
        val frameMs = if (span.frozen) span.fromMs else decoder.withLock {
            val job = currentCoroutineContext()
            attempt {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(context, uri, null)
                    val track = (0 until extractor.trackCount).single {
                        extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                    }
                    extractor.selectTrack(track)
                    val target = requestMs * 1000
                    extractor.seekTo(target, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    span.freezeSampleMs(requestMs, sequence {
                        // Read timestamps only, through the next sync sample. Bound work on unusually long GOPs.
                        repeat(4096) {
                            job.ensureActive()
                            val time = extractor.sampleTime
                            if (time < 0) return@sequence
                            yield(time)
                            if (time > target && extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) return@sequence
                            if (!extractor.advance()) return@sequence
                        }
                        throw IllegalArgumentException("No bounded frame selection")
                    })
                } finally { extractor.release() }
            }
        } ?: return@withContext null
        still(span.media, null, frameMs)?.let { FreezeDraft(frameMs, it) }
    }

    /** One transient, scaled draft picture for the framing controls. Never write it to cache. */
    suspend fun still(media: VideoInfo, proxy: File?, timeMs: Long): Bitmap? = withContext(pictureDispatcher) {
        decoder.withLock {
            val uri = if (proxy != null) Uri.fromFile(proxy) else Uri.parse(media.source.value)
            attempt { picture(uri, media.takeIf { proxy == null }, timeMs * 1000, 512, 512) }
        }
    }

    private fun picture(uri: Uri, expected: VideoInfo?, timeUs: Long, width: Int, height: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        val raw = try {
            retriever.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= 27) {
                retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, width, height)
            } else {
                retriever.fullPicture(timeUs, expected)
            }
        } finally { retriever.release() } ?: return null
        val scale = minOf(width.toDouble() / raw.width, height.toDouble() / raw.height, 1.0)
        val small = Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1),
            (raw.height * scale).toInt().coerceAtLeast(1), true)
        if (small !== raw) raw.recycle()
        return small
    }

    private fun frame(uri: Uri, slice: PreviewSlice): ByteArray? {
        val timeUs = (slice.fromMs + slice.lengthMs / 2) * 1000
        val small = picture(uri, slice.span.media, timeUs, 192, 108) ?: return null
        try {
            return ByteArrayOutputStream().use { out ->
                if (small.compress(Bitmap.CompressFormat.JPEG, 78, out)) out.toByteArray() else null
            }
        } finally { small.recycle() }
    }

    private suspend fun audio(uri: Uri, slice: PreviewSlice): ByteArray? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            extractor.seekTo(slice.fromMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                return decode(extractor, codec, slice)
            } finally { codec.release() }
        } finally { extractor.release() }
    }

    private suspend fun decode(source: MediaExtractor, codec: MediaCodec, slice: PreviewSlice): ByteArray? {
        val peaks = Peaks(slice)
        val info = MediaCodec.BufferInfo()
        var sentEnd = false
        val deadline = SystemClock.elapsedRealtime() + 3500
        while (SystemClock.elapsedRealtime() < deadline) {
            currentCoroutineContext().ensureActive()
            val input = if (sentEnd) -1 else codec.dequeueInputBuffer(3000)
            if (input >= 0) {
                val time = source.sampleTime
                val size = if (time < 0 || time >= slice.untilMs * 1000) -1
                    else source.readSampleData(requireNotNull(codec.getInputBuffer(input)), 0)
                if (size < 0) {
                    codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    sentEnd = true
                } else {
                    codec.queueInputBuffer(input, 0, size, time, 0)
                    source.advance()
                }
            }
            val index = codec.dequeueOutputBuffer(info, 3000)
            if (index < 0) continue
            try {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val format = codec.getOutputFormat(index)
                    val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        else AudioFormat.ENCODING_PCM_16BIT
                    val floating = encoding == AudioFormat.ENCODING_PCM_FLOAT
                    if (rate <= 0 || channels !in 1..32 || (!floating && encoding != AudioFormat.ENCODING_PCM_16BIT)) return null
                    val stride = channels * if (floating) 4 else 2
                    val buffer = requireNotNull(codec.getOutputBuffer(index)).order(ByteOrder.nativeOrder())
                    buffer.limit(info.offset + info.size)
                    buffer.position(info.offset)
                    var frame = 0L
                    while (buffer.remaining() >= stride) {
                        val time = info.presentationTimeUs + frame++ * 1_000_000L / rate
                        repeat(channels) { peaks.append(time, if (floating) buffer.float else buffer.short / 32768f) }
                    }
                }
            } finally { codec.releaseOutputBuffer(index, false) }
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return peaks.buckets.takeIf { peaks.hasSamples }
        }
        return null // Do not cache an incomplete waveform as silence.
    }

    private companion object { val decoder = Mutex() }
}

internal fun previewCache(context: Context) = PreviewCache(File(context.cacheDir, "preview-tiles"))
