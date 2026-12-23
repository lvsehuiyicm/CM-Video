package com.github.tvbox.osc.player.danmu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * 逐帧引擎的时钟和轨道：用模拟的播放器（位置带采样抖动）驱动，检查每帧推进是否均匀、
 * 和视频是否同步、同一轨道上的弹幕是否会重叠。
 */
class FrameEngineTest {

    /** 模拟播放器：真实位置按倍速走，读数带 ±jitter 毫秒的噪声 */
    private class FakePlayer(var speed: Double = 1.0, val jitterMs: Double = 8.0, seed: Long = 7) {
        private val random = Random(seed)
        var positionAtStart = 0.0
        var startNs = 0L
        var stalledAt: Double? = null

        fun truePosition(ns: Long): Double = stalledAt ?: (positionAtStart + (ns - startNs) / 1e6 * speed)

        fun read(ns: Long): Long {
            val noise = if (stalledAt != null) 0.0 else (random.nextDouble() * 2 - 1) * jitterMs
            return (truePosition(ns) + noise).roundToLong()
        }

        fun changeSpeed(ns: Long, value: Double) {
            positionAtStart = truePosition(ns)
            startNs = ns
            speed = value
        }
    }

    private class Result(val steps: List<Double>, val syncErrors: List<Double>)

    /** 按 hz 出帧、每 250ms 采样一次，返回每帧推进量和每帧与真实位置的误差 */
    private fun run(hz: Double, seconds: Double, player: FakePlayer,
                    events: (Long, FrameClock) -> Unit = { _, _ -> }): Result {
        val clock = FrameClock()
        val period = (1e9 / hz).roundToLong()
        val sampleEvery = 250_000_000L
        var nextSample = 0L
        var lastPos = Long.MIN_VALUE
        var lastChange = 0L
        var last = Double.NaN
        val steps = ArrayList<Double>()
        val errors = ArrayList<Double>()
        var ns = 0L
        val end = (seconds * 1e9).toLong()
        while (ns <= end) {
            events(ns, clock)
            while (nextSample <= ns) {
                val pos = player.read(nextSample)
                val moved = pos != lastPos
                if (moved) {
                    lastPos = pos
                    lastChange = nextSample
                }
                val advancing = if (clock.isRunning) moved || nextSample - lastChange < 320_000_000L else moved
                clock.onSample(pos.toDouble(), nextSample, advancing, player.speed)
                nextSample += sampleEvery
            }
            val t = clock.frameTime(ns)
            if (!last.isNaN() && ns > 2_000_000_000L) {
                steps += t - last
                errors += abs(t - player.truePosition(ns))
            }
            last = t
            ns += period
        }
        return Result(steps, errors)
    }

    private fun p99(values: List<Double>): Double = values.sorted()[(values.size * 0.99).toInt().coerceAtMost(values.size - 1)]

    @Test fun everyFrameAdvancesEvenlyOnAnyRefreshRate() {
        for (hz in listOf(60.0, 90.0, 120.0, 144.0)) {
            val result = run(hz, 30.0, FakePlayer())
            val ideal = 1000.0 / hz
            val bad = result.steps.count { it < ideal * 0.93 || it > ideal * 1.07 }
            val repeated = result.steps.count { it <= 0.0 }
            assertEquals("${hz}Hz 出现停帧", 0, repeated)
            assertTrue("${hz}Hz 不均匀的帧 $bad / ${result.steps.size}", bad.toDouble() / result.steps.size < 0.005)
            assertTrue("${hz}Hz 同步误差 p99=${p99(result.syncErrors)}ms", p99(result.syncErrors) < 30.0)
        }
    }

    @Test fun speedChangeStaysSmoothAndInSync() {
        val player = FakePlayer()
        val change = 10_000_000_000L
        val result = run(120.0, 25.0, player) { ns, clock ->
            if (ns == change - change % 8_333_333L) {
                player.changeSpeed(ns, 2.0)
                clock.setSpeed(2.0, ns) // MyVideoView.setSpeed 立刻通知
            }
        }
        val after = result.steps.drop((9.0 * 120).toInt())
        assertTrue("倍速后有停帧", after.none { it <= 0.0 })
        assertTrue("倍速后同步误差 p99=${p99(result.syncErrors)}ms", p99(result.syncErrors) < 40.0)
    }

