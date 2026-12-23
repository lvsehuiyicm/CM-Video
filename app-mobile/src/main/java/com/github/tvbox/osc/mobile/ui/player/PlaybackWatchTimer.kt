package com.github.tvbox.osc.mobile.ui.player

/** 以单调时钟结算播放状态持续的时间；媒体位置和倍速不参与累计。 */
internal class PlaybackWatchTimer {
    private var lastSampleMs: Long? = null
    private var wasPlaying = false

    fun update(nowMs: Long, playing: Boolean): Long {
        val previous = lastSampleMs
        val elapsedMs = if (wasPlaying && previous != null) {
            (nowMs - previous).coerceAtLeast(0L)
        } else {
            0L
        }
        lastSampleMs = nowMs
        wasPlaying = playing
        return elapsedMs
    }
}
