package com.github.tvbox.osc.mobile.ui.player

import android.content.Context
import android.widget.Toast

/** 弹幕提示：播放设置里关掉「弹幕提示」后全部静音 */
object DanmakuToast {
    fun show(context: Context, text: String) {
        if (!PlaybackPrefs.danmakuToast) return
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
}
