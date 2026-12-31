// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.CheckedOutputStream
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.model.VideoInfo

data class BackupOptions(val media: Boolean, val history: Boolean = false)

/** Portable, path-free project stream. No provider URI, filesystem name or live ID is trusted on restore. */
object ProjectBackup {
    const val MISSING = "content://unlinked.fossedit/"
    private const val MAGIC = 0x46454241 // FEBA
    private const val VERSION = 5
    private const val CHUNK = 128 * 1024
    private const val MAX_RECORDS = Timeline.MAX_SPANS + 3 * Project.MAX_HISTORY
    private const val MAX_PIECES = 65536
    private val action = Regex("[a-z]+\\.[a-z_]{1,64}")

    fun write(project: Project, options: BackupOptions, output: OutputStream, cancel: () -> Unit,
              open: (VideoInfo) -> InputStream, progress: (Long, Long?) -> Unit) {
        val snapshot = if (options.history) project else project.copy(history = emptyList(), cursor = 0)
        val originals = snapshot.allMedia()
        val clips = snapshot.allClips().toList()
        require(originals.size <= MAX_RECORDS && clips.size <= MAX_RECORDS && clips.sumOf { it.spans.size } <= MAX_PIECES)
        val sources = originals.withIndex().associate { it.value.source to it.index }
        val indexes = clips.withIndex().associate { it.value.id to it.index }
        val crc = CRC32()
        val data = DataOutputStream(CheckedOutputStream(output, crc))
        fun refs(list: List<Clip>) {
            data.writeInt(list.size)
            list.forEach { data.writeInt(indexes.getValue(it.id)) }
        }
        cancel()
        data.writeInt(MAGIC); data.writeInt(VERSION)
        data.writeUTF(snapshot.title); data.writeInt(snapshot.limit); data.writeInt(snapshot.cursor)
        data.writeBoolean(options.media); data.writeBoolean(snapshot.keepCopies)
        data.writeStyle(snapshot.style)
        data.writeCuts(snapshot.transitions)
        data.writeInt(originals.size)
        for (m in originals) {
            data.writeUTF(m.displayName.take(256)); data.writeLong(m.durationMs)
            data.writeInt(m.width); data.writeInt(m.height); data.writeBoolean(m.hasAudio)
            data.writeInt(m.rotation); data.writeLong(m.sizeBytes ?: -1L)
        }
        data.writeInt(clips.size)
        for (clip in clips) {
            cancel()
            data.writeInt(clip.spans.size)
            for (span in clip.spans) {
                val index = sources.getValue(span.media.source)
                require(originals[index].sameMedia(span.media))
                data.writeInt(index); data.writePiece(span)
            }
        }
        refs(snapshot.clips)
        data.writeInt(snapshot.history.size)
        for (delta in snapshot.history) {
            require(action.matches(delta.action))
            data.writeUTF(delta.action); data.writeInt(delta.from); data.writeInt(delta.to)
            refs(delta.before); refs(delta.after)
            data.writeStyleChange(delta.canvas)
            data.writeCuts(delta.removedCuts); data.writeCuts(delta.addedCuts)
        }
        if (options.media) {
            val buffer = ByteArray(CHUNK)
            val total = if (originals.all { it.sizeBytes != null }) originals.fold(0L) { sum, m ->
                Math.addExact(sum, requireNotNull(m.sizeBytes))
            } else null
            var done = 0L
            for (info in originals) {
                cancel()
                var written = 0L
                open(info).use { source ->
                    while (true) {
                        cancel()
                        val n = source.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        data.writeInt(n); data.write(buffer, 0, n)
                        written += n
                        done += n
                        progress(done, total)
                    }
                }
                if (written == 0L || (info.sizeBytes != null && written != info.sizeBytes)) throw IOException()
                data.writeInt(0)
            }
        }
        cancel()
        data.writeLong(crc.value)
        data.flush()
    }

