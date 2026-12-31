// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.File
import java.io.InputStream
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.model.VideoInfo

enum class RecoveryQuality { OFF, LOW, FULL }

/** One verified, whole-file snapshot. The live cuts and both history branches still point at the original. */
data class RecoveryCopy(val original: VideoInfo, val stored: VideoInfo, val quality: RecoveryQuality,
                        val sourceHash: String, val storedHash: String) {
    init {
        require(original.source != stored.source && (stored.sizeBytes ?: 0) > 0)
        require(hash.matches(sourceHash) && hash.matches(storedHash))
        when (quality) {
            RecoveryQuality.OFF -> throw IllegalArgumentException("An absent copy needs no record")
            RecoveryQuality.FULL -> require(sourceHash == storedHash && original.copy(source = stored.source).sameMedia(stored))
            RecoveryQuality.LOW -> {
                val size = requireNotNull(ProxySize.forVideo(original))
                require(stored.displayWidth == size.width && stored.displayHeight == size.height &&
                    stored.hasAudio == original.hasAudio && kotlin.math.abs(stored.durationMs - original.durationMs) <= 100)
            }
        }
    }

    fun intact(file: File, cancel: () -> Unit, progress: (Long) -> Unit = {}): Boolean =
        file.isFile && file.length() == stored.sizeBytes && file.inputStream().use { streamDigest(it, cancel, progress) } == storedHash

    fun matchesOriginal(input: InputStream, cancel: () -> Unit, progress: (Long) -> Unit = {}) =
        streamDigest(input, cancel, progress) == sourceHash

    // A complete proxy may finish a fraction of one frame early or late. Keep the original edit clock.
    val playback get() = stored.copy(durationMs = original.durationMs)

    companion object {
        private val hash = Regex("[a-f0-9]{64}")
    }
}

fun Project.recoveryFor(source: LocalContentUri) = protectionBySource[source]

/** A protected source remains manageable even after a history limit removes the last clip using it. */
fun Project.protectableMedia() = (allMedia() + recovery.map { it.original }).distinctBy { it.source }

fun Project.retainedSources() = (protectableMedia().map { it.source } + recovery.map { it.stored.source }).toSet()

fun Project.protect(record: RecoveryCopy): Project {
    require(recoveryFor(record.original.source) == null && allMedia().any { it.sameMedia(record.original) })
    require(record.stored.source !in retainedSources())
    return copy(revision = revision + 1, recovery = recovery + record)
}

/** Bind a promoted cache entry to the full-length quick preset and the bytes actually copied. */
fun ProxyVideo.matchesRecovery(inputHash: String, outputHash: String) =
    settings == OutputSettings.quickProxy && file.name == "v1-$inputHash-$outputHash.mp4"

fun Project.unprotect(record: RecoveryCopy, verifiedOriginalHash: String): Project {
    require(record in recovery && record.sourceHash == verifiedOriginalHash)
    return copy(revision = revision + 1, recovery = recovery - record)
}

/** Consent lasts for this session only. A new recovery selection invalidates prior confirmations. */
class RecoverySession(val copies: List<RecoveryCopy>, timeline: Timeline) {
    init { require(copies.isNotEmpty()) }
    val id = newId()
    val low = copies.any { it.quality == RecoveryQuality.LOW }
    val missing = copies.map { it.original.source }.toSet()
    val media = timeline.withRecovery(copies)
}

fun EditorAction.ExportMp4.allows(session: RecoverySession?) =
    recoverySession == session?.id && (session?.low != true || acceptLowResolution)

fun Project.recoverySelection(missing: Set<LocalContentUri>): List<RecoveryCopy>? {
    if (missing.isEmpty() || !timeline.sources.containsAll(missing)) return null
    return recovery.filter { it.original.source in missing }.takeIf { it.size == missing.size }
}

/** A temporary, explicitly selected source map, never an edit or a portable project. */
fun Timeline.withRecovery(active: List<RecoveryCopy>): Timeline {
    if (active.isEmpty()) return this
    val replacements = active.associateBy { it.original.source }
    require(replacements.size == active.size && active.all { matchesSource(it.original) })
    return Timeline(clips.map { clip ->
        clip.copy(spans = clip.spans.map { span ->
            val recovery = replacements[span.media.source]
            if (recovery == null) span else span.copy(media = recovery.playback)
        })
    }, style, transitions)
}
