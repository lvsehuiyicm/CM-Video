package com.github.tvbox.osc.mobile.plugins

import androidx.activity.compose.setContent
import com.github.tvbox.osc.mobile.MainActivity
import com.github.tvbox.osc.mobile.ui.KoreplayApp
import com.github.tvbox.osc.mobile.ui.player.PipController
import com.github.tvbox.osc.mobile.ui.theme.ThemeState

class BuiltinMobileUiPlugin : MobileUiPlugin {
    override fun fontScale(): Float = ThemeState.config.value.fontScale.factor.also { ThemeState.appliedFontFactor = it }

    override fun mount(activity: MainActivity) {
        PipController.attach(activity)
        // 冷启动：首页快照趁 Compose 首帧之前在后台读好
        runCatching {
            if (com.github.tvbox.osc.mobile.cache.CachePrefs.homeInstant) {
                com.github.tvbox.osc.mobile.data.HomeSnapshotStore.prefetchLatest(
                    com.orhanobut.hawk.Hawk.get(com.github.tvbox.osc.util.HawkConfig.API_URL, ""),
                )
            }
        }
        activity.setContent { KoreplayApp(onDecline = { activity.finishFromUserBack() }) }
    }

    override fun onUserLeave(activity: MainActivity) = PipController.onUserLeaveHint(activity)
    override fun onPictureInPicture(active: Boolean) = PipController.onModeChanged(active)
    override fun unmount(activity: MainActivity) = PipController.detach(activity)
}
