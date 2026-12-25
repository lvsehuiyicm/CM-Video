package com.github.tvbox.osc.mobile.ui.settings

import com.orhanobut.hawk.Hawk

/**
 * CM Video 弹幕服务地址（设置页 → 弹幕外观），配置键为 cmvideo_danmaku_base。
 * 以前放在「高级配置」里，迁移后已填的地址不受影响。
 */
object DanmakuServiceConfig {

    private const val KEY_DANMAKU_SHELL_BASE = "cmvideo_danmaku_base"
    private const val LEGACY_KEY_DANMAKU_SHELL_BASE = "danmaku_shell_base"

    /** CM Video 默认弹幕接口（Pro 同款），弹幕默认开、自动匹配；用户改了就用用户的。 */
    private const val DEFAULT_BASE = "https://chipper-belekoy-1ca22a.netlify.app"

    /** CM Video 弹幕服务地址（弹幕搜索 /detail /dm） */
    var danmakuShellBase: String
        get() {
            // 键存在即用户定过：存空串 = 主动清空关掉，不回落默认；键不存在才用默认
            if (Hawk.contains(KEY_DANMAKU_SHELL_BASE)) {
                Hawk.delete(LEGACY_KEY_DANMAKU_SHELL_BASE)
                return Hawk.get(KEY_DANMAKU_SHELL_BASE, "").trim()
            }
            val legacy = Hawk.get(LEGACY_KEY_DANMAKU_SHELL_BASE, "").trim()
            if (legacy.isNotEmpty()) {
                Hawk.put(KEY_DANMAKU_SHELL_BASE, legacy)
                Hawk.delete(LEGACY_KEY_DANMAKU_SHELL_BASE)
                return legacy
            }
            return DEFAULT_BASE
        }
        set(value) {
            val normalized = value.trim().trimEnd('/')
            Hawk.delete(LEGACY_KEY_DANMAKU_SHELL_BASE)
            // 清空存空串留标记，和「从没设置过」分开，关得掉
            Hawk.put(KEY_DANMAKU_SHELL_BASE, normalized)
        }

    val danmakuShellAvailable: Boolean get() = danmakuShellBase.isNotEmpty()
}
