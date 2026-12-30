// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import org.fossedit.app.actions.EditorAction
import org.fossedit.app.actions.LocalContentUri
import org.fossedit.app.model.Problem
import org.fossedit.app.ui.EditorScreen

@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {
    private val editor: EditorViewModel by viewModels()

    private val picker = registerForActivityResult(object : ActivityResultContracts.OpenDocument() {
        override fun createIntent(context: Context, input: Array<String>): Intent =
            super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
    }) { uri ->
        if (uri != null) {
            val source = runCatching { LocalContentUri(uri.toString()) }.getOrNull()
            if (source == null) editor.report(Problem.LOCAL_VIDEO)
            else editor.submit(EditorAction.ImportVideo(source))
        }
    }

    private val legacyStorage = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) exportSelected() else editor.report(Problem.PERMISSION)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A short visible identifier distinguishes in-place updates, including on Android 8.
        @Suppress("DEPRECATION")
        val buildNumber = packageManager.getPackageInfo(packageName, 0).versionCode
        setContent {
            val state by editor.state.collectAsStateWithLifecycle()
            DisposableEffect(state.task != null) {
                if (state.task != null) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            EditorScreen(
                state = state,
                buildNumber = buildNumber,
                player = editor.player,
                onAction = editor::submit,
                onImport = { picker.launch(arrayOf("video/*")) },
                onExport = {
                    if (Build.VERSION.SDK_INT <= 28 &&
                        checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                        legacyStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else exportSelected()
                },
            )
        }
    }

    private fun exportSelected() {
        val state = editor.state.value
        state.project?.let { editor.submit(EditorAction.ExportMp4(it.id, it.revision, state.output)) }
            ?: editor.report(Problem.SELECT_VIDEO)
    }

    override fun onStart() {
        super.onStart()
        editor.onEditorVisible()
    }

    override fun onStop() {
        if (!isChangingConfigurations) editor.onEditorHidden()
        super.onStop()
    }
}
