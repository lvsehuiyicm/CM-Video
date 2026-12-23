package com.github.tvbox.osc.mobile.ui.anim

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import com.github.tvbox.osc.mobile.ui.theme.ThemeState

/**
 * 全 App 统一的界面切换动画规范。
 *
 * 之前各处混用：默认弹簧纯位移、自造 160ms 曲线、硬切、瞬间弹出，
 * 现在所有页面/子页面/弹层切换共用同一时长与缓动（Material emphasized：
 * 快出慢收），只是几何不同——页面左右滑、底部面板升起、右侧面板滑入、
 * 底部 tab 淡入淡出。
 */
object AppMotion {
    private const val BaseDuration = 320

    /** 统一时长（毫秒），随主题设置里的动画速度缩放，关闭时为 0 */
    val Duration: Int get() = (BaseDuration * ThemeState.config.value.motion.factor).toInt()

    /** 统一缓动：Material emphasized（快出慢收） */
    val Easing = CubicBezierEasing(0.20f, 0.0f, 0.0f, 1.0f)

    fun <T> spec(): TweenSpec<T> = tween(durationMillis = Duration, easing = Easing)

    /**
     * 页面前进：新页从右缘整幅滑入并淡入，旧页左移 1/4 视差。
     * 旧页不淡出，避免半透时露出容器底色造成闪暗。
     */
    fun pageForward(): ContentTransform =
        (slideInHorizontally(spec()) { it } + fadeIn(spec())) togetherWith
            slideOutHorizontally(spec()) { -it / 4 }

    /** 页面返回：旧页从右缘整幅滑出，露出的旧-1/4 位置页淡入复位 */
    fun pageBackward(): ContentTransform =
        (slideInHorizontally(spec()) { -it / 4 } + fadeIn(spec())) togetherWith
            slideOutHorizontally(spec()) { it }

    /** 底部 tab 切换：淡出后淡入（Material fadeThrough），不左右滑 */
    fun tabSwitch(): ContentTransform =
        fadeIn(tween(durationMillis = Duration, delayMillis = Duration / 3, easing = Easing)) togetherWith
            fadeOut(tween(durationMillis = Duration * 2 / 3, easing = Easing))

    /** 底部升起的面板（播放器竖屏弹层、底部选集面板） */
    fun sheetEnter(): EnterTransition = slideInVertically(spec()) { it } + fadeIn(spec())

    fun sheetExit(): ExitTransition = slideOutVertically(spec()) { it } + fadeOut(spec())

    /** 右侧滑入的面板（播放器横屏弹层、剧情侧板） */
    fun panelEnter(): EnterTransition = slideInHorizontally(spec()) { it } + fadeIn(spec())

    fun panelExit(): ExitTransition = slideOutHorizontally(spec()) { it } + fadeOut(spec())

    /** 详情页竖屏的平级面板：从播放器下缘向下展开、收回时向上收回到下缘 */
    fun inlineEnter(): EnterTransition = expandVertically(spec(), expandFrom = Alignment.Top) + fadeIn(spec())

    fun inlineExit(): ExitTransition = shrinkVertically(spec(), shrinkTowards = Alignment.Top) + fadeOut(spec())

    /** 弹层遮罩 */
    fun scrimEnter(): EnterTransition = fadeIn(spec())

    fun scrimExit(): ExitTransition = fadeOut(spec())

    /** 纯淡入淡出（海报查看、覆盖内容互换） */
    fun softFade(): ContentTransform = fadeIn(spec()) togetherWith fadeOut(spec())
}
