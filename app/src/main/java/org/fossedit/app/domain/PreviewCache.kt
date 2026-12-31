// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import java.util.zip.CRC32

data class Tile(val jpeg: ByteArray, val peaks: ByteArray) {
    init {
        require(jpeg.size <= 128 * 1024 && (peaks.isEmpty() || peaks.size == PreviewSlice.BUCKETS))
        require(jpeg.isNotEmpty() || peaks.isNotEmpty())
    }
}

/** Disposable files only. The caller supplies a dedicated cache directory, never a project directory. */
class PreviewCache(private val dir: File, private val space: () -> Long = { dir.usableSpace }) {
    fun key(slice: PreviewSlice, sourceVersion: Long): String {
        val span = slice.span
        val m = span.media
        val id = listOf("v1", m.source.value, sourceVersion, m.sizeBytes, m.durationMs, m.width, m.height,
            m.rotation, span.hasAudio, span.fromMs, span.untilMs, slice.fromMs, slice.untilMs).joinToString("\u0000")
        return MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun target(key: String) = File(dir, "$key.tile").also { require(keyPattern.matches(key)) }
    private fun files() = dir.listFiles().orEmpty().filter { it.isFile && owned.matches(it.name) }
    fun size(): Long = synchronized(lock) { files().sumOf { it.length() } }
    fun clear(shownBytes: Long = size()): Boolean = synchronized(lock) {
        if (shownBytes != size()) return@synchronized false
        for (file in files()) if (!file.delete() && file.exists()) throw IOException()
        true
    }

    fun get(key: String): Tile? = synchronized(lock) {
        val file = target(key)
        if (!file.exists()) return@synchronized null
        try {
            require(file.length() in 17L..MAX_FILE)
            val bytes = file.readBytes()
            val data = bytes.size - 8
            require(CRC32().apply { update(bytes, 0, data) }.value == ByteBuffer.wrap(bytes, data, 8).long)
            val tile = DataInputStream(ByteArrayInputStream(bytes, 0, data)).use { stream ->
                val frame = stream.readInt()
                val wave = stream.readInt()
                require(frame in 0..data && wave in 0..PreviewSlice.BUCKETS && frame + wave == data - 8)
                Tile(ByteArray(frame).also(stream::readFully), ByteArray(wave).also(stream::readFully))
            }
            file.setLastModified(System.currentTimeMillis())
            tile
        } catch (_: Exception) {
            file.delete()
            null
        }
    }

    fun put(key: String, tile: Tile): Boolean = synchronized(lock) {
        val file = target(key)
        if (!dir.isDirectory && !dir.mkdirs()) return@synchronized false
        val bytes = ByteArrayOutputStream().also { buffer ->
            DataOutputStream(buffer).use { output ->
                output.writeInt(tile.jpeg.size); output.writeInt(tile.peaks.size)
                output.write(tile.jpeg); output.write(tile.peaks)
                output.writeLong(CRC32().apply { update(buffer.toByteArray()) }.value)
            }
        }.toByteArray()
        val free = space()
        val budget = minOf(8L * 1024 * 1024, (free - RESERVE).coerceAtLeast(0) / 32)
        val oldest = files().sortedBy { it.lastModified() }
        var size = oldest.sumOf { it.length() }
        for (stale in oldest) {
            if (size + bytes.size <= budget) break
            val length = stale.length()
            if (stale.delete()) size -= length
        }
        if (size + bytes.size > budget || space() < RESERVE + bytes.size) return@synchronized false
        val pending = File.createTempFile("tile-", ".part", dir)
        try {
            pending.writeBytes(bytes)
            Files.move(pending.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            true
        } finally { pending.delete() }
    }

    private companion object {
        const val RESERVE = 64L * 1024 * 1024
        const val MAX_FILE = 128L * 1024 + PreviewSlice.BUCKETS + 16
        val keyPattern = Regex("[a-f0-9]{64}")
        val owned = Regex("(?:[a-f0-9]{64}\\.tile|tile-[0-9]+\\.part)")
        val lock = previewFilesLock
    }
}
