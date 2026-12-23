package com.github.tvbox.osc.mobile.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.mobile.data.HomeUiState
import kotlinx.coroutines.delay

/**
 * 刷新反馈（原生首页下拉刷新、主题首页刷新共用）。
 * 刷新时旧内容留在屏幕上，数据没变的话界面一点不动，用户会以为没执行，所以：
 *  - 指示器至少转 [MIN_SPIN_MS]，接口秒回也能看到它转过；
 *  - 结束后 [pulse] 从 0 播到 1，列表按屏幕上的行依次淡入上浮（[refreshEntrance]）。
 */
@Stable
class RefreshFeedback internal constructor() {
    internal val anim = Animatable(1f)
    var holding by mutableStateOf(false)
        internal set
    internal var startedAt = 0L
    internal var wasRefreshing = false

    /** 0 → 1 的入场进度，1 表示静止 */
    val pulse: State<Float> get() = anim.asState()

    /** 指示器还在「最短转动时间」里时，对外仍报告正在刷新 */
    fun shown(state: HomeUiState): HomeUiState =
        if (holding && !state.refreshing) state.copy(refreshing = true) else state

    companion object {
        const val MIN_SPIN_MS = 650L
        const val PULSE_MS = 560
    }
}

@Composable
fun rememberRefreshFeedback(refreshing: Boolean): RefreshFeedback {
    val fb = remember { RefreshFeedback() }
    LaunchedEffect(refreshing) {
        if (refreshing) {
            if (!fb.wasRefreshing) fb.startedAt = System.currentTimeMillis()
            fb.wasRefreshing = true
            fb.holding = true
        } else if (fb.wasRefreshing) {
            val remain = RefreshFeedback.MIN_SPIN_MS - (System.currentTimeMillis() - fb.startedAt)
            if (remain > 0) delay(remain)
            fb.wasRefreshing = false
            fb.holding = false
            fb.anim.snapTo(0f)
            fb.anim.animateTo(1f, tween(RefreshFeedback.PULSE_MS, easing = LinearEasing))
        } else {
            fb.holding = false
        }
    }
    return fb
}

/** 原生首页列表读它做刷新入场；没有就不做 */
val LocalRefreshPulse = androidx.compose.runtime.compositionLocalOf<State<Float>?> { null }

/** 第 [rel] 个可见行的入场：每行晚 45ms，300ms 淡入并上浮 14dp（easeOutCubic）；只在绘制阶段读进度 */
private fun Modifier.entrance(pulse: State<Float>, rel: () -> Int): Modifier = this.then(
    Modifier.graphicsLayer {
        val p = pulse.value
        if (p < 1f) {
            val t = ((p * RefreshFeedback.PULSE_MS - rel().coerceIn(0, 8) * 45f) / 300f).coerceIn(0f, 1f)
            val e = 1f - (1f - t) * (1f - t) * (1f - t)
            alpha = e
            translationY = (1f - e) * 14.dp.toPx()
        }
    },
)

/** LazyColumn 里第 [index] 项 */
fun Modifier.refreshEntrance(pulse: State<Float>, index: Int, list: LazyListState): Modifier =
    entrance(pulse) { index - list.firstVisibleItemIndex }

/** LazyVerticalGrid 里第 [index] 项：按行算延迟 */
fun Modifier.refreshEntrance(pulse: State<Float>, index: Int, columns: Int, grid: LazyGridState): Modifier =
    entrance(pulse) {
        val c = columns.coerceAtLeast(1)
        index / c - grid.firstVisibleItemIndex / c
    }
