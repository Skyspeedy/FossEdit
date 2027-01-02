// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import org.fossedit.app.domain.SoundEffect
import org.fossedit.app.domain.SoundEffectSynth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundEffectsTest {
    @Test fun everyOfflinePreviewHasItsDeclaredLengthAndSafePeak() {
        assertEquals(11, SoundEffect.entries.size)
        for (effect in SoundEffect.entries) {
            val samples = SoundEffectSynth.render(effect)
            assertEquals(effect.name, effect.durationMs * SoundEffectSynth.SAMPLE_RATE / 1000, samples.size)
            val peak = samples.maxOf { kotlin.math.abs(it.toInt()) }
            assertTrue("${effect.name} should contain sound", peak > 0)
            assertTrue("${effect.name} peak $peak", peak <= 18_022)
        }
    }

    @Test fun previewsStartQuietlyAndHaveShortReleaseRamps() {
        for (effect in SoundEffect.entries) {
            val samples = SoundEffectSynth.render(effect)
            assertEquals(effect.name, 0, samples.first().toInt())
            assertTrue(effect.name, kotlin.math.abs(samples.last().toInt()) < 50)
            assertTrue(effect.name, samples.any { it > 100 } && samples.any { it < -100 })
        }
    }

    @Test fun eachEffectProducesItsOwnSampleSequence() {
        val sequences = SoundEffect.entries.map { SoundEffectSynth.render(it).contentHashCode() }
        assertEquals(sequences.size, sequences.toSet().size)
    }

    @Test fun generatedPreviewsAreDeterministicAndBoundedInMemory() {
        for (effect in SoundEffect.entries) {
            val first = SoundEffectSynth.render(effect)
            val second = SoundEffectSynth.render(effect)
            assertTrue(first.contentEquals(second))
            assertTrue(first.size * Short.SIZE_BYTES <= 90_000)
        }
    }
}
