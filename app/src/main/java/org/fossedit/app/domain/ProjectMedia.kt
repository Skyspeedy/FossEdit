// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.VideoInfo

/** The only writable destinations are generated UUIDs in private, non-cache project storage. */
class ProjectMedia(private val root: File, private val authority: String,
                   private val space: (File) -> Long = File::getUsableSpace,
                   private val sync: (File) -> Unit = {}) {
    private val prefix = "content://$authority/"

    fun owns(source: LocalContentUri) = source.value.startsWith(prefix)

    fun resolve(source: LocalContentUri): File {
        require(owns(source))
        val parts = source.value.removePrefix(prefix).split('/')
        require(parts.size == 2 && parts.all(::validId))
        return File(File(root, parts[0]), parts[1])
    }

    fun belongsTo(id: String, source: LocalContentUri) = validId(id) && source.value.startsWith("$prefix$id/") &&
        validId(source.value.removePrefix("$prefix$id/"))

    fun copy(projectId: String, info: VideoInfo, input: InputStream, cancel: () -> Unit,
             progress: (Long, Long?) -> Unit): VideoInfo {
        require(validId(projectId))
        val source = LocalContentUri("$prefix$projectId/${newId()}")
        val target = resolve(source)
        val folder = requireNotNull(target.parentFile)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException()
        fun checkSpace(need: Long) {
            if (space(folder) - ExportPolicy.MIN_FREE_BYTES < need) throw MediaFailure(Problem.LOW_SPACE)
        }
        checkSpace(info.sizeBytes ?: 1L)
        val pending = File(folder, "incoming-${target.name}.part")
        val receipt = receipt(target)
        if (target.exists() || !pending.createNewFile()) throw IOException()
        var moved = false
        try {
            var lastCheck = 0L
            val length = FileOutputStream(pending).use { output ->
                val bytes = copyWithProgress(input, output, info.sizeBytes, cancel) { done, total ->
                    if (total != null && done > total) throw IOException()
                    if (done - lastCheck >= 1024 * 1024) { checkSpace(0); lastCheck = done }
                    progress(done, total)
                }
                if (bytes <= 0 || (info.sizeBytes != null && bytes != info.sizeBytes)) throw IOException()
                output.fd.sync()
                bytes
            }
            cancel()
            checkSpace(0)
            // A kill may occur after this file becomes readable but before its project index is published.
            if (!receipt.createNewFile()) throw IOException()
            sync(folder)
            Files.move(pending.toPath(), target.toPath(), ATOMIC_MOVE)
            moved = true
            sync(folder)
            sync(root)
            return info.copy(source = source, sizeBytes = length)
        } catch (e: Exception) {
            if (!moved || target.delete()) receipt.delete()
            throw e
        } finally { pending.delete() }
    }

    private fun receipt(file: File) = File(file.parentFile, "incoming-${file.name}.pending")

    fun published(id: String, source: LocalContentUri) {
        if (belongsTo(id, source)) receipt(resolve(source)).delete()
    }

    /** Run once at process start, before accepting transfers. Never collect an unmarked media file. */
    fun cleanIncomplete(store: ProjectStore): Boolean {
        val projects = store.list().associateBy { it.id }
        var cleaned = false
        for (folder in root.listFiles().orEmpty()) {
            if (!folder.isDirectory || !validId(folder.name)) continue
            val files = folder.listFiles().orEmpty().filter { it.isFile && it.name.startsWith("incoming-") &&
                validId(it.nameWithoutExtension.removePrefix("incoming-")) }
            for (part in files.filter { it.extension == "part" }) if (part.delete()) cleaned = true
            val pending = files.filter { it.extension == "pending" }
            if (pending.isEmpty()) continue
            val retained = if (folder.name in projects) {
                runCatching { store.open(folder.name).allMedia().map { it.source }.toSet() }.getOrNull() ?: continue
            } else emptySet()
            for (marker in pending) {
                val source = LocalContentUri("$prefix${folder.name}/${marker.nameWithoutExtension.removePrefix("incoming-")}")
                val target = resolve(source)
                if (source !in retained && target.exists()) {
                    if (!target.isFile || !target.delete()) continue
                    cleaned = true
                }
                marker.delete()
            }
        }
        return cleaned
    }

    fun discard(projectId: String, sources: Collection<LocalContentUri>): Boolean {
        var clean = true
        for (source in sources.distinct()) if (belongsTo(projectId, source)) {
            val file = resolve(source)
            if (file.isFile && !file.delete()) clean = false
            if (!file.exists()) receipt(file).delete()
        }
        return clean
    }
}
