package com.github.tvbox.osc.mobile.ui.detail

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.data.DetailInfo
import com.github.tvbox.osc.mobile.data.DetailUiState
import com.github.tvbox.osc.mobile.data.Episode
import com.github.tvbox.osc.mobile.data.LoadPhase
import com.github.tvbox.osc.mobile.data.PlaySource
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DetailScrollTest {
    @get:Rule val compose = createComposeRule()

    private var state by mutableStateOf(fixture(80))
    private val density get() = compose.density.density
    private val sourceTop get() = compose.onNodeWithText("播放源").fetchSemanticsNode().boundsInRoot.top
    private val viewport get() = compose.onNodeWithTag("detailIntroViewport").fetchSemanticsNode().boundsInRoot
    private val grid get() = compose.onNodeWithTag("detailEpisodeViewport")

    private fun show(episodeCount: Int = 80, current: Int = 0) {
        state = fixture(episodeCount).copy(episodeIndex = current)
        compose.setContent {
            MaterialTheme {
                DetailScreen(
                    state = state, showKey = "detail-scroll-test",
                    onBack = {}, onRetry = {}, onSelectSource = {}, onSelectEpisode = {}, onPlay = {},
                    onToggleReversed = { state = state.copy(reversed = !state.reversed) },
                    onToggleEpisodeLayout = { state = state.copy(episodeDisplayMode = state.episodeDisplayMode.next()) },
                    onToggleSummary = { state = state.copy(summaryExpanded = !state.summaryExpanded) },
                    onLoadRecommend = {}, onQuickSearch = {}, onOpenItem = {},
                )
            }
        }
    }

    /** 从线路栏发起快速上滑，手势起点始终在选集视口外。 */
    private fun swipeOuterUp() {
        val titleY = sourceTop - viewport.top
        compose.onNodeWithTag("detailIntroViewport").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, titleY + 40f * density),
                end = Offset(width * 0.5f, 1f),
                durationMillis = 80,
            )
        }
        compose.waitForIdle()
    }

    private fun swipeEpisodes(up: Boolean) {
        grid.performTouchInput {
            val upper = Offset(width * 0.5f, height * 0.12f)
            val lower = Offset(width * 0.5f, height * 0.88f)
            swipe(if (up) lower else upper, if (up) upper else lower, durationMillis = 80)
        }
        compose.waitForIdle()
    }

    private fun assertClose(label: String, expected: Float, actual: Float) {
        assertTrue("$label: expected=$expected actual=$actual", abs(expected - actual) <= 1.5f)
    }

    @Test fun openingAndChangingEpisodesRevealsTheSelectionWithoutMovingTheIntro() {
        show(episodeCount = 240, current = 179)
        val initialSourceTop = sourceTop
        compose.onNodeWithText("第180集").assertIsDisplayed()
        grid.performScrollToIndex(0)
        compose.runOnIdle { state = state.copy(resolving = !state.resolving) }
        compose.onNodeWithText("第1集").assertIsDisplayed()
        compose.runOnIdle { state = state.copy(episodeIndex = 213) }
        compose.onNodeWithText("第214集").assertIsDisplayed()
        compose.runOnIdle { state = state.copy(reversed = true) }
        compose.onNodeWithText("第214集").assertIsDisplayed()
        assertClose("自动定位只滚动选集", initialSourceTop, sourceTop)
    }

    @Test fun repeatedFlingsStopAtSourceAndEpisodesKeepTheirOwnRange() {
        show()
        val expandedSourceTop = sourceTop
        val tabTop = compose.onNodeWithText("简介").fetchSemanticsNode().boundsInRoot.top
        repeat(5) {
            swipeOuterUp()
            assertClose("播放源限位", viewport.top, sourceTop)
        }
        assertClose("页签固定", tabTop, compose.onNodeWithText("简介").fetchSemanticsNode().boundsInRoot.top)
        val firstRowTop = compose.onNodeWithText("第1集").fetchSemanticsNode().boundsInRoot.top
        val collapsedSourceTop = sourceTop
        repeat(12) {
            swipeEpisodes(up = true)
            assertClose("选集上滑不推动外层", collapsedSourceTop, sourceTop)
        }
        assertClose("最后一行到第一行位置", firstRowTop, compose.onNodeWithText("第77集").fetchSemanticsNode().boundsInRoot.top)
        saveScreenshot("detail-scroll-limit.png")
        repeat(12) { swipeEpisodes(up = false) }
        assertClose("到顶下拉恢复简介", expandedSourceTop, sourceTop)
    }

    @Test fun episodeGesturesDoNotCollapseVisibleIntroEvenAtLastRow() {
        show(4)
        val before = sourceTop
        repeat(5) { swipeEpisodes(up = true) }
        assertClose("短选集上滑不传给外层", before, sourceTop)
    }

    @Test fun layoutReverseAndSummaryChangesKeepTheSourceLimit() {
        show()
        swipeOuterUp()
        compose.onNodeWithContentDescription("切换为源集名").performClick()
        repeat(5) { swipeOuterUp() }
        assertClose("列表模式限位", viewport.top, sourceTop)
        compose.onNodeWithContentDescription("切换为倒序").performClick()
        assertClose("倒序限位", viewport.top, sourceTop)
        compose.runOnIdle { state = state.copy(summaryExpanded = true) }
        compose.onNodeWithTag("detailIntroSheet").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭详情").performClick()
        assertClose("关闭简介面板后保持限位", viewport.top, sourceTop)
    }

    @Test fun introClickOpensFullPanelAndSelectedTabHasLargerText() {
        show()
        val before = sourceTop
        compose.onNodeWithTag("detailIntroInfo").performClick()
        compose.onNodeWithTag("detailIntroSheet").assertIsDisplayed()
        compose.onNodeWithText("演职人员：").assertIsDisplayed()
        compose.onNodeWithText(state.info!!.content).assertExists()
        saveScreenshot("detail-intro-panel.png")
        compose.onNodeWithContentDescription("关闭详情").performClick()
        compose.onNodeWithTag("detailIntroSheet").assertDoesNotExist()
        assertClose("简介面板不改变外层位置", before, sourceTop)

        fun textSize(label: String): Float {
            val results = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            return results.single().layoutInput.style.fontSize.value
        }
        fun assertTabBaselines() {
            val baselines = listOf("简介", "追更", "剧评", "推荐", "快搜").map { label ->
                val node = compose.onNodeWithText(label)
                val results = mutableListOf<TextLayoutResult>()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                node.fetchSemanticsNode().boundsInRoot.top + results.single().firstBaseline
            }
            baselines.forEach { assertClose("不同字号页签共用基线", baselines.first(), it) }
        }
        assertTrue("简介选中字号更大", textSize("简介") > textSize("推荐"))
        assertTabBaselines()
        saveScreenshot("detail-tab-baselines.png")
        compose.onNodeWithTag("detailTab3").performClick()
        compose.onNodeWithTag("detailTab3").assertIsSelected()
        assertTrue("选中状态跟随页签", textSize("推荐") > textSize("简介"))
        assertTabBaselines()
    }

    private fun saveScreenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.getExternalFilesDir(null), name).outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private companion object {
        fun fixture(count: Int) = DetailUiState(
            phase = LoadPhase.Ready,
            info = DetailInfo(
                id = "scroll-test", tid = "1", name = "滚动交互测试", pic = "", year = 2026,
                area = "中国", type = "电视剧", remarks = "测试", actor = "演员", director = "导演",
                content = "简介内容。".repeat(30), sourceKey = "test", sourceName = "测试站源",
            ),
            sources = listOf(PlaySource("独家1", List(count) { Episode("第${it + 1}集", "") })),
            episodeIndex = 0,
        )
    }
}
