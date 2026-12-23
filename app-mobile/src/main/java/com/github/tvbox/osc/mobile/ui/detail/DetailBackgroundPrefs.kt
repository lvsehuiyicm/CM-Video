package com.github.tvbox.osc.mobile.ui.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.orhanobut.hawk.Hawk

/**
 * 详情页沉浸背景（壁纸背景 → 沉浸式详情）：
 * 沉浸版式背景图用详情页自己的封面。
 */
object DetailBackgroundPrefs {

    private const val KEY_IMMERSIVE = "mobileDetailImmersiveBackground"

    private var state by mutableStateOf(Hawk.get(KEY_IMMERSIVE, false) ?: false)

    var immersive: Boolean
        get() = state
        set(value) {
            state = value
            Hawk.put(KEY_IMMERSIVE, value)
        }
}