    @Test fun clockHoldsWhileBufferingAndResumesWithoutJump() {
        val player = FakePlayer(jitterMs = 0.0)
        var resumed = false
        val result = run(120.0, 20.0, player) { ns, _ ->
            if (ns >= 8_000_000_000L && player.stalledAt == null && !resumed) {
                player.stalledAt = player.truePosition(ns)
            }
            if (ns >= 10_000_000_000L && player.stalledAt != null) {
                player.positionAtStart = player.stalledAt!!
                player.startNs = ns
                player.stalledAt = null
                resumed = true
            }
        }
        // 缓冲恢复后时钟不跳：最大单帧推进不超过 3 帧的量
        assertTrue("恢复时跳了 ${result.steps.max()}ms", result.steps.max() < 1000.0 / 120 * 3)
        // 恢复两秒后重新跟上视频
        assertTrue(result.syncErrors.takeLast(120 * 5).all { it < 30.0 })
    }

    @Test fun seekRealignsImmediately() {
        val clock = FrameClock()
        clock.onSample(1000.0, 0L, true, 1.0)
        clock.frameTime(16_000_000L)
        clock.seek(60_000.0, 20_000_000L, false)
        assertEquals(60_000.0, clock.frameTime(30_000_000L), 0.001)
        assertFalse(clock.isRunning)
    }

    @Test fun scrollLanesNeverOverlap() {
        val lanes = FrameLanes()
        val width = 2400f
        val laneHeight = 46f
        lanes.configure(width, 1080f, laneHeight, 8f, 8)
        val duration = 9000.0 * 1.5
        val random = Random(3)
        data class Item(val lane: Int, val span: Int, val start: Double, val speed: Double, val w: Float)
        val placed = ArrayList<Item>()
        var t = 0.0
        repeat(4000) {
            t += random.nextDouble() * 120.0
            val w = 120f + random.nextFloat() * 900f
            val h = if (random.nextInt(8) == 0) laneHeight * 1.44f else laneHeight
            val span = lanes.spanOf(h)
            val speed = (width + w) / duration
            val lane = lanes.placeScroll(false, t, speed, w, span)
            if (lane >= 0) placed += Item(lane, span, t, speed, w)
        }
        assertTrue("一条都没放下", placed.size > 500)
        // 同一轨道上任意两条在任意时刻都不重叠
        for (i in placed.indices) {
            val a = placed[i]
            for (j in i + 1 until placed.size) {
                val b = placed[j]
                if (b.start > a.start + duration) break
                val shared = a.lane < b.lane + b.span && b.lane < a.lane + a.span
                if (!shared) continue
                var time = b.start
                while (time <= a.start + duration) {
                    val ax = width - a.speed * (time - a.start)
                    val bx = width - b.speed * (time - b.start)
                    val overlap = bx < ax + a.w - 0.5 && ax < bx + b.w - 0.5 && ax + a.w > 0 && bx < width
                    assertFalse("轨道 ${a.lane} 在 $time 重叠", overlap)
                    time += 50.0
                }
            }
        }
    }

    @Test fun fixedLanesWaitForTheirDuration() {
        val lanes = FrameLanes()
        lanes.configure(1920f, 1080f, 40f, 4f, 2)
        assertEquals(0, lanes.placeFixed(false, 0.0, 3800.0, 1))
        assertEquals(1, lanes.placeFixed(false, 100.0, 3800.0, 1))
        assertEquals(-1, lanes.placeFixed(false, 200.0, 3800.0, 1))
        assertEquals(0, lanes.placeFixed(false, 3800.0, 3800.0, 1))
    }

    @Test fun reservedLanesBlockOtherScrollingComments() {
        val lanes = FrameLanes()
        lanes.configure(1920f, 1080f, 40f, 4f, 8)
        val speed = (1920.0 + 300.0) / 9000.0
        // 把 0~7 号轨道各放一条，0、1 号最早
        for (i in 0 until 8) assertEquals(i, lanes.placeScroll(false, i * 10.0, speed, 300f, 1))
        assertEquals(0, lanes.reserveSoonest(speed, 2, 4))
        assertTrue(lanes.isReserved(0) && lanes.isReserved(1))
        // 预留上限 4 条：再要 2 条可以，第三组不行
        assertEquals(2, lanes.reserveSoonest(speed, 2, 4))
        assertEquals(-1, lanes.reserveSoonest(speed, 2, 4))
        // 很久以后轨道都空了，普通弹幕也进不了预留的轨道；反向弹幕不受影响
        assertEquals(4, lanes.placeScroll(false, 60_000.0, speed, 300f, 1))
        assertEquals(0, lanes.placeScroll(true, 60_000.0, speed, 300f, 1))
        lanes.clearReservations()
        assertEquals(0, lanes.placeScroll(false, 60_000.0, speed, 300f, 1))
    }

