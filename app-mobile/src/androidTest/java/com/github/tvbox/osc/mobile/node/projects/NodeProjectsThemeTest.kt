package com.github.tvbox.osc.mobile.node.projects

import androidx.activity.ComponentActivity
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.github.tvbox.osc.mobile.ext.nodeprojects.NodeProjectsController
import com.github.tvbox.osc.mobile.ext.nodeprojects.model.ProjectRecord
import com.github.tvbox.osc.mobile.ext.nodeprojects.ui.NodeProjectsScreen
import com.github.tvbox.osc.mobile.ext.nodeprojects.ui.NodeProjectsUiState
import com.github.tvbox.osc.mobile.ext.nodeprojects.ui.ProjectLogLine
import com.github.tvbox.osc.mobile.ext.nodeprojects.ui.TerminalForeground
import com.github.tvbox.osc.mobile.extension.ExtensionPage
import com.github.tvbox.osc.mobile.ui.ExtensionPageHost
import com.github.tvbox.osc.mobile.ui.theme.DarkStyle
import com.github.tvbox.osc.mobile.ui.theme.KoreplayTheme
import com.github.tvbox.osc.mobile.ui.theme.ThemeConfig
import com.github.tvbox.osc.mobile.ui.theme.ThemeMode
import com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperStore
import com.github.tvbox.osc.mobile.ui.wallpaper.WallpaperType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NodeProjectsThemeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun projectTextFollowsPageColorsAcrossThemeChanges() {
        val wallpaper = WallpaperStore.state.value
        val theme = mutableStateOf(ThemeConfig(mode = ThemeMode.DARK))
        val project = ProjectRecord("example", "douban-review", "/example", pid = 17213)
        val actions = NodeProjectsController.get(compose.activity.applicationContext).actions
        val log = ProjectLogLine(1, 0, "stdout", "Listening on port 8787")
        val state = NodeProjectsUiState(projects = listOf(project), logs = mapOf(project.id to listOf(log)))
        var onBackground = Color.Unspecified
        val page = ExtensionPage("test.projects") { back -> NodeProjectsScreen(state, actions, back) }
        try {
            compose.runOnUiThread { WallpaperStore.setEnabled(false) }
            compose.setContent {
                KoreplayTheme(theme.value) {
                    onBackground = MaterialTheme.colorScheme.onBackground
                    CompositionLocalProvider(LocalContentColor provides Color.Black) { ExtensionPageHost(page) {} }
                }
            }
            compose.waitForIdle()
            assertTextColor(project.name, onBackground)
            compose.onAllNodesWithText(project.name).onFirst().performClick()
            assertTextColor("17213", onBackground)
            assertTextColor("进程 PID", onBackground.copy(alpha = 0.62f))
            compose.onNodeWithText("终端").performClick()
            assertTextColor(log.text, TerminalForeground)
            compose.onNodeWithText("配置").performClick()
            assertTextColor("启动方式", onBackground.copy(alpha = 0.62f))
            for (config in listOf(ThemeConfig(mode = ThemeMode.DARK, darkStyle = DarkStyle.OLED), ThemeConfig(mode = ThemeMode.LIGHT))) {
                compose.runOnIdle { theme.value = config }
                compose.waitForIdle()
                assertTextColor(project.name, onBackground)
            }
            compose.runOnIdle {
                WallpaperStore.setType(WallpaperType.GRADIENT)
                WallpaperStore.setTextMode(0)
                WallpaperStore.setEnabled(true)
            }
            assertTextColor(project.name, Color.White)
            compose.runOnIdle { WallpaperStore.setTextMode(1) }
            assertTextColor(project.name, Color.Black)
        } finally {
            compose.runOnUiThread {
                WallpaperStore.setType(wallpaper.type)
                WallpaperStore.setTextMode(wallpaper.textMode)
                WallpaperStore.setEnabled(wallpaper.enabled)
            }
        }
    }

    private fun assertTextColor(label: String, expected: Color) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onAllNodesWithText(label, useUnmergedTree = true).onFirst()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(label, expected.toArgb(), layouts.single().layoutInput.style.color.toArgb())
    }
}
