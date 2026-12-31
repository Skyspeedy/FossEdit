// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.zip.CRC32
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.model.VideoInfo

class IncompatibleProject : IOException()

/**
 * Private, single-process store. A commit creates only new immutable clip/delta records, then
 * atomically switches a small index of IDs and the undo cursor. The old index remains usable
 * until that switch. Never overwrite an unknown format or collect its referenced objects.
 */
class ProjectStore(private val root: File, private val syncDirectory: (File) -> Unit = {}) {
    fun list(): List<ProjectEntry> = synchronized(lock) {
        if (!root.exists()) return emptyList()
        val folders = root.listFiles() ?: throw IOException()
        folders.filter { it.isDirectory && validId(it.name) && File(it, HEAD).isFile }.map { folder ->
            try {
                val info = readIndex(folder)
                ProjectEntry(folder.name, info.title)
            } catch (_: Exception) {
                ProjectEntry(folder.name, folder.name.take(8), readable = false)
            }
        }
    }

    fun open(id: String): Project = synchronized(lock) {
        require(validId(id))
        val folder = File(root, id)
        val index = readIndex(folder)
        val records = mutableMapOf<String, Clip>()
        fun clip(key: String) = records.getOrPut(key) {
            read(File(folder, "clip-$key"), CLIP, CLIP_VERSION) { version ->
                val spans = List(count(Timeline.MAX_SPANS)) {
                    readPiece(readVideo(), version)
                }
                Clip(spans, key)
            }
        }
        val history = index.changes.map { key ->
            read(File(folder, "delta-$key"), DELTA, DELTA_VERSION) { version ->
                Change(readUTF(), readInt(), readInt(), ids(2).map(::clip), ids(if (version >= 3) 3 else 2).map(::clip), key,
                    if (version >= 2) readStyleChange() else null,
                    if (version >= 5) readCuts(3) else emptyMap(), if (version >= 5) readCuts(1) else emptyMap())
            }
        }
        val project = Project(index.title, id, index.revision, index.order.map(::clip),
            history, index.cursor, index.limit, index.keepCopies, index.recovery, index.style, index.transitions)
        // Reject inconsistent history now rather than silently discarding it on the next edit.
        project.validateHistory()
        validateProtection(project)
        project
    }

    /** Fail closed if another editor has already published a different revision. */
    fun commit(previous: Project?, next: Project): Boolean = synchronized(lock) {
        validateProtection(next)
        val folder = File(root, next.id)
        val head = File(folder, HEAD)
        if (previous == null) {
            if (folder.exists() || !folder.mkdirs()) throw IOException()
            syncDirectory(root)
        } else {
            require(previous.id == next.id && next.revision == previous.revision + 1)
            // Two project copies can share a revision number but disagree about cuts or redo.
            // Never replace a different index or reclaim the records it points to.
            if (readIndex(folder) != previous.index()) throw IOException()
        }
        val oldClips = previous?.allClips()?.associateBy { it.id }.orEmpty()
        val oldChanges = previous?.history?.associateBy { it.id }.orEmpty()
        val keep = mutableSetOf(HEAD)
        for (clip in next.allClips()) {
            val file = File(folder, "clip-${clip.id}")
            keep += file.name
            if (clip.id in oldClips) {
                if (oldClips[clip.id] != clip || !file.isFile) throw IOException()
                continue
            }
            write(file, CLIP, CLIP_VERSION) {
                writeInt(clip.spans.size)
                for (piece in clip.spans) {
                    writeVideo(piece.media)
                    writePiece(piece)
                }
            }
        }
        for (change in next.history) {
            val file = File(folder, "delta-${change.id}")
            keep += file.name
            if (change.id in oldChanges) {
                if (oldChanges[change.id] != change || !file.isFile) throw IOException()
                continue
            }
            write(file, DELTA, DELTA_VERSION) {
                writeUTF(change.action); writeInt(change.from); writeInt(change.to)
                writeIds(change.before.map { it.id }); writeIds(change.after.map { it.id })
                writeStyleChange(change.canvas)
                writeCuts(change.removedCuts); writeCuts(change.addedCuts)
            }
        }
        syncDirectory(folder)
        write(head, INDEX, INDEX_VERSION) {
            writeUTF(next.title); writeLong(next.revision); writeInt(next.cursor)
            writeIds(next.clips.map { it.id }); writeIds(next.history.map { it.id })
            writeInt(next.limit)
            writeBoolean(next.keepCopies)
            writeInt(next.recovery.size)
            for (copy in next.recovery) {
                writeVideo(copy.original); writeVideo(copy.stored); writeUTF(copy.quality.name)
                writeUTF(copy.sourceHash); writeUTF(copy.storedHash)
            }
            writeStyle(next.style)
            writeCuts(next.transitions)
        }
        // The switch is the commit point. If a directory sync fails, retain even the old
        // records: the app can reopen either revision after a sudden power loss.
        if (runCatching { syncDirectory(folder) }.isFailure) return@synchronized false
        runCatching {
            folder.listFiles()?.filter { file ->
                file.isFile && file.name !in keep && (ownedRecord.matches(file.name) ||
                    (file.name.startsWith("change-") && file.name.endsWith(".pending")))
            }?.forEach { it.delete() }
        }
        true
    }

    /** Remove only the exact open project. An uncertain schema or foreign extension prevents deletion. */
    fun remove(project: Project): Boolean = synchronized(lock) {
        val folder = File(root, project.id)
        if (open(project.id) != project) throw IOException()
        val entries = folder.listFiles() ?: throw IOException()
        if (entries.any { !it.isFile || (it.name != HEAD && !ownedRecord.matches(it.name) &&
                !Regex("change-[0-9]+\\.pending").matches(it.name)) }) throw IncompatibleProject()
        val deleted = File(root, "deleted-${newId()}")
        Files.move(folder.toPath(), deleted.toPath(), ATOMIC_MOVE)
        if (runCatching { syncDirectory(root) }.isFailure) return@synchronized false
        deleted.deleteRecursively()
    }

