package com.github.tvbox.osc.mobile.ui.settings

import com.orhanobut.hawk.Hawk

/**
 * 壳子弹幕服务地址（设置页 → 弹幕外观），配置键为 danmaku_shell_base。
 * 以前放在「高级配置」里，迁移后已填的地址不受影响。
 */
object DanmakuServiceConfig {

    private const val KEY_DANMAKU_SHELL_BASE = "danmaku_shell_base"

    /** CM Video 默认弹幕接口（Pro 同款），弹幕默认开、自动匹配；用户改了就用用户的。 */
    private const val DEFAULT_BASE = "https://chipper-belekoy-1ca22a.netlify.app"

    /** 壳子弹幕服务地址（弹幕搜索 /detail /dm） */
    var danmakuShellBase: String
        get() = Hawk.get(KEY_DANMAKU_SHELL_BASE, DEFAULT_BASE).trim().ifEmpty { DEFAULT_BASE }
        set(value) {
            val normalized = value.trim().trimEnd('/')
            if (normalized.isEmpty()) Hawk.delete(KEY_DANMAKU_SHELL_BASE) else Hawk.put(KEY_DANMAKU_SHELL_BASE, normalized)
        }

    val danmakuShellAvailable: Boolean get() = danmakuShellBase.isNotEmpty()
}
