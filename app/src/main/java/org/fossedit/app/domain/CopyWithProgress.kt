// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.io.InputStream
import java.io.OutputStream

/** Caller owns/ closes streams. Cancellation is checked before each read and write. */
fun copyWithProgress(
    input: InputStream,
    output: OutputStream,
    totalBytes: Long?,
    checkCancelled: () -> Unit,
    progress: (Long, Long?) -> Unit,
): Long {
    val buffer = ByteArray(128 * 1024)
    var written = 0L
    progress(written, totalBytes)
    while (true) {
        checkCancelled()
        val count = input.read(buffer)
        if (count < 0) break
        if (count == 0) continue
        checkCancelled()
        output.write(buffer, 0, count)
        written += count
        progress(written, totalBytes)
    }
    checkCancelled()
    output.flush()
    return written
}
