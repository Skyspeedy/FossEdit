// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.fossedit.app.R
import org.fossedit.app.domain.SoundEffect
import org.fossedit.app.domain.SoundEffectSynth
import org.fossedit.app.media.SoundEffectPreview

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AudioEffectsDialog(dismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val preview = remember(context) { SoundEffectPreview(context) }
    val settings = remember(context) { context.getSharedPreferences("sound-effects", Context.MODE_PRIVATE) }
    var favorites by remember(settings) {
        mutableStateOf(settings.getStringSet("favorites", emptySet()).orEmpty().mapNotNullTo(mutableSetOf()) {
            runCatching { SoundEffect.valueOf(it) }.getOrNull()
        })
    }
    var recent by remember(settings) {
        mutableStateOf(settings.getString("recent", "").orEmpty().split(',').mapNotNull {
            it.takeIf(String::isNotEmpty)?.let { name -> runCatching { SoundEffect.valueOf(name) }.getOrNull() }
        }.distinct().take(5))
    }
    var favoriteOnly by remember { mutableStateOf(false) }
    var recentOnly by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var sequence by remember { mutableIntStateOf(0) }
    var requested by remember { mutableStateOf<Pair<Int, SoundEffect>?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(preview, lifecycle) {
        fun stop() { requested = null; preview.stop() }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) stop() }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { stop() }
        }
        lifecycle.addObserver(observer)
        ContextCompat.registerReceiver(context, receiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { lifecycle.removeObserver(observer); context.unregisterReceiver(receiver); stop() }
    }
    val request = requested
    LaunchedEffect(request, preview) {
        if (request == null) return@LaunchedEffect
        var playbackId: Long? = null
        try {
            val samples = withContext(Dispatchers.Default) { SoundEffectSynth.render(request.second) }
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                playbackId = preview.play(samples)
                failed = false
                recent = (listOf(request.second) + recent).distinct().take(5)
                settings.edit().putString("recent", recent.joinToString(",") { it.name }).apply()
                delay(request.second.durationMs.toLong() + 100)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: RuntimeException) { failed = true }
        finally {
            playbackId?.let { preview.stop(it) }
            if (requested == request) requested = null
        }
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.84f).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.sound_effects), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = dismiss, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                    Text(stringResource(R.string.close))
                }
            }
            Text(stringResource(R.string.sound_effects_generated), style = MaterialTheme.typography.bodySmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(!favoriteOnly && !recentOnly, {
                        favoriteOnly = false
                        recentOnly = false
                    }, label = { Text(stringResource(R.string.sound_effects_all)) })
                }
                item {
                    FilterChip(favoriteOnly, { favoriteOnly = !favoriteOnly; recentOnly = false },
                        label = { Text(stringResource(R.string.sound_effects_favorites)) })
                }
                item {
                    FilterChip(recentOnly, { recentOnly = !recentOnly; favoriteOnly = false },
                        label = { Text(stringResource(R.string.sound_effects_recent)) })
                }
            }
            if (failed) Text(stringResource(R.string.sound_preview_unavailable), color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            HorizontalDivider()
            val sounds = when {
                favoriteOnly -> SoundEffect.entries.filter { it in favorites }
                recentOnly -> recent
                else -> SoundEffect.entries.toList()
            }
            if (sounds.isEmpty()) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    Text(stringResource(R.string.sound_effects_empty), style = MaterialTheme.typography.bodySmall)
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(sounds, key = { it.name }) { effect ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(effect.label()), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(R.string.sound_effect_duration, effect.durationMs),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedButton(onClick = {
                                if (requested?.second == effect) { requested = null; preview.stop() }
                                else { sequence++; requested = sequence to effect }
                            }, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                                Text(stringResource(if (requested?.second == effect) R.string.stop_sound else R.string.preview_sound))
                            }
                            Spacer(Modifier.padding(start = 4.dp))
                            val favoriteLabel = stringResource(R.string.sound_favorite)
                            val effectLabel = stringResource(effect.label())
                            Switch(checked = effect in favorites, onCheckedChange = { selected ->
                                favorites = favorites.toMutableSet().apply { if (selected) add(effect) else remove(effect) }
                                settings.edit().putStringSet("favorites", favorites.mapTo(mutableSetOf()) { it.name }).apply()
                            }, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .semantics { contentDescription = "$favoriteLabel $effectLabel" })
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

private fun SoundEffect.label() = when (this) {
    SoundEffect.CENSOR_BEEP -> R.string.sound_censor_beep
    SoundEffect.WHOOSH -> R.string.sound_whoosh
    SoundEffect.POP -> R.string.sound_pop
    SoundEffect.CLICK -> R.string.sound_click
    SoundEffect.DING -> R.string.sound_ding
    SoundEffect.BUZZER -> R.string.sound_buzzer
    SoundEffect.RECORD_SCRATCH -> R.string.sound_record_scratch
    SoundEffect.DRUM_ROLL -> R.string.sound_drum_roll
    SoundEffect.BOOM -> R.string.sound_boom
    SoundEffect.APPLAUSE -> R.string.sound_applause
    SoundEffect.LAUGH -> R.string.sound_laugh
}