    /** Only release a grant if no saved clip, undo or redo in any readable project needs it. */
    fun unused(candidates: Set<LocalContentUri>): Set<LocalContentUri> = synchronized(lock) {
        if (candidates.isEmpty()) return emptySet()
        val unused = candidates.toMutableSet()
        for (entry in list()) {
            if (!entry.readable) return emptySet()
            unused.removeAll(open(entry.id).retainedSources())
            if (unused.isEmpty()) break
        }
        unused
    }

    private data class Index(val title: String, val revision: Long, val cursor: Int, val order: List<String>,
                             val changes: List<String>, val limit: Int, val keepCopies: Boolean, val recovery: List<RecoveryCopy>,
                             val style: CanvasStyle, val transitions: Map<Int, Transition>)

    private fun Project.index() = Index(title, revision, cursor, clips.map { it.id }, history.map { it.id },
        limit, keepCopies, recovery, style, transitions)

    private fun validateProtection(project: Project) {
        if (project.recovery.isEmpty()) return
        val bySource = project.protectionBySource
        val copies = project.recovery.map { it.stored.source }.toSet()
        require(bySource.keys.none { it in copies })
        project.allClips().forEach { clip -> clip.spans.forEach { span ->
            require(span.media.source !in copies && bySource[span.media.source]?.original?.sameMedia(span.media) != false)
        } }
    }

    private fun DataOutputStream.writeVideo(video: VideoInfo) = with(video) {
        writeUTF(source.value); writeUTF(displayName); writeLong(durationMs); writeInt(width); writeInt(height)
        writeBoolean(hasAudio); writeInt(rotation); writeLong(sizeBytes ?: -1L)
    }

    private fun DataInputStream.readVideo() = VideoInfo(LocalContentUri(readUTF()), readUTF(), readLong(),
        readInt(), readInt(), readBoolean(), readInt(), readLong().also { require(it >= -1) }.takeIf { it >= 0 })

    private fun readIndex(folder: File): Index = read(File(folder, HEAD), INDEX, INDEX_VERSION) { version ->
        val title = readUTF()
        val revision = readLong()
        val cursor = readInt()
        val order = ids(Timeline.MAX_SPANS)
        val history = ids(Project.MAX_HISTORY)
        // Schemas 1 and 2 only linked to originals. Migrate in memory before the first successful save.
        val limit = if (version == 1) 50 else readInt()
        val copies = if (version >= 3) readBoolean() else false
        val protected = if (version < 4) emptyList() else List(count(Timeline.MAX_SPANS)) {
            RecoveryCopy(readVideo(), readVideo(), RecoveryQuality.valueOf(readUTF()), readUTF(), readUTF())
        }
        val style = if (version >= 5) readStyle() else CanvasStyle()
        val cuts = if (version >= 8) readCuts(Timeline.MAX_SPANS - 1) else emptyMap()
        require(cuts.keys.all { it in 0 until order.lastIndex })
        Index(title, revision, cursor, order, history, limit, copies, protected, style, cuts)
    }

    private fun DataInputStream.count(max: Int) = readInt().also { require(it in 0..max) }
    private fun DataInputStream.ids(max: Int) = List(count(max)) { readUTF().also { require(validId(it)) } }
    private fun DataOutputStream.writeIds(ids: List<String>) {
        writeInt(ids.size)
        ids.forEach { writeUTF(it) }
    }

    private fun write(file: File, type: Int, version: Int = 1, body: DataOutputStream.() -> Unit) {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { it.writeInt(type); it.writeInt(version); it.body() }
        val bytes = buffer.toByteArray()
        require(bytes.size <= MAX_RECORD)
        val pending = File.createTempFile("change-", ".pending", file.parentFile)
        try {
            FileOutputStream(pending).use { out ->
                out.write(bytes)
                DataOutputStream(out).writeLong(CRC32().apply { update(bytes) }.value)
                out.fd.sync()
            }
            Files.move(pending.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            pending.delete()
        }
    }

    private fun <T> read(file: File, type: Int, latest: Int = 1, body: DataInputStream.(Int) -> T): T {
        if (file.length() !in 16L..(MAX_RECORD + 8L)) throw IOException()
        val bytes = file.readBytes()
        val checksum = CRC32().apply { update(bytes, 0, bytes.size - 8) }.value
        if (ByteBuffer.wrap(bytes, bytes.size - 8, 8).long != checksum) throw IOException()
        return DataInputStream(ByteArrayInputStream(bytes, 0, bytes.size - 8)).use { stream ->
            if (stream.readInt() != type) throw IncompatibleProject()
            val version = stream.readInt()
            if (version !in 1..latest) throw IncompatibleProject()
            val record = stream.body(version)
            if (stream.available() != 0) throw IOException()
            record
        }
    }

    companion object {
        private val lock = Any()
        private val ownedRecord = Regex("(?:clip|delta)-[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
        private const val HEAD = "project.index"
        private const val INDEX = 0x46454958 // FEIX
        private const val CLIP = 0x4645434c // FECL
        private const val DELTA = 0x4645444c // FEDL
        private const val INDEX_VERSION = 8
        private const val CLIP_VERSION = 4
        private const val DELTA_VERSION = 5
        private const val MAX_RECORD = 8 * 1024 * 1024
    }
}
