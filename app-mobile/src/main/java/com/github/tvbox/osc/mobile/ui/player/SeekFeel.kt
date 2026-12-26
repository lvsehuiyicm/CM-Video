package com.github.tvbox.osc.mobile.ui.player

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign

/**
 * 快进手感换算（点播/直播、经典/影院共用一套）。
 *
 * 旧横滑手势是「滑满屏宽 = 整部时长」：1 小时 20 分的片子手指稍微一动
 * 就跳好几分钟（xu 录屏实证 00:12→04:42、04:42→07:23 连续跳）。改成固定手感：
 * - 滑满屏最多跳 3 分钟，和片长无关（短片不超过片长本身）；
 * - 非线性：小幅滑动更精细（挪屏宽 3% 约 1 秒、10% 约 6 秒、30% 约 30 秒、
 *   半屏约 1 分钟），想跳远就多滑几次或拖进度条。
 */
internal fun gestureSeekDeltaMs(dxPx: Float, widthPx: Int, durationMs: Long): Long {
    if (widthPx <= 0 || durationMs <= 0L) return 0L
    val ratio = (dxPx / widthPx).coerceIn(-1f, 1f)
    val range = 180_000L.coerceAtMost(durationMs)
    val shaped = sign(ratio) * abs(ratio).toDouble().pow(1.5)
    return (range * shaped).toLong()
}

/**
 * 拖进度条时手指离轨道越远越精细（往上/往下滑出进度条进入精细模式）：
 * 28dp 以内 1:1 跟手，96dp 以外只走 8%，中间线性过渡。
 * 配合相对拖动（按下不跳到手指位置），长片小幅调整不用怕一动几分钟。
 */
internal fun scrubFineFactor(verticalDistanceDp: Float): Float = when {
    verticalDistanceDp <= 28f -> 1f
    verticalDistanceDp >= 96f -> 0.08f
    else -> 1f - (verticalDistanceDp - 28f) / 68f * 0.92f
}
