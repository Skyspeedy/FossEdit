// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.EditingCache
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.ProxyCache
import org.fossedit.app.domain.ProxyMap
import org.fossedit.app.domain.ProxySize
import org.fossedit.app.domain.ProxyVideo
import org.fossedit.app.domain.TaskControl
import org.fossedit.app.domain.Timeline
import org.fossedit.app.domain.proxyInputs
import org.fossedit.app.domain.proxyKey
import org.fossedit.app.domain.streamDigest
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.TaskStep
import org.fossedit.app.model.VideoInfo

internal fun editingCache(context: Context) = EditingCache(previewCache(context),
    ProxyCache(File(context.cacheDir, "editing-proxies")), reverseCache(context))

/** All file work on IO, one encoder at a time. Publication here only makes a disposable cache hit. */
@OptIn(UnstableApi::class)
class ProxyBuilder(context: Context, private val encoder: Mp4Exporter) {
    private val resolver = context.contentResolver
    private val inspector = VideoInspector(context)
    private val cache = editingCache(context).proxies

    private fun modified(info: VideoInfo): Long? = runCatching {
        resolver.query(Uri.parse(info.source.value), arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
            null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0).takeIf { it > 0 } else null
        }
    }.getOrNull()

    fun usable(active: ProxyMap): Boolean = active.values.all {
        it.file.isFile && it.file.length() == it.length && it.modified == modified(it.original)
    }

    /** Recheck bytes before exporting, even when a provider has no reliable modification time. */
    suspend fun matchesOriginals(active: ProxyMap, progress: (TaskProgress) -> Unit): Boolean {
        if (!usable(active)) return false
        val job = currentCoroutineContext()
        for ((index, video) in active.values.withIndex()) {
            job.ensureActive()
            val original = video.original
            val expected = video.file.name.removePrefix("v1-").substringBefore('-')
            val actual = try {
                val stream = resolver.openInputStream(Uri.parse(original.source.value)) ?: return false
                stream.use { streamDigest(it, { job.ensureActive() }) { bytes ->
                    progress(TaskProgress(TaskStep.CHECKING_LINKS, ExportPolicy.progress(bytes, original.sizeBytes),
                        item = index + 1, items = active.size))
                } }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { return false }
            if (video.settings.proxyKey(actual) != expected) return false
        }
        return true
    }

    suspend fun build(timeline: Timeline, settings: OutputSettings, control: TaskControl, progress: (TaskProgress) -> Unit): ProxyMap {
        val job = currentCoroutineContext()
        val cancel = { job.ensureActive(); control.checkCancelled() }
        val catalog = inspector.outputCatalog(timeline, proxy = true)
        if (!catalog.supported(settings, proxy = true)) throw MediaFailure(Problem.OUTPUT_SETTINGS)
        val side = requireNotNull(settings.side)
        val inputs = timeline.proxyInputs(side)
        if (inputs.isEmpty()) throw MediaFailure(Problem.PROXY_BUILD)
        val results = mutableMapOf<LocalContentUri, ProxyVideo>()
        val keep = mutableSetOf<File>()
        try {
            for ((index, info) in inputs.withIndex()) {
                cancel()
                val size = requireNotNull(ProxySize.forVideo(info, side))
                fun report(step: TaskStep, fraction: Float? = null) =
                    progress(TaskProgress(step, fraction, item = index + 1, items = inputs.size))
                fun fingerprint(): String {
                    report(TaskStep.PROXY_SCAN)
                    val stream = resolver.openInputStream(Uri.parse(info.source.value)) ?: throw IOException()
                    val digest = stream.use { streamDigest(it, cancel) { bytes ->
                        report(TaskStep.PROXY_SCAN, ExportPolicy.progress(bytes, info.sizeBytes))
                    } }
                    return settings.proxyKey(digest)
                }
                val stamp = modified(info)
                val key = fingerprint()
                report(TaskStep.PROXY_CHECK)
                val cached = cache.find(key, cancel)
                val file = if (cached != null) {
                    inspector.checkProxy(cached, info, size)
                    cached
                } else {
                    val pending = cache.begin(keep)
                    try {
                        val result = encoder.encode(MediaPlan.proxy(info, size, settings.rate), pending, control, { update ->
                            report(if (update.step == TaskStep.RETRY_ENCODER) TaskStep.PROXY_RETRY else TaskStep.PROXY_BUILD,
                                update.fraction)
                        }, settings, catalog.proxyCandidates(settings, info, size)) { cache.ensureRoom(keep, pending) }
                        cancel()
                        report(TaskStep.PROXY_CHECK)
                        if (!settings.validFrameCount(result.videoFrameCount, info.durationMs)) throw MediaFailure(Problem.PROXY_CHECK)
                        inspector.checkProxy(pending, info, size)
                        // Do not index a file under a stale source key if an external edit raced the encoder.
                        if (fingerprint() != key) throw MediaFailure(Problem.PROXY_CHECK)
                        report(TaskStep.PROXY_CHECK)
                        cache.publish(key, pending, keep, cancel)
                    } finally { cache.abandon(pending) }
                }
                if (stamp != modified(info)) throw MediaFailure(Problem.PROXY_CHECK)
                keep += file
                results[info.source] = ProxyVideo(info, size, file, file.length(), stamp, settings)
            }
            cancel()
            if (!usable(results)) throw MediaFailure(Problem.PROXY_LOST)
            return results
        } catch (e: CancellationException) { throw e }
        catch (e: MediaFailure) {
            throw when (e.problem) {
                Problem.ENCODE -> MediaFailure(Problem.PROXY_BUILD, e.safeCode)
                Problem.OUTPUT_CHECK -> MediaFailure(Problem.PROXY_CHECK)
                Problem.CLEANUP -> MediaFailure(Problem.CACHE_CLEANUP)
                else -> e
            }
        } catch (_: Exception) { throw MediaFailure(Problem.PROXY_BUILD) }
    }
}
