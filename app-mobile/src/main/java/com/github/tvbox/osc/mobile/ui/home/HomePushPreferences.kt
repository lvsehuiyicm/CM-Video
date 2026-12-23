package com.github.tvbox.osc.mobile.ui.home

import com.orhanobut.hawk.Hawk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class HomePushAnchor(val right: Boolean = true, val heightFraction: Float = 0.65f)

internal object HomePushPreferences {
    private val floatingState = MutableStateFlow(Hawk.get<Boolean>("home_push_floating", false))
    val floating = floatingState.asStateFlow()
    private val anchorState = MutableStateFlow(HomePushAnchor(
        Hawk.get<Boolean>("home_push_right", true),
        Hawk.get<Float>("home_push_height", 0.65f).let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0.65f },
    ))
    val anchor = anchorState.asStateFlow()

    fun setFloating(value: Boolean) {
        Hawk.put("home_push_floating", value)
        floatingState.value = value
    }

    fun setAnchor(value: HomePushAnchor) {
        val normalized = value.copy(heightFraction = value.heightFraction.let {
            if (it.isFinite()) it.coerceIn(0f, 1f) else 0.65f
        })
        Hawk.put("home_push_right", normalized.right)
        Hawk.put("home_push_height", normalized.heightFraction)
        anchorState.value = normalized
    }
}
