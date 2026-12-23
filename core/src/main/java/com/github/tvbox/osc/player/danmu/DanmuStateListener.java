package com.github.tvbox.osc.player.danmu;

/**
 * 弹幕有无状态的回调，由播放器控制层实现。
 */
public interface DanmuStateListener {
    void setHasDanmu(boolean hasDanmu);
}
