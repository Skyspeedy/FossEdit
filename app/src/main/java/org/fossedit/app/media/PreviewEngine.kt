// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import org.fossedit.app.domain.DeviceProbe
import org.fossedit.app.domain.PreviewQuality
import org.fossedit.app.domain.ProxyMap
import org.fossedit.app.domain.Timeline

/** A first-frame test uses the actual loaded video and real player startup latency. */
class PreviewEngine(private val context: Context) {
    fun probe(video: Format?, latency: Long): DeviceProbe {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
        val decoder = runCatching {
            val mime = video?.sampleMimeType ?: return@runCatching null
            val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val name = codecs.findDecoderForFormat(MediaFormat.createVideoFormat(mime, video.width, video.height))
            codecs.codecInfos.firstOrNull { it.name == name }
        }.getOrNull()
        val hardware = if (Build.VERSION.SDK_INT >= 29) decoder?.isHardwareAccelerated else null
        return DeviceProbe(memory.totalMem shr 20, memory.availMem shr 20, memory.lowMemory,
            context.cacheDir.usableSpace shr 20, decoder != null, hardware, latency, hot())
    }

    fun hot(): Boolean = Build.VERSION.SDK_INT >= 29 && runCatching {
        val power = context.getSystemService(PowerManager::class.java)
        power != null && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
    }.getOrDefault(false)

    @OptIn(UnstableApi::class)
    fun effects(quality: PreviewQuality, timeline: Timeline, proxies: ProxyMap): List<Effect> = buildList {
        if (quality.rate > 0) add(FrameDropEffect.createDefaultFrameDropEffect(quality.rate.toFloat()))
        if (quality.side > 0) {
            // Never enlarge a smaller original, including after a portrait/landscape cut.
            val shortest = timeline.spans.minOf {
                val size = proxies[it.media.source]?.size
                minOf(size?.width ?: it.media.width, size?.height ?: it.media.height)
            }
            add(Presentation.createForShortSide(minOf(quality.side, shortest)))
        }
    }
}
