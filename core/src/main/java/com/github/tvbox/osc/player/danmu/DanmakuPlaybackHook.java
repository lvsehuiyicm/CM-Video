package com.github.tvbox.osc.player.danmu;

/** Compatibility views can accept a media-clock time for each rendered frame. */
public interface DanmakuPlaybackHook {
    interface Clock { long timeMs(); }
    void setPlaybackClock(Clock clock);
}
