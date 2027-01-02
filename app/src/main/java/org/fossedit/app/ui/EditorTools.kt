// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Simple, project-authored line icons. Labels remain the accessible names of tools. */
internal enum class EditorSymbol(val drawing: String) {
    SPLIT("M9,3 L9,21 M15,3 L15,21 M5,7 L2,7 L2,17 L5,17 M19,7 L22,7 L22,17 L19,17"),
    TRIM("M7,3 L3,3 L3,21 L7,21 M17,3 L21,3 L21,21 L17,21 M8,12 L16,12"),
    CROP("M6,2 L6,18 L22,18 M2,6 L18,6 L18,22"),
    TIME("M12,3 A9,9 0,1 1,11.99 3 M12,7 L12,12 L16,14"),
    REVERSE("M10,6 L3,12 L10,18 Z M21,6 L14,12 L21,18 Z"),
    SOUND("M3,9 L3,15 M7,5 L7,19 M12,2 L12,22 M17,6 L17,18 M21,9 L21,15"),
    COPY("M8,8 L21,8 L21,21 L8,21 Z M4,16 L3,16 L3,3 L16,3 L16,4"),
    JOIN("M8,5 L3,5 L3,19 L8,19 M16,5 L21,5 L21,19 L16,19 M7,12 L17,12 M10,9 L7,12 L10,15 M14,9 L17,12 L14,15"),
    DELETE("M3,6 L21,6 M9,6 L9,3 L15,3 L15,6 M6,6 L7,21 L17,21 L18,6 M10,10 L10,17 M14,10 L14,17"),
    EARLIER("M3,5 L3,19 M14,5 L7,12 L14,19 M7,12 L21,12"),
    LATER("M21,5 L21,19 M10,5 L17,12 L10,19 M3,12 L17,12"),
    SEARCH("M17,10 A7,7 0,1 1,3 10 A7,7 0,1 1,17 10 M15,15 L21,21"),
    PROJECTS("M2,6 L2,20 L22,20 L22,6 L12,6 L9,3 L2,3 Z"),
    INFO("M12,3 A9,9 0,1 1,11.99 3 M12,11 L12,17 M12,7 L12,8"),
    SETTINGS("M3,6 L21,6 M3,18 L21,18 M3,12 L21,12 M8,3 L8,9 M16,9 L16,15 M9,15 L9,21"),
    CLOSE("M5,5 L19,19 M19,5 L5,19"),
    PLAY("M7,3 L21,12 L7,21 Z"),
    PAUSE("M7,3 L7,21 M17,3 L17,21"),
    ADD("M12,3 L12,21 M3,12 L21,12"),
    UNDO("M8,4 L3,9 L8,14 M3,9 L15,9 A6,6 0,0 1,15 21"),
    REDO("M16,4 L21,9 L16,14 M21,9 L9,9 A6,6 0,0 0,9 21"),
}

@Composable
internal fun EditorIconButton(
    @StringRes label: Int,
    symbol: EditorSymbol,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val description = stringResource(label)
    IconButton(onClick = onClick, enabled = enabled,
        modifier = modifier.size(48.dp).semantics { contentDescription = description }) { EditorGlyph(symbol) }
}

@Composable
internal fun EditorGlyph(symbol: EditorSymbol, modifier: Modifier = Modifier) {
    val path = remember(symbol) { PathParser().parsePathString(symbol.drawing).toPath() }
    val color = LocalContentColor.current
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl &&
        symbol in setOf(EditorSymbol.EARLIER, EditorSymbol.LATER, EditorSymbol.UNDO, EditorSymbol.REDO)
    Canvas(modifier.size(24.dp)) {
        scale(if (mirrored) -1f else 1f, 1f) {
            scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
                drawPath(path, color, style = Stroke(width = 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
internal fun EditorToolButton(
    @StringRes label: Int,
    symbol: EditorSymbol,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(8.dp),
        modifier = modifier.widthIn(min = 76.dp, max = 132.dp).heightIn(min = 76.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            EditorGlyph(symbol)
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