    /**
     * 和 FrameDanmakuEngine 同一套入场规则：放不下进等待队列，每帧先排特效（排不上就预留轨道），
     * 再排普通弹幕。密集弹幕下，实际上屏的特效比例要接近「特效密度」设置。
     */
    @Test fun effectDensitySurvivesDenseComments() {
        val report = StringBuilder()
        for (gap in listOf(400.0, 150.0, 60.0)) {
            for (step in listOf(2, 4, 8)) {
                val r = simulateDensity(step, gap, 8)
                report.appendLine("1/$step 间隔${gap.toInt()}ms：应有 %.1f%% 实际 %.1f%% 特效存活 %.0f%% 普通存活 %.0f%%"
                    .format(r[0], r[1], r[2], r[3]))
                // 特效实际占比接近设置：不低于 70%，也不能挤掉普通弹幕变成满屏特效（不超过 140%）
                assertTrue("1/$step 间隔${gap}ms 特效只剩 ${r[1]}%（应有 ${r[0]}%）", r[1] >= r[0] * 0.7)
                assertTrue("1/$step 间隔${gap}ms 特效过多 ${r[1]}%（应有 ${r[0]}%）", r[1] <= r[0] * 1.4)
            }
        }
        println("特效密度\n$report")
    }

    /** 返回 [应有特效占比, 实际上屏特效占比, 特效存活率, 普通存活率]，百分比 */
    private fun simulateDensity(step: Int, gapMs: Double, lines: Int): DoubleArray {
        val lanes = FrameLanes()
        val width = 1920f
        val laneHeight = 46f
        lanes.configure(width, 1080f, laneHeight, 8f, lines)
        val duration = 9000.0
        val random = Random(11)
        class Item(val time: Double, val w: Float, val effect: Boolean)
        val items = ArrayList<Item>()
        var t = 0.0
        var index = 0
        while (t < 600_000.0) {
            t += random.nextDouble() * gapMs * 2
            val text = "弹幕内容${random.nextInt(100000)}"
            val effect = DanmuStyle.seedOf(index++, text) % step == 0
            items += Item(t, 120f + random.nextFloat() * 500f + if (effect) 80f else 0f, effect)
        }
        val effectSpan = lanes.spanOf(laneHeight * 1.44f)
        fun span(s: Item) = if (s.effect) effectSpan else 1
        fun speed(s: Item) = (width + s.w) / duration
        var inEffect = 0
        var shownEffect = 0
        var shownNormal = 0
        val waiting = ArrayList<Item>()
        val share = FrameEffectShare()
        var cursor = 0
        var now = 0.0
        fun shown(s: Item) {
            if (s.effect) shownEffect++ else shownNormal++
            share.onShown(s.effect)
        }
        while (cursor < items.size || waiting.isNotEmpty()) {
            now += 16.0
            lanes.clearReservations()
            for (effects in listOf(true, false)) {
                val it = waiting.iterator()
                while (it.hasNext()) {
                    val s = it.next()
                    if (s.effect != effects) continue
                    if (now - s.time > if (effects) 3000.0 else 500.0) { it.remove(); continue }
                    if (lanes.placeScroll(false, now, speed(s), s.w, span(s)) >= 0) {
                        shown(s)
                        it.remove()
                    } else if (effects && share.behind(step)) {
                        lanes.reserveSoonest(speed(s), span(s), span(s))
                    }
                }
            }
            while (cursor < items.size && items[cursor].time <= now) {
                val s = items[cursor++]
                if (s.effect) inEffect++
                if (lanes.placeScroll(false, s.time, speed(s), s.w, span(s)) >= 0) {
                    shown(s)
                } else if (waiting.size < 96 || (s.effect && waiting.size < 128)) {
                    waiting += s
                }
            }
        }
        val shown = (shownEffect + shownNormal).coerceAtLeast(1)
        return doubleArrayOf(
            inEffect * 100.0 / items.size,
            shownEffect * 100.0 / shown,
            shownEffect * 100.0 / inEffect.coerceAtLeast(1),
            shownNormal * 100.0 / (items.size - inEffect).coerceAtLeast(1),
        )
    }
}
