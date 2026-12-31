// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.security.MessageDigest
import kotlin.math.roundToInt
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.VideoInfo

/** Pixel dimensions in display orientation. Default to a 640 × 360 box without enlargement. */
data class ProxySize(val width: Int, val height: Int) {
    companion object {
        fun forVideo(info: VideoInfo, side: Int = 360): ProxySize? {
            require(side in OutputSettings.sides && side <= 720)
            val w = info.displayWidth
            val h = info.displayHeight
            val scale = minOf(side * 16.0 / 9 / maxOf(w, h), side.toDouble() / minOf(w, h))
            if (scale >= 1.0) return null
            fun even(n: Int) = (n * scale / 2).roundToInt() * 2
            val size = ProxySize(even(w), even(h))
            return size.takeIf { minOf(it.width, it.height) >= 16 && it.width <= w && it.height <= h }
        }
    }
}

/** Preview-only state. A [Project] and its backups always contain the original references. */
data class ProxyVideo(val original: VideoInfo, val size: ProxySize, val file: File, val length: Long,
                      val modified: Long?, val settings: OutputSettings = OutputSettings.quickProxy)

typealias ProxyMap = Map<LocalContentUri, ProxyVideo>

fun Timeline.proxyInputs(side: Int = 360) = spans.map { it.media }.distinctBy { it.source }.filter { ProxySize.forVideo(it, side) != null }

/** Preserve stage 4 cache hits at the quick preset. Bind all other hits to every encoder choice. */
fun OutputSettings.proxyKey(digest: String): String {
    require(codec == VideoCodec.AVC && side != null && side <= 720)
    if (this == OutputSettings.quickProxy) return digest
    return streamDigest("v2:$digest:$side:$rate:$bitrate".byteInputStream(), {})
}

fun Timeline.retainProxies(existing: ProxyMap): ProxyMap = existing.filter { (source, video) ->
    source == video.original.source && matchesSource(video.original)
}

/** Full content keys prevent stale cache hits even when metadata or document IDs are reused. */
fun streamDigest(input: InputStream, cancel: () -> Unit, progress: (Long) -> Unit = {}): String {
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(128 * 1024)
    var done = 0L
    while (true) {
        cancel()
        val n = input.read(buffer)
        if (n < 0) break
        if (n == 0) continue
        hash.update(buffer, 0, n)
        done += n
        progress(done)
    }
    if (done == 0L) throw IOException()
    cancel()
    return hash.digest().joinToString("") { "%02x".format(it) }
}

/** Only finalized cache entries matching this version and our own scratch files can be removed. */
class ProxyCache(private val root: File, private val space: () -> Long = { root.usableSpace },
                 private val budget: Long = MAX_BYTES) {
    private fun files() = root.listFiles().orEmpty().filter { it.isFile && owned.matches(it.name) }
    fun size(): Long = synchronized(previewFilesLock) { files().sumOf { it.length() } }
    internal fun busy() = synchronized(previewFilesLock) { active.any { it.parentFile == root } }

    fun find(key: String, cancel: () -> Unit): File? {
        require(digest.matches(key))
        val file = synchronized(previewFilesLock) { files().firstOrNull { it.name.startsWith("v1-$key-") } } ?: return null
        val expected = file.nameWithoutExtension.substringAfterLast('-')
        val valid = try {
            file.length() in 1..budget && file.inputStream().use { streamDigest(it, cancel) } == expected
        } catch (_: IOException) { false }
        if (!valid) { file.delete(); return null }
        file.setLastModified(System.currentTimeMillis())
        return file
    }

    /** A single encoder owns its pending path until publish or abandon, even across a UI recreation. */
    fun begin(keep: Set<File>): File = synchronized(previewFilesLock) {
        if (!root.isDirectory && !root.mkdirs()) throw IOException()
        val target = File(root, "making-${newId()}.part.mp4")
        ensureRoom(keep, target)
        active += target
        target
    }

    fun ensureRoom(keep: Set<File>, pending: File) = synchronized(previewFilesLock) {
        val entries = files()
        var used = entries.sumOf { it.length() }
        if (pending.length() > budget) throw MediaFailure(Problem.PROXY_LIMIT)
        if (used <= budget && space() >= RESERVE) return@synchronized
        for (old in entries.sortedBy { it.lastModified() }) {
            if (old == pending || old in keep || old in active) continue
            val length = old.length()
            if (old.delete()) used -= length
            if (used <= budget && space() >= RESERVE) return@synchronized
        }
        throw MediaFailure(if (space() < RESERVE) Problem.LOW_SPACE else Problem.PROXY_LIMIT)
    }

    fun publish(key: String, pending: File, keep: Set<File>, cancel: () -> Unit): File {
        require(digest.matches(key) && pending.parentFile == root && partial.matches(pending.name))
        val checksum = pending.inputStream().use { streamDigest(it, cancel) }
        return synchronized(previewFilesLock) {
            require(pending in active)
            ensureRoom(keep, pending)
            cancel()
            val file = File(root, "v1-$key-$checksum.mp4")
            Files.move(pending.toPath(), file.toPath(), ATOMIC_MOVE)
            active -= pending
            file
        }
    }

    fun abandon(pending: File) = synchronized(previewFilesLock) {
        if (pending.parentFile == root && active.remove(pending) && pending.exists() && !pending.delete()) {
            throw MediaFailure(Problem.CACHE_CLEANUP)
        }
    }

    fun cleanInterrupted(): Boolean = synchronized(previewFilesLock) {
        var removed = false
        for (file in files()) if (partial.matches(file.name) && file !in active && file.delete()) removed = true
        removed
    }

    internal fun clear() = synchronized(previewFilesLock) {
        for (file in files()) if (file !in active && !file.delete() && file.exists()) throw IOException()
    }

    companion object {
        const val MAX_BYTES = 256L * 1024 * 1024
        const val RESERVE = 64L * 1024 * 1024
        private val digest = Regex("[a-f0-9]{64}")
        private val partial = Regex("making-[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}\\.part\\.mp4")
        private val owned = Regex("(?:v1-$digest-$digest\\.mp4|$partial)")
        private val active = mutableSetOf<File>()
    }
}

data class CacheSize(val tiles: Long, val proxies: Long, val reverse: Long = 0) {
    val total get() = tiles + proxies + reverse
}

internal val previewFilesLock = Any()

class EditingCache(val tiles: PreviewCache, val proxies: ProxyCache, val reverse: ProxyCache? = null) {
    fun size() = synchronized(previewFilesLock) { CacheSize(tiles.size(), proxies.size(), reverse?.size() ?: 0) }

    fun clear(shown: CacheSize): Boolean = synchronized(previewFilesLock) {
        if (proxies.busy() || reverse?.busy() == true || shown != size() || !tiles.clear(shown.tiles)) return@synchronized false
        proxies.clear()
        reverse?.clear()
        true
    }
}
