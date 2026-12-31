// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.graphics.ImageFormat
import android.media.AudioFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.SystemClock
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.roundToInt
import org.fossedit.app.domain.ReverseAacInput
import org.fossedit.app.domain.ReverseAudio
import org.fossedit.app.domain.ReverseOrder
import org.fossedit.app.domain.ReverseRange
import org.fossedit.app.domain.transferPlane
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskStep

/** Synchronous, IO-worker-only codecs. No surfaces, seek via sync samples, never retain a codec
 * buffer across a release. One packed frame in the heap; the seek window lives on disk. */
internal class ReverseCodec(private val context: Context, private val range: ReverseRange,
                            private val cancel: () -> Unit, private val room: () -> Unit,
                            private val progress: (TaskStep, Float?) -> Unit) {
    private val media = range.media
    private val duration = range.durationUs
    private val width = media.width
    private val height = media.height
    private var phase = "index"

    fun render(target: File, scratch: RandomAccessFile) {
        try {
            track("video/") { source, format ->
                require(format.getInteger(MediaFormat.KEY_WIDTH) == width && format.getInteger(MediaFormat.KEY_HEIGHT) == height)
                source.seekTo(range.startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val order = ReverseOrder(width, height, range.startUs, range.endUs, sequence {
                    while (source.sampleTrackIndex >= 0) {
                        cancel()
                        if (source.sampleTime >= range.endUs && source.isSync()) break
                        yield(source.sampleTime)
                        if (!source.advance()) break
                    }
                })
                val audio = if (media.hasAudio) sound(scratch) else null
                scratch.setLength(0)
                cancel()
                phase = "picture"
                progress(TaskStep.REVERSE_VIDEO, 0f)
                val mux = MediaMuxer(target.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    mux.setOrientationHint(media.rotation)
                    val soundTrack = audio?.let { mux.addTrack(it.format) }
                    picture(source, format, order, scratch, mux, audio, soundTrack)
                    phase = "finish"
                    mux.stop()
                } finally { mux.release() }
            }
        } catch (e: java.util.concurrent.CancellationException) { throw e }
        catch (e: MediaFailure) { throw e }
        catch (_: Exception) {
            // Stopping a muxer before its first sample can itself throw during cancellation.
            cancel()
            room()
            throw MediaFailure(Problem.REVERSE_FORMAT, phase)
        }
    }

    private fun <T> track(prefix: String, block: (MediaExtractor, MediaFormat) -> T): T {
        val source = MediaExtractor()
        try {
            source.setDataSource(context, Uri.parse(media.source.value), null)
            val index = (0 until source.trackCount).single {
                source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true
            }
            source.selectTrack(index)
            return block(source, source.getTrackFormat(index))
        } finally { source.release() }
    }

    /** Try compatible platform codecs in device order. Do not retry partially written streams. */
    private fun codec(format: MediaFormat, encode: Boolean, block: (MediaCodec) -> Unit) {
        val type = requireNotNull(format.getString(MediaFormat.KEY_MIME))
        val video = type.startsWith("video/")
        if (video) format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        for (info in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
            if (info.isEncoder != encode || type !in info.supportedTypes) continue
            cancel()
            val instance = try { MediaCodec.createByCodecName(info.name) } catch (_: Exception) { continue }
            try {
                try {
                    instance.configure(format, null, null, if (encode) MediaCodec.CONFIGURE_FLAG_ENCODE else 0)
                    instance.start()
                } catch (_: Exception) { continue }
                block(instance)
                return
            } finally { instance.release() }
        }
        throw MediaFailure(Problem.REVERSE_FORMAT, phase)
    }

    /** Input returns false at EOS; output can stop a partial decoder pass once all requested
     * pictures have arrived. Encoder passes always drain through EOS. Bound a stalled codec. */
    private fun MediaCodec.pump(input: (Int) -> Boolean, eosUs: Long = duration,
                                output: (Int, MediaCodec.BufferInfo) -> Boolean) {
        val info = MediaCodec.BufferInfo()
        var sentEnd = false
        var last = SystemClock.elapsedRealtime()
        while (true) {
            cancel()
            val slot = if (sentEnd) -1 else dequeueInputBuffer(0)
            if (slot >= 0) {
                if (!input(slot)) {
                    queueInputBuffer(slot, 0, 0, eosUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    sentEnd = true
                }
                last = SystemClock.elapsedRealtime()
            }
            val index = dequeueOutputBuffer(info, if (slot < 0) 5000L else 0L)
            if (index >= 0) {
                val ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                try {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && output(index, info)) return
                } finally { releaseOutputBuffer(index, false) }
                if (ended) return
                last = SystemClock.elapsedRealtime()
            } else if (SystemClock.elapsedRealtime() - last > 15_000) throw MediaFailure(Problem.REVERSE_FORMAT, "stall")
        }
    }

    private fun MediaExtractor.isSync() = sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0

    private fun MediaCodec.decode(source: MediaExtractor, endUs: Long, video: Boolean,
                                  output: (Int, MediaCodec.BufferInfo) -> Boolean) {
        var packets = 0
        pump({ slot ->
            val t = source.sampleTime
            if (source.sampleTrackIndex < 0 || (t >= endUs && (!video || source.isSync()))) false else {
                require(++packets <= 6000 && source.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0)
                val bytes = source.readSampleData(requireNotNull(getInputBuffer(slot)), 0)
                require(bytes > 0)
                queueInputBuffer(slot, 0, bytes, t, 0)
                source.advance()
                true
            }
        }, eosUs = endUs, output = output)
    }

    private fun MediaCodec.bytes(index: Int, info: MediaCodec.BufferInfo) = requireNotNull(getOutputBuffer(index)).apply {
        limit(info.offset + info.size)
        position(info.offset)
    }

    private class Sound(val format: MediaFormat, val packets: List<ByteArray>, val rate: Int) {
        private var next = 0
        fun writeThrough(mux: MediaMuxer, index: Int, timeUs: Long) {
            while (next < packets.size) {
                val pts = next * 1024_000_000L / rate
                if (pts > timeUs) break
                val packet = packets[next++]
                mux.writeSampleData(index, ByteBuffer.wrap(packet), MediaCodec.BufferInfo().apply {
                    set(0, packet.size, pts, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                })
            }
        }
    }

    /** Decode to absolute PCM positions, then feed whole sample frames backwards. Only the bounded
     * compressed AAC packets survive into the video pass, so the same scratch file can be reused. */
    private fun sound(scratch: RandomAccessFile): Sound = track("audio/") { source, format ->
        phase = "pcm"
        progress(TaskStep.REVERSE_AUDIO, null)
        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val pcm = ReverseAudio(scratch, rate, channels, range.startUs, range.endUs)
        source.seekTo((range.startUs - 250_000).coerceAtLeast(0), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        // An audio track can begin after the entire selected video interval. Its section is silence.
        require(source.sampleTrackIndex >= 0)
        if (source.sampleTime < range.endUs) {
            var decoded = false
            // We place and trim by extractor timestamps, including after seeking into a file.
            // Applying whole-file gapless trimming to this partial decode shifts the samples
            // and can discard the whole buffer on a cut shorter than one AAC packet.
            for (key in listOf(MediaFormat.KEY_ENCODER_DELAY, MediaFormat.KEY_ENCODER_PADDING)) {
                if (format.containsKey(key)) format.setInteger(key, 0)
            }
            codec(format, false) { decoder ->
                decoder.decode(source, range.endUs, false) { index, info ->
                    val actual = decoder.getOutputFormat(index)
                    require(actual.getInteger(MediaFormat.KEY_SAMPLE_RATE) == rate && actual.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == channels)
                    require(!actual.containsKey(MediaFormat.KEY_PCM_ENCODING) ||
                        actual.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
                    pcm.write(info.presentationTimeUs, decoder.bytes(index, info))
                    decoded = true
                    false
                }
            }
            require(decoded)
        }
        phase = "aac"
        val target = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, minOf(96_000, rate * 2) * channels)
        }
        val packets = ArrayList<ByteArray>()
        var bytes = 0
        lateinit var actual: MediaFormat
        codec(target, true) { encoder ->
            val input = ReverseAacInput(pcm, encoder.name == "c2.android.aac.encoder")
            var emitted = 0
            phase = "aac-input"
            encoder.pump({ index ->
                val t = input.timeUs
                val n = input.read(requireNotNull(encoder.getInputBuffer(index)))
                if (n > 0) encoder.queueInputBuffer(index, 0, n, t, 0)
                n > 0
            }, input.endUs) { index, info ->
                if (input.keep(emitted++, info.presentationTimeUs) && packets.size < input.packets) {
                    require(info.size <= 2 * 1024 * 1024 - bytes)
                    packets.add(ByteArray(info.size).also { encoder.bytes(index, info).get(it) })
                    bytes += info.size
                }
                false
            }
            phase = "aac-output"
            require(packets.size == input.packets && pcm.emitted == pcm.total)
            actual = encoder.outputFormat
        }
        Sound(actual, packets, rate)
    }

    private fun Image.transfer(frame: ByteArray, unpack: Boolean) {
        val crop = cropRect
        require(format == ImageFormat.YUV_420_888 && crop.width() == media.width &&
            crop.height() == media.height && crop.left % 2 == 0 && crop.top % 2 == 0)
        val channels = planes
        require(channels.size == 3)
        var at = 0
        for ((index, plane) in channels.withIndex()) {
            val div = if (index == 0) 1 else 2
            transferPlane(plane.buffer, plane.rowStride, plane.pixelStride, crop.left / div, crop.top / div,
                crop.width() / div, crop.height() / div, frame, at, unpack)
            at += crop.width() * crop.height() / (div * div)
        }
    }

    private fun picture(source: MediaExtractor, original: MediaFormat, order: ReverseOrder, scratch: RandomAccessFile,
                        mux: MediaMuxer, audio: Sound?, soundTrack: Int?) {
        // Rotation is metadata. Transferring raw YUV must not apply the rotation a second time.
        original.setInteger(MediaFormat.KEY_ROTATION, 0)
        val fps = (order.count * 1_000_000.0 / duration).roundToInt().coerceIn(1, 60)
        val target = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, (width * height * fps / 3).coerceIn(1_000_000, 32_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            for (key in listOf(MediaFormat.KEY_COLOR_RANGE, MediaFormat.KEY_COLOR_STANDARD, MediaFormat.KEY_COLOR_TRANSFER)) {
                if (original.containsKey(key) && original.getInteger(key) > 0) setInteger(key, original.getInteger(key))
            }
        }
        val frame = ByteArray(order.frameBytes)
        var videoTrack = -1
        var written = 0
        var last = -1L
        phase = "decoder"
        codec(original, false) { decoder ->
            val frames = sequence {
                for (window in order.windows()) {
                    phase = "window"
                    room()
                    if (window.last != order.count - 1) decoder.flush()
                    source.seekTo(order.times[window.first], MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    val seen = BooleanArray(window.count())
                    var found = 0
                    decoder.decode(source, order.times[window.last] + 1, true) { index, info ->
                        val position = order.times.binarySearch(info.presentationTimeUs)
                        if (position in window) {
                            val slot = position - window.first
                            require(!seen[slot])
                            phase = "yuv-out"
                            requireNotNull(decoder.getOutputImage(index)).transfer(frame, false)
                            scratch.seek(slot.toLong() * order.frameBytes)
                            scratch.write(frame)
                            seen[slot] = true
                            found++
                            phase = "window"
                        }
                        found == seen.size
                    }
                    require(found == seen.size)
                    for (index in window.reversed()) {
                        scratch.seek((index - window.first).toLong() * order.frameBytes)
                        scratch.readFully(frame)
                        yield(order.ptsUs(index))
                    }
                }
            }.iterator()
            phase = "encoder"
            codec(target, true) { encoder ->
                encoder.pump({ index ->
                    if (!frames.hasNext()) false else {
                        val pts = frames.next()
                        phase = "yuv-in"
                        requireNotNull(encoder.getInputImage(index)).transfer(frame, true)
                        encoder.queueInputBuffer(index, 0, order.frameBytes, pts, 0)
                        phase = "avc"
                        true
                    }
                }) { index, info ->
                    phase = "mux"
                    if (videoTrack < 0) {
                        videoTrack = mux.addTrack(encoder.outputFormat)
                        mux.start()
                    }
                    require(written < order.count)
                    val pts = order.ptsUs(order.count - 1 - written)
                    require(pts > last && abs(info.presentationTimeUs - pts) <= 1000)
                    if (audio != null) audio.writeThrough(mux, requireNotNull(soundTrack), pts)
                    info.presentationTimeUs = pts
                    info.flags = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME
                    mux.writeSampleData(videoTrack, encoder.bytes(index, info), info)
                    last = pts
                    written++
                    if (written % 8 == 0 || written == order.count) {
                        room()
                        progress(TaskStep.REVERSE_VIDEO, written.toFloat() / order.count)
                    }
                    false
                }
            }
        }
        require(written == order.count)
        if (audio != null) audio.writeThrough(mux, requireNotNull(soundTrack), duration)
        // Explicit empty EOS samples set the last frame's duration, including on variable-rate cuts.
        for (track in listOfNotNull(videoTrack, soundTrack)) mux.writeSampleData(track, ByteBuffer.allocateDirect(1),
            MediaCodec.BufferInfo().apply { set(0, 0, duration, MediaCodec.BUFFER_FLAG_END_OF_STREAM) })
    }
}
