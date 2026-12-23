package com.github.tvbox.osc.mobile.ui.player

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * 长按控件显示标题气泡：长按按钮 400ms 出提示，按住保持、抬手消失，且不触发按钮自身的点击。
 */
internal object PeekTooltipState {
    var visible by mutableStateOf(false)
    var text by mutableStateOf("")
    var anchor by mutableStateOf(IntRect.Zero)
    private val handler = Handler(Looper.getMainLooper())
    private val hideTask = Runnable { visible = false }

    fun show(text: String, anchor: IntRect) {
        PeekTooltipState.anchor = anchor
        if (PeekTooltipState.text == text && visible) {
            handler.removeCallbacks(hideTask)
            handler.postDelayed(hideTask, 1500)
            return
        }
        PeekTooltipState.text = text
        visible = true
        handler.removeCallbacks(hideTask)
        handler.postDelayed(hideTask, 1500)
    }

    fun hide() {
        handler.removeCallbacks(hideTask)
        visible = false
    }
}

/**
 * 给控件按钮加长按标题。
 *
 * 必须走 Initial pass 自实现长按：同节点的 clickable（更内层）会在 Main pass
 * 先消费按下事件，detectTapGestures 看到已消费的按下会直接取消长按。
 * Initial pass 在 clickable 消费之前，能看到干净的按下；长按触发后消费后续事件，
 * 抬起不再引发点击（和 Flutter Tooltip 长按行为一致）。
 */
internal fun Modifier.peekTooltip(label: String): Modifier = composed {
    var anchorInRoot by remember { mutableStateOf(IntRect.Zero) }
    this
        .onGloballyPositioned { coords ->
            val bounds = coords.boundsInRoot()
            anchorInRoot = IntRect(bounds.left.roundToInt(), bounds.top.roundToInt(), bounds.right.roundToInt(), bounds.bottom.roundToInt())
        }
        .pointerInput(label) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var shown = false
                var distance = 0f
                var lastPos = down.position
                val slop = viewConfiguration.touchSlop
                val longPressMs = viewConfiguration.longPressTimeoutMillis
                while (true) {
                    val event = if (shown) {
                        awaitPointerEvent(PointerEventPass.Initial)
                    } else {
                        withTimeoutOrNull(50L) { awaitPointerEvent(PointerEventPass.Initial) }
                    }
                    if (event == null) {
                        // 按住完全不动（鼠标）没有后续事件，靠超时推进判定
                        if (!shown && SystemClock.uptimeMillis() - down.uptimeMillis >= longPressMs) {
                            shown = true
                            PeekTooltipState.show(
                                label,
                                anchorInRoot,
                            )
                        }
                        continue
                    }
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null) {
                        if (event.changes.all { !it.pressed }) break
                        continue
                    }
                    if (!change.pressed) {
                        if (shown) {
                            change.consume()
                            PeekTooltipState.hide()
                        }
                        break
                    }
                    distance += (change.position - lastPos).getDistance()
                    lastPos = change.position
                    if (shown) {
                        // 提示期间吃掉事件：按钮点击和手势层长按倍速都不再触发
                        change.consume()
                    } else {
                        if (change.isConsumed || distance > slop) break
                        if (change.uptimeMillis - down.uptimeMillis >= longPressMs) {
                            shown = true
                            PeekTooltipState.show(
                                label,
                                anchorInRoot,
                            )
                        }
                    }
                }
            }
        }
}

/** 按真实文字尺寸放置气泡，底部空间不足时翻到按钮上方，并留在播放器安全区内。 */
@Composable
internal fun PeekTooltipOverlay() {
    val visible = PeekTooltipState.visible
    val text = PeekTooltipState.text
    val anchor = PeekTooltipState.anchor
    var origin by remember { mutableStateOf(Offset.Zero) }
    Layout(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(5f)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(8.dp)
            .onGloballyPositioned { origin = it.positionInRoot() },
        content = {
            if (visible) Text(
                text = text,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xE614171B))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        },
    ) { measurables, constraints ->
        val bubble = measurables.firstOrNull()?.measure(
            Constraints(maxWidth = constraints.maxWidth, maxHeight = constraints.maxHeight),
        )
        val localAnchor = anchor.translate(IntOffset(-origin.x.roundToInt(), -origin.y.roundToInt()))
        val position = bubble?.let {
            playerTooltipPosition(localAnchor, IntSize(constraints.maxWidth, constraints.maxHeight), IntSize(it.width, it.height), 6.dp.roundToPx())
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            if (bubble != null && position != null) bubble.place(position)
        }
    }
}
