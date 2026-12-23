package com.github.tvbox.osc.mobile.ui.player

import android.provider.Settings
import android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.MainActivity
import com.github.tvbox.osc.mobile.data.DetailInfo
import com.github.tvbox.osc.mobile.data.DetailUiState
import com.github.tvbox.osc.mobile.data.Episode
import com.github.tvbox.osc.mobile.data.LoadPhase
import com.github.tvbox.osc.mobile.data.PlayRequest
import com.github.tvbox.osc.mobile.data.PlaySource
import com.github.tvbox.osc.mobile.data.live.LiveUiState
import com.github.tvbox.osc.mobile.ui.detail.DetailScreen
import com.github.tvbox.osc.mobile.ui.live.LiveActions
import com.github.tvbox.osc.mobile.ui.live.LivePlayer
import com.github.tvbox.osc.mobile.ui.live.LivePlayerView
import com.github.tvbox.osc.mobile.ui.theme.KoreplayTheme
import com.orhanobut.hawk.Hawk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlayerBrightnessTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun adjustAndLeave(tag: String, original: Float) {
        val activity = compose.activity
        val systemMode = Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
        compose.onNodeWithTag(tag).performTouchInput {
            swipe(Offset(width * .25f, height * .68f), Offset(width * .25f, height * .29f), 420)
        }
        compose.runOnIdle {
            val level = activity.window.attributes.screenBrightness
            assertTrue("Gesture should set window brightness ($original -> $level)", level >= 0f && level != original)
            activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.onNodeWithText("首页").assertExists()
        compose.runOnIdle {
            assertEquals("Window brightness after leaving player", original, activity.window.attributes.screenBrightness, 0f)
            assertEquals(systemMode, Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1))
        }
    }

    @Test fun leavingVodRestoresSystemBrightness() {
        val activity = compose.activity
        val window = activity.window
        val previous = window.attributes.screenBrightness
        val saved = listOf("mobile_gesture_level", "mobile_auto_fullscreen").associateWith { Hawk.get<Boolean?>(it, null) }
        val clip = File.createTempFile("brightness", ".mp4", activity.cacheDir)
        try {
            InstrumentationRegistry.getInstrumentation().context.assets.open("drama-preload-test.mp4").use { input -> clip.outputStream().use(input::copyTo) }
            val request = PlayRequest("亮度测试", clip.toURI().toString(), emptyMap())
            val state = DetailUiState(phase = LoadPhase.Ready,
                info = DetailInfo("brightness", "1", "亮度测试", "", 2026, "", "", "", "", "", "", "test", "本地"),
                sources = listOf(PlaySource("本地", listOf(Episode("第1集", request.url)))), episodeIndex = 0, inlinePlay = request)
            val playing = mutableStateOf(true)
            compose.runOnUiThread {
                Hawk.put("mobile_gesture_level", true)
                Hawk.put("mobile_auto_fullscreen", false)
                window.attributes = window.attributes.apply { screenBrightness = BRIGHTNESS_OVERRIDE_NONE }
                activity.setContent { KoreplayTheme {
                    if (playing.value) DetailScreen(state, "brightness", onBack = { playing.value = false }, onRetry = {},
                        onSelectSource = {}, onSelectEpisode = {}, onPlay = {}, onToggleReversed = {}, onToggleEpisodeLayout = {},
                        onToggleSummary = {}, onLoadRecommend = {}, onQuickSearch = {}, onOpenItem = {}) else Text("首页")
                } }
            }
            val controls = hasContentDescription("进入全屏")
            compose.waitUntil(15_000) { compose.onAllNodes(controls).fetchSemanticsNodes().isNotEmpty() }
            compose.waitUntil(10_000) { compose.onAllNodes(controls).fetchSemanticsNodes().isEmpty() }
            adjustAndLeave("playerInline", BRIGHTNESS_OVERRIDE_NONE)
        } finally {
            compose.runOnUiThread {
                activity.setContent {}
                window.attributes = window.attributes.apply { screenBrightness = previous }
                activity.finishFromUserBack()
            }
            saved.forEach { (key, value) -> if (value == null) Hawk.delete(key) else Hawk.put(key, value) }
            clip.delete()
        }
    }

    @Test fun leavingLiveRestoresThePreviousWindowBrightness() {
        val activity = compose.activity
        val window = activity.window
        val previous = window.attributes.screenBrightness
        val original = 0.25f
        val playing = mutableStateOf(true)
        val actions = LiveActions(
            toggleFullscreen = {}, browseGroup = {}, selectChannel = { _, _ -> }, toggleFavorite = { _, _ -> },
            selectLine = {}, previous = {}, next = {}, canPrevious = { false }, canNext = { false },
            replay = {}, replayReason = { "" }, selectEpgDay = {}, resumeLive = {}, retry = {},
            toggleDarkLogo = {}, openLines = {}, rotate = {}, settings = {},
        )
        lateinit var player: LivePlayer
        try {
            compose.runOnUiThread {
                window.attributes = window.attributes.apply { screenBrightness = original }
                player = LivePlayer(activity)
                activity.setContent { KoreplayTheme {
                    if (playing.value) {
                        BackHandler { playing.value = false }
                        LivePlayerView(player, LiveUiState(), fullscreen = true, pip = false, actions = actions,
                            onOpenCast = {}, modifier = Modifier.fillMaxSize().testTag("livePlayer"))
                    } else Text("首页")
                } }
            }
            adjustAndLeave("livePlayer", original)
        } finally {
            compose.runOnUiThread {
                activity.setContent {}
                player.release()
                window.attributes = window.attributes.apply { screenBrightness = previous }
                activity.finishFromUserBack()
            }
        }
    }
}

class PlayerBrightnessOwnershipTest {
    @Test fun overlappingPlayersReleaseOnlyTheirOwnBrightness() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val window = requireNotNull(android.app.Dialog(instrumentation.targetContext, android.R.style.Theme_Material).window)
            val outer = PlayerBrightness(window)
            val inline = PlayerBrightness(window)
            try {
                outer.set(0.4f)
                inline.set(0.8f)
                inline.release()
                assertEquals(0.4f, window.attributes.screenBrightness, 0f)
                inline.set(0.7f)
                outer.release()
                assertEquals(0.7f, window.attributes.screenBrightness, 0f)
                inline.release()
                assertEquals(BRIGHTNESS_OVERRIDE_NONE, window.attributes.screenBrightness, 0f)
            } finally {
                inline.release()
                outer.release()
            }
        }
    }
}
