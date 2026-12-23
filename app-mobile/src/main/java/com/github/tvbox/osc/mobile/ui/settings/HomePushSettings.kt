package com.github.tvbox.osc.mobile.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.tvbox.osc.mobile.ui.home.HomePushAnchor
import com.github.tvbox.osc.mobile.ui.home.HomePushPreferences

@Composable
internal fun HomePushSettings() {
    val floating by HomePushPreferences.floating.collectAsStateWithLifecycle()
    SettingsGroup("首页推送入口") {
        SettingsRadioRow(
            title = "顶部按钮", selected = !floating,
            subtitle = "使用首页顶部的推送入口",
            onClick = { HomePushPreferences.setFloating(false) },
        )
        SettingsRadioRow(
            title = "边缘悬浮", selected = floating,
            subtitle = "仅在首页显示，拖动后吸附到左右边缘并记住位置",
            onClick = { HomePushPreferences.setFloating(true) },
            divider = floating,
        )
        if (floating) SettingsRow(
            title = "重置悬浮位置", subtitle = "回到首页右侧",
            onClick = { HomePushPreferences.setAnchor(HomePushAnchor()) }, divider = false,
        )
    }
}
