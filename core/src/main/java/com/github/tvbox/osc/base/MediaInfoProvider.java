package com.github.tvbox.osc.base;

import com.google.gson.JsonObject;

/**
 * 当前播放媒体信息提供者，由各客户端模块的播放界面实现。
 */
public interface MediaInfoProvider {
    JsonObject getMediaInfo();
}