    /** Only creates a fresh project in memory. Caller owns staged media until the index commits. */
    fun read(input: InputStream, cancel: () -> Unit,
             copy: (String, VideoInfo, InputStream) -> VideoInfo): Project {
        val crc = CRC32()
        val data = DataInputStream(CheckedInputStream(input, crc))
        fun count(max: Int) = data.readInt().also { require(it in 0..max) }
        fun flag() = countByte(data) == 1
        cancel()
        if (data.readInt() != MAGIC) throw IncompatibleProject()
        val version = data.readInt()
        if (version !in 1..VERSION) throw IncompatibleProject()
        val title = data.readUTF().also { require(it.length in 1..80 && it.isNotBlank()) }
        val limit = count(Project.MAX_HISTORY)
        val cursor = count(limit)
        val media = flag()
        val keepCopies = flag()
        val style = if (version >= 2) data.readStyle() else CanvasStyle()
        val transitions = if (version >= 5) data.readCuts(Timeline.MAX_SPANS - 1) else emptyMap()
        val originals = List(count(MAX_RECORDS)) {
            cancel()
            val label = data.readUTF().also { require(it.length <= 256) }
            val duration = data.readLong()
            val width = count(65535)
            val height = count(65535)
            val sound = flag()
            val rotation = data.readInt()
            val size = data.readLong().also { require(it >= -1L) }.takeIf { it >= 0 }
            VideoInfo(LocalContentUri(MISSING + newId()), label, duration, width, height, sound, rotation, size)
        }
        var remaining = MAX_PIECES
        val clips = List(count(MAX_RECORDS)) {
            cancel()
            val size = count(minOf(Timeline.MAX_SPANS, remaining))
            remaining -= size
            Clip(List(size) { data.readPiece(originals[count(originals.lastIndex)], version) })
        }
        fun refs(max: Int) = List(count(max)) { clips[count(clips.lastIndex)] }
        val live = refs(Timeline.MAX_SPANS)
        val history = List(count(limit)) {
            val key = data.readUTF().also { require(action.matches(it)) }
            Change(key, count(Timeline.MAX_SPANS), count(Timeline.MAX_SPANS), refs(2), refs(if (version >= 3) 3 else 2),
                canvas = if (version >= 2) data.readStyleChange() else null,
                removedCuts = if (version >= 5) data.readCuts(3) else emptyMap(),
                addedCuts = if (version >= 5) data.readCuts(1) else emptyMap())
        }
        val project = Project(title, clips = live, history = history, cursor = cursor,
            limit = limit, keepCopies = keepCopies || media, style = style, transitions = transitions)
        project.validateHistory()
        require(project.allClips().count() == clips.size && project.allMedia().size == originals.size)
        val replacements = mutableMapOf<LocalContentUri, VideoInfo>()
        if (media) for (original in originals) {
            cancel()
            val chunks = Chunks(data)
            val copied = copy(project.id, original, chunks)
            require(chunks.finished && original.copy(source = copied.source).sameMedia(copied))
            replacements[original.source] = copied
        }
        cancel()
        val actual = crc.value
        if (data.readLong() != actual || data.read() != -1) throw IOException()
        return if (media) project.mapMedia(replacements) else project
    }

    private fun countByte(data: DataInputStream) = data.readUnsignedByte().also { require(it <= 1) }

    private class Chunks(private val input: DataInputStream) : InputStream() {
        private var left = 0
        var finished = false
            private set

        override fun read(): Int {
            val byte = ByteArray(1)
            return if (read(byte, 0, 1) == -1) -1 else byte[0].toInt() and 255
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (finished) return -1
            if (left == 0) {
                left = input.readInt().also { require(it in 0..CHUNK) }
                if (left == 0) { finished = true; return -1 }
            }
            val n = minOf(left, length)
            input.readFully(buffer, offset, n)
            left -= n
            return n
        }
    }
}
