// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.File
import java.io.RandomAccessFile
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem

/** A failed render, cancelled job or failed source recheck must never publish a partial cut.
 * Unlink scratch before writing any PCM or pictures so even process death releases the window. */
internal suspend fun ProxyCache.makeReverse(
    key: String, keep: Set<File>, freeBytes: () -> Long, cancel: () -> Unit,
    render: (File, RandomAccessFile, () -> Unit) -> Unit, verify: suspend (File) -> Unit,
): File {
    val pending = begin(keep)
    try {
        if (freeBytes() < ProxyCache.RESERVE + ReverseOrder.WINDOW_BYTES) throw MediaFailure(Problem.LOW_SPACE)
        val window = begin(keep)
        try {
            if (!window.createNewFile()) throw MediaFailure(Problem.CACHE_CLEANUP)
            RandomAccessFile(window, "rw").use { scratch ->
                if (!window.delete()) throw MediaFailure(Problem.CACHE_CLEANUP)
                render(pending, scratch) { ensureRoom(keep, pending) }
            }
        } finally { abandon(window) }
        cancel()
        verify(pending)
        return publish(key, pending, keep, cancel)
    } finally { abandon(pending) }
}
