// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.net.Uri
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.ProxyCache
import org.fossedit.app.domain.ReverseInput
import org.fossedit.app.domain.ReverseInputs
import org.fossedit.app.domain.ReverseRange
import org.fossedit.app.domain.TaskControl
import org.fossedit.app.domain.Timeline
import org.fossedit.app.domain.makeReverse
import org.fossedit.app.domain.reverseRanges
import org.fossedit.app.domain.streamDigest
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.TaskStep
import org.fossedit.app.model.VideoInfo

internal fun reverseCache(context: Context) = ProxyCache(File(context.cacheDir, "reverse-cuts"))

/** These full-size intermediates are required to play backward in a forward-only player. The
 * original (or confirmed recovery source) and the exact trimmed range determine the content key.
 * A preview proxy is never accepted here. All operations, including verification, run on IO. */
internal class ReverseBuilder(private val context: Context) {
    private val cache = reverseCache(context)
    private val inspector = VideoInspector(context)

    fun cleanInterrupted() = cache.cleanInterrupted()

    /** With expected inputs, verify only. Never silently rebuild for a different source on Play or Export. */
    suspend fun resolve(timeline: Timeline, control: TaskControl, progress: (TaskProgress) -> Unit,
                        expected: ReverseInputs? = null): ReverseInputs {
        val ranges = timeline.reverseRanges
        val job = currentCoroutineContext()
        val cancel = { job.ensureActive(); control.checkCancelled() }
        val keep = mutableSetOf<File>()
        val inputs = mutableMapOf<ReverseRange, ReverseInput>()
        val hashes = mutableMapOf<VideoInfo, String>()
        try {
            for ((index, range) in ranges.withIndex()) {
                cancel()
                val info = range.media
                fun report(step: TaskStep, fraction: Float? = null) =
                    progress(TaskProgress(step, fraction, item = index + 1, items = ranges.size))
                fun fingerprint(): String {
                    report(TaskStep.REVERSE_CHECK)
                    val stream = context.contentResolver.openInputStream(Uri.parse(info.source.value))
                        ?: throw MediaFailure(Problem.READ_VIDEO)
                    return stream.use { streamDigest(it, cancel) { bytes ->
                        report(TaskStep.REVERSE_CHECK, ExportPolicy.progress(bytes, info.sizeBytes))
                    } }
                }
                val key = range.key(hashes.getOrPut(info) { fingerprint() })
                report(TaskStep.REVERSE_CHECK)
                val cached = cache.find(key, cancel)
                if (expected != null && (cached == null || expected[range] != ReverseInput(cached, key))) {
                    throw MediaFailure(Problem.REVERSE_CHANGED)
                }
                val file = if (cached != null) {
                    inspector.checkReverse(cached, info, range.durationUs / 1000)
                    cached
                } else cache.makeReverse(key, keep, { context.cacheDir.usableSpace }, cancel, { pending, scratch, room ->
                    ReverseCodec(context, range, cancel, room, ::report).render(pending, scratch)
                }) { pending ->
                    report(TaskStep.REVERSE_CHECK)
                    inspector.checkReverse(pending, info, range.durationUs / 1000)
                    if (range.key(fingerprint()) != key) throw MediaFailure(Problem.REVERSE_CHANGED)
                }
                keep += file
                inputs[range] = ReverseInput(file, key)
            }
            cancel()
            if (keep.any { !it.isFile }) throw MediaFailure(Problem.REVERSE_CHANGED)
            return inputs
        } catch (e: CancellationException) { throw e }
        catch (failure: MediaFailure) {
            throw when (failure.problem) {
                Problem.PROXY_LIMIT -> MediaFailure(Problem.REVERSE_LIMIT)
                Problem.OUTPUT_CHECK -> MediaFailure(Problem.REVERSE_CHECK)
                else -> failure
            }
        } catch (_: Exception) { throw MediaFailure(Problem.REVERSE_CHANGED) }
    }
}
