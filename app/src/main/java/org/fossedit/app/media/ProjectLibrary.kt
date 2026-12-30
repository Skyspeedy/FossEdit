// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.IncompatibleProject
import org.fossedit.app.domain.Project
import org.fossedit.app.domain.ProjectBackup
import org.fossedit.app.domain.ProjectStore
import org.fossedit.app.domain.retainedSources
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.VideoInfo

/** All methods run on Dispatchers.IO. Persist only the read grant from ACTION_OPEN_DOCUMENT. */
class ProjectLibrary(private val context: Context) {
    private val resolver = context.contentResolver
    private val inspector = VideoInspector(context)
    private val store by lazy { ProjectStore(File(context.noBackupFilesDir, "projects"), ::syncFolder) }
    val media by lazy { context.projectMedia() }

    fun list() = store.list()

    fun cleanInterrupted(): Boolean = synchronized(grantLock) {
        if (started) return@synchronized false
        started = true
        media.cleanIncomplete(store)
    }

    fun open(id: String): Project = try {
        store.open(id).also { project -> require(project.recovery.all { media.belongsTo(id, it.stored.source) }) }
    } catch (_: IncompatibleProject) {
        throw MediaFailure(Problem.UNSUPPORTED_PROJECT)
    } catch (_: Exception) {
        throw MediaFailure(Problem.PROJECT_READ)
    }

    suspend fun invalidLinks(project: Project, progress: (Float) -> Unit): Set<LocalContentUri> {
        val sources = project.timeline.sources
        val inspected = mutableMapOf<LocalContentUri, VideoInfo>()
        val granted = readGrants() + sources.filter { media.belongsTo(project.id, it) }
        sources.forEachIndexed { index, source ->
            currentCoroutineContext().ensureActive()
            if (source in granted) try {
                inspected[source] = inspector.inspect(source)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A failed read is an unavailable source, not an empty or shortened project.
            }
            progress((index + 1f) / sources.size)
        }
        return project.timeline.unavailable(granted, inspected)
    }

    private fun readGrants() = resolver.persistedUriPermissions.filter { it.isReadPermission }
        .mapNotNull { runCatching { LocalContentUri(it.uri.toString()) }.getOrNull() }.toSet()

    suspend fun readable(id: String, video: VideoInfo): Boolean = try {
        (media.belongsTo(id, video.source) || video.source in readGrants()) && video.sameMedia(inspector.inspect(video.source))
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { false }

    fun persist(media: VideoInfo) = synchronized(grantLock) {
        if (this.media.owns(media.source) || media.source.value.startsWith(ProjectBackup.MISSING)) {
            throw MediaFailure(Problem.WRONG_SOURCE)
        }
        val grants = readGrants()
        if (media.source in grants) return@synchronized
        // Android evicts old grants when the per-app quota is exceeded. Protect older projects.
        val maximum = if (Build.VERSION.SDK_INT >= 30) 512 else 128
        if (grants.size >= maximum) {
            releaseUnused(grants)
            if (readGrants().size >= maximum) throw MediaFailure(Problem.GRANT_LIMIT)
        }
        try {
            resolver.takePersistableUriPermission(Uri.parse(media.source.value), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (media.source !in readGrants()) throw MediaFailure(Problem.PERSIST_ACCESS)
        } catch (_: SecurityException) {
            throw MediaFailure(Problem.PERSIST_ACCESS)
        }
    }

    fun commit(old: Project?, next: Project, imported: VideoInfo? = null): Boolean = synchronized(grantLock) {
        val retained = next.retainedSources()
        require(retained.all { !media.owns(it) || media.belongsTo(next.id, it) })
        require(next.recovery.all { media.belongsTo(next.id, it.stored.source) })
        imported?.let(::persist)
        val synced = try {
            store.commit(old, next)
        } catch (e: Exception) {
            if (imported != null) releaseUnused(setOf(imported.source))
            if (e is IncompatibleProject) throw MediaFailure(Problem.UNSUPPORTED_PROJECT)
            if (e is IOException && context.noBackupFilesDir.usableSpace < 16L * 1024 * 1024) {
                throw MediaFailure(Problem.LOW_SPACE)
            }
            throw MediaFailure(Problem.PROJECT_WRITE)
        }
        if (synced && old != null) {
            val removed = old.retainedSources() - retained
            releaseUnused(removed.filterNot(media::owns).toSet())
            // Never let a best-effort cleanup failure be mistaken for a failed index commit.
            runCatching { media.discard(next.id, removed) }
        }
        synced
    }

    fun remove(project: Project): Boolean = synchronized(grantLock) {
        val deleted = store.remove(project)
        if (!deleted) return@synchronized false
        val removed = project.retainedSources()
        releaseUnused(removed.filterNot(media::owns).toSet())
        media.discard(project.id, removed)
    }

    private fun releaseUnused(candidates: Set<LocalContentUri>) {
        // Keep the grant if any other project/history cannot be checked safely.
        val unused = runCatching { store.unused(candidates) }.getOrNull() ?: return
        for (source in unused) runCatching {
            resolver.releasePersistableUriPermission(Uri.parse(source.value), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private companion object {
        val grantLock = Any()
        var started = false
    }
}
