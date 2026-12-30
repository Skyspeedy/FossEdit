// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.roundToInt

/** Percentages are removed from the displayed source edges, before any editor rotation. */
data class Framing(val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0,
                   val turns: Int = 0, val fill: Boolean = false) {
    init {
        require(left in 0..90 && right in 0..(90 - left))
        require(top in 0..90 && bottom in 0..(90 - top))
        require(turns in 0..3)
    }

    fun cropped(source: Dimensions): Dimensions {
        fun keep(size: Int, removed: Int): Int = if (removed == 0) size else
            ((size * ((100 - removed) / 200.0)).roundToInt() * 2).coerceIn(minOf(2, size), size)
        val width = keep(source.width, left + right)
        val height = keep(source.height, top + bottom)
        return if (turns % 2 == 0) Dimensions(width, height) else Dimensions(height, width)
    }

    /** Source locations for the four corners of the rotated picture, in top-left coordinates. */
    fun corner(x: Int, y: Int): Pair<Float, Float> {
        val (u, v) = when (turns) {
            1 -> y to 1 - x
            2 -> 1 - x to 1 - y
            3 -> 1 - y to x
            else -> x to y
        }
        return (if (u == 0) left else 100 - right) / 100f to (if (v == 0) top else 100 - bottom) / 100f
    }
}

enum class Aspect(val w: Int, val h: Int) {
    AUTO(0, 0), WIDE(16, 9), TALL(9, 16), SQUARE(1, 1), CLASSIC(4, 3), PORTRAIT(4, 5);

    fun size(first: Span): Dimensions {
        val source = first.media.dimensions()
        if (this == AUTO) return first.framing.cropped(source)
        // Fit either orientation within the source's short and long edges, rounding to even pixels.
        val scale = minOf(source.shortSide.toDouble() / minOf(w, h), maxOf(source.width, source.height).toDouble() / maxOf(w, h))
        fun even(side: Int) = (side * scale / 2).roundToInt().coerceIn(1, Int.MAX_VALUE / 2) * 2
        return Dimensions(even(w), even(h))
    }
}

enum class Backdrop(val rgb: Int) { BLACK(0x000000), WHITE(0xffffff), BLUE(0x0000ff), CYAN(0x00ffff), YELLOW(0xffff00) }

data class CanvasStyle(val aspect: Aspect = Aspect.AUTO, val background: Backdrop = Backdrop.BLACK)

data class CanvasChange(val before: CanvasStyle, val after: CanvasStyle) {
    init { require(before != after) }
    fun apply(current: CanvasStyle, forward: Boolean): CanvasStyle {
        require(current == if (forward) before else after)
        return if (forward) after else before
    }
}

/** Half-extents in normalized device space. A fill can extend past the viewport. */
class FrameLayout(source: Dimensions, val edit: Framing, canvas: Dimensions, val background: Backdrop) {
    private val width = source.width * ((100 - edit.left - edit.right) / 100.0)
    private val height = source.height * ((100 - edit.top - edit.bottom) / 100.0)
    private val relative = (if (edit.turns % 2 == 0) width / height else height / width) * canvas.height / canvas.width
    val x = (if (edit.fill) maxOf(1.0, relative) else minOf(1.0, relative)).toFloat()
    val y = (if (edit.fill) maxOf(1.0, 1 / relative) else minOf(1.0, 1 / relative)).toFloat()
}

internal fun DataOutputStream.writeFraming(value: Framing) = with(value) {
    writeByte(left); writeByte(top); writeByte(right); writeByte(bottom); writeByte(turns); writeBoolean(fill)
}

internal fun DataInputStream.readFraming() = Framing(readUnsignedByte(), readUnsignedByte(), readUnsignedByte(),
    readUnsignedByte(), readUnsignedByte(), readUnsignedByte().also { require(it <= 1) } == 1)

internal fun DataOutputStream.writeStyle(style: CanvasStyle) {
    writeUTF(style.aspect.name); writeUTF(style.background.name)
}

internal fun DataInputStream.readStyle() = CanvasStyle(Aspect.valueOf(readUTF()), Backdrop.valueOf(readUTF()))

internal fun DataOutputStream.writeStyleChange(change: CanvasChange?) {
    writeBoolean(change != null)
    if (change != null) { writeStyle(change.before); writeStyle(change.after) }
}

internal fun DataInputStream.readStyleChange() = when (readUnsignedByte()) {
    0 -> null
    1 -> CanvasChange(readStyle(), readStyle())
    else -> throw IllegalArgumentException("Invalid canvas change")
}
