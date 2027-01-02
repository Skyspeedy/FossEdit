// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import org.fossedit.app.domain.SoundEffectSynth

/** Owns a single short in-memory preview and transient audio focus. No files are saved. */
internal class SoundEffectPreview(context: Context) {
    private val manager = requireNotNull(context.getSystemService(AudioManager::class.java))
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setSampleRate(SoundEffectSynth.SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
    private var active: AudioTrack? = null
    private var focus: AudioFocusRequest? = null
    private var generation = 0L

    /** PCM generation runs off the UI thread. The static platform buffer is at most 90 KB. */
    @Synchronized
    fun play(samples: ShortArray): Long {
        require(samples.isNotEmpty() && samples.size <= 45_000)
        stop()
        val token = generation
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes).setOnAudioFocusChangeListener { change ->
                if (change != AudioManager.AUDIOFOCUS_GAIN) stop(token)
            }.build()
        if (manager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            throw IllegalStateException("Audio preview focus was denied")
        }
        focus = request
        try {
            val track = AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * Short.SIZE_BYTES).build()
            active = track
            if (track.state != AudioTrack.STATE_INITIALIZED ||
                track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING) != samples.size) {
                throw IllegalStateException("Audio preview buffer was rejected")
            }
            track.play()
            return token
        } catch (failure: RuntimeException) {
            stop(token)
            throw failure
        }
    }

    /** A cancelled earlier preview cannot release a newer track. */
    @Synchronized
    fun stop(token: Long? = null) {
        if (token != null && token != generation) return
        generation++
        val track = active
        active = null
        if (track != null) {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.release() }
        }
        val request = focus
        focus = null
        if (request != null) runCatching { manager.abandonAudioFocusRequest(request) }
    }
}
