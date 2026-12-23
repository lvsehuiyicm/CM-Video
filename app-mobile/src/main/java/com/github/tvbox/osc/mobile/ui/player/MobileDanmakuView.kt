package com.github.tvbox.osc.mobile.ui.player

import android.content.Context
import com.github.tvbox.osc.player.danmu.DanmakuFlagsHook
import com.github.tvbox.osc.player.danmu.DanmakuPlaybackHook
import master.flame.danmaku.controller.DrawHandler
import master.flame.danmaku.danmaku.model.BaseDanmaku
import master.flame.danmaku.danmaku.model.DanmakuTimer
import master.flame.danmaku.danmaku.model.android.DanmakuContext
import master.flame.danmaku.danmaku.parser.BaseDanmakuParser
import master.flame.danmaku.ui.widget.DanmakuView
import java.util.concurrent.atomic.AtomicBoolean

/** DFM retains its cache/layout, while each vsync uses the sampled media clock. */
internal class MobileDanmakuView(context: Context) : DanmakuView(context), DanmakuFlagsHook, DanmakuPlaybackHook {
    private var flagsApplier: Runnable? = null
    private val flagsDirty = AtomicBoolean(false)
    @Volatile private var playbackClock: DanmakuPlaybackHook.Clock? = null
    @Volatile private var callback: DrawHandler.Callback? = null
    private val clockCallback = object : DrawHandler.Callback {
        override fun prepared() { callback?.prepared() }
        override fun updateTimer(timer: DanmakuTimer) {
            callback?.updateTimer(timer)
            playbackClock?.let { timer.update(it.timeMs()) }
        }
        override fun danmakuShown(danmaku: BaseDanmaku) { callback?.danmakuShown(danmaku) }
        override fun drawingFinished() { callback?.drawingFinished() }
    }

    override fun setPlaybackClock(clock: DanmakuPlaybackHook.Clock?) {
        playbackClock = clock
        super.setCallback(if (clock != null) clockCallback else callback)
    }

    override fun setCallback(callback: DrawHandler.Callback?) {
        this.callback = callback
        super.setCallback(if (playbackClock != null) clockCallback else callback)
    }

    override fun prepare(parser: BaseDanmakuParser, config: DanmakuContext) {
        // Non-block mode bypasses DFM's >=16ms timer step. Its empty-screen
        // sleep uses wall time, so the host pauses media-clock rendering instead.
        config.updateMethod = if (playbackClock != null) UPDATE_IN_VSYNC else UPDATE_IN_HANDLER
        flagsDirty.set(true)
        super.prepare(parser, config)
        handler?.let { drawHandler ->
            drawHandler.post {
                drawHandler.enableNonBlockMode(playbackClock != null)
                drawHandler.setIdleSleep(playbackClock == null)
            }
        }
    }

    override fun getCurrentTime(): Long {
        val clock = playbackClock
        return if (isPrepared && clock != null) clock.timeMs() else super.getCurrentTime()
    }

    override fun seekTo(ms: Long?) {
        flagsDirty.set(true)
        super.seekTo(ms)
    }

    override fun setFlagsApplier(applier: Runnable?) {
        flagsApplier = applier
        flagsDirty.set(true)
    }

    override fun drawDanmakus(): Long {
        // Apply pending parameters before the worker hands drawing to UI.
        if (flagsDirty.compareAndSet(true, false)) flagsApplier?.run()
        return super.drawDanmakus()
    }

    private companion object {
        const val UPDATE_IN_VSYNC: Byte = 0
        const val UPDATE_IN_HANDLER: Byte = 2
    }
}
