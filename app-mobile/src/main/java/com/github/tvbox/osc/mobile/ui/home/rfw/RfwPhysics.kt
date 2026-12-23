package com.github.tvbox.osc.mobile.ui.home.rfw

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Density
import kotlin.math.abs
import kotlin.math.round

/*
 * Flutter 手感参数。数值取自 Flutter 框架源码：
 *   kLongPressTimeout = 500ms、kDoubleTapTimeout = 300ms（触摸判定阈值 Flutter 在 Android 上直接取系统值，不改）；
 *   ScrollPhysics 默认弹簧 SpringDescription.withDampingRatio(mass: 0.5, stiffness: 100, ratio: 1.1)；
 *   PageScrollPhysics：松手速度超过容差（约 1/(0.05·dpr) 逻辑像素/秒）就朝速度方向翻一页，否则就近吸附。
 */

/** Flutter 的手势判定参数（逻辑像素 → px） */
internal fun flutterViewConfiguration(base: ViewConfiguration, density: Density): ViewConfiguration =
    object : ViewConfiguration by base {
        override val longPressTimeoutMillis: Long get() = 500L
        override val doubleTapTimeoutMillis: Long get() = 300L
    }

/** Compose spring 按单位质量计：stiffness = k / m = 100 / 0.5 */
private val FlutterPageSpring = spring<Float>(dampingRatio = 1.1f, stiffness = 200f)

/** PageScrollPhysics + ScrollSpringSimulation 的复刻 */
@Composable
internal fun rememberFlutterPageFling(state: PagerState): TargetedFlingBehavior {
    val density = LocalDensity.current
    return remember(state, density) {
        object : TargetedFlingBehavior {
            override suspend fun ScrollScope.performFling(
                initialVelocity: Float,
                onRemainingDistanceUpdated: (Float) -> Unit,
            ): Float {
                val info = state.layoutInfo
                val pageSize = (info.pageSize + info.pageSpacing).toFloat()
                if (pageSize <= 0f) return initialVelocity
                val position = state.currentPage + state.currentPageOffsetFraction
                // Tolerance.velocity = 1 / (0.050 * devicePixelRatio) 逻辑像素/秒
                val tolerance = (1f / (0.05f * density.density)) * density.density
                val page = when {
                    initialVelocity < -tolerance -> position - 0.5f
                    initialVelocity > tolerance -> position + 0.5f
                    else -> position
                }
                val maxPage = (state.pageCount - 1).coerceAtLeast(0).toFloat()
                val target = round(page).coerceIn(0f, maxPage)
                val distance = (target - position) * pageSize
                if (abs(distance) < 0.5f) {
                    onRemainingDistanceUpdated(0f)
                    return 0f
                }
                var consumed = 0f
                var velocityLeft = 0f
                animate(0f, distance, initialVelocity, FlutterPageSpring) { value, velocity ->
                    val delta = value - consumed
                    val used = scrollBy(delta)
                    consumed += used
                    velocityLeft = velocity
                    onRemainingDistanceUpdated(distance - consumed)
                    // 只有真的一点都滚不动（到头了）才停；翻页途中重排导致少吃几个像素时继续，避免停在两页之间
                    if (abs(delta) > 0.5f && abs(used) < 0.01f) throw kotlinx.coroutines.CancellationException("edge")
                }
                return if (abs(consumed - distance) < 1f) 0f else velocityLeft
            }
        }
    }
}
