package com.github.tvbox.osc.mobile.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.tvbox.osc.mobile.ui.modern.ModernIcons
import kotlin.math.roundToInt

@Composable
internal fun HomePushOverlay(onPush: () -> Unit, modifier: Modifier = Modifier) {
    val floating by HomePushPreferences.floating.collectAsStateWithLifecycle()
    val anchor by HomePushPreferences.anchor.collectAsStateWithLifecycle()
    if (floating) FloatingHomePush(anchor, HomePushPreferences::setAnchor, onPush, modifier)
}

/** The caller supplies the safe home content area, excluding system bars and navigation. */
@Composable
internal fun FloatingHomePush(
    anchor: HomePushAnchor,
    onAnchorChanged: (HomePushAnchor) -> Unit,
    onPush: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val maxX = with(density) { (maxWidth - 48.dp).toPx().coerceAtLeast(0f) }
        val maxY = with(density) { (maxHeight - 56.dp).toPx().coerceAtLeast(0f) }
        var drag by remember(maxX, maxY, anchor) { mutableStateOf<Offset?>(null) }
        val resting = Offset(if (anchor.right) maxX else 0f, maxY * anchor.heightFraction.coerceIn(0f, 1f))
        val position = drag ?: resting
        val x by animateFloatAsState(position.x, if (drag != null) snap() else spring(), label = "pushDock")
        val shape = RoundedCornerShape(18.dp)
        Column(
            modifier = Modifier
                .absoluteOffset { IntOffset(x.roundToInt(), position.y.roundToInt()) }
                .size(48.dp, 56.dp)
                .shadow(4.dp, shape)
                .clip(shape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("移到左侧") { onAnchorChanged(anchor.copy(right = false)); true },
                        CustomAccessibilityAction("移到右侧") { onAnchorChanged(anchor.copy(right = true)); true },
                        CustomAccessibilityAction("重置位置") { onAnchorChanged(HomePushAnchor()); true },
                    )
                }
                .pointerInput(maxX, maxY, anchor) {
                    detectDragGestures(
                        onDragStart = { drag = resting },
                        onDragCancel = { drag = null },
                        onDragEnd = {
                            val end = drag ?: resting
                            onAnchorChanged(HomePushAnchor(
                                right = end.x >= maxX / 2,
                                heightFraction = if (maxY > 0f) (end.y / maxY).coerceIn(0f, 1f) else anchor.heightFraction,
                            ))
                            drag = null
                        },
                    ) { change, delta ->
                        change.consume()
                        val next = (drag ?: resting) + delta
                        drag = Offset(next.x.coerceIn(0f, maxX), next.y.coerceIn(0f, maxY))
                    }
                }
                .clickable(role = Role.Button, onClickLabel = "打开推送", onClick = onPush),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            Icon(ModernIcons.Push, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(21.dp))
            Text("推送", color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 10.sp)
        }
    }
}
