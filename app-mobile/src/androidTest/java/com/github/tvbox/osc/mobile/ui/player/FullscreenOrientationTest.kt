package com.github.tvbox.osc.mobile.ui.player

import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
import android.content.res.Configuration
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.tvbox.osc.mobile.MainActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FullscreenOrientationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @After fun closeHostActivity() {
        compose.activityRule.scenario.onActivity { it.finishFromUserBack() }
    }

    @Test fun automaticOrientationUsesTheVideoAspect() {
        val auto = FullscreenOrientation.AUTO
        assertEquals(SCREEN_ORIENTATION_SENSOR_LANDSCAPE, auto.requestedOrientation(0f))
        assertEquals(SCREEN_ORIENTATION_SENSOR_LANDSCAPE, auto.requestedOrientation(1f))
        assertEquals(SCREEN_ORIENTATION_SENSOR_LANDSCAPE, auto.requestedOrientation(16f / 9f))
        assertEquals(SCREEN_ORIENTATION_PORTRAIT, auto.requestedOrientation(9f / 16f))
    }

    @Test fun rotationOverridesOnlyTheCurrentFullscreenVisit() {
        val original = PlaybackPrefs.fullscreenOrientation
        val fullscreen = mutableStateOf(false)
        val aspect = mutableFloatStateOf(16f / 9f)
        lateinit var rotate: () -> Unit
        fun expectRequest(expected: Int) = compose.waitUntil(5_000) {
            compose.activity.requestedOrientation == expected
        }
        try {
            compose.runOnUiThread {
                PlaybackPrefs.fullscreenOrientation = FullscreenOrientation.PORTRAIT
                compose.activity.setContent { rotate = rememberFullscreenRotation(fullscreen.value, aspect.floatValue) }
            }
            expectRequest(SCREEN_ORIENTATION_UNSPECIFIED)
            compose.runOnIdle { fullscreen.value = true }
            expectRequest(SCREEN_ORIENTATION_PORTRAIT)
            compose.waitUntil(5_000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
            compose.runOnIdle { rotate() }
            expectRequest(SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
            compose.runOnIdle { aspect.floatValue = 9f / 16f }
            compose.runOnIdle {
                assertEquals(SCREEN_ORIENTATION_SENSOR_LANDSCAPE, compose.activity.requestedOrientation)
                assertEquals(FullscreenOrientation.PORTRAIT, PlaybackPrefs.fullscreenOrientation)
                fullscreen.value = false
            }
            expectRequest(SCREEN_ORIENTATION_UNSPECIFIED)
            compose.runOnIdle { fullscreen.value = true }
            expectRequest(SCREEN_ORIENTATION_PORTRAIT)
            compose.runOnIdle { fullscreen.value = false }
            expectRequest(SCREEN_ORIENTATION_UNSPECIFIED)
            compose.runOnIdle {
                PlaybackPrefs.fullscreenOrientation = FullscreenOrientation.AUTO
                fullscreen.value = true
            }
            expectRequest(SCREEN_ORIENTATION_PORTRAIT)
            compose.runOnIdle { aspect.floatValue = 16f / 9f }
            expectRequest(SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
        } finally {
            compose.runOnUiThread {
                fullscreen.value = false
                PlaybackPrefs.fullscreenOrientation = original
            }
        }
    }
}
