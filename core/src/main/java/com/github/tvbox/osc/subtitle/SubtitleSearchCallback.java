package com.github.tvbox.osc.subtitle;

import com.github.tvbox.osc.bean.Subtitle;

/**
 * 字幕直链获取完成的回调，由界面层实现。
 */
public interface SubtitleSearchCallback {
    void loadSubtitle(Subtitle subtitle);
}
