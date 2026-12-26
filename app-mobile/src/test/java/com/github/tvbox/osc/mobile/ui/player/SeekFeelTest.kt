package com.github.tvbox.osc.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekFeelTest {
    private val twoHours = 2 * 60 * 60 * 1000L
    private val width = 1080

    @Test
    fun smallSwipeMovesSecondsNotMinutes() {
        // 挪屏宽 3%：旧逻辑跳 3.6 分钟，新逻辑约 1 秒
        val delta = gestureSeekDeltaMs(width * 0.03f, width, twoHours)
        assertTrue("delta=$delta", delta in 500L..3_000L)
        // 挪屏宽 10%：约 6 秒；30% 约 30 秒
        val delta10 = gestureSeekDeltaMs(width * 0.10f, width, twoHours)
        assertTrue("delta10=$delta10", delta10 in 3_000L..10_000L)
        val delta30 = gestureSeekDeltaMs(width * 0.30f, width, twoHours)
        assertTrue("delta30=$delta30", delta30 in 20_000L..40_000L)
    }

    @Test
    fun fullSwipeCappedAtThreeMinutes() {
        assertEquals(180_000L, gestureSeekDeltaMs(width.toFloat(), width, twoHours))
        assertEquals(-180_000L, gestureSeekDeltaMs(-width.toFloat(), width, twoHours))
        // 超出屏宽也不再变大
        assertEquals(180_000L, gestureSeekDeltaMs(width * 2f, width, twoHours))
    }

    @Test
    fun shortVideoRangeFloorAndCap() {
        val tenMin = 10 * 60 * 1000L
        // 10 分钟片子滑满屏最多 3 分钟；1 分钟短片不超过片长
        assertEquals(180_000L, gestureSeekDeltaMs(width.toFloat(), width, tenMin))
        assertEquals(60_000L, gestureSeekDeltaMs(width.toFloat(), width, 60_000L))
        assertEquals(0L, gestureSeekDeltaMs(100f, width, 0L))
        assertEquals(0L, gestureSeekDeltaMs(100f, 0, tenMin))
    }

    @Test
    fun fineFactorByVerticalDistance() {
        assertEquals(1f, scrubFineFactor(0f), 0.001f)
        assertEquals(1f, scrubFineFactor(28f), 0.001f)
        assertEquals(0.08f, scrubFineFactor(96f), 0.001f)
        assertEquals(0.08f, scrubFineFactor(200f), 0.001f)
        val mid = scrubFineFactor(62f)
        assertTrue(mid in 0.4f..0.65f)
    }
}
