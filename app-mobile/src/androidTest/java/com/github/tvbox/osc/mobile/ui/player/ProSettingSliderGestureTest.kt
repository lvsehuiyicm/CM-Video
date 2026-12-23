package com.github.tvbox.osc.mobile.ui.player

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 滑条不能抢竖直滑动：面板滚动时手指落在滑条上，值也不能变 */
class ProSettingSliderGestureTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun verticalSwipeOnTrackScrollsPanelInsteadOfChangingValue() {
        val scroll = ScrollState(0)
        var value by mutableFloatStateOf(0.5f)
        var commits = 0
        rule.setContent {
            MaterialTheme {
                Column(
                    Modifier
                        .fillMaxSize()
                        .testTag("panel")
                        .verticalScroll(scroll),
                ) {
                    Spacer(Modifier.height(120.dp))
                    ProSettingSlider(
                        label = "测试",
                        value = value,
                        range = 0f..1f,
                        valueLabel = "${(value * 100).toInt()}%",
                        onReset = {},
                        onChange = { value = it },
                        onCommit = { commits++ },
                    )
                    Spacer(Modifier.height(2000.dp))
                }
            }
        }

        rule.onNodeWithTag("proSettingSliderTrack").performTouchInput {
            swipe(Offset(centerX, centerY + 60f), Offset(centerX, centerY - 500f), 300)
        }
        rule.waitForIdle()

        assertEquals(0.5f, value, 0.001f)
        assertEquals(0, commits)
        assertTrue("面板应该滚起来，实际 ${scroll.value}", scroll.value > 0)
    }

    @Test
    fun horizontalDragOnTrackChangesValue() {
        var value by mutableFloatStateOf(0.5f)
        rule.setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.height(120.dp))
                    ProSettingSlider(
                        label = "测试",
                        value = value,
                        range = 0f..1f,
                        valueLabel = "${(value * 100).toInt()}%",
                        onReset = {},
                        onChange = { value = it },
                    )
                    Spacer(Modifier.height(400.dp))
                }
            }
        }

        rule.onNodeWithTag("proSettingSliderTrack").performTouchInput {
            swipe(Offset(left + 5f, centerY), Offset(right - 5f, centerY), 300)
        }
        rule.waitForIdle()

        assertTrue("横向拖动应该改值，实际 $value", value > 0.9f)
    }

    @Test
    fun tapOnTrackJumpsToThatPosition() {
        var value by mutableFloatStateOf(0.5f)
        rule.setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.height(120.dp))
                    ProSettingSlider(
                        label = "测试",
                        value = value,
                        range = 0f..1f,
                        valueLabel = "${(value * 100).toInt()}%",
                        onReset = {},
                        onChange = { value = it },
                    )
                    Spacer(Modifier.height(400.dp))
                }
            }
        }

        rule.onNodeWithTag("proSettingSliderTrack").performTouchInput {
            click(Offset(left + 5f, centerY))
        }
        rule.waitForIdle()

        assertTrue("点按轨道左端应该跳到最小值附近，实际 $value", value < 0.1f)
    }
}
