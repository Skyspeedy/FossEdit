// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.nio.ByteBuffer

/** Pack or unpack one cropped YUV plane without touching padding or the neighbouring chroma channel.
 * Android only guarantees bytes through the last sample of the last row, not a complete final stride. */
internal fun transferPlane(buffer: ByteBuffer, rowStride: Int, pixelStride: Int, x: Int, y: Int,
                           width: Int, height: Int, packed: ByteArray, at: Int, unpack: Boolean) {
    require(x >= 0 && y >= 0 && width > 0 && height > 0 && pixelStride in 1..2)
    require(at >= 0 && at + width.toLong() * height <= packed.size)
    val rowEnd = (x.toLong() + width - 1) * pixelStride + 1
    require(rowEnd <= rowStride && (y.toLong() + height - 1) * rowStride + rowEnd <= buffer.remaining())
    val view = buffer.duplicate()
    var pos = view.position() + y * rowStride + x * pixelStride
    var target = at
    repeat(height) {
        if (pixelStride == 1) {
            view.position(pos)
            if (unpack) view.put(packed, target, width) else view.get(packed, target, width)
        } else {
            if (unpack) for (i in 0 until width) view.put(pos + 2 * i, packed[target + i])
            else for (i in 0 until width) packed[target + i] = view.get(pos + 2 * i)
        }
        pos += rowStride
        target += width
    }
}
