package com.github.tvbox.osc.mobile.ui.theme

import android.view.Window
import android.os.Build
import android.graphics.Color
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.WeakHashMap

/** 全屏隐藏优先于详情透明状态栏，释放请求后恢复同一窗口仍在使用的模式。 */
private object SystemBarVisibilityRequests {
    private class Owners(window: Window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        private val insets = ViewCompat.getRootWindowInsets(window.decorView)
        val statusVisible = insets?.isVisible(WindowInsetsCompat.Type.statusBars()) ?: true
        val navigationVisible = insets?.isVisible(WindowInsetsCompat.Type.navigationBars()) ?: true
        val behavior = controller.systemBarsBehavior
        @Suppress("DEPRECATION") val statusColor = window.statusBarColor
        val statusContrast = if (Build.VERSION.SDK_INT >= 29) window.isStatusBarContrastEnforced else false
        val hidden = mutableSetOf<Any>()
        val transparentStatus = mutableSetOf<Any>()
    }

    private val windows = WeakHashMap<Window, Owners>()

    fun acquire(window: Window, token: Any, transparentStatus: Boolean) {
        val owners = windows.getOrPut(window) { Owners(window) }
        (if (transparentStatus) owners.transparentStatus else owners.hidden).add(token)
        apply(window, owners)
    }

    fun release(window: Window, token: Any) {
        val owners = windows[window] ?: return
        owners.hidden.remove(token)
        owners.transparentStatus.remove(token)
        apply(window, owners)
        if (owners.hidden.isEmpty() && owners.transparentStatus.isEmpty()) windows.remove(window)
    }

    @Suppress("DEPRECATION")
    private fun apply(window: Window, owners: Owners) {
        val transparent = owners.transparentStatus.isNotEmpty()
        window.statusBarColor = if (transparent) Color.TRANSPARENT else owners.statusColor
        if (Build.VERSION.SDK_INT >= 29) window.isStatusBarContrastEnforced = if (transparent) false else owners.statusContrast
        if (owners.hidden.isNotEmpty()) {
            owners.controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            owners.controller.hide(WindowInsetsCompat.Type.systemBars())
            return
        }
        owners.controller.systemBarsBehavior = owners.behavior
        with(owners.controller) {
            if (transparent || owners.statusVisible) show(WindowInsetsCompat.Type.statusBars())
            else hide(WindowInsetsCompat.Type.statusBars())
            if (owners.navigationVisible) show(WindowInsetsCompat.Type.navigationBars())
            else hide(WindowInsetsCompat.Type.navigationBars())
        }
    }
}

/** 生命周期由宿主决定；导航覆盖层应放在 AnimatedContent 外，按目标路由交接。 */
@Composable
internal fun HideSystemBars() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val token = Any()
        SystemBarVisibilityRequests.acquire(window, token, transparentStatus = false)
        onDispose { SystemBarVisibilityRequests.release(window, token) }
    }
}

/** 宿主已启用 edge-to-edge；该请求保留时间/电量，并让海报透过状态栏。 */
@Composable
internal fun ShowTransparentStatusBar() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val token = Any()
        SystemBarVisibilityRequests.acquire(window, token, transparentStatus = true)
        onDispose { SystemBarVisibilityRequests.release(window, token) }
    }
}
