// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Offline, deterministic tones. No recordings or third-party sound assets are bundled. */
enum class SoundEffect(val durationMs: Int) {
    CENSOR_BEEP(600), WHOOSH(650), POP(150), CLICK(45), DING(800), BUZZER(500),
    RECORD_SCRATCH(700), DRUM_ROLL(900), BOOM(750), APPLAUSE(900), LAUGH(900),
}

object SoundEffectSynth {
    const val SAMPLE_RATE = 48_000
    private const val PEAK = 0.55

    /** Mono signed PCM16 with bounded duration and peak, suitable for short preview buffers. */
    fun render(effect: SoundEffect): ShortArray {
        val count = effect.durationMs * (SAMPLE_RATE / 1000)
        val result = ShortArray(count)
        var random = 0x3456789
        var lowPass = 0.0
        for (index in result.indices) {
            val time = index.toDouble() / SAMPLE_RATE
            val length = effect.durationMs / 1000.0
            val progress = time / length
            random = random * 1_664_525 + 1_013_904_223
            val noise = ((random ushr 8) / 8_388_607.5 - 1.0)
            val value = when (effect) {
                SoundEffect.CENSOR_BEEP -> sin(2 * PI * 1_000 * time) * edge(time, length, .008, .045)
                SoundEffect.WHOOSH -> {
                    lowPass += .18 * (noise - lowPass)
                    lowPass * sin(PI * progress).coerceAtLeast(0.0)
                }
                SoundEffect.POP -> {
                    val envelope = exp(-24 * time)
                    sin(2 * PI * (185 * time - 92 * time * time / length)) * envelope + noise * envelope * .16
                }
                SoundEffect.CLICK -> noise * exp(-105 * time)
                SoundEffect.DING -> (sin(2 * PI * 880 * time) * .60 + sin(2 * PI * 1_320 * time) * .28 +
                    sin(2 * PI * 1_760 * time) * .12) * exp(-4.5 * time)
                SoundEffect.BUZZER -> {
                    val phase = (time * 145) % 1.0
                    (if (phase < .5) 1.0 else -1.0) * edge(time, length, .015, .07)
                }
                SoundEffect.RECORD_SCRATCH -> {
                    lowPass += .42 * (noise - lowPass)
                    val sweep = sin(2 * PI * (760 * time - 490 * time * time / length))
                    (sweep * .38 + (noise - lowPass) * .55) * sin(PI * progress).coerceAtLeast(0.0)
                }
                SoundEffect.DRUM_ROLL -> {
                    val pulse = if ((time * 12) % 1.0 < .58) 1.0 else .28
                    val decay = .85 - .45 * progress
                    (noise * .75 + sin(2 * PI * 82 * time) * .20) * pulse * decay
                }
                SoundEffect.BOOM -> {
                    val decay = exp(-5.4 * time)
                    sin(2 * PI * (76 * time - 26 * time * time / length)) * decay + noise * decay * .19
                }
                SoundEffect.APPLAUSE -> {
                    lowPass += .33 * (noise - lowPass)
                    val flutter = .58 + .42 * sin(2 * PI * (7.0 + (random ushr 27)) * time).let { abs(it) }
                    lowPass * flutter * (.72 + .28 * sin(PI * progress).coerceAtLeast(0.0))
                }
                SoundEffect.LAUGH -> {
                    val phase = (time % .19) / .19
                    val pulse = (1.0 - abs(phase - .48) / .48).coerceAtLeast(0.0)
                    val pitch = 270 + 140 * sin(PI * phase)
                    (sin(2 * PI * pitch * time) * .72 + sin(2 * PI * pitch * 2 * time) * .28) * pulse
                }
            }
            result[index] = (value.coerceIn(-1.0, 1.0) * edge(time, length, .002, .008) * PEAK * Short.MAX_VALUE).roundToInt().toShort()
        }
        return result
    }

    private fun edge(time: Double, length: Double, attack: Double, release: Double) =
        min(1.0, min(time / attack, (length - time) / release)).coerceIn(0.0, 1.0)
}
