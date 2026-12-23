package com.github.tvbox.osc.mobile.ui.player

import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import java.util.WeakHashMap

@Composable
internal fun rememberPlayerBrightness(): PlayerBrightness {
    val window = LocalActivity.current?.window
    val brightness = remember(window) { PlayerBrightness(window) }
    DisposableEffect(brightness) { onDispose(brightness::release) }
    return brightness
}

/** 点播和直播共用 Activity 窗口。内联播放叠在另一播放器上时，按最后一次手势决定亮度。 */
internal class PlayerBrightness(private val window: Window?) {
    private val owner = Any()

    val gestureStart: Float
        get() = window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f

    fun set(value: Float) {
        val window = window ?: return
        val active = windows.getOrPut(window) { Overrides(window.attributes.screenBrightness) }
        active.levels.remove(owner)
        active.levels[owner] = value
        window.attributes = window.attributes.apply { screenBrightness = value }
    }

    fun release() {
        val window = window ?: return
        val active = windows[window] ?: return
        val wasCurrent = active.levels.keys.lastOrNull() === owner
        active.levels.remove(owner) ?: return
        if (active.levels.isEmpty()) windows.remove(window)
        if (wasCurrent) {
            window.attributes = window.attributes.apply { screenBrightness = active.levels.values.lastOrNull() ?: active.original }
        }
    }

    private class Overrides(val original: Float) {
        val levels = LinkedHashMap<Any, Float>()
    }

    private companion object {
        val windows = WeakHashMap<Window, Overrides>()
    }
}
