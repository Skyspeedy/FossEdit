// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.net.Uri
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.Clip
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.OutputSettings
import org.fossedit.app.domain.Project
import org.fossedit.app.domain.RecoveryCopy
import org.fossedit.app.domain.RecoveryQuality
import org.fossedit.app.domain.Span
import org.fossedit.app.domain.TaskControl
import org.fossedit.app.domain.Timeline
import org.fossedit.app.domain.matchesRecovery
import org.fossedit.app.domain.protect
import org.fossedit.app.domain.recoveryFor
import org.fossedit.app.domain.streamDigest
import org.fossedit.app.domain.unprotect
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.TaskStep
import org.fossedit.app.model.VideoInfo

/** IO only. Stage a whole file in private project storage, then publish exactly one index revision. */
internal class RecoveryTransfers(private val context: Context, private val library: ProjectLibrary,
                                 private val proxies: ProxyBuilder) {
    private val inspector = VideoInspector(context)
    private fun input(info: VideoInfo) = context.contentResolver.openInputStream(Uri.parse(info.source.value))
        ?: throw IOException()

    suspend fun change(project: Project, action: EditorAction.SetRecovery, control: TaskControl,
                       progress: (TaskProgress) -> Unit): Pair<Project, Boolean> {
        val job = currentCoroutineContext()
        val cancel = { job.ensureActive(); control.checkCancelled() }
        val current = project.recoveryFor(action.source)
        val original = current?.original ?: project.allMedia().single { it.source == action.source }
        var pending: VideoInfo? = null
        var committed = false
        fun scan(info: VideoInfo) = input(info).use { stream ->
            streamDigest(stream, cancel) { count ->
                progress(TaskProgress(TaskStep.RECOVERY_CHECK, ExportPolicy.progress(count, info.sizeBytes)))
            }
        }
        try {
            if (!library.readable(project.id, original)) {
                throw MediaFailure(Problem.RECOVERY_ORIGINAL)
            }
            val hash = scan(original)
            val next = if (action.quality == RecoveryQuality.OFF) {
                // An open stream can still finish after its document has been moved or removed.
                if (current == null || current.stored.source != action.remove || current.sourceHash != hash ||
                    !library.readable(project.id, original)) {
                    throw MediaFailure(Problem.RECOVERY_ORIGINAL)
                }
                project.unprotect(current, hash)
            } else {
                require(current == null && action.remove == null)
                val proxy = if (action.quality == RecoveryQuality.LOW) {
                    val whole = Timeline(listOf(Clip(listOf(Span(original)))))
                    proxies.build(whole, OutputSettings.quickProxy, control) { step ->
                        progress(step.copy(step = TaskStep.RECOVERY_BUILD))
                    }.getValue(original.source)
                } else null
                val expected = if (proxy == null) original else original.copy(width = proxy.size.width,
                    height = proxy.size.height, rotation = 0, sizeBytes = proxy.length)
                val stream = proxy?.file?.inputStream() ?: input(original)
                val staged = stream.use { source ->
                    library.media.copy(project.id, expected, source, cancel) { done, total ->
                        progress(TaskProgress(TaskStep.COPYING, ExportPolicy.progress(done, total)))
                    }.also { pending = it }
                }
                val stored = inspector.inspect(staged.source).copy(displayName = original.displayName)
                val outputHash = scan(stored)
                if (proxy != null && !proxy.matchesRecovery(hash, outputHash)) throw MediaFailure(Problem.RECOVERY)
                val record = RecoveryCopy(original, stored, action.quality, hash, outputHash)
                if (proxy != null && scan(original) != hash) throw MediaFailure(Problem.RECOVERY_ORIGINAL)
                project.protect(record)
            }
            cancel()
            control.beginCommit()
            progress(TaskProgress(TaskStep.WRITING_EDIT, cancellable = false))
            val synced = library.commit(project, next)
            committed = true
            if (synced) pending?.let { runCatching { library.media.published(project.id, it.source) } }
            return next to synced
        } catch (e: CancellationException) { throw e }
        catch (e: MediaFailure) { throw e }
        catch (_: Exception) {
            throw MediaFailure(if (context.noBackupFilesDir.usableSpace < ExportPolicy.MIN_FREE_BYTES) Problem.LOW_SPACE
                else Problem.RECOVERY)
        }
        finally {
            if (!committed) pending?.let { library.media.discard(project.id, listOf(it.source)) }
        }
    }

    /** Explicit source checks and exports must also catch a same-size replacement at the same URI. */
    suspend fun changedOriginals(project: Project, unavailable: Set<LocalContentUri>,
                                 progress: (TaskProgress) -> Unit): Set<LocalContentUri> {
        val job = currentCoroutineContext()
        val missing = unavailable.toMutableSet()
        val visible = project.recovery.filter { it.original.source in project.timeline.sources && it.original.source !in missing }
        for ((index, copy) in visible.withIndex()) {
            val original = copy.original
            val valid = try {
                input(original).use { stream ->
                    copy.matchesOriginal(stream, { job.ensureActive() }) { done ->
                        progress(TaskProgress(TaskStep.RECOVERY_CHECK, ExportPolicy.progress(done, original.sizeBytes),
                            item = index + 1, items = visible.size))
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { false }
            if (!valid) missing += original.source
        }
        return missing
    }

    suspend fun verify(project: Project, copies: List<RecoveryCopy>, progress: (TaskProgress) -> Unit) {
        val job = currentCoroutineContext()
        try {
            for ((index, copy) in copies.withIndex()) {
                val media = copy.stored
                if (project.recoveryFor(copy.original.source) != copy || !library.media.belongsTo(project.id, media.source) ||
                    !media.sameMedia(inspector.inspect(media.source)) ||
                    !copy.intact(library.media.resolve(media.source), { job.ensureActive() }) { done ->
                        progress(TaskProgress(TaskStep.RECOVERY_CHECK, ExportPolicy.progress(done, media.sizeBytes),
                            item = index + 1, items = copies.size))
                    }) throw MediaFailure(Problem.RECOVERY)
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { throw MediaFailure(Problem.RECOVERY) }
    }
}
