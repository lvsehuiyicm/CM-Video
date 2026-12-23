package com.github.tvbox.osc.mobile.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 影院样式专用图标（参照 SF Symbols 的观感手绘）：24 网格、统一 1.8 线宽、圆头圆角；
 * 播放/暂停/上下集这类主操作用实心圆角形状。颜色由 Icon 的 tint 决定。
 */
internal object CinemaIcons {

    val Back: ImageVector by lazy {
        icon("Back") { line(2.2f) { moveTo(15f, 4.5f); lineTo(7.5f, 12f); lineTo(15f, 19.5f) } }
    }

    val More: ImageVector by lazy {
        icon("More") { solid { circle(5f, 12f, 1.75f); circle(12f, 12f, 1.75f); circle(19f, 12f, 1.75f) } }
    }

    val Play: ImageVector by lazy {
        icon("Play") { solid(round = 2.6f) { moveTo(7.4f, 5.6f); lineTo(17.8f, 12f); lineTo(7.4f, 18.4f); close() } }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            solid {
                roundRect(6.2f, 5f, 10f, 19f, 1.6f)
                roundRect(14f, 5f, 17.8f, 19f, 1.6f)
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        icon("SkipNext") {
            solid(round = 2f) { moveTo(5f, 6.4f); lineTo(14.2f, 12f); lineTo(5f, 17.6f); close() }
            solid { roundRect(16.4f, 5.8f, 19f, 18.2f, 1.3f) }
        }
    }

    val SkipPrevious: ImageVector by lazy {
        icon("SkipPrevious") {
            solid(round = 2f) { moveTo(19f, 6.4f); lineTo(9.8f, 12f); lineTo(19f, 17.6f); close() }
            solid { roundRect(5f, 5.8f, 7.6f, 18.2f, 1.3f) }
        }
    }

    /** 后退：逆时针圆弧 + 顶部箭头，秒数由调用方叠在圆心 */
    val Rewind: ImageVector by lazy {
        icon("Rewind") {
            line(1.9f) { moveTo(5.505f, 9.25f); arcTo(7.5f, 7.5f, 0f, true, false, 12f, 5.5f) }
            line(1.9f) { moveTo(14.4f, 3.1f); lineTo(12f, 5.5f); lineTo(14.4f, 7.9f) }
        }
    }

    /** 前进：顺时针圆弧 + 顶部箭头 */
    val Forward: ImageVector by lazy {
        icon("Forward") {
            line(1.9f) { moveTo(18.495f, 9.25f); arcTo(7.5f, 7.5f, 0f, true, true, 12f, 5.5f) }
            line(1.9f) { moveTo(9.6f, 3.1f); lineTo(12f, 5.5f); lineTo(9.6f, 7.9f) }
        }
    }

    val Fullscreen: ImageVector by lazy {
        icon("Fullscreen") {
            line(2f) {
                moveTo(4f, 9f); verticalLineTo(4f); horizontalLineTo(9f)
                moveTo(15f, 4f); horizontalLineTo(20f); verticalLineTo(9f)
                moveTo(20f, 15f); verticalLineTo(20f); horizontalLineTo(15f)
                moveTo(9f, 20f); horizontalLineTo(4f); verticalLineTo(15f)
            }
        }
    }

    val ExitFullscreen: ImageVector by lazy {
        icon("ExitFullscreen") {
            line(2f) {
                moveTo(9f, 4f); verticalLineTo(9f); horizontalLineTo(4f)
                moveTo(20f, 9f); horizontalLineTo(15f); verticalLineTo(4f)
                moveTo(15f, 20f); verticalLineTo(15f); horizontalLineTo(20f)
                moveTo(4f, 15f); horizontalLineTo(9f); verticalLineTo(20f)
            }
        }
    }

    val Pip: ImageVector by lazy {
        icon("Pip") {
            line { roundRect(3f, 5f, 21f, 19f, 2.6f) }
            solid { roundRect(12.2f, 11.6f, 18.4f, 16.4f, 1.2f) }
        }
    }

    /** 投屏图标：屏幕底边开口 + 三角 */
    val Cast: ImageVector by lazy {
        icon("Cast") {
            line {
                moveTo(7.6f, 17.5f)
                lineTo(5.5f, 17.5f)
                arcTo(2f, 2f, 0f, false, true, 3.5f, 15.5f)
                lineTo(3.5f, 6.5f)
                arcTo(2f, 2f, 0f, false, true, 5.5f, 4.5f)
                lineTo(18.5f, 4.5f)
                arcTo(2f, 2f, 0f, false, true, 20.5f, 6.5f)
                lineTo(20.5f, 15.5f)
                arcTo(2f, 2f, 0f, false, true, 18.5f, 17.5f)
                lineTo(16.4f, 17.5f)
            }
            solid(round = 1.4f) { moveTo(12f, 14.2f); lineTo(16.3f, 20f); lineTo(7.7f, 20f); close() }
        }
    }

    /** 弹幕开：带尾巴的对话气泡 + 两行字 */
    val DanmakuOn: ImageVector by lazy {
        icon("DanmakuOn") {
            line {
                bubble()
                moveTo(7.5f, 9.2f); lineTo(16.5f, 9.2f)
                moveTo(7.5f, 12.8f); lineTo(13.5f, 12.8f)
            }
        }
    }

    /** 弹幕关：空气泡 + 斜线 */
    val DanmakuOff: ImageVector by lazy {
        icon("DanmakuOff") {
            line {
                bubble()
                moveTo(4f, 3.5f); lineTo(20f, 20.5f)
            }
        }
    }

    /** 弹幕设置：两根带旋钮的滑条 */
    val Sliders: ImageVector by lazy {
        icon("Sliders") {
            line {
                moveTo(4f, 8f); lineTo(12.4f, 8f)
                moveTo(17.6f, 8f); lineTo(20f, 8f)
                circle(15f, 8f, 2.6f)
                moveTo(4f, 16f); lineTo(6.4f, 16f)
                moveTo(11.6f, 16f); lineTo(20f, 16f)
                circle(9f, 16f, 2.6f)
            }
        }
    }

    /** 时延：秒表 */
    val Timer: ImageVector by lazy {
        icon("Timer") {
            line {
                circle(12f, 13.5f, 7.5f)
                moveTo(12f, 13.5f); lineTo(12f, 9.6f)
                moveTo(9.8f, 2.8f); lineTo(14.2f, 2.8f)
                moveTo(12f, 2.8f); lineTo(12f, 6f)
                moveTo(17.9f, 7.6f); lineTo(19.4f, 6.1f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            solid { roundRect(5f, 10.5f, 19f, 20.5f, 2.6f) }
            line(1.9f) { moveTo(8f, 10.5f); lineTo(8f, 7.5f); arcTo(4f, 4f, 0f, false, true, 16f, 7.5f); lineTo(16f, 10.5f) }
        }
    }

    val Unlock: ImageVector by lazy {
        icon("Unlock") {
            solid { roundRect(5f, 10.5f, 19f, 20.5f, 2.6f) }
            line(1.9f) { moveTo(8f, 10.5f); lineTo(8f, 6.5f); arcTo(4f, 4f, 0f, false, true, 16f, 6.5f); lineTo(16f, 8f) }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            line { circle(10.5f, 10.5f, 6.5f) }
            line(2.2f) { moveTo(15.4f, 15.4f); lineTo(20.5f, 20.5f) }
        }
    }

    val Camera: ImageVector by lazy {
        icon("Camera") {
            line {
                moveTo(6f, 7.5f)
                lineTo(8.2f, 7.5f)
                lineTo(9.6f, 5f)
                lineTo(14.4f, 5f)
                lineTo(15.8f, 7.5f)
                lineTo(18f, 7.5f)
                arcTo(3f, 3f, 0f, false, true, 21f, 10.5f)
                lineTo(21f, 16.5f)
                arcTo(3f, 3f, 0f, false, true, 18f, 19.5f)
                lineTo(6f, 19.5f)
                arcTo(3f, 3f, 0f, false, true, 3f, 16.5f)
                lineTo(3f, 10.5f)
                arcTo(3f, 3f, 0f, false, true, 6f, 7.5f)
                close()
                circle(12f, 13.3f, 3.4f)
            }
        }
    }

    /** 旋转：两段对向圆弧箭头 */
    val Rotate: ImageVector by lazy {
        icon("Rotate") {
            line {
                moveTo(5.42f, 9.61f); arcTo(7f, 7f, 0f, false, true, 18.58f, 9.61f)
                moveTo(18.58f, 14.39f); arcTo(7f, 7f, 0f, false, true, 5.42f, 14.39f)
                moveTo(19.61f, 6.79f); lineTo(18.58f, 9.61f); lineTo(15.98f, 8.11f)
                moveTo(4.39f, 17.21f); lineTo(5.42f, 14.39f); lineTo(8.02f, 15.89f)
            }
        }
    }

    /** 选集：三行列表 + 播放三角 */
    val Episodes: ImageVector by lazy {
        icon("Episodes") {
            line {
                moveTo(4f, 6.5f); lineTo(20f, 6.5f)
                moveTo(4f, 11.5f); lineTo(13f, 11.5f)
                moveTo(4f, 16.5f); lineTo(10f, 16.5f)
            }
            solid(round = 1.4f) { moveTo(15f, 13.2f); lineTo(20.2f, 16.6f); lineTo(15f, 20f); close() }
        }
    }

    /** 章节：书签与目录线，区别于选集的播放列表图标。 */
    val Chapters: ImageVector by lazy {
        icon("Chapters") {
            line {
                moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 15f)
                lineTo(7f, 12.5f); lineTo(4f, 15f); close()
                moveTo(14f, 6f); lineTo(20f, 6f)
                moveTo(14f, 12f); lineTo(20f, 12f)
                moveTo(4f, 20f); lineTo(20f, 20f)
            }
        }
    }

    /** 倍速：仪表盘 + 指针 */
    val Speed: ImageVector by lazy {
        icon("Speed") {
            line { moveTo(5.07f, 18f); arcTo(8f, 8f, 0f, true, true, 18.93f, 18f) }
            line(2f) { moveTo(12f, 14f); lineTo(15.6f, 9.4f) }
            solid { circle(12f, 14f, 1.7f) }
        }
    }

    /** 画面比例：圆角框 + 对角两个角标 */
    val Aspect: ImageVector by lazy {
        icon("Aspect") {
            line {
                roundRect(3f, 6f, 21f, 18f, 2.6f)
                moveTo(6.8f, 11.6f); lineTo(6.8f, 9.4f); lineTo(9.4f, 9.4f)
                moveTo(17.2f, 12.4f); lineTo(17.2f, 14.6f); lineTo(14.6f, 14.6f)
            }
        }
    }

    /** 片头：从竖线出发的箭头（从这里开始播） */
    val Intro: ImageVector by lazy {
        icon("Intro") {
            line(1.9f) {
                moveTo(5f, 5f); lineTo(5f, 19f)
                moveTo(9.5f, 12f); lineTo(19f, 12f)
                moveTo(15.2f, 8.2f); lineTo(19f, 12f); lineTo(15.2f, 15.8f)
            }
        }
    }

    /** 片尾：撞到竖线的箭头（播到这里结束） */
    val Outro: ImageVector by lazy {
        icon("Outro") {
            line(1.9f) {
                moveTo(19f, 5f); lineTo(19f, 19f)
                moveTo(5f, 12f); lineTo(14.5f, 12f)
                moveTo(10.7f, 8.2f); lineTo(14.5f, 12f); lineTo(10.7f, 15.8f)
            }
        }
    }

    val Info: ImageVector by lazy {
        icon("Info") {
            line { circle(12f, 12f, 8.6f); moveTo(12f, 11f); lineTo(12f, 16.6f) }
            solid { circle(12f, 7.7f, 1.25f) }
        }
    }

    /** 切换播放内核：叠放的两张卡片 + 播放三角 */
    val Engine: ImageVector by lazy {
        icon("Engine") {
            line {
                moveTo(7f, 5f); lineTo(17f, 5f)
                roundRect(4f, 8f, 20f, 19.5f, 2.6f)
            }
            solid(round = 1.2f) { moveTo(10.4f, 11.2f); lineTo(14.6f, 13.75f); lineTo(10.4f, 16.3f); close() }
        }
    }

    /** 解析线路：网页框里的播放三角 + 指向外面的箭头 */
    val Parse: ImageVector by lazy {
        icon("Parse") {
            line { roundRect(3f, 5f, 14.6f, 19f, 2.4f) }
            solid(round = 1.3f) { moveTo(7.2f, 9.6f); lineTo(11.4f, 12f); lineTo(7.2f, 14.4f); close() }
            line(1.9f) {
                moveTo(17.2f, 12f); lineTo(21f, 12f)
                moveTo(18.8f, 9.8f); lineTo(21f, 12f); lineTo(18.8f, 14.2f)
            }
        }
    }

    /** 设置：八齿齿轮 + 中心圆 */
    val Gear: ImageVector by lazy {
        icon("Gear") { line { gear(12f, 12f, 9.4f, 7f, 8); circle(12f, 12f, 3f) } }
    }

    /** 菜单勾选 */
    val Check: ImageVector by lazy {
        icon("Check") { line(2.2f) { moveTo(5f, 12.5f); lineTo(9.6f, 17f); lineTo(19f, 7.2f) } }
    }

    /** 亮度：太阳 */
    val Sun: ImageVector by lazy {
        icon("Sun") {
            line {
                circle(12f, 12f, 3.8f)
                moveTo(18.3f, 12f); lineTo(20.6f, 12f)
                moveTo(16.45f, 16.45f); lineTo(18.08f, 18.08f)
                moveTo(12f, 18.3f); lineTo(12f, 20.6f)
                moveTo(7.55f, 16.45f); lineTo(5.92f, 18.08f)
                moveTo(5.7f, 12f); lineTo(3.4f, 12f)
                moveTo(7.55f, 7.55f); lineTo(5.92f, 5.92f)
                moveTo(12f, 5.7f); lineTo(12f, 3.4f)
                moveTo(16.45f, 7.55f); lineTo(18.08f, 5.92f)
            }
        }
    }

    /** 音量：喇叭 + 两道声波 */
    val Speaker: ImageVector by lazy {
        icon("Speaker") {
            solid(round = 1.6f) {
                moveTo(4.2f, 9.6f); lineTo(7.4f, 9.6f); lineTo(11.4f, 6f)
                lineTo(11.4f, 18f); lineTo(7.4f, 14.4f); lineTo(4.2f, 14.4f); close()
            }
            line {
                moveTo(14.46f, 9.43f); arcTo(4f, 4f, 0f, false, true, 14.46f, 14.57f)
                moveTo(16.92f, 7.37f); arcTo(7.2f, 7.2f, 0f, false, true, 16.92f, 16.63f)
            }
        }
    }
}

// ---------------------------------------------------------------- 绘制工具

private const val Stroke = 1.8f

private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = "Cinema.$name",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

/** 描边路径：圆头圆角 */
private fun ImageVector.Builder.line(width: Float = Stroke, block: PathBuilder.() -> Unit) {
    path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )
}

/** 实心路径；[round] > 0 时再用同色圆角描边一圈，把尖角磨圆（SF 实心图标的圆角感） */
private fun ImageVector.Builder.solid(round: Float = 0f, block: PathBuilder.() -> Unit) {
    path(
        fill = SolidColor(Color.Black),
        stroke = if (round > 0f) SolidColor(Color.Black) else null,
        strokeLineWidth = round,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )
}

/** 顺时针圆角矩形 */
private fun PathBuilder.roundRect(l: Float, t: Float, r: Float, b: Float, rad: Float) {
    moveTo(l + rad, t)
    lineTo(r - rad, t)
    arcTo(rad, rad, 0f, false, true, r, t + rad)
    lineTo(r, b - rad)
    arcTo(rad, rad, 0f, false, true, r - rad, b)
    lineTo(l + rad, b)
    arcTo(rad, rad, 0f, false, true, l, b - rad)
    lineTo(l, t + rad)
    arcTo(rad, rad, 0f, false, true, l + rad, t)
    close()
}

private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, true, true, cx + r, cy)
    arcTo(r, r, 0f, true, true, cx - r, cy)
    close()
}

