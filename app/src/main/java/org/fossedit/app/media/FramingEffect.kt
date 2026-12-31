// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import org.fossedit.app.domain.Dimensions
import org.fossedit.app.domain.DipClock
import org.fossedit.app.domain.FrameLayout
import org.fossedit.app.domain.Speed

/** Same SDR pass in the player and exporter. No readback or per-frame bitmap allocation. */
@OptIn(UnstableApi::class)
internal class FramingEffect(private val layout: FrameLayout, private val size: Dimensions,
                            private val dip: DipClock? = null) : GlEffect {
    fun forPlayer(offsetUs: Long, positionInWindowUs: Long, adjustmentUs: Long, speed: Speed) =
        if (dip == null) this else FramingEffect(layout, size, dip.forPlayer(offsetUs, positionInWindowUs, adjustmentUs, speed))

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram {
        if (useHdr) throw VideoFrameProcessingException("SDR framing only")
        return try { FrameProgram(layout, size, dip) }
        catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
    }
}

@OptIn(UnstableApi::class)
private class FrameProgram(layout: FrameLayout, private val output: Dimensions, private val dip: DipClock?) :
    BaseGlShaderProgram(false, 1) {
    private val shader = GlProgram("""
        attribute vec2 position;
        attribute vec2 sampleAt;
        varying highp vec2 uv;
        void main() {
            gl_Position = vec4(position, 0.0, 1.0);
            uv = sampleAt;
        }
    """.trimIndent(), """
        precision mediump float;
        uniform sampler2D picture;
        varying highp vec2 uv;
        uniform float gain;
        uniform float bias;
        void main() { gl_FragColor = vec4(texture2D(picture, uv).rgb * gain + vec3(bias), 1.0); }
    """.trimIndent())
    private val red = (layout.background.rgb shr 16) / 255f
    private val green = (layout.background.rgb shr 8 and 255) / 255f
    private val blue = (layout.background.rgb and 255) / 255f

    init {
        val x = layout.x
        val y = layout.y
        shader.setBufferAttribute("position", floatArrayOf(-x, -y, x, -y, -x, y, x, y), 2)
        // Our edge labels start at the top left. GL textures start at the bottom left.
        val uv = FloatArray(8)
        for (i in 0..3) {
            val (u, v) = layout.edit.corner(i % 2, 1 - i / 2)
            uv[i * 2] = u
            uv[i * 2 + 1] = 1f - v
        }
        shader.setBufferAttribute("sampleAt", uv, 2)
    }

    override fun configure(inputWidth: Int, inputHeight: Int) = Size(output.width, output.height)

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            val opacity = dip?.opacity(presentationTimeUs) ?: 0f
            val gain = 1f - kotlin.math.abs(opacity)
            val bias = maxOf(0f, opacity)
            GLES20.glClearColor(red * gain + bias, green * gain + bias, blue * gain + bias, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            shader.use()
            shader.setSamplerTexIdUniform("picture", inputTexId, 0)
            shader.setFloatUniform("gain", gain)
            shader.setFloatUniform("bias", bias)
            shader.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e, presentationTimeUs) }
    }

    override fun release() {
        try { shader.delete() }
        catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
        finally { super.release() }
    }
}
