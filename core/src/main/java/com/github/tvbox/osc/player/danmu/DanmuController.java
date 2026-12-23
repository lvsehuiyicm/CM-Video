package com.github.tvbox.osc.player.danmu;

/**
 * 播放页用到的弹幕控制入口。旧引擎（DFM）和逐帧引擎各有一套实现，播放页只认这个接口，
 * 起播时按设置挑一个。
 */
public interface DanmuController {

    /** 播放器状态变化时调用：补上起播前挂起的加载 */
    void startIfReady();

    void check(String danmu, String title, String episode);

    void check(String danmu, String title, String episode, DanmuLoadController.LoadCallback callback);

    /** WS 实时弹幕推入一条；mode 沿用 B 站编号（1 滚动、4 底部、5 顶部、7 高级） */
    void addLiveDanmaku(String content, int mode, int color, float fontSize);

    void applySettings(boolean reload);

    void applyStyleSettings();

    /** 滑条拖动时的实时预览，不读不写 Hawk */
    void applyLiveSettings(int maxLine, float speed, float alpha, float scale, int stroke, int margin);

    /** 开关弹幕，返回切换后的状态 */
    boolean toggle();

    void reset();

    void destroy();
}
