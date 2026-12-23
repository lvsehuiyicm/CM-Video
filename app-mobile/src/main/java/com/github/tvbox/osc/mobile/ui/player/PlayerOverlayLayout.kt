package com.github.tvbox.osc.mobile.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.mobile.ui.theme.LocalAccentTones

/** All coordinates are relative to the same safe area, including in an embedded player. */
internal fun playerTooltipPosition(anchor: IntRect, available: IntSize, bubble: IntSize, gap: Int): IntOffset {
    val maxX = (available.width - bubble.width).coerceAtLeast(0)
    val maxY = (available.height - bubble.height).coerceAtLeast(0)
    val below = anchor.bottom + gap
    val above = anchor.top - gap - bubble.height
    val y = if (below <= maxY) below else above
    return IntOffset((anchor.center.x - bubble.width / 2).coerceIn(0, maxX), y.coerceIn(0, maxY))
}

/** The mini progress bar is visible only while playback controls are hidden. */
internal fun showPlayerMiniProgress(mode: Int, fullscreen: Boolean, controlsVisible: Boolean, pip: Boolean, duration: Long): Boolean =
    !controlsVisible && !pip && duration > 0 && (mode == 0 || mode == 1 && !fullscreen)

@Composable
internal fun PlayerMiniProgress(
    progress: Float,
    fullscreen: Boolean,
    modifier: Modifier = Modifier,
    buffered: Float = 0f,
) {
    val accent = LocalAccentTones.current.dark
    val played = progress.coerceIn(0f, 1f)
    val edgePadding = if (fullscreen) {
        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 12.dp)
    } else Modifier
    Canvas(
        modifier.fillMaxWidth()
            .then(edgePadding)
            .height(2.dp)
            .progressSemantics(played),
    ) {
        drawRect(Color.DarkGray.copy(alpha = 0.72f))
        drawRect(accent.copy(alpha = 0.38f), size = size.copy(width = size.width * buffered.coerceIn(0f, 1f)))
        drawRect(accent, size = size.copy(width = size.width * played))
    }
}