/** 齿轮外轮廓：每个齿 = 内圆 → 外圆两点（外弧）→ 内圆，齿间走内圆弧 */
private fun PathBuilder.gear(cx: Float, cy: Float, rOut: Float, rIn: Float, teeth: Int) {
    val step = 360f / teeth
    fun x(r: Float, deg: Float) = cx + r * kotlin.math.cos(Math.toRadians(deg.toDouble())).toFloat()
    fun y(r: Float, deg: Float) = cy + r * kotlin.math.sin(Math.toRadians(deg.toDouble())).toFloat()
    for (i in 0 until teeth) {
        val a = i * step - 90f
        if (i == 0) moveTo(x(rIn, a - step * 0.3f), y(rIn, a - step * 0.3f))
        lineTo(x(rOut, a - step * 0.17f), y(rOut, a - step * 0.17f))
        arcTo(rOut, rOut, 0f, false, true, x(rOut, a + step * 0.17f), y(rOut, a + step * 0.17f))
        lineTo(x(rIn, a + step * 0.3f), y(rIn, a + step * 0.3f))
        val next = (i + 1) * step - 90f - step * 0.3f
        arcTo(rIn, rIn, 0f, false, true, x(rIn, next), y(rIn, next))
    }
    close()
}

/** 左下带尾巴的对话气泡（弹幕图标共用） */
private fun PathBuilder.bubble() {
    moveTo(6f, 4.5f)
    lineTo(18f, 4.5f)
    arcTo(3f, 3f, 0f, false, true, 21f, 7.5f)
    lineTo(21f, 14.5f)
    arcTo(3f, 3f, 0f, false, true, 18f, 17.5f)
    lineTo(11f, 17.5f)
    lineTo(7f, 20.5f)
    lineTo(7f, 17.5f)
    lineTo(6f, 17.5f)
    arcTo(3f, 3f, 0f, false, true, 3f, 14.5f)
    lineTo(3f, 7.5f)
    arcTo(3f, 3f, 0f, false, true, 6f, 4.5f)
    close()
}
