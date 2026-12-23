package com.github.tvbox.osc.mobile.ui.player

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.mobile.data.Episode
import com.github.tvbox.osc.mobile.data.PlaySource
import com.github.tvbox.osc.mobile.ui.theme.LocalThemeConfig
import com.github.tvbox.osc.mobile.ui.theme.ThemeConfig
import com.github.tvbox.osc.mobile.ui.theme.UiStyle
import com.orhanobut.hawk.Hawk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class PlayerEpisodePanelModeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val key = "playerEpisodePanelDisplayMode"
    private var previous: String? = null
    private val style = mutableStateOf(UiStyle.CLASSIC)
    private val open = mutableStateOf(true)
    private val picks = mutableListOf<Int>()
    private val current = mutableStateOf(0)

    @Before fun resetMode() { previous = Hawk.get<String?>(key, null); Hawk.delete(key) }
    @After fun restoreMode() { previous?.let { Hawk.put(key, it) } ?: Hawk.delete(key) }

    private fun show(episodes: List<Episode>, player: Boolean = true) {
        compose.setContent {
            if (open.value) CompositionLocalProvider(LocalThemeConfig provides ThemeConfig(uiStyle = style.value)) {
                MaterialTheme {
                    Box(Modifier.width(320.dp).fillMaxHeight()) {
                        EpisodePanel(
                            sources = listOf(PlaySource("蓝光HDR", episodes)), sourceIndex = 0, episodeIndex = current.value,
                            onSelectSource = {}, onPickEpisode = { picks += it }, onDismiss = { open.value = false },
                            allowDisplayModeSwitch = player,
                        )
                    }
                }
            }
        }
    }

    @Test fun panelSwitchesBetweenShortAndSourceNames() {
        val raw = "【1】 成为秘书的要求"
        show(
            listOf(Episode(raw, "1", subtitle = "站源附注"), Episode("【2】 第二集", "2"), Episode("第三集", "3")),
        )
        for (theme in listOf(UiStyle.CLASSIC, UiStyle.MODERN)) {
            compose.runOnIdle { style.value = theme }
            compose.onNodeWithText("第1集").assertIsDisplayed()
            compose.onNodeWithText(raw).assertDoesNotExist()
            compose.onNodeWithContentDescription("关闭").assertIsDisplayed()
            compose.onNodeWithContentDescription("切换为源集名").performClick()
            compose.onNodeWithText(raw).assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(0, picks.last()); open.value = true }
            compose.onNodeWithText(raw).assertIsDisplayed()
            compose.onNodeWithContentDescription("切换为短集名").performClick()
            compose.onNodeWithText("第1集").assertIsDisplayed()
            compose.onNodeWithText(raw).assertDoesNotExist()
        }
    }

    @Test fun keepsOriginalIndicesThroughPagingAndSorting() {
        show((1..52).map { Episode("片源 S01E%02d".format(it), it.toString()) })
        compose.onNodeWithContentDescription("切换为源集名").performClick()
        compose.onNodeWithContentDescription("切换为倒序").performClick()
        compose.onNodeWithContentDescription("跳至底部").performClick()
        compose.onNodeWithContentDescription("切换为短集名").performClick()
        compose.onNodeWithText("第1集").performClick()
        compose.runOnIdle { assertEquals(listOf(0), picks) }
    }

    @Test fun currentEpisodeIsVisibleAcrossPagesSortsAndReopening() {
        current.value = 377
        Hawk.put(key, "SOURCE")
        show((1..420).map { Episode("原始片名 $it", it.toString()) })
        for (theme in listOf(UiStyle.CLASSIC, UiStyle.MODERN)) {
            compose.runOnIdle { style.value = theme }
            compose.onNodeWithText("原始片名 378").assertIsDisplayed()
            compose.onNodeWithText("351-400").assertIsDisplayed()
            compose.onNodeWithContentDescription("切换为倒序").performClick()
            compose.onNodeWithText("原始片名 378").assertIsDisplayed()
            compose.onNodeWithText("321-370").performClick()
            compose.onNodeWithText("原始片名 370").assertIsDisplayed()
            compose.onNodeWithContentDescription("跳至当前").performClick()
            compose.onNodeWithText("原始片名 378").assertIsDisplayed()
            compose.runOnIdle { current.value = 62 }
            compose.onNodeWithText("原始片名 63").assertIsDisplayed()
            compose.onNodeWithContentDescription("关闭").performClick()
            compose.runOnIdle { current.value = 377; open.value = true }
            compose.onNodeWithText("原始片名 378").assertIsDisplayed()
        }
    }

    @Test fun playerSheetToolbarSwitchesTheActiveSourceWithoutDismissing() {
        val episodes = listOf(Episode("【1】 站源集名", "one"))
        compose.setContent {
            val session = remember { PlayerSession(compose.activity) }
            DisposableEffect(session) { onDispose { session.release() } }
            MaterialTheme {
                PlayerSheets(
                    sheet = PlayerSheet.Episodes, session = session, fullscreen = true,
                    sources = listOf(PlaySource("蓝光HDR", episodes)), sourceIndex = 0,
                    episodes = listOf(0 to episodes.single()), episodeIndex = 0,
                    onSelectSource = {}, onSelectEpisode = { picks += it },
                    onToggleFullscreen = {}, onToggleLock = {}, onToggleOrientation = {}, onOpenSheet = {},
                    onDismiss = { open.value = false },
                )
            }
        }
        compose.onNodeWithText("第1集").assertIsDisplayed()
        compose.runOnIdle { assertEquals(true, open.value) }
        compose.onNodeWithContentDescription("切换为源集名").performClick()
        compose.onNodeWithText("【1】 站源集名").performClick()
        compose.runOnIdle { assertEquals(listOf(0), picks); assertEquals(false, open.value) }
    }

    @Test fun standaloneInlineSheetKeepsSourceMetadataAndItsOwnToolbar() {
        show(listOf(Episode("【1】 源标题", "1", subtitle = "源简介")), player = false)
        compose.onNodeWithText("【1】 源标题").assertIsDisplayed()
        compose.onNodeWithText("源简介").assertIsDisplayed()
        compose.onNodeWithContentDescription("切换为短集名").assertDoesNotExist()
        compose.onNodeWithContentDescription("切换为源集名").assertDoesNotExist()
    }
}
