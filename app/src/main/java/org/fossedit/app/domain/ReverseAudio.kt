// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.RandomAccessFile
import java.nio.ByteBuffer
import kotlin.math.roundToLong

/** File positions are whole PCM sample frames on the source clock. The new file is zero-filled
 * for gaps, never compacted across a missing packet. Round timestamps relative to the cut. */
internal class ReverseAudio(private val file: RandomAccessFile, val rate: Int, val channels: Int,
                            val startUs: Long, val endUs: Long) {
    val stride = channels * 2
    private val buffer = ByteArray(16 * 1024)
    private fun frames(us: Long) = (us * (rate / 1_000_000.0)).roundToLong()
    val total: Long
    var emitted = 0L
        private set
    val timeUs get() = emitted * 1_000_000 / rate

    init {
        require(startUs >= 0 && endUs > startUs && endUs - startUs <= Span.MAX_REVERSE_MS * 1000)
        require(rate in 8000..48000 && channels in 1..2)
        total = frames(endUs - startUs)
        require(total > 0 && file.length() == 0L)
        file.setLength(total * stride)
    }

    fun write(timeUs: Long, input: ByteBuffer) {
        require(input.remaining() % stride == 0 && emitted == 0L)
        if (timeUs >= endUs || timeUs < -1_000_000) return
        val start = frames(timeUs - startUs)
        val stop = minOf(total, start + input.remaining() / stride)
        val first = maxOf(0L, start)
        if (stop <= first) return
        input.position(input.position() + ((first - start) * stride).toInt())
        file.seek(first * stride)
        var left = (stop - first).toInt() * stride
        while (left > 0) {
            val count = minOf(buffer.size, left)
            input.get(buffer, 0, count)
            file.write(buffer, 0, count)
            left -= count
        }
    }

    /** Read from the end one encoder input at a time. Never split an interleaved sample frame. */
    fun read(output: ByteBuffer): Int {
        val count = minOf(total - emitted, 1024L, (output.remaining() / stride).toLong())
        require(count > 0 || emitted == total)
        if (count == 0L) return 0
        val size = count.toInt() * stride
        file.seek((total - emitted - count) * stride)
        file.readFully(buffer, 0, size)
        reversePcm(buffer, size, stride)
        output.put(buffer, 0, size)
        emitted += count
        return size
    }
}

/** Feed complete AAC-LC blocks even if the codec drops an incomplete last block at EOS.
 * Queue two more silent blocks to drain the delayed signal. Android C2 returned two priming
 * packets starting at zero in the round-trip probe; keep only the actual cut's packet count. */
internal class ReverseAacInput(private val pcm: ReverseAudio, private val androidC2: Boolean) {
    private val blockBytes = 1024 * pcm.stride
    private val silence = ByteArray(blockBytes)
    val packets = ((pcm.total + 1023) / 1024).toInt()
    private var queued = 0
    val timeUs get() = queued * 1_024_000_000L / pcm.rate
    val endUs = (packets + 2) * 1_024_000_000L / pcm.rate

    fun read(output: ByteBuffer): Int {
        if (queued == packets + 2) return 0
        require(output.remaining() >= blockBytes)
        val block = output.slice().apply { limit(blockBytes) }
        pcm.read(block)
        block.put(silence, 0, block.remaining())
        queued++
        return blockBytes
    }

    // Other codecs can explicitly signal priming with negative presentation timestamps.
    fun keep(index: Int, ptsUs: Long) = if (androidC2) index >= 2 else ptsUs >= -512_000_000L / pcm.rate
}
