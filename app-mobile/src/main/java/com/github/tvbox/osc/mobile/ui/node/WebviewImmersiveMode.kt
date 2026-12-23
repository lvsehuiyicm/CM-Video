package com.github.tvbox.osc.mobile.ui.node

import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Owns immersive system bars only while this browser window is in fullscreen. */
@Suppress("DEPRECATION")
@Composable
internal fun WebviewImmersiveMode(window: Window?, enabled: Boolean) {
    DisposableEffect(window, enabled) {
        if (window == null || !enabled) {
            onDispose { }
        } else {
            val decor = window.decorView
            val controller = WindowCompat.getInsetsController(window, decor)
            val initialInsets = ViewCompat.getRootWindowInsets(decor)
            // A newly created Dialog can enter composition before its first insets dispatch.
            // In that case the existing window flags describe its initial visibility.
            val initialStatusVisible = initialInsets?.isVisible(WindowInsetsCompat.Type.statusBars())
                ?: (decor.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN == 0 &&
                    window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN == 0)
            val initialNavigationVisible = initialInsets?.isVisible(WindowInsetsCompat.Type.navigationBars())
                ?: (decor.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION == 0)
            val initialBehavior = controller.systemBarsBehavior
            var active = true

            fun hideSystemBars() {
                if (!active) return
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }

            // Reapply after a file picker or another window releases focus. Do not react to
            // every insets update: the user must still be able to reveal transient bars.
            val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                if (hasFocus) hideSystemBars()
            }
            val observer = decor.viewTreeObserver
            observer.addOnWindowFocusChangeListener(focusListener)
            hideSystemBars()

            onDispose {
                active = false
                val currentObserver = if (observer.isAlive) observer else decor.viewTreeObserver
                if (currentObserver.isAlive) {
                    currentObserver.removeOnWindowFocusChangeListener(focusListener)
                }
                controller.systemBarsBehavior = initialBehavior
                if (initialStatusVisible) controller.show(WindowInsetsCompat.Type.statusBars())
                else controller.hide(WindowInsetsCompat.Type.statusBars())
                if (initialNavigationVisible) controller.show(WindowInsetsCompat.Type.navigationBars())
                else controller.hide(WindowInsetsCompat.Type.navigationBars())
            }
        }
    }
}
