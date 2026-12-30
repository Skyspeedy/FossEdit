// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.media

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.fossedit.app.domain.ExportPolicy
import org.fossedit.app.domain.TaskControl
import org.fossedit.app.domain.copyWithProgress
import org.fossedit.app.model.MediaFailure
import org.fossedit.app.model.Problem
import org.fossedit.app.model.TaskProgress
import org.fossedit.app.model.TaskStep

/** Writes only newly created local outputs. Never accepts a user source as a writable destination. */
class LocalOutputStore(private val context: Context) {
    private val resolver = context.contentResolver
    // A cleanup receipt, not project/media/edit-history storage. It never leaves this device.
    private val receipts by lazy { context.getSharedPreferences("stage1-output-cleanup", Context.MODE_PRIVATE) }
    private val relativeFolder = "${Environment.DIRECTORY_MOVIES}/FossEdit/"

    suspend fun save(temp: File, control: TaskControl, progress: (TaskProgress) -> Unit): String = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= 29) saveMediaStore(temp, control, progress) else saveLegacy(temp, control, progress)
    }

    /** Called once before accepting tasks, so it cannot race an active export. */
    @Suppress("DEPRECATION")
    fun cleanInterruptedOutputs(): Boolean {
        var cleaned = false
        if (Build.VERSION.SDK_INT >= 29) {
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val where = "${MediaStore.MediaColumns.IS_PENDING}=1 AND " +
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND " +
                "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=?"
            val cursor = resolver.query(collection, arrayOf(MediaStore.Video.Media._ID), where,
                arrayOf(relativeFolder, context.packageName), null) ?: throw MediaFailure(Problem.CLEANUP)
            cursor.use {
                val pending = mutableListOf<Long>()
                while (cursor.moveToNext()) pending += cursor.getLong(0)
                for (id in pending) {
                    deletePending(ContentUris.withAppendedId(collection, id))
                    cleaned = true
                }
            }
        } else if (context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            val path = receipts.getString("legacy_partial", null)
            if (path != null) {
                val file = File(path)
                val folder = legacyFolder().canonicalFile
                if (file.canonicalFile.parentFile != folder ||
                    !file.name.startsWith(ExportPolicy.LEGACY_PART_PREFIX) || !file.name.endsWith(".mp4")) {
                    throw MediaFailure(Problem.CLEANUP)
                }
                if (file.exists() && !file.delete()) throw MediaFailure(Problem.CLEANUP)
                if (!receipts.edit().remove("legacy_partial").commit()) throw MediaFailure(Problem.CLEANUP)
                cleaned = true
            }
        }
        return cleaned
    }

    @androidx.annotation.RequiresApi(29)
    private suspend fun saveMediaStore(temp: File, control: TaskControl, progress: (TaskProgress) -> Unit): String {
        val name = ExportPolicy.newFileName()
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeFolder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val output = resolver.insert(collection, values) ?: throw MediaFailure(Problem.SAVE)
        var committed = false
        try {
            val jobContext = currentCoroutineContext()
            FileInputStream(temp).use { input ->
                resolver.openOutputStream(output, "w")?.use { destination ->
                    val bytes = copyWithProgress(input, destination, temp.length(),
                        { jobContext.ensureActive(); control.checkCancelled() },
                        { written, total -> progress(TaskProgress(TaskStep.SAVING, ExportPolicy.progress(written, total))) })
                    if (bytes != temp.length()) throw MediaFailure(Problem.SAVE)
                } ?: throw MediaFailure(Problem.SAVE)
            }
            jobContext.ensureActive()
            control.beginCommit()
            progress(TaskProgress(TaskStep.FINISHING, cancellable = false))
            withContext(NonCancellable) {
                val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                if (resolver.update(output, publish, null, null) != 1) throw MediaFailure(Problem.SAVE)
                committed = true
                control.recordSaved(name)
            }
            return name
        } finally {
            if (!committed) withContext(NonCancellable) {
                deletePending(output)
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun saveLegacy(temp: File, control: TaskControl, progress: (TaskProgress) -> Unit): String {
        if (context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            throw MediaFailure(Problem.PERMISSION)
        }
        cleanInterruptedOutputs()
        val folder = legacyFolder()
        if (!folder.isDirectory && !folder.mkdirs()) throw MediaFailure(Problem.SAVE)
        val name = ExportPolicy.newFileName()
        val finished = File(folder, name)
        val partial = File(folder, ExportPolicy.LEGACY_PART_PREFIX + name)
        if (finished.exists() || partial.exists()) throw MediaFailure(Problem.SAVE)
        var committed = false
        var ownsPartial = false
        try {
            if (!receipts.edit().putString("legacy_partial", partial.absolutePath).commit()) {
                throw MediaFailure(Problem.SAVE)
            }
            if (!partial.createNewFile()) throw MediaFailure(Problem.SAVE)
            ownsPartial = true
            val jobContext = currentCoroutineContext()
            FileInputStream(temp).use { input ->
                FileOutputStream(partial).use { output ->
                    val bytes = copyWithProgress(input, output, temp.length(),
                        { jobContext.ensureActive(); control.checkCancelled() },
                        { written, total -> progress(TaskProgress(TaskStep.SAVING, ExportPolicy.progress(written, total))) })
                    if (bytes != temp.length()) throw MediaFailure(Problem.SAVE)
                    output.fd.sync()
                }
            }
            jobContext.ensureActive()
            control.beginCommit()
            progress(TaskProgress(TaskStep.FINISHING, cancellable = false))
            withContext(NonCancellable) {
                // No REPLACE_EXISTING: an existing destination must make this fail.
                Files.move(partial.toPath(), finished.toPath())
                committed = true
                control.recordSaved(name)
                if (!receipts.edit().remove("legacy_partial").commit()) throw MediaFailure(Problem.CLEANUP)
                MediaScannerConnection.scanFile(context, arrayOf(finished.absolutePath), arrayOf("video/mp4"), null)
            }
            return name
        } finally {
            if (!committed) withContext(NonCancellable) {
                if (ownsPartial && partial.exists() && !partial.delete()) throw MediaFailure(Problem.CLEANUP)
                if (!receipts.edit().remove("legacy_partial").commit()) throw MediaFailure(Problem.CLEANUP)
            }
        }
    }

    private fun deletePending(uri: android.net.Uri) {
        val removed = runCatching { resolver.delete(uri, null, null) }.getOrNull()
        if (removed != 1) throw MediaFailure(Problem.CLEANUP)
    }

    @Suppress("DEPRECATION")
    private fun legacyFolder() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "FossEdit")
}
