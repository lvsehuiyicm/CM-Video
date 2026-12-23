package com.github.tvbox.osc.mobile.ui.node

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Fullscreen browser controls. Only the ball receives touches while the menu is closed. */
@Composable
internal fun WebviewFloatingControls(
    onBack: () -> Unit,
    onForward: () -> Unit,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onReload: () -> Unit,
    onExitFullscreen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Fractions keep the ball on screen after rotation, resizing or opening the keyboard.
    var xFraction by rememberSaveable { mutableFloatStateOf(1f) }
    var yFraction by rememberSaveable { mutableFloatStateOf(0.65f) }
    var expanded by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var idle by remember { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }

    LaunchedEffect(interaction, expanded, dragging) {
        idle = false
        if (!expanded && !dragging) {
            delay(2800)
            idle = true
        }
    }
    BackHandler(enabled = expanded) { expanded = false }
    val alpha by animateFloatAsState(
        targetValue = if (idle) 0.42f else 0.92f,
        animationSpec = tween(250),
        label = "webviewBallAlpha",
    )

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime))
            .padding(8.dp),
    ) {
        val density = LocalDensity.current
        val ballSize = minOf(52.dp, maxWidth, maxHeight).coerceAtLeast(0.dp)
        val ballPx = with(density) { ballSize.toPx() }
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val maxX = (widthPx - ballPx).coerceAtLeast(0f)
        val maxY = (heightPx - ballPx).coerceAtLeast(0f)
        val ballX by animateFloatAsState(
            targetValue = xFraction.coerceIn(0f, 1f) * maxX,
            animationSpec = if (dragging) snap() else spring(dampingRatio = 0.85f, stiffness = 650f),
            label = "webviewBallDock",
        )
        val ballY = yFraction.coerceIn(0f, 1f) * maxY

        if (expanded) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures { expanded = false }
            })
        }

        val ballShape = RoundedCornerShape(18.dp)
        Box(
            modifier = Modifier
                .offset { IntOffset(ballX.coerceIn(0f, maxX).roundToInt(), ballY.roundToInt()) }
                .size(ballSize)
                .graphicsLayer { this.alpha = alpha }
                .shadow(6.dp, ballShape)
                .clip(ballShape)
                .background(Color(0xFF303034))
                .testTag("webviewFloatingBall")
                .semantics {
                    contentDescription = "网页悬浮球"
                    stateDescription = if (expanded) "菜单已展开" else "可拖动，点击打开网页控制"
                }
                .pointerInput(maxX, maxY) {
                    fun dock() {
                        xFraction = if (xFraction < 0.5f) 0f else 1f
                        dragging = false
                        interaction++
                    }
                    detectDragGestures(
                        onDragStart = {
                            if (maxX > 0f) xFraction = ballX / maxX
                            dragging = true
                            expanded = false
                            interaction++
                        },
                        onDragEnd = { dock() },
                        onDragCancel = { dock() },
                    ) { change, amount ->
                        change.consume()
                        if (maxX > 0f) xFraction = (xFraction + amount.x / maxX).coerceIn(0f, 1f)
                        if (maxY > 0f) yFraction = (yFraction + amount.y / maxY).coerceIn(0f, 1f)
                    }
                }
                .clickable(role = Role.Button, onClickLabel = "打开网页控制") {
                    expanded = !expanded
                    interaction++
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize().padding(9.dp)) {
                val radius = size.minDimension / 2f
                drawCircle(Color.White.copy(alpha = 0.25f), radius)
                drawCircle(Color.White.copy(alpha = 0.45f), radius * 0.79f)
                drawCircle(Color.White.copy(alpha = 0.95f), radius * 0.57f)
            }
        }

        if (expanded) {
            val menuWidth = minOf(264.dp, maxWidth)
            val menuHeight = minOf(180.dp, maxHeight)
            val menuWidthPx = with(density) { menuWidth.toPx() }
            val menuHeightPx = with(density) { menuHeight.toPx() }
            val gapPx = with(density) { 12.dp.toPx() }
            val menuX = (if (xFraction >= 0.5f) ballX + ballPx - menuWidthPx else ballX)
                .coerceIn(0f, (widthPx - menuWidthPx).coerceAtLeast(0f))
            val menuY = (if (ballY >= menuHeightPx + gapPx) ballY - menuHeightPx - gapPx
                else ballY + ballPx + gapPx)
                .coerceIn(0f, (heightPx - menuHeightPx).coerceAtLeast(0f))
            fun action(callback: () -> Unit) {
                expanded = false
                interaction++
                callback()
            }
            Column(
                modifier = Modifier
                    .offset { IntOffset(menuX.roundToInt(), menuY.roundToInt()) }
                    .width(menuWidth)
                    .heightIn(max = menuHeight)
                    .shadow(14.dp, RoundedCornerShape(26.dp))
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xF52B2B30))
                    .testTag("webviewFloatingMenu")
                    // Empty space inside the panel also belongs to the menu, not the webpage.
                    .pointerInput(Unit) { detectTapGestures {} }
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FloatingAction("后退", Icons.AutoMirrored.Rounded.ArrowBack, canGoBack, Modifier.weight(1f)) { action(onBack) }
                    FloatingAction("刷新", Icons.Rounded.Refresh, true, Modifier.weight(1f)) { action(onReload) }
                    FloatingAction("前进", Icons.AutoMirrored.Rounded.ArrowForward, canGoForward, Modifier.weight(1f)) { action(onForward) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FloatingAction("退出全屏", Icons.Rounded.FullscreenExit, true, Modifier.weight(1f)) { action(onExitFullscreen) }
                    FloatingAction("关闭网页", Icons.Rounded.Close, true, Modifier.weight(1f)) { action(onClose) }
                    FloatingAction("收起", Icons.Rounded.KeyboardArrowDown, true, Modifier.weight(1f)) { action {} }
                }
            }
        }
    }
}

@Composable
private fun FloatingAction(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val tint = Color.White.copy(alpha = if (enabled) 0.96f else 0.3f)
    Column(
        modifier
            .height(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(25.dp))
        Text(label, color = tint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
