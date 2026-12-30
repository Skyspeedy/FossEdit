// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.IncompatibleProject
import org.fossedit.app.domain.Project
import org.fossedit.app.domain.ProjectBackup
import org.fossedit.app.domain.TaskControl
import org.fossedit.app.domain.newId
import org.fossedit.app.domain.protectableMedia
import org.fossedit.app.domain.recoveryFor
import org.fossedit.app.domain.streamDigest
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.TaskStep
import org.fossedit.app.model.VideoInfo

/** Runs on IO. A transfer publishes exactly one project index after every staged source validates. */
class ProjectTransfers(private val context: Context, private val library: ProjectLibrary) {
    private val resolver = context.contentResolver
    private val inspector = VideoInspector(context)

    private fun input(uri: LocalContentUri): InputStream {
        if (uri.value.startsWith(ProjectBackup.MISSING)) throw MediaFailure(Problem.WRONG_SOURCE)
        return resolver.openInputStream(Uri.parse(uri.value)) ?: throw IOException()
    }

    suspend fun save(old: Project?, action: EditorAction, control: TaskControl,
                     progress: (TaskProgress) -> Unit): Pair<Project, Boolean> {
        val job = currentCoroutineContext()
        val cancel = { job.ensureActive(); control.checkCancelled() }
        val staged = mutableListOf<Pair<String, VideoInfo>>()
        var committed = false
        var linked: VideoInfo? = null
        fun copy(id: String, info: VideoInfo, stream: InputStream): VideoInfo {
            val step = if (action is EditorAction.Restore) TaskStep.RESTORING else TaskStep.COPYING
            val item = library.media.copy(id, info, stream, cancel) { done, size ->
                progress(TaskProgress(step, ExportPolicy.progress(done, size)))
            }
            staged += id to item
            return item
        }
        try {
            val next = when (action) {
                is EditorAction.Restore -> input(action.source).buffered().use { ProjectBackup.read(it, cancel, ::copy) }
                is EditorAction.CopyProject -> {
                    val project = requireNotNull(old)
                    val id = newId()
                    val replacements = mutableMapOf<LocalContentUri, VideoInfo>()
                    for (m in project.allMedia()) {
                        cancel()
                        if (action.keepCopies || library.media.owns(m.source)) {
                            replacements[m.source] = input(m.source).use { copy(id, m, it) }
                        }
                    }
                    project.mapMedia(replacements).copy(id = id, title = action.title.trim(), revision = 0,
                        keepCopies = action.keepCopies, recovery = emptyList())
                }
                is EditorAction.ImportVideo -> {
                    val project = requireNotNull(old)
                    require(project.keepCopies)
                    val picked = inspector.inspect(action.source)
                    project.append(input(picked.source).use { copy(project.id, picked, it) })
                }
                is EditorAction.Relink -> {
                    val project = requireNotNull(old)
                    require(action.projectId == project.id && action.revision == project.revision)
                    require(!library.media.owns(action.new) && !action.new.value.startsWith(ProjectBackup.MISSING))
                    if (library.media.belongsTo(project.id, action.old) && library.media.resolve(action.old).isFile) {
                        // A private copy can be the last remaining original-quality file. Keep it until project deletion.
                        throw MediaFailure(Problem.PRIVATE_COPY)
                    }
                    val picked = inspector.inspect(action.new)
                    val matching = project.protectableMedia().singleOrNull { it.source == action.old }
                    if (matching == null || !matching.copy(source = picked.source).sameMedia(picked)) throw MediaFailure(Problem.RELINK)
                    val new = if (project.keepCopies) input(picked.source).use { copy(project.id, picked, it) }
                        else picked.also { linked = it }
                    val digest = project.recoveryFor(action.old)?.let { record ->
                        input(new.source).use { stream ->
                            streamDigest(stream, cancel) { count ->
                                progress(TaskProgress(TaskStep.RECOVERY_CHECK, ExportPolicy.progress(count, new.sizeBytes)))
                            }
                        }.also { if (it != record.sourceHash) throw MediaFailure(Problem.RELINK) }
                    }
                    project.relink(action.old, new, digest)
                }
                else -> error("Unknown transfer")
            }
            for ((index, entry) in staged.withIndex()) {
                cancel()
                progress(TaskProgress(TaskStep.CHECKING_LINKS, index.toFloat() / staged.size))
                if (!entry.second.sameMedia(inspector.inspect(entry.second.source))) throw MediaFailure(Problem.WRONG_SOURCE)
            }
            cancel()
            control.beginCommit()
            progress(TaskProgress(TaskStep.WRITING_EDIT, cancellable = false))
            val synced = library.commit(old?.takeIf { it.id == next.id }, next, linked)
            committed = true
            if (synced) for ((id, info) in staged) runCatching { library.media.published(id, info.source) }
            return next to synced
        } catch (e: CancellationException) { throw e }
        catch (e: MediaFailure) { throw e }
        catch (_: IncompatibleProject) { throw MediaFailure(Problem.UNSUPPORTED_PROJECT) }
        catch (_: Exception) {
            val reason = when {
                context.noBackupFilesDir.usableSpace < ExportPolicy.MIN_FREE_BYTES -> Problem.LOW_SPACE
                action is EditorAction.Restore -> Problem.RESTORE
                action is EditorAction.Relink -> Problem.RELINK
                else -> Problem.COPY
            }
            throw MediaFailure(reason)
        } finally {
            if (!committed) for ((id, info) in staged) library.media.discard(id, listOf(info.source))
        }
    }

    /** Only a newly created, empty local document returned by ACTION_CREATE_DOCUMENT is writable. */
    suspend fun backup(project: Project, action: EditorAction.Backup, control: TaskControl,
                       progress: (TaskProgress) -> Unit) {
        val job = currentCoroutineContext()
        val cancel = { job.ensureActive(); control.checkCancelled() }
        val destination = Uri.parse(action.destination.value)
        if (project.id != action.projectId || project.revision != action.revision ||
            !DocumentsContract.isDocumentUri(context, destination) || library.media.owns(action.destination) ||
            project.protectableMedia().any { it.source == action.destination }) throw MediaFailure(Problem.BACKUP)
        var started = false
        var complete = false
        try {
            val descriptor = resolver.openFileDescriptor(destination, "rw") ?: throw IOException()
            // Never truncate an existing file or write into a pipe with an unknown length.
            if (descriptor.statSize != 0L) { descriptor.close(); throw IOException() }
            started = true
            ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { stream ->
                if (action.options.media) {
                    val snapshot = if (action.options.history) project else project.copy(history = emptyList(), cursor = 0)
                    for (info in snapshot.allMedia()) {
                        cancel()
                        if (info.source.value.startsWith(ProjectBackup.MISSING) || !info.sameMedia(inspector.inspect(info.source))) {
                            throw MediaFailure(Problem.BACKUP)
                        }
                    }
                }
                ProjectBackup.write(project, action.options, stream.buffered(), cancel, { input(it.source) }) { done, size ->
                    progress(TaskProgress(TaskStep.BACKING_UP, ExportPolicy.progress(done, size)))
                }
                control.beginCommit()
                progress(TaskProgress(TaskStep.FINISHING, cancellable = false))
                stream.fd.sync()
            }
            complete = true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { throw MediaFailure(Problem.BACKUP) }
        finally {
            if (started && !complete && !runCatching { DocumentsContract.deleteDocument(resolver, destination) }.getOrDefault(false)) {
                throw MediaFailure(Problem.BACKUP_CLEANUP)
            }
        }
    }
}
