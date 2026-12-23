package com.github.tvbox.osc.mobile.ui.player

import android.content.res.Configuration
import android.graphics.Color
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.MainActivity
import com.github.tvbox.osc.mobile.data.DetailInfo
import com.github.tvbox.osc.mobile.data.DetailUiState
import com.github.tvbox.osc.mobile.data.Episode
import com.github.tvbox.osc.mobile.data.LoadPhase
import com.github.tvbox.osc.mobile.data.PlayRequest
import com.github.tvbox.osc.mobile.data.PlaySource
import com.github.tvbox.osc.mobile.ui.detail.DetailScreen
import com.github.tvbox.osc.mobile.ui.theme.AccentPresets
import com.github.tvbox.osc.mobile.ui.theme.KoreplayTheme
import com.github.tvbox.osc.mobile.ui.theme.ThemeConfig
import com.github.tvbox.osc.mobile.ui.theme.accentTones
import com.github.tvbox.osc.util.HawkConfig
import com.orhanobut.hawk.Hawk
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FullscreenOverlayTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val inline = hasTestTag("playerInline")
    private val full = hasTestTag("playerFullscreen")
    private val mini = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
    private val enter = hasContentDescription("进入全屏")
    private val exit = hasContentDescription("退出全屏")

    @Test fun cinemaControlsAndHiddenProgressOnRealVideo() = checkPlayback(mode = 0)
    @Test fun hideProgressOnlyInFullscreen() = checkPlayback(mode = 1)
    @Test fun hideProgressInBothOrientations() = checkPlayback(mode = 2)
    @Test fun classicControlsUseTheSameMiniProgress() = checkPlayback(mode = 0, style = PlaybackPrefs.STYLE_CLASSIC)

    @Test fun classicControlsWithMiniProgressHiddenInFullscreen() = checkPlayback(mode = 1, style = PlaybackPrefs.STYLE_CLASSIC)
    @Test fun classicControlsWithMiniProgressAlwaysHidden() = checkPlayback(mode = 2, style = PlaybackPrefs.STYLE_CLASSIC)

    private fun nodes(matcher: SemanticsMatcher) =
        compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

    private fun seekBackWithControls(player: SemanticsMatcher) {
        val inside = hasAnyAncestor(player)
        compose.onNode(hasTestTag("playerSeekBar") and inside, useUnmergedTree = true).performTouchInput {
            swipe(center, center.copy(x = width * 0.17f), durationMillis = 220)
        }
        // 拖到 30 秒测试视频的约第 5 秒，松手后控件应显示新的播放时间。
        val soughtTime = hasText("00:05") or hasText("00:06") or hasText("00:04")
        compose.waitUntil(3_000) { nodes(soughtTime and inside).isNotEmpty() }
    }

    private fun playedSegmentColor(rect: Rect): Int {
        val image = instrumentation.uiAutomation.takeScreenshot()
        try {
            // 起播于 8/30 秒，条的十分之一处位于已播放段。
            return image.getPixel((rect.left + rect.width / 10f).toInt(), rect.center.y.toInt())
        } finally {
            image.recycle()
        }
    }

    private fun assertAccent(pixel: Int, seed: Int) {
        val expected = accentTones(seed).dark.toArgb()
        assertTrue("Expected %08x on the played segment, captured %08x".format(expected, pixel),
            abs(Color.red(pixel) - Color.red(expected)) <= 3 &&
                abs(Color.green(pixel) - Color.green(expected)) <= 3 &&
                abs(Color.blue(pixel) - Color.blue(expected)) <= 3)
    }

    private fun checkPlayback(mode: Int, style: Int = PlaybackPrefs.STYLE_CINEMA) {
        val activity = compose.activity
        val clip = File.createTempFile("fullscreen-overlay", ".mp4", activity.cacheDir)
        val prefs = mapOf(
            HawkConfig.PLAY_TYPE to 2, HawkConfig.PLAY_RENDER to 1, "mobile_btm_progress" to mode,
            "mobile_auto_fullscreen" to false, "mobile_bg_play" to false,
            "mobile_fullscreen_orientation" to "LANDSCAPE",
        )
        val originals = prefs.mapValues { Hawk.get<Any?>(it.key, null) }
        val originalStyle = PlaybackPrefs.controlStyle
        val seed = mutableIntStateOf(if (mode == 1) AccentPresets.Amber.argb else AccentPresets.Default.argb)
        try {
            instrumentation.context.assets.open("drama-preload-test.mp4").use { input -> clip.outputStream().use(input::copyTo) }
            prefs.forEach { (key, value) -> Hawk.put(key, value) }
            val request = PlayRequest("全屏回归 · 第1集", clip.toURI().toString(), emptyMap(), startPositionMs = 8_000)
            val state = DetailUiState(
                phase = LoadPhase.Ready,
                info = DetailInfo("overlay", "1", "全屏回归", "", 2026, "", "", "", "", "", "", "test", "本地"),
                sources = listOf(PlaySource("本地", listOf(Episode("第1集", request.url)))),
                episodeIndex = 0, inlinePlay = request,
            )
            compose.runOnUiThread {
                PlaybackPrefs.controlStyle = style
                activity.setContent {
                    KoreplayTheme(ThemeConfig(accent = seed.intValue)) {
                        DetailScreen(state, "overlay-test", onBack = {}, onRetry = {}, onSelectSource = {},
                            onSelectEpisode = {}, onPlay = {}, onToggleReversed = {}, onToggleEpisodeLayout = {},
                            onToggleSummary = {}, onLoadRecommend = {}, onQuickSearch = {}, onOpenItem = {})
                    }
                }
            }
            val inlineBar = mini and hasAnyAncestor(inline)
            compose.waitUntil(15_000) { nodes(enter).isNotEmpty() }
            compose.waitUntil(10_000) { nodes(enter).isEmpty() }
            val inlineRect = nodes(inlineBar).singleOrNull()?.boundsInWindow
            assertTrue("Inline progress, mode=$mode", (inlineRect != null) == (mode != 2))
            if (inlineRect != null) assertAccent(playedSegmentColor(inlineRect), seed.intValue)
            compose.onNode(inline).performTouchInput { click() }
            compose.waitUntil(5_000) { nodes(enter).isNotEmpty() }
            seekBackWithControls(inline)
            compose.onNode(enter).performClick()
            compose.waitUntil(8_000) {
                nodes(full).isNotEmpty() && activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            // 旋转后系统栏可能短暂显示，再打开一次控件验证稳定的沉浸状态。
            compose.waitUntil(10_000) { nodes(exit).isEmpty() }
            compose.onNode(full).performTouchInput { click() }
            compose.waitUntil(5_000) { nodes(exit).isNotEmpty() }
            seekBackWithControls(full)
            val top = nodes(exit).minOf { it.boundsInWindow.top }
            val host = compose.onNode(full).fetchSemanticsNode().boundsInWindow
            val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)!!
                .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val density = activity.resources.displayMetrics.density
            compose.waitUntil(10_000) { nodes(exit).isEmpty() }
            val fullBar = mini and hasAnyAncestor(full)
            val rect = nodes(fullBar).singleOrNull()?.boundsInWindow
            assertTrue("Fullscreen progress, mode=$mode", (rect != null) == (mode == 0))
            // 经典样式的返回键在第二行，第一行显示时间和电量。
            val maxBackOffsetDp = if (style == PlaybackPrefs.STYLE_CLASSIC) 56f else 32f
            assertTrue("Top control should follow visible insets (top=$top, insets=$insets)",
                top - host.top - insets.top in 0f..(maxBackOffsetDp * density))
            if (rect != null) {
                assertTrue("Mini progress should meet the player bottom (bar=$rect, player=$host)",
                    abs(host.bottom - rect.bottom) <= 1f)
                assertAccent(playedSegmentColor(rect), seed.intValue)
                compose.runOnIdle { seed.intValue = AccentPresets.Amber.argb }
                compose.waitForIdle()
                assertAccent(playedSegmentColor(rect), seed.intValue)
            }
        } finally {
            compose.runOnUiThread {
                activity.setContent {}
                PlaybackPrefs.controlStyle = originalStyle
                activity.finishFromUserBack()
            }
            originals.forEach { (key, value) -> if (value == null) Hawk.delete(key) else Hawk.put(key, value) }
            clip.delete()
        }
    }
}
