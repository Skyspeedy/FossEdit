// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileNotFoundException
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.domain.ProjectMedia

internal fun syncFolder(directory: File) {
    check(directory.isDirectory)
    val fd = Os.open(directory.path, OsConstants.O_RDONLY, 0)
    try { Os.fsync(fd) } finally { Os.close(fd) }
}

internal fun Context.projectMedia() = ProjectMedia(File(noBackupFilesDir, "project-media"),
    "$packageName.projectmedia", sync = ::syncFolder)

/** A private read-only bridge for Media3, MediaExtractor and thumbnail generation. */
class ProjectMediaProvider : ContentProvider() {
    private val media by lazy { requireNotNull(context).projectMedia() }
    override fun onCreate() = true

    private fun file(uri: Uri): File {
        val file = runCatching { media.resolve(LocalContentUri(uri.toString())) }.getOrNull()
        if (file == null || !file.isFile) throw FileNotFoundException()
        return file
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val file = file(uri)
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            val row = newRow()
            columns.forEach { column -> row.add(when (column) {
                OpenableColumns.DISPLAY_NAME -> file.name
                OpenableColumns.SIZE -> file.length()
                DocumentsContract.Document.COLUMN_LAST_MODIFIED -> file.lastModified()
                else -> null
            }) }
        }
    }

    override fun getType(uri: Uri) = "video/*"
    override fun insert(uri: Uri, values: ContentValues?): Uri = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
}
