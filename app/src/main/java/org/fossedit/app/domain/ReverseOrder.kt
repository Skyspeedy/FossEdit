// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.File
import org.fossedit.app.model.VideoInfo

/** Framing and speed are applied *after* reversal. Never share a cut across different sources or trims. */
internal data class ReverseRange(val media: VideoInfo, val fromMs: Long, val untilMs: Long) {
    val startUs = fromMs * 1000
    val endUs = untilMs * 1000
    val durationUs = endUs - startUs

    init { require(Span(media, fromMs, untilMs).canReverse()) }

    fun key(hash: String) = streamDigest("reverse2:$hash:$fromMs:$untilMs".byteInputStream(), {})
}

internal fun Span.reverseRange() = ReverseRange(media, fromMs, untilMs).also { require(reversed) }
internal val Timeline.reverseRanges get() = spans.filter { it.reversed }.map { it.reverseRange() }.distinct()
internal data class ReverseInput(val file: File, val key: String)
internal typealias ReverseInputs = Map<ReverseRange, ReverseInput>

/** Seekable presentation index for one trimmed source interval. Keep the interval of each
 * displayed frame, including the last partial frame, when emitting frames in reverse order. */
internal class ReverseOrder(width: Int, height: Int, val startUs: Long, val endUs: Long, samples: Sequence<Long>) {
    val frameBytes: Int
    val capacity: Int
    val times: LongArray
    val count get() = times.size

    init {
        require(startUs >= 0 && endUs > startUs && endUs - startUs <= Span.MAX_REVERSE_MS * 1000)
        require(width >= 16 && height >= 16 && width % 2 == 0 && height % 2 == 0 && width.toLong() * height <= MAX_STILL_PIXELS)
        frameBytes = width * height * 3 / 2
        capacity = WINDOW_BYTES / frameBytes
        // Bound both decode-order scanning and the presentation index on pathological timestamps.
        val pts = ArrayList<Long>()
        for ((index, us) in samples.withIndex()) {
            require(index < 6_000)
            if (us < startUs || us >= endUs) continue
            require(pts.size < 1_800)
            pts.add(us)
        }
        times = pts.sorted().toLongArray()
        require(times.isNotEmpty() && (1 until count).all { times[it] > times[it - 1] })
    }

    /** Output timestamps increase as source indices decrease. Extend the first in-cut picture
     * back to the trim point rather than exposing a sample from before it. */
    fun ptsUs(index: Int): Long {
        require(index in times.indices)
        return if (index == count - 1) 0 else endUs - times[index + 1]
    }

    fun windows() = sequence {
        var end = count
        while (end > 0) {
            val first = (end - capacity).coerceAtLeast(0)
            yield(first until end)
            end = first
        }
    }

    companion object { const val WINDOW_BYTES = 32 * 1024 * 1024 }
}

/** PCM frames are interleaved; swap complete frames so left/right and byte order stay intact. */
internal fun reversePcm(bytes: ByteArray, size: Int, stride: Int) {
    require(stride == 2 || stride == 4)
    require(size in 0..bytes.size && size % stride == 0)
    var left = 0
    var right = size - stride
    while (left < right) {
        for (byte in 0 until stride) {
            val saved = bytes[left + byte]
            bytes[left + byte] = bytes[right + byte]
            bytes[right + byte] = saved
        }
        left += stride
        right -= stride
    }
}
