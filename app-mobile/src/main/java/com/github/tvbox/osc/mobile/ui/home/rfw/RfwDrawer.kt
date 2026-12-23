package com.github.tvbox.osc.mobile.ui.home.rfw

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * PeekDrawer（壳子扩展）：抽屉 / 底部弹层。
 *
 *   widget Chrome { drawer: false } = Stack(children: [
 *     GestureDetector(onTap: set state.drawer = true, child: ...),
 *     PeekDrawer(
 *       open: state.drawer,                     // 开关，配合 widget 本地状态
 *       side: "bottom",                         // bottom / top / left / right
 *       onDismiss: set state.drawer = false,    // 点遮罩、系统返回、往外拖时触发
 *       scrimColor: 0x73000000,
 *       duration: 300,
 *       child: ...,                             // 抽屉本体：上下抽屉自己定高度，左右抽屉自己定宽度
 *     ),
 *   ]);
 *
 * 盖在整个界面最上层（包括壳子的底部导航），自身不占布局位置，写在哪一层都行。
 * 里面的 SafeArea 按真实系统栏避让。抽屉本体可以往外拖动关闭。
 */
@Composable
internal fun PeekDrawer(e: RfwElement, modifier: Modifier) {
    val open = e.bool("open") == true
    val side = (e.string("side") ?: "bottom").trim().lowercase()
    val scrim = RfwArgs.color(e.args["scrimColor"]) ?: Color(0x73000000)
    val duration = (e.int("duration") ?: 300).coerceIn(0, 2000)
    val dispatch by rememberUpdatedState(LocalRfwEvents.current)
    val dismissEvent by rememberUpdatedState(e.event("onDismiss"))
    val child = e.child()
    FConstrained(RBoxConstraints.tightFor(0f, 0f), modifier, null)
    // 缩略图 / 检查模式不弹出
    if (LocalRfwStatic.current || LocalRfwInspector.current != null) return

    val visible = remember { MutableTransitionState(false) }
    visible.targetState = open
    if (!visible.currentState && !visible.targetState) return

    val viewPadding = LocalRfwViewPadding.current
    val hostView = LocalView.current
    val dismiss: () -> Unit = { dismissEvent?.let(dispatch) }

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                w.setDimAmount(0f)
                w.setWindowAnimations(0)
                w.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                if (Build.VERSION.SDK_INT >= 28) {
                    w.attributes = w.attributes.apply {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                @Suppress("DEPRECATION")
                run {
                    w.statusBarColor = android.graphics.Color.TRANSPARENT
                    w.navigationBarColor = android.graphics.Color.TRANSPARENT
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    w.isNavigationBarContrastEnforced = false
                    w.isStatusBarContrastEnforced = false
                }
                // 系统栏图标深浅跟主界面一致，弹出时不闪
                val hostWindow = (hostView.context as? Activity)?.window
                if (hostWindow != null) {
                    val src = WindowCompat.getInsetsController(hostWindow, hostView)
                    val dst = WindowCompat.getInsetsController(w, view)
                    dst.isAppearanceLightStatusBars = src.isAppearanceLightStatusBars
                    dst.isAppearanceLightNavigationBars = src.isAppearanceLightNavigationBars
                }
            }
            onDispose {}
        }
        CompositionLocalProvider(LocalRfwMediaPadding provides viewPadding) {
            Box(Modifier.fillMaxSize()) {
                AnimatedVisibility(visible, enter = fadeIn(tween(duration)), exit = fadeOut(tween(duration))) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(scrim)
                            .pointerInput(Unit) { detectTapGestures { dismiss() } },
                    )
                }
                DrawerPanel(side, duration, visible, child, open, dismiss)
            }
        }
    }
}

@Composable
private fun BoxScope.DrawerPanel(
    side: String,
    duration: Int,
    visible: MutableTransitionState<Boolean>,
    child: RfwElement?,
    open: Boolean,
    dismiss: () -> Unit,
) {
    val horizontal = side == "left" || side == "right" || side == "start" || side == "end"
    val sign = when (side) {
        "left", "start", "top" -> -1f
        else -> 1f
    }
    val align = when (side) {
        "left", "start" -> Alignment.CenterStart
        "right", "end" -> Alignment.CenterEnd
        "top" -> Alignment.TopCenter
        else -> Alignment.BottomCenter
    }
    val spec = tween<IntOffset>(duration, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
    val enter = if (horizontal) slideInHorizontally(spec) { (it * sign).roundToInt() }
    else slideInVertically(spec) { (it * sign).roundToInt() }
    val exit = if (horizontal) slideOutHorizontally(spec) { (it * sign).roundToInt() }
    else slideOutVertically(spec) { (it * sign).roundToInt() }

    // 往外拖关闭：超过 25% 或甩得够快就关，否则弹回
    val drag = remember { Animatable(0f) }
    var extent by remember { mutableIntStateOf(1) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(open) { if (open) drag.snapTo(0f) }
    val dragState = rememberDraggableState { delta ->
        scope.launch { drag.snapTo(((drag.value + delta) * sign).coerceAtLeast(0f) * sign) }
    }
    AnimatedVisibility(visible, modifier = Modifier.align(align), enter = enter, exit = exit) {
        Box(
            Modifier
                .onSizeChanged { extent = (if (horizontal) it.width else it.height).coerceAtLeast(1) }
                .offset {
                    val v = drag.value.roundToInt()
                    if (horizontal) IntOffset(v, 0) else IntOffset(0, v)
                }
                .draggable(
                    dragState,
                    if (horizontal) Orientation.Horizontal else Orientation.Vertical,
                    onDragStopped = { velocity ->
                        val outward = drag.value * sign
                        if (outward > extent * 0.25f || velocity * sign > 1400f) dismiss()
                        else drag.animateTo(0f, tween(220))
                    },
                )
                // 吃掉面板上的空白点击，别穿透到遮罩把自己关掉
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            RfwNode(child)
        }
    }
}
